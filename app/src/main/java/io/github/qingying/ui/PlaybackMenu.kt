package io.github.qingying.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.qingying.domain.Danmaku
import io.github.qingying.domain.Video
import io.github.qingying.presentation.BlockTarget
import io.github.qingying.presentation.QingyingViewModel
import io.github.qingying.data.VideoDecoderMode
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Close1
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PlaybackMenu(vm: QingyingViewModel, show: Boolean, video: Video, backdrop: Backdrop, options: PlaybackOptions,
    qualityId: String?, selectQuality: (String?) -> Unit, danmaku: DanmakuSettings,
    loading: Boolean, error: String?, retry: () -> Unit, danmakuList: List<Danmaku>, danmakuListLoading: Boolean,
    danmakuListError: String?, onDanmakuListVisibilityChange: (Boolean) -> Unit, retryDanmakuList: () -> Unit,
    close: () -> Unit) {
    var showingDanmakuList by remember(show) { mutableStateOf(false) }
    LaunchedEffect(show, danmaku.enabled) {
        if (!show || !danmaku.enabled) {
            showingDanmakuList = false
            onDanmakuListVisibilityChange(false)
        }
    }
    fun closeMenu() {
        showingDanmakuList = false
        onDanmakuListVisibilityChange(false)
        close()
    }
    GlassBottomSheet(show = show, onDismissRequest = ::closeMenu, backdrop = backdrop,
        modifier = Modifier.height((LocalConfiguration.current.screenHeightDp * 4f / 6f).dp),
        outsideMargin = DpSize(0.dp, 0.dp), defaultWindowInsetsPadding = false,
        title = if (showingDanmakuList) "弹幕列表" else "播放设置",
        endAction = {
            GlassActionIcon(if (showingDanmakuList) MiuixIcons.Symbol.Back else MiuixIcons.Symbol.Close1,
                if (showingDanmakuList) "返回播放设置" else "关闭播放设置") {
                if (showingDanmakuList) {
                    showingDanmakuList = false
                    onDanmakuListVisibilityChange(false)
                } else closeMenu()
            }
        }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding).navigationBarsPadding(),
            contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showingDanmakuList) {
                item {
                    BasicComponent(title = "返回播放设置", onClick = {
                        showingDanmakuList = false
                        onDanmakuListVisibilityChange(false)
                    })
                }
                item {
                    Text("已加载 ${danmakuList.size} 条弹幕${if (danmakuListLoading) "，继续加载中" else ""}",
                        Modifier.padding(horizontal = 16.dp), style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (danmakuListLoading && danmakuList.isEmpty()) item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() }
                }
                if (danmakuListError != null) item {
                    BasicComponent(title = "${danmakuListError} · 重试", onClick = retryDanmakuList)
                }
                if (!danmakuListLoading && danmakuList.isEmpty() && danmakuListError == null) item {
                    Text("没有弹幕", Modifier.padding(24.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                items(danmakuList, key = { it.id }) { item ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(formatTime(item.timeMs), style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text(item.text, Modifier.weight(1f), style = MiuixTheme.textStyles.body2,
                            maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            } else {
                item {
                    GlassCard(insideMargin = PaddingValues(0.dp)) {
                        BasicComponent(title = if (video.images.isEmpty()) "下载视频" else "保存全部图片",
                            onClick = { if (video.images.isEmpty()) vm.saveVideo(video, qualityId) else vm.saveImages(video.images) })
                    }
                }
                if (video.images.isEmpty()) item {
                    GlassCard(insideMargin = PaddingValues(0.dp)) {
                        GlassDropdownPreference(items = listOf("默认") + video.qualities.map { it.label }, backdrop = backdrop,
                            selectedIndex = video.qualities.indexOfFirst { it.id == qualityId } + 1, title = "画质",
                            onSelectedIndexChange = { selectQuality(video.qualities.getOrNull(it - 1)?.id) })
                        val speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 3f)
                        GlassDropdownPreference(items = speeds.map { if (it == 1f) "正常 · 1×" else "${it}×" }, backdrop = backdrop,
                            selectedIndex = speeds.indexOf(options.speed).coerceAtLeast(0), title = "播放倍速",
                            onSelectedIndexChange = { options.speed = speeds[it] })
                        GlassDropdownPreference(items = VideoDecoderMode.entries.map { it.label }, backdrop = backdrop,
                            selectedIndex = VideoDecoderMode.entries.indexOf(options.decoderMode), title = "视频解码",
                            onSelectedIndexChange = { options.decoderMode = VideoDecoderMode.entries[it] })
                    }
                }
                if (video.images.isEmpty()) item {
                    GlassCard(insideMargin = PaddingValues(0.dp)) {
                        SettingsToggleRow(danmaku.enabled, { danmaku.enabled = it }, "弹幕",
                            summary = if (loading) "正在加载弹幕…" else error)
                        if (danmaku.enabled) {
                            BlockedWordsEditor(vm, BlockTarget.DANMAKU, backdrop)
                            BasicComponent(title = "弹幕列表", summary = if (danmakuListLoading) "正在加载…" else "${danmakuList.size} 条",
                                onClick = {
                                    showingDanmakuList = true
                                    onDanmakuListVisibilityChange(true)
                                })
                            if (error != null) BasicComponent(title = "重新加载弹幕", onClick = retry)
                            SettingsToggleRow(danmaku.deduplicate, { danmaku.deduplicate = it }, "弹幕去重",
                                summary = "隐藏内容相同的重复弹幕")
                            val rows = (1..10).toList()
                            GlassDropdownPreference(items = rows.map { "最多 $it 行" }, backdrop = backdrop,
                                selectedIndex = (danmaku.maxRows - 1).coerceIn(0, rows.lastIndex), title = "最大行数",
                                onSelectedIndexChange = { danmaku.maxRows = rows[it] })
                            val times = listOf(10000L, 7000L, 4500L)
                            GlassDropdownPreference(items = listOf("慢", "标准", "快"), backdrop = backdrop,
                                selectedIndex = times.indexOf(danmaku.travelMs).coerceAtLeast(0), title = "弹幕速度",
                                onSelectedIndexChange = { danmaku.travelMs = times[it] })
                            BasicComponent(title = "不透明度", endActions = { Text("${(danmaku.opacity * 100).toInt()}%") }, bottomAction = {
                                Slider(value = danmaku.opacity, onValueChange = { danmaku.opacity = it }, valueRange = .2f..1f,
                                    showKeyPoints = false, magnetThreshold = 0f)
                            })
                            BasicComponent(title = "字号", endActions = { Text("${danmaku.fontSize.toInt()}") }, bottomAction = {
                                Slider(value = danmaku.fontSize, onValueChange = { danmaku.fontSize = it }, valueRange = 12f..28f,
                                    showKeyPoints = false, magnetThreshold = 0f)
                            })
                        }
                    }
                }
            }
        }
    }
}
