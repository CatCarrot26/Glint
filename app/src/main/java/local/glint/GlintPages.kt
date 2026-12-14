package local.glint

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.*
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.extra.SuperArrow
import top.yukonga.miuix.kmp.theme.MiuixTheme

private fun glyph(name:String, data:String) =
    ImageVector.Builder(name,24.dp,24.dp,24f,24f).apply {
        addPath(PathParser().parsePathString(data).toNodes(), stroke=SolidColor(Color.Black),
            strokeLineWidth=1.85f,strokeLineCap=StrokeCap.Round,strokeLineJoin=StrokeJoin.Round)
    }.build()

private val tabs = listOf(
    "微光" to glyph("Twilight","M20.6 14.2A9 9 0 0 1 9.8 3.4A9 9 0 1 0 20.6 14.2Z M16.7 2.6V8.8 M13.6 5.7H19.8"),
    "锁屏" to glyph("Lock","M7 10V7A5 5 0 0 1 17 7V10 M7 10H17Q20 10 20 13V18Q20 21 17 21H7Q4 21 4 18V13Q4 10 7 10Z M12 14V17"),
    "亮屏" to glyph("Light","M17 12A5 5 0 1 1 7 12A5 5 0 1 1 17 12 M12 2V4 M12 20V22 M2 12H4 M20 12H22 M5 5L6.4 6.4 M17.6 17.6L19 19 M5 19L6.4 17.6 M17.6 6.4L19 5"),
    "设置" to glyph("Settings","M3 6H7 M11 6H21 M3 12H14 M18 12H21 M3 18H6 M10 18H21 M7 6A2 2 0 1 0 11 6A2 2 0 1 0 7 6 M14 12A2 2 0 1 0 18 12A2 2 0 1 0 14 12 M6 18A2 2 0 1 0 10 18A2 2 0 1 0 6 18")
)
private val info = glyph("Info","M21.3 12A9.3 9.3 0 1 1 2.7 12A9.3 9.3 0 1 1 21.3 12 M12 11V16.4 M12 7.5V7.7")
private val back = glyph("Back","M20 12H4 M12 4L4 12L12 20")

@Composable internal fun GlintPages(online:Boolean,body:@Composable (Int)->Unit) {
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    var detail by rememberSaveable { mutableIntStateOf(0) }
    val pages = rememberSaveableStateHolder()
    BackHandler(detail!=0) { detail=0 }
    val surface = MiuixTheme.colorScheme.surface
    val scene = rememberGraphicsLayer()
    val frost = rememberGraphicsLayer()
    val density = LocalDensity.current
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val dark = surface.luminance() < .5f
    val tint = if(dark) Color(0xff24252a) else Color(0xfff5f6fa)
    val radius = with(density) { 13.dp.toPx() }
    val blur = remember(radius) { BlurEffect(radius,radius,TileMode.Clamp) }
    Scaffold(contentWindowInsets=WindowInsets(0,0,0,0),containerColor=surface) {
        if(detail!=0) {
            Page(when(detail){4->"调试";5->"功耗";else->"关于微光"},true,{detail=0}) {
                if(detail==6) About(online) else body(detail)
            }
        } else Box(Modifier.fillMaxSize()) {
            HorizontalPager(state=pager,modifier=Modifier.fillMaxSize().drawWithContent {
                // Reuse the display list. Blur only the short strip behind the floating bar.
                scene.record { this@drawWithContent.drawContent() }
                drawLayer(scene)
                val h = 62.dp.roundToPx()
                val margin = 16.dp.roundToPx()
                val w = (size.width.toInt()-2*margin).coerceAtLeast(1)
                val top = size.height-h-(bottom+10.dp).roundToPx()
                frost.renderEffect = blur
                frost.record(size=IntSize(w,h)) {
                    translate(-margin.toFloat(),-top) { drawLayer(scene) }
                }
                val fadeStart=top-20.dp.toPx()
                drawRect(Brush.verticalGradient(listOf(Color.Transparent,surface.copy(alpha=.92f)),
                    startY=fadeStart,endY=size.height))
            }) { page ->
                pages.SaveableStateProvider(page) {
                    Page(if(page==0) "微光" else tabs[page].first,false,{}) {
                        if(page==3){
                            Group("工具"){
                                SuperArrow("调试",summary="USB 调试与无线配对",onClick={detail=4})
                                SuperArrow("功耗",summary="整机监视、模块排查与日志导出",onClick={detail=5})
                            }
                            Group("微光"){
                                SuperArrow("关于微光",summary="v${BuildConfig.VERSION_NAME} · "+if(online)"框架已连接" else "框架未连接",onClick={detail=6})
                            }
                        }else body(page)
                        Spacer(Modifier.height(bottom+72.dp))
                    }
                }
            }
            val pill=RoundedCornerShape(50)
            Box(Modifier.align(Alignment.BottomCenter).navigationBarsPadding()
                .padding(start=16.dp,end=16.dp,bottom=10.dp)
                .fillMaxWidth().height(62.dp)
                .shadow(12.dp,pill,clip=false,ambientColor=Color.Black.copy(.22f),
                    spotColor=Color.Black.copy(.30f))
                .clip(pill)
                .pointerInput(pager,rtl) {
                    var target = 0
                    fun scrub(x:Float) {
                        val unit=(size.width-12.dp.toPx())/tabs.size
                        val progress=(((if(rtl) size.width-x else x)-6.dp.toPx())/unit-.5f)
                            .coerceIn(0f,tabs.lastIndex.toFloat())
                        target=progress.roundToInt()
                        pager.requestScrollToPage(target,progress-target)
                    }
                    detectHorizontalDragGestures(
                        onDragStart={scrub(it.x)},
                        onHorizontalDrag={change,_ -> change.consume(); scrub(change.position.x)},
                        onDragEnd={scope.launch { pager.animateScrollToPage(target) }},
                        onDragCancel={scope.launch { pager.animateScrollToPage(pager.currentPage) }}
                    )
                }.drawBehind {
                    drawLayer(frost)
                    drawRect(tint.copy(alpha=if(dark) .67f else .55f))
                    drawRect(Brush.verticalGradient(listOf(Color.White.copy(if(dark) .09f else .36f),Color.Transparent)))
                    val stroke=1.dp.toPx()
                    drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(if(dark) .32f else .96f),
                        Color.White.copy(if(dark) .08f else .45f))),topLeft=Offset(stroke/2,stroke/2),
                        size=Size(size.width-stroke,size.height-stroke),cornerRadius=CornerRadius(size.height/2),
                        style=Stroke(stroke))
                    val index=pager.currentPage+pager.currentPageOffsetFraction
                    val step=(size.width-12.dp.toPx())/tabs.size
                    val inset=6.dp.toPx()
                    val x=inset+step*(if(layoutDirection==androidx.compose.ui.unit.LayoutDirection.Rtl)
                        tabs.lastIndex-index else index)
                    drawRoundRect(if(dark) Color.White.copy(.17f) else Color.White.copy(.85f),
                        Offset(x,inset),Size(step,size.height-2*inset),CornerRadius(size.height/2))
                },contentAlignment=Alignment.Center) {
                Row(Modifier.fillMaxWidth().padding(horizontal=6.dp)){
                    tabs.forEachIndexed { i,(label,icon) ->
                        val chosen=pager.currentPage==i
                        val ink=if(chosen) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        Column(Modifier.weight(1f).height(56.dp).semantics { selected=chosen }
                            .clickable(role=Role.Tab){scope.launch{pager.animateScrollToPage(i)}},
                            horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center){
                            Icon(icon,null,Modifier.size(24.dp),tint=ink)
                            Text(label,fontSize=11.sp,lineHeight=14.sp,color=ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Page(title:String,detail:Boolean,action:()->Unit,body:@Composable ()->Unit) {
    val behavior=MiuixScrollBehavior()
    Scaffold(popupHost={},contentWindowInsets=WindowInsets.systemBars.only(
        if(detail) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom else WindowInsetsSides.Horizontal
    ),topBar={
        TopAppBar(title=title,scrollBehavior=behavior,navigationIcon={
            if(detail) IconButton(onClick=action,modifier=Modifier.padding(start=12.dp)) {
                Icon(back,"返回",Modifier.size(24.dp),tint=MiuixTheme.colorScheme.onSurface)
            }
        })
    }) { insets ->
        Column(Modifier.fillMaxSize().nestedScroll(behavior.nestedScrollConnection)
            .padding(insets).consumeWindowInsets(insets).verticalScroll(rememberScrollState())
            .padding(bottom=24.dp)) { body() }
    }
}

@Composable private fun About(online:Boolean) {
    val context=LocalContext.current
    fun link(url:String) = context.open(Intent(Intent.ACTION_VIEW,Uri.parse(url)))
    val repo="https://github.com/CatCarrot26/Glint"
    Card(modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=12.dp)) {
        Row(Modifier.padding(20.dp),verticalAlignment=Alignment.CenterVertically){
            Image(painterResource(R.drawable.icon),null,Modifier.size(60.dp).clip(RoundedCornerShape(16.dp)))
            Spacer(Modifier.width(14.dp))
            Column {
                Text("微光 · Glint",fontSize=23.sp,fontWeight=FontWeight.Bold)
                Text("v${BuildConfig.VERSION_NAME} · LSPosed 模块",fontSize=13.sp,
                    color=MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
        }
        BasicComponent(title=if(online)"框架已连接" else "框架未连接",
            summary="Android ${android.os.Build.VERSION.RELEASE} · Xposed API 102")
    }
    Group("项目"){
        SuperArrow("项目仓库",onClick={link(repo)})
        SuperArrow("版本与更新",onClick={link("$repo/releases")})
        SuperArrow("问题反馈",onClick={link("$repo/issues")})
    }
    Group("权限与隐私"){
        BasicComponent(title="亮屏助手",summary="悬浮窗用于保持亮屏。无线常亮仅匹配系统调试通知的来源和编号，不读取正文。")
        BasicComponent(title="调试开关",summary="手动切换时请求 Root 授权。电脑授权和无线配对由系统处理。")
    }
    Group("开源组件"){
        SuperArrow("Miuix",summary="Apache 2.0",onClick={link("https://github.com/compose-miuix-ui/miuix")})
        SuperArrow("libxposed",summary="Apache 2.0",onClick={link("https://github.com/libxposed/api")})
    }
}
