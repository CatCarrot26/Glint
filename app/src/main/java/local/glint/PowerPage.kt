package local.glint

import android.content.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.*
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.extra.*

private fun summarize(csv:String):List<String>{
    val rows=csv.lineSequence().drop(1).filter{it.isNotBlank()}.map{it.split(',')}.filter{it.size==38}.toList()
    val last=rows.lastOrNull()?:return emptyList()
    val start=rows.indexOfLast{it[1]=="start"||it[1]=="trial"}.coerceAtLeast(0)
    val first=rows[start]
    val minutes=((last[2].toLong()-first[2].toLong())/60000.0).coerceAtLeast(0.0)
    val peak=rows.asSequence().drop(start).mapNotNull{it[8].toDoubleOrNull()}.maxOrNull()
    val q0=first[12].toLongOrNull()
    val q1=last[12].toLongOrNull()
    val charge=if(q0!=null && q1!=null) "电量净变化 %+.1f mAh".format((q1-q0)/1000.0) else "电量计不可用"
    val watts=last[13].toDoubleOrNull()?.let{"%.2f W".format(it)}?:"—"
    val rate=last[14].toDoubleOrNull()?.let{" · 区间 %.2f W".format(it)}?:""
    val info=if(last[37].isBlank())"未收到 SystemUI 计数，请检查微光作用域和加载状态"
        else "通知接力 ${last[24]} 次 · 光效 ${last[25]} 帧\n呼吸灯 ${last[28]} 次 · 绘制 ${last[29]} 次\n申请绘制锁 ${last[30]} 次 · 呼吸灯运行 ${last[35].toLong()/1000} 秒"
    return listOf(if(first[1]=="trial")"最近试录" else "最近记录",
        "%.1f 分钟 · %s%% → %s%%\n%s · 最高 %s°C\n末次电池净功率 $watts$rate".format(minutes,first[7],last[7],charge,peak?:"—"),
        info,"${rows.size} 条 · 更新于 ${last[0].take(19).replace('T',' ')}")
}

@Composable internal fun PowerPage(resumed:Int){
    val ctx=LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    var summary by remember { mutableStateOf(emptyList<String>()) }
    var confirm by remember { mutableStateOf(false) }
    val scope=rememberCoroutineScope()
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->
        if(uri!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{
                val csv=PowerLog.read(ctx)
                checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use{it.write(csv)}
            }.isSuccess}
            ctx.toast(if(ok)"已导出功耗日志" else "导出失败")
        }
    }
    val exportDiag=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")){uri->
        if(uri!=null)scope.launch{
            val ok=withContext(Dispatchers.IO){runCatching{
                val csv=UsageLog.read(ctx)
                checkNotNull(ctx.contentResolver.openOutputStream(uri,"wt")).bufferedWriter().use{it.write(csv)}
            }.isSuccess}
            ctx.toast(if(ok)"已导出扩展排查日志" else "导出失败")
        }
    }
    DisposableEffect(ctx){
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(c:Context,i:Intent){rev++}
        }
        ctx.registerReceiver(receiver,IntentFilter(PowerLog.CHANGE),Context.RECEIVER_NOT_EXPORTED)
        onDispose{ctx.unregisterReceiver(receiver)}
    }
    LaunchedEffect(rev,resumed){
        delay(400)
        summary=withContext(Dispatchers.IO){runCatching{summarize(PowerLog.read(ctx))}.getOrDefault(emptyList())}
    }
    val enabled=remember(rev,resumed){PowerLog.enabled(ctx)}
    val diag=remember(rev,resumed){UsageLog.enabled(ctx)}
    val log=PowerLog.instance
    val state=when{
        !enabled -> "已关闭"
        log==null -> "等待后台服务"
        log.testing -> "USB 试录中 · 最长 1 分钟"
        log.usb -> "USB 调试已连接 · 自动暂停"
        else -> "正在记录 · 连接 USB 调试后暂停"
    }
    Group("整机与微光"){
        SuperSwitch(enabled,{on->
            ctx.getSharedPreferences("power_log",0).edit().putBoolean("on",on).apply()
            AwakeMonitor.recover(ctx)
            rev++
        },"功耗监视",summary=state)
        if(enabled && log!=null && log.usb && !log.testing)
            SuperArrow("试录 1 分钟",summary="仅本次连接，充电数据单独标记",onClick={log.trial();rev++})
    }
    Group("扩展排查"){
        SuperSwitch(diag,{on->
            UsageLog.setEnabled(ctx,on)
            rev++
        },"模块与进程排查",summary=if(!diag)"已关闭" else if(!enabled)"需要先打开功耗监视" else "随系统事件读取 CPU、读写量和模块报错，常规间隔至少 3 分钟")
        if(UsageLog.error.isNotEmpty())SmallTitle(UsageLog.error)
    }
    SmallTitle("随电池和亮灭屏事件采样，不设置唤醒闹钟。息屏时记录间隔可能变长。")
    if(PowerLog.error.isNotEmpty())SmallTitle(PowerLog.error)
    if(summary.isNotEmpty()){
        Group(summary[0]){
            BasicComponent(title="整机",summary=summary[1])
            BasicComponent(title="微光 · 当前 SystemUI 会话",summary=summary[2])
        }
        SmallTitle(summary[3])
    }
    Group("本机日志"){
        SuperArrow("刷新记录",summary="读取已保存的样本",onClick={AwakeMonitor.recheck();rev++})
        if(summary.isNotEmpty()){
            SuperArrow("导出 CSV",summary="含温度、电流、功耗、唤醒占比和功能计数",
                onClick={export.launch("微光功耗-"+System.currentTimeMillis()+".csv")})
            if(UsageLog.hasData(ctx))
                SuperArrow("导出排查 CSV",summary="按 UID 的 CPU 与磁盘增量、root 进程、LSPosed 报错",
                    onClick={exportDiag.launch("微光排查-"+System.currentTimeMillis()+".csv")})
            if(!enabled)SuperArrow(if(confirm)"再次点击确认清空" else "清空日志",onClick={
                if(!confirm)confirm=true else{
                    ctx.toast(if(PowerLog.clear(ctx))"日志已清空" else "清空失败")
                    confirm=false;rev++
                }
            }) else SmallTitle("关闭监视后可清空日志")
        }
    }
    SmallTitle("仅本机保存约 2 MB，自动覆盖最早的日志。本机电池净功率为负表示充入，功能计数用于对照分析。扩展排查需要 root，每次采样只执行一次 shell，读取内核已维护的计数器，不使用 dumpsys。")
}
