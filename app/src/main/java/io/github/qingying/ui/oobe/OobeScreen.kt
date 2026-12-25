package io.github.qingying.ui.oobe

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.qingying.ui.BrandMark
import io.github.qingying.ui.GlassButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Profile
import top.yukonga.miuix.kmp.icon.symbol.ShortVideo
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

private data class WelcomeStep(
    val title: String,
    val description: String,
    val icon: VariableSymbol,
    val details: List<String>,
)

@Composable
fun OobeScreen(onComplete: () -> Unit) {
    val steps = listOf(
        WelcomeStep("欢迎使用流映", "把喜欢的视频和创作者，放进一个轻快的原生界面。",
            MiuixIcons.Symbol.ShortVideo, listOf("推荐与搜索", "视频播放与本机缓存")),
        WelcomeStep("使用抖音网页登录", "登录在抖音官方网页完成；登录会话只保存在本机，并由 Android Keystore 加密。",
            MiuixIcons.Symbol.Profile, emptyList()),
        WelcomeStep("你的数据留在本机", "应用不请求通讯录或定位权限；保存的媒体会进入系统相册。",
            MiuixIcons.Symbol.ShortVideo, listOf("不需要额外隐私权限", "可以稍后再登录")),
    )
    val pager = rememberPagerState(pageCount = { steps.size })
    MiuixTheme(controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.System) }) {
        val colors = MiuixTheme.colorScheme
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(colors.surface, colors.surfaceContainer)))) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    BrandMark(Modifier.size(38.dp))
                    Text("流映", Modifier.padding(start = 10.dp), style = MiuixTheme.textStyles.title3)
                    Spacer(Modifier.weight(1f))
                    Text("${pager.currentPage + 1} / ${steps.size}", style = MiuixTheme.textStyles.footnote1,
                        color = colors.onSurfaceVariantSummary)
                }
                HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
                    val step = steps[page]
                    Column(Modifier.fillMaxSize().padding(top = 16.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.SpaceBetween, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(224.dp).clip(CircleShape).background(colors.primary.copy(alpha = .10f)), contentAlignment = Alignment.Center) {
                                GlassCard(Modifier.size(158.dp), insideMargin = PaddingValues(20.dp)) {
                                    if (page == 0) BrandMark(Modifier.size(112.dp))
                                    else Symbol(step.icon, null, Modifier.size(108.dp), tint = colors.primary)
                                }
                            }
                        }
                        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(step.title, style = MiuixTheme.textStyles.title1, textAlign = TextAlign.Center)
                            Text(step.description, Modifier.fillMaxWidth().padding(top = 12.dp), style = MiuixTheme.textStyles.body1,
                                color = colors.onSurfaceVariantSummary, textAlign = TextAlign.Center)
                            if (step.details.isNotEmpty()) {
                                GlassCard(Modifier.fillMaxWidth().padding(top = 22.dp), insideMargin = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        step.details.forEach { detail ->
                                            Text("•  $detail", Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                                style = MiuixTheme.textStyles.body2, color = colors.onSurface)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically) {
                    repeat(steps.size) { index ->
                        Box(Modifier.padding(horizontal = 4.dp).size(if (pager.currentPage == index) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (pager.currentPage == index) colors.primary else colors.onSurface.copy(alpha = .25f)))
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    if (pager.currentPage > 0) GlassButton("返回", { pager.requestScrollToPage(pager.currentPage - 1) })
                    GlassButton(if (pager.currentPage == steps.lastIndex) "开始使用" else "继续", {
                        if (pager.currentPage == steps.lastIndex) onComplete()
                        else pager.requestScrollToPage(pager.currentPage + 1)
                    }, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}
