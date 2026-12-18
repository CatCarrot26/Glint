package local.glint

import android.content.*
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.libxposed.service.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.extra.*
import top.yukonga.miuix.kmp.theme.*
import kotlin.math.roundToInt

private object Bridge : XposedServiceHelper.OnServiceListener {
    var service by mutableStateOf<XposedService?>(null)
    init { XposedServiceHelper.registerListener(this) }
    override fun onServiceBind(bound: XposedService) { service = bound }
    override fun onServiceDied(lost: XposedService) { if (service === lost) service = null }
}

class SettingsActivity : ComponentActivity() {
    private var remote: SharedPreferences? = null
    private val values = mutableStateMapOf<String,Any>()
    private var resumed by mutableIntStateOf(0)
    private var source by mutableIntStateOf(0)
    private var count by mutableIntStateOf(3)

    override fun onStart() {
        super.onStart()
        // HyperOS can suppress MY_PACKAGE_REPLACED and listener binding until first launch.
        AwakeMonitor.recover(this)
    }

    override fun onResume() {
        super.onResume()
        AwakeMonitor.recheck()
        resumed++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        setContent {
            val service = Bridge.service
            var online by remember { mutableStateOf(false) }
            LaunchedEffect(service, resumed) {
                remote = runCatching {
                    service?.takeIf { it.apiVersion >= 102 }?.getRemotePreferences(Settings.GROUP)
                }.getOrNull()
                val saved = runCatching { remote?.all }.getOrNull()
                online = saved != null
                saved?.forEach { (key,v) -> if (v != null) values[key] = v }
            }
            MiuixTheme(colors = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                GlintPages(online) { page ->
                    if (page < 2 && !online) SmallTitle("未连接 LSPosed · 仅预览，无法保存")
                    when (page) {
                        0 -> { Light(); Notifications() }
                        1 -> Lock()
                        2 -> AwakePage(resumed)
                        4 -> DebugPage(resumed)
                        5 -> PowerPage(resumed)
                    }
                }
            }
        }
    }

    private fun save(key: String, v: Any) {
        val ok = runCatching {
            val edit = remote?.edit() ?: return@runCatching false
            when(v) {
                is Boolean -> edit.putBoolean(key,v)
                is String -> edit.putString(key,v)
                is Int -> edit.putInt(key,v)
                else -> error("Unsupported preference")
            }
            edit.commit()
        }.getOrDefault(false)
        if(ok || remote == null) values[key]=v
        if(!ok) toast(if(remote==null) "仅预览，未保存" else "保存失败，请检查框架连接")
    }

    @Composable private fun Toggle(title:String,key:String,detail:String?=null) {
        SuperSwitch(values[key] as? Boolean ?: true,{save(key,it)},title,summary=detail)
    }

    @Composable private fun Pick(title:String,key:String,ids:Array<String>,labels:Array<String>,default:Int=0) {
        val index=ids.indexOf(values[key] as? String).takeIf { it>=0 } ?: default
        Select(title,labels.toList(),index){save(key,ids[it])}
    }

    @Composable private fun Range(title:String,key:String,min:Int,max:Int,initial:Int) {
        val current=(values[key] as? Int ?: initial).coerceIn(min,max)
        var v by remember(current){mutableIntStateOf(current)}
        val label=when(key){
            "period","breath" -> "${v/10f} 秒"
            "gap" -> "${v/2f} 秒"
            "from","to" -> "%02d:%02d".format(v/60,v%60)
            "limit" -> if(v==0) "直至清除" else "${v.coerceAtLeast(5)} 秒"
            "extra" -> "$v 秒"
            else -> "$v px"
        }
        Column(Modifier.padding(horizontal=20.dp,vertical=12.dp)){
            Text("$title　$label")
            Slider(v.toFloat(),{v=it.roundToInt()},Modifier.fillMaxWidth().padding(top=10.dp),
                valueRange=min.toFloat()..max.toFloat(),onValueChangeFinished={save(key,v)})
        }
    }

    @Composable private fun Light() {
        val style=Settings.normalizeLight(values[Settings.LIGHT_STYLE] as? String)
        val category=Settings.categoryOf(style)
        var group by remember(style){mutableIntStateOf(category)}
        Group("光效预览") {
            Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment=androidx.compose.ui.Alignment.CenterVertically) {
                var sample by remember { mutableStateOf<PreviewView?>(null) }
                AndroidView(factory={PreviewView(it).also { v -> sample=v }},
                    modifier=Modifier.width(104.dp).height(226.dp).onGloballyPositioned {
                        if(!it.boundsInWindow().isEmpty) sample?.invalidate()
                    },update={ view ->
                    view.stringValues.clear()
                    view.boolValues.clear()
                    values.forEach { (k,v) -> when(v){
                        is String -> view.stringValues[k]=v
                        is Boolean -> view.boolValues[k]=v
                    }}
                    view.camYOffset=values[Settings.CAM_Y_OFFSET] as? Int ?: 0
                    view.camROffset=values[Settings.CAM_R_OFFSET] as? Int ?: 0
                    view.previewAppIndex=source
                    view.previewCount=count
                    view.breath=(values["breath"] as? Int ?: 40).coerceIn(10,80)
                    view.duration=values["period"] as? Int ?: 80
                    view.restart()
                })
                Column(Modifier.weight(1f)){
                    Select("来源",listOf("微信","信息","音乐","邮件","日历","支付","笔记"),source){source=it}
                    Select("应用数",(1..7).map{"$it"},count-1){count=it+1}
                    Toggle("光效",Settings.PULSE)
                }
            }
        }
        Group("夜间策略 · 光效与通知"){
            Pick("提醒方式","night",arrayOf("normal","dim","ring","off"),arrayOf("正常","减亮","仅呼吸灯","完全关闭"))
            Range("开始","from",0,1439,1380)
            Range("结束","to",0,1439,420)
        }
        SmallTitle("起止相同则停用。减亮时动画最长 4 秒，仅呼吸灯时跳过主光效。两种模式均关闭提亮，呼吸灯低亮间歇运行，每轮提醒最多 30 秒。完全关闭仅停用微光提醒。")
        Group("息屏通知") {
            Select("系列",Settings.CAT_NAMES.toList(),group){group=it}
            val ids=Settings.CAT_LIGHT_IDS[group]
            val names=Settings.CAT_LIGHT_NAMES[group].toList()
            if(group==category) Select("光效样式",names,ids.indexOf(style)){save(Settings.LIGHT_STYLE,ids[it])}
            else Select("光效样式",listOf("请选择")+names,0){if(it>0) save(Settings.LIGHT_STYLE,ids[it-1])}
            Pick("光效配色",Settings.COLOR_MODE,Settings.COLOR_IDS,Settings.COLOR_NAMES,1)
            if(style!=Settings.CAMERA_RING && style!=Settings.FP_RING)
                Toggle("同步前摄圆环","ring_sync","播放光效时，前摄圆环同步呼吸并跟随光效配色，独立呼吸灯关闭时也生效。")
            Pick("光效亮度","light_gain",arrayOf("normal","bright","high"),arrayOf("标准","较亮","高亮"),1)
            Toggle("动画提亮",Settings.AOD_BOOST,"仅播放时临时提高息屏亮度")
            SuperArrow("系统息屏通知",onClick={open(Intent("com.miui.aod.notification_animation").setPackage("com.miui.aod"))})
        }
        Group("应用图标"){
            Toggle("显示图标",Settings.ICON)
            Pick("图标样式",Settings.ICON_STYLE,Settings.ICON_IDS,Settings.ICON_NAMES)
            Pick("显示位置",Settings.ICON_POS,Settings.POS_IDS,Settings.POS_NAMES)
            Toggle("聚合多个应用",Settings.MULTI_ICON)
            Pick("副图标排布","layout",arrayOf("sat","arc","flat"),arrayOf("卫星弧","浅弧","水平"))
            Pick("未读角标","badges",arrayOf("number","main","dot","off"),arrayOf("全部数字","仅主图标","红点","关闭"))
        }
        Group("前摄校准"){
            Range("上下位置",Settings.CAM_Y_OFFSET,-40,40,0)
            Range("半径偏移",Settings.CAM_R_OFFSET,-20,20,0)
            SuperArrow("恢复默认位置",onClick={save(Settings.CAM_Y_OFFSET,0);save(Settings.CAM_R_OFFSET,0)})
        }
    }

    @Composable private fun Notifications(){
        val seconds=(values["period"] as? Int ?: 80)/10f+(values["extra"] as? Int ?: 4)
        Group("通知接力"){
            Range("主动画","period",30,90,80)
            Range("同应用额外等待","extra",0,60,4)
            SmallTitle("同应用间隔 $seconds 秒，其他应用在本轮结束后接力")
        }
        Group("呼吸灯"){
            Pick("独立配色","ring",arrayOf("white","pastel","follow","off"),arrayOf("柔白","浅彩","跟随应用","关闭"))
            if(values["ring"]!="off"){
                Pick("独立呼吸灯位置","ring_position",arrayOf("camera","fingerprint"),arrayOf("前置摄像头","屏下指纹"))
                var ring by remember { mutableStateOf<RingSample?>(null) }
                AndroidView(factory={RingSample(it).also { v -> ring=v }},
                    modifier=Modifier.fillMaxWidth().height(112.dp).clipToBounds().onGloballyPositioned {
                        if(!it.boundsInWindow().isEmpty) ring?.invalidate()
                    },update={
                    it.configure(values["ring"] as? String ?: "white",values["ring_position"]=="fingerprint",source,values["breath"] as? Int ?: 40,values["gap"] as? Int ?: 0)
                })
                Range("呼吸时长","breath",10,80,40)
                Range("呼吸间隔","gap",0,120,0)
                Range("提醒上限","limit",0,1800,0)
                SmallTitle("长时间提醒会增加耗电")
            }
        }

    }

    @Composable private fun Lock(){
        Group("桌面与锁屏 · 重启后生效"){
            Toggle("固定白色状态栏",Settings.STATUS,"在桌面和锁屏使用白色图标与文字")
            Toggle("白玻璃防反色",Settings.GLASS,"保持时钟与快捷图标的浅色效果")
            Toggle("保留壁纸组",Settings.HISTORY,"超过 20 组仍保留旧壁纸，会占用更多存储")
        }
        Group("锁屏布局"){
            Toggle("隐藏指纹图标",Settings.HIDE_ICON,"保留按压解锁")
            Toggle("堆叠通知下沉",Settings.STACK_SINK,"允许通知延伸至指纹区域")
        }
    }
}

@Composable internal fun Group(label:String,body:@Composable ColumnScope.()->Unit){
    SmallTitle(label)
    Card(modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp),content=body)
}
@Composable internal fun Select(label:String,options:List<String>,index:Int,pick:(Int)->Unit){
    SuperDropdown(options,index,label,maxHeight=380.dp,onSelectedIndexChange=pick)
}
internal fun Context.toast(message:String)=Toast.makeText(this,message,Toast.LENGTH_SHORT).show()
internal fun Context.open(intent:Intent){
    runCatching{startActivity(intent)}.onFailure{toast("系统暂不支持此入口")}
}
private class RingSample(context:Context): android.view.View(context){
    private val bounds=android.graphics.Rect()
    val halo=Halo()
    var duration=4000L
    var gap=0L
    fun configure(type:String,fp:Boolean,source:Int,length:Int,interval:Int){
        val colors=intArrayOf(0x07c160,0x3b82f6,0xf43f5e,0xf59e0b,0x8b5cf6,0x0ea5e9,0xec4899)
        halo.configure((if(fp) 34 else 25)*1.51f*resources.displayMetrics.density,Halo.standaloneColor(type,colors[source]),fp)
        duration=length.coerceIn(10,80)*100L
        gap=interval.coerceIn(0,120)*500L
        invalidate()
    }
    override fun onDraw(canvas:android.graphics.Canvas){
        canvas.save()
        canvas.clipRect(0,0,width,height)
        canvas.drawColor(android.graphics.Color.BLACK)
        halo.setBounds(0,0,width,height)
        val t=android.os.SystemClock.elapsedRealtime()%(duration+gap)
        halo.alpha=RingTiming.alpha(t,duration,false)
        halo.draw(canvas)
        canvas.restore()
        if(isShown && windowVisibility==VISIBLE && getLocalVisibleRect(bounds))postInvalidateDelayed(RingTiming.delay(t,duration,duration+gap,false,halo.alpha))
    }
}
