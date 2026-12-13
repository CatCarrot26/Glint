package local.glint

import android.content.*
import android.database.ContentObserver
import android.net.Uri
import android.os.*
import android.provider.Settings as SystemSettings
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.extra.SuperSwitch
import java.util.concurrent.TimeUnit

private fun Context.permission(action:String) = open(Intent(action,Uri.parse("package:$packageName")))

@Composable internal fun AwakePage(resumed:Int){
    val ctx=LocalContext.current
    val resolver=ctx.contentResolver
    var change by remember { mutableIntStateOf(0) }
    DisposableEffect(ctx){
        val receiver=object: BroadcastReceiver(){
            override fun onReceive(context:Context,intent:Intent){change++}
        }
        ctx.registerReceiver(receiver,IntentFilter(UsbAwakeService.STATUS_CHANGED),Context.RECEIVER_NOT_EXPORTED)
        onDispose { ctx.unregisterReceiver(receiver) }
    }
    val write=remember(resumed){SystemSettings.System.canWrite(ctx)}
    val overlay=remember(resumed){SystemSettings.canDrawOverlays(ctx)}
    val listener=remember(resumed){WirelessDebugListener.authorized(ctx)}
    val timeout=SystemSettings.System.SCREEN_OFF_TIMEOUT
    val times=listOf(15000,30000,60000,120000,300000,600000,1800000,Int.MAX_VALUE)
    val labels=listOf("15 秒","30 秒","1 分钟","2 分钟","5 分钟","10 分钟","30 分钟","永不息屏")
    val current=remember(resumed,change){SystemSettings.System.getInt(resolver,timeout,30000)}
    val usb=UsbAwakeService.enabled(ctx)
    val wifi=UsbAwakeService.wirelessEnabled(ctx)
    val dim=DebugBrightness.enabled(ctx)
    fun update(mode:Int,on:Boolean){
        if(on && mode!=2 && !overlay){ctx.permission(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION);return}
        if(on && mode==1 && !listener){ctx.open(Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS));return}
        if(on && mode==2 && !write){ctx.permission(SystemSettings.ACTION_MANAGE_WRITE_SETTINGS);return}
        fun store(v:Boolean){
            when(mode){
                0 -> UsbAwakeService.setEnabled(ctx,v)
                1 -> UsbAwakeService.setWirelessEnabled(ctx,v)
                2 -> DebugBrightness.setEnabled(ctx,v)
            }
        }
        store(on)
        runCatching { AwakeMonitor.recover(ctx) }.onFailure {
            store(!on)
            AwakeMonitor.sync(ctx)
            ctx.toast("无法更新常亮服务，请检查权限")
        }
        change++
    }
    Group("亮屏助手"){
        Select("自动息屏",if(current in times)labels else labels+"当前 ${current/1000} 秒",
            times.indexOf(current).takeIf{it>=0} ?: times.size){ index ->
            if(index<times.size){
                if(!write)ctx.permission(SystemSettings.ACTION_MANAGE_WRITE_SETTINGS)
                else {
                    val ok=runCatching{SystemSettings.System.putInt(resolver,timeout,times[index])}.getOrDefault(false)
                    if(!ok)ctx.toast("系统拒绝修改息屏时间")
                    change++
                }
            }
        }
        SuperSwitch(usb,{update(0,it)},"USB 调试常亮",summary="连接电脑并启用 USB 调试时保持亮屏")
        SuperSwitch(wifi,{update(1,it)},"无线调试常亮",summary="检测到系统无线调试连接通知时保持亮屏")
        SuperSwitch(dim,{update(2,it)},"低亮度常亮",summary="调试连接结束后恢复原亮度",enabled=usb||wifi||dim)
    }
    val listening=remember(resumed,change){WirelessDebugListener.bound()}
    val status=when{
        UsbAwakeService.lowBrightnessActive -> "低亮度常亮中"
        UsbAwakeService.keepingScreenOn -> "已连接，常亮中"
        (usb||wifi)&&!overlay -> "缺少悬浮窗权限"
        usb||wifi -> "等待调试连接"
        else -> "常亮已关闭"
    }
    SmallTitle(status)
    if(wifi && !listening) {
        SmallTitle("无线监听未连接，请检查通知使用权和自启动")
        Group("连接恢复"){
            SuperArrow("重新连接无线监听",onClick={AwakeMonitor.recover(ctx)})
        }
    }
    Group("按需授权"){
        SuperArrow("后台自启动",summary="允许微光在重启和更新后恢复监听",
            onClick={ctx.open(Intent("miui.intent.action.OP_AUTO_START").setPackage("com.miui.securitycenter"))})
        SuperArrow("修改系统设置",summary=if(write)"已允许" else "用于息屏时间和低亮度恢复",
            onClick={ctx.permission(SystemSettings.ACTION_MANAGE_WRITE_SETTINGS)})
        SuperArrow("显示在其他应用上层",summary=if(overlay)"已允许" else "用于保持亮屏",
            onClick={ctx.permission(SystemSettings.ACTION_MANAGE_OVERLAY_PERMISSION)})
        SuperArrow("通知使用权",summary=if(listener)"已允许" else "仅匹配系统无线调试通知，不读取正文",
            onClick={ctx.open(Intent(SystemSettings.ACTION_NOTIFICATION_LISTENER_SETTINGS))})
        SuperArrow("常亮服务通知",onClick={ctx.open(Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(SystemSettings.EXTRA_APP_PACKAGE,ctx.packageName))})
    }
}

private enum class DebugFlag(val key:String,val label:String,val detail:String){
    DEV("development_settings_enabled","开发者选项","关闭时同时关闭两种调试连接"),
    USB("adb_enabled","USB 调试","关闭会中断当前有线调试"),
    WIFI("adb_wifi_enabled","无线调试","仅在可信 Wi-Fi 下使用，配对由系统确认");

    fun read(ctx:Context):Boolean? = runCatching {
        SystemSettings.Global.getInt(ctx.contentResolver,key)==1
    }.getOrNull()

    // All command tokens are fixed here. No intents or external input enter the shell.
    fun change(on:Boolean):Boolean{
        val names=if(this==DEV && !on) listOf(USB,WIFI,DEV)
            else if(on && this!=DEV) listOf(DEV,this) else listOf(this)
        val command=names.joinToString(" && "){"/system/bin/settings put global ${it.key} ${if(on)1 else 0}"}
        val proc=ProcessBuilder("su","-c",command).start()
        return try { proc.waitFor(25,TimeUnit.SECONDS) && proc.exitValue()==0 }
        finally { if(proc.isAlive)proc.destroyForcibly() }
    }
}

@Composable internal fun DebugPage(resumed:Int){
    val ctx=LocalContext.current
    val scope=rememberCoroutineScope()
    var revision by remember{mutableIntStateOf(0)}
    var busy by remember{mutableStateOf(false)}
    val resolver=ctx.contentResolver
    DisposableEffect(ctx){
        val observer=object:ContentObserver(Handler(Looper.getMainLooper())){
            override fun onChange(selfChange:Boolean){revision++}
        }
        DebugFlag.entries.forEach{flag ->
            runCatching{resolver.registerContentObserver(SystemSettings.Global.getUriFor(flag.key),false,observer)}
        }
        onDispose{resolver.unregisterContentObserver(observer)}
    }
    val restricted=ctx.getSystemService(UserManager::class.java).hasUserRestriction(UserManager.DISALLOW_DEBUGGING_FEATURES)
    val states=remember(resumed,revision){DebugFlag.entries.associateWith{it.read(ctx)}}
    Group("开发调试"){
        DebugFlag.entries.forEach { flag ->
            val checked=states[flag]
            SuperSwitch(checked==true,{on ->
                if(!busy){
                    busy=true
                    scope.launch{
                        try{
                            val ok=withContext(Dispatchers.IO){runCatching{flag.change(on)}.getOrDefault(false)}
                            delay(650)
                            revision++
                            if(!ok)ctx.toast("未获得 Root 授权或写入失败，请使用系统开发者选项")
                            else if(flag.read(ctx)!=on)ctx.toast("系统未确认切换，请检查网络或开发者选项")
                        }finally{busy=false}
                    }
                }
            },flag.label,enabled=!busy&&!restricted&&checked!=null,
                summary=if(checked==null)"系统未提供状态，请使用下方入口" else flag.detail)
        }
    }
    SmallTitle(when{
        restricted -> "当前用户受系统调试策略限制"
        busy -> "正在等待授权并核对系统状态…"
        else -> "切换需要 Root 授权。开启任一调试会同步打开开发者选项。仅授权信任的电脑。"
    })
    Group("系统设置"){
        SuperArrow("开发者选项与无线配对",onClick={ctx.open(Intent(SystemSettings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))})
        SuperArrow("Wi-Fi",onClick={ctx.open(Intent(SystemSettings.ACTION_WIFI_SETTINGS))})
    }
    SmallTitle("微光 1.7.1")
}
