package io.github.qingying.ui

import android.content.Intent
import android.net.Uri
import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.qingying.R
import io.github.qingying.ui.effect.OsBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

/** AppMarket's fixed halo scene and staged parallax header, with this application's information. */
@Composable
internal fun AboutPage(close: () -> Unit) {
    val context = LocalContext.current
    fun openUrl(url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
    val version = remember { context.packageManager.getPackageInfo(context.packageName, 0).let { "v${it.versionName} (${it.longVersionCode})" } }
    val list = rememberLazyListState()
    val density = LocalDensity.current
    var logoHeight by remember { mutableStateOf(300.dp) }
    val progress = remember {
        derivedStateOf {
            if (list.firstVisibleItemIndex > 0) 1f else {
                val spacer = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == "logoSpacer" }
                if (spacer != null && spacer.size > 0) (list.firstVisibleItemScrollOffset.toFloat() / spacer.size).coerceIn(0f, 1f) else 0f
            }
        }
    }
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    Scaffold(containerColor = MiuixTheme.colorScheme.surface, contentWindowInsets = WindowInsets(0), topBar = {
        GlassTopAppBar(title = if (progress.value > .35f) "关于" else "", expandable = false, backdrop = backdrop,
            isContentScrolled = progress.value >= 1f, navigationIcon = { GlassActionIcon(MiuixIcons.Symbol.Back, "返回", close) })
    }) { padding ->
        OsBackground(Modifier.fillMaxSize().layerBackdrop(backdrop), alpha = if (MiuixTheme.colorScheme.surface == Color.Black) 0f else 1f) {
            Column(Modifier.fillMaxWidth().padding(top = padding.calculateTopPadding() + 92.dp)
                .onSizeChanged { logoHeight = with(density) { it.height.toDp() } }, horizontalAlignment = Alignment.CenterHorizontally) {
                AndroidView(
                    factory = { iconContext -> ImageView(iconContext).apply {
                        setImageResource(R.mipmap.ic_launcher)
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "流映"
                    } },
                    modifier = Modifier.size(88.dp).graphicsLayer {
                        val p = ((progress.value - .35f) / .15f).coerceIn(0f, 1f); alpha = 1f - p; scaleX = 1f - p * .05f; scaleY = scaleX
                    },
                )
                Text("流映", Modifier.padding(top = 12.dp, bottom = 5.dp).graphicsLayer {
                    val p = ((progress.value - .20f) / .15f).coerceIn(0f, 1f); alpha = 1f - p; scaleX = 1f - p * .05f; scaleY = scaleX
                }, fontWeight = FontWeight.Bold, fontSize = 35.sp, color = MiuixTheme.colorScheme.onBackground)
                Text(version, Modifier.fillMaxWidth().graphicsLayer {
                    val p = ((progress.value - .05f) / .15f).coerceIn(0f, 1f); alpha = 1f - p; scaleX = 1f - p * .05f; scaleY = scaleX
                }, fontSize = 14.sp, textAlign = TextAlign.Center, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().overScrollVertical(),
                contentPadding = PaddingValues(top = padding.calculateTopPadding())) {
                item(key = "logoSpacer") { Spacer(Modifier.fillMaxWidth().height(logoHeight + 218.dp)) }
                item(key = "about") {
                    Column(Modifier.heightIn(min = with(density) { list.layoutInfo.viewportSize.height.toDp() })
                        .padding(horizontal = 12.dp).navigationBarsPadding().padding(bottom = 12.dp)) {
                        AboutSectionLabel("项目")
                        GlassCard(insideMargin = PaddingValues(0.dp)) {
                            AboutProjectRow("GitLab 项目地址", "gitlab.com/FengGuan/lumira") {
                                openUrl("https://gitlab.com/FengGuan/lumira")
                            }
                            AboutProjectRow("GitHub 项目地址", "github.com/peacegm365/Lumira") {
                                openUrl("https://github.com/peacegm365/Lumira")
                            }
                        }
                        AboutSectionLabel("开源许可", Modifier.padding(top = 12.dp))
                        GlassCard(insideMargin = PaddingValues(0.dp)) {
                            AboutLicenseRow("Miuix", "原生界面与 Glass 组件", "Apache-2.0") {
                                openUrl("https://github.com/compose-miuix-ui/miuix")
                            }
                            AboutLicenseRow("AndroidX / Media3 / Coil", "页面、视频播放与图片加载", "Apache-2.0") {
                                openUrl("https://developer.android.com/jetpack/androidx")
                            }
                            AboutLicenseRow("F2", "A-Bogus 请求签名实现参考", "Apache-2.0") {
                                openUrl("https://github.com/Johnserf-Seed/f2")
                            }
                            AboutLicenseRow("DouyinLiveWebFetcher", "访客挑战签名实现参考", "AGPL-3.0") {
                                openUrl("https://github.com/saermart/DouyinLiveWebFetcher")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSectionLabel(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}

@Composable
private fun AboutProjectRow(title: String, summary: String, onClick: () -> Unit) {
    BasicComponent(title = title, summary = summary, onClick = onClick,
        endActions = { Text("›", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurfaceVariantActions) })
}

@Composable
private fun AboutLicenseRow(name: String, intro: String, license: String, onClick: () -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp)) {
        Text(name, style = MiuixTheme.textStyles.body1.copy(fontWeight = FontWeight.Medium), color = MiuixTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(intro, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Spacer(Modifier.height(6.dp))
        Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFF3482FF)).padding(horizontal = 8.dp, vertical = 3.dp)) {
            Text(license, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = Color.White)
        }
    }
}

@Composable
internal fun LicensesPage(close: () -> Unit) {
    val context = LocalContext.current
    val notices by produceState("") { value = withContext(Dispatchers.IO) {
        context.assets.open("licenses/THIRD_PARTY_NOTICES.md").bufferedReader().use { it.readText() }
    } }
    var selected by remember { mutableStateOf<String?>(null) }
    val text by produceState("", selected) { value = selected?.let { name -> withContext(Dispatchers.IO) {
        context.assets.open("licenses/$name").bufferedReader().use { it.readText() }
    } }.orEmpty() }
    FullScreenPanel(selected ?: "开源许可", { if (selected != null) selected = null else close() }) { padding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp,
            top = padding.calculateTopPadding() + 16.dp, bottom = padding.calculateBottomPadding() + 24.dp)) {
            item { Text(if (selected == null) notices else text, style = MiuixTheme.textStyles.body2) }
            if (selected == null) item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 20.dp), insideMargin = PaddingValues(0.dp)) {
                    GlassActionRow(title = "F2 · Apache License 2.0", onClick = { selected = "F2-LICENSE" })
                    GlassActionRow(title = "DouyinLiveWebFetcher · AGPL-3.0", onClick = { selected = "DouyinLiveWebFetcher-LICENSE" })
                }
            }
        }
    }
}
