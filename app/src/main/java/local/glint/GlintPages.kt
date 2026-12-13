package local.glint

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
    "息屏" to glyph("Twilight","M20.6 14.2A9 9 0 0 1 9.8 3.4A9 9 0 1 0 20.6 14.2Z M16.7 2.6V8.8 M13.6 5.7H19.8"),
    "通知" to glyph("Bell","M5.5 10A6.5 6.5 0 0 1 18.5 10C18.5 15 21 15 20 17Q19.6 18 18 18H6Q4.4 18 4 17C3 15 5.5 15 5.5 10Z M10 21Q12 22.4 14 21 M12 2V3.4"),
    "锁屏" to glyph("Lock","M7 10V7A5 5 0 0 1 17 7V10 M7 10H17Q20 10 20 13V18Q20 21 17 21H7Q4 21 4 18V13Q4 10 7 10Z M12 14V17"),
    "亮屏" to glyph("Light","M17 12A5 5 0 1 1 7 12A5 5 0 1 1 17 12 M12 2V4 M12 20V22 M2 12H4 M20 12H22 M5 5L6.4 6.4 M17.6 17.6L19 19 M5 19L6.4 17.6 M17.6 6.4L19 5"),
    "调试" to glyph("Code","M7 6L1.8 12L7 18 M17 6L22.2 12L17 18 M14 4L10 20")
)
private val info = glyph("Info","M21.3 12A9.3 9.3 0 1 1 2.7 12A9.3 9.3 0 1 1 21.3 12 M12 11V16.4 M12 7.5V7.7")
private val back = glyph("Back","M20 12H4 M12 4L4 12L12 20")

@Composable internal fun GlintPages(online:Boolean,body:@Composable (Int)->Unit) {
    val pager = rememberPagerState { tabs.size }
    val scope = rememberCoroutineScope()
    var about by rememberSaveable { mutableStateOf(false) }
    val pages = rememberSaveableStateHolder()
    BackHandler(about) { about=false }
    val surface = MiuixTheme.colorScheme.surface
    Scaffold(contentWindowInsets=WindowInsets(0,0,0,0),containerColor=surface,
        bottomBar={
            if(!about) NavigationBar(color=surface,showDivider=false) {
                tabs.forEachIndexed { index,(label,icon) ->
                    NavigationBarItem(selected=pager.currentPage==index,
                        onClick={scope.launch { pager.animateScrollToPage(index) }},
                        icon=icon,label=label)
                }
            }
        }
    ) { padding ->
        val area=Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)
        if(about) {
            Box(area) { Page("关于",true,{about=false}) { About(online) } }
        } else {
            HorizontalPager(state=pager,modifier=area) { page ->
                pages.SaveableStateProvider(page) {
                    Page(if(page==0) "微光" else tabs[page].first,false,{about=true}) { body(page) }
                }
            }
        }
    }
}

@Composable private fun Page(title:String,detail:Boolean,action:()->Unit,body:@Composable ()->Unit) {
    val behavior=MiuixScrollBehavior()
    Scaffold(popupHost={},topBar={
        TopAppBar(title=title,scrollBehavior=behavior,navigationIcon={
            if(detail) IconButton(onClick=action,modifier=Modifier.padding(start=12.dp)) {
                Icon(back,"返回",Modifier.size(24.dp),tint=MiuixTheme.colorScheme.onSurface)
            }
        },actions={
            if(!detail) IconButton(onClick=action,modifier=Modifier.padding(end=12.dp)) {
                Icon(info,"关于微光",Modifier.size(24.dp),tint=MiuixTheme.colorScheme.onSurface)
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
