package io.github.qingying.ui

import androidx.compose.ui.semantics.Role

import top.yukonga.miuix.kmp.basic.Switch

import top.yukonga.miuix.kmp.basic.SliderDefaults

import top.yukonga.miuix.kmp.basic.Slider

import top.yukonga.miuix.kmp.basic.BasicComponent

import androidx.compose.runtime.saveable.rememberSaveable

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.*

import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
private fun SettingsScaffold(title: String, close: () -> Unit, content: @Composable (PaddingValues, Modifier, LayerBackdrop) -> Unit) {
    val scroll = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        GlassTopAppBar(title = title, expandable = true, scrollBehavior = scroll,
            isContentScrolled = scroll.state.collapsedFraction * 3f >= 1f, backdrop = backdrop, progressiveBlur = true,
            navigationIcon = { GlassActionIcon(MiuixIcons.Symbol.Back, "返回", close) })
    }) { padding ->
        content(PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 12.dp,
            bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp),
            Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface)
                .overScrollVertical().nestedScroll(scroll.nestedScrollConnection), backdrop)
    }
}

@Composable
internal fun SettingsPage(close: () -> Unit, theme: () -> Unit, playback: () -> Unit, general: () -> Unit, filters: () -> Unit, about: () -> Unit) {
    SettingsScaffold("设置", close) { padding, modifier, _ ->
        LazyColumn(modifier, contentPadding = padding) {
            item {
                // Match AppMarket: one group of standard preference rows, each opening a secondary page.
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    SettingsActionRow("主题设置", "外观、底部导航与界面缩放", onClick = theme)
                    SettingsActionRow("播放设置", "沉浸时隐藏的内容", onClick = playback)
                    SettingsActionRow("屏蔽设置", "通用、弹幕、视频文案与评论", onClick = filters)
                    SettingsActionRow("通用", "交互、缓存与账号", onClick = general)
                    SettingsActionRow("关于", "应用信息与开源许可", onClick = about)
                }
            }
        }
    }
}

@Composable
internal fun BlockedWordsSettingsPage(vm: QingyingViewModel, close: () -> Unit) {
    SettingsScaffold("屏蔽设置", close) { padding, modifier, backdrop ->
        LazyColumn(modifier, contentPadding = padding) {
            item {
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    BlockTarget.entries.forEach { BlockedWordsEditor(vm, it, backdrop) }
                }
            }
        }
    }
}

@Composable
internal fun PlaybackSettingsPage(vm: QingyingViewModel, close: () -> Unit) {
    val appearance = vm.appearance
    SettingsScaffold("播放设置", close) { padding, modifier, _ ->
        LazyColumn(modifier, contentPadding = padding) {
            item {
                SettingsLabel("双指缩放进入沉浸模式，返回键退出")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    SettingsToggleRow(appearance.hideBottomBar, { vm.updateAppearance(vm.appearance.copy(hideBottomBar = it)) }, "隐藏底栏")
                    SettingsToggleRow(appearance.hideSideBar, { vm.updateAppearance(vm.appearance.copy(hideSideBar = it)) }, "隐藏侧边操作")
                    SettingsToggleRow(appearance.hideCaption, { vm.updateAppearance(vm.appearance.copy(hideCaption = it)) }, "隐藏作者与视频文案")
                    SettingsToggleRow(appearance.hideTopBar, { vm.updateAppearance(vm.appearance.copy(hideTopBar = it)) }, "隐藏顶部栏")
                    SettingsToggleRow(appearance.hideProgress, { vm.updateAppearance(vm.appearance.copy(hideProgress = it)) }, "隐藏播放进度")
                }
            }
        }
    }
}

@Composable
internal fun GeneralSettingsPage(vm: QingyingViewModel, close: () -> Unit) {
    var confirmLogout by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val cacheLimitBytes = listOf(0L, 128L, 256L, 512L, 1024L, 2048L, 3072L, 4096L, 5120L).map { it * 1024 * 1024 }
    val cacheLimitLabels = listOf("关闭", "128 MB", "256 MB", "512 MB", "1 GB", "2 GB", "3 GB", "4 GB", "5 GB")
    var cacheLimitIndex by remember { mutableIntStateOf(cacheLimitBytes.indexOf(VideoCache.maxBytes(context)).coerceAtLeast(0)) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var clearingCache by remember { mutableStateOf(false) }
    var updatingCacheLimit by remember { mutableStateOf(false) }
    var cacheError by remember { mutableStateOf<String?>(null) }
    var logsEnabled by remember { mutableStateOf(AppLogger.enabled) }
    var logLimitIndex by remember {
        mutableIntStateOf(listOf(256 * 1024, 1024 * 1024, 4 * 1024 * 1024, 16 * 1024 * 1024, 0)
            .indexOf(AppLogger.maxBytes).coerceAtLeast(1))
    }
    val logLimitValues = listOf(256 * 1024, 1024 * 1024, 4 * 1024 * 1024, 16 * 1024 * 1024, 0)
    val logLimitLabels = listOf("256 KB", "1 MB", "4 MB", "16 MB", "不限制")
    LaunchedEffect(Unit) { cacheBytes = withContext(Dispatchers.IO) { VideoCache.size(context) } }
    SettingsScaffold("通用", close) { padding, modifier, backdrop ->
        LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SettingsLabel("存储")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    GlassDropdownPreference(items = cacheLimitLabels, backdrop = backdrop, selectedIndex = cacheLimitIndex,
                        title = "视频缓存上限", summary = "关闭表示不在磁盘保留视频缓存，最高 5 GB",
                        onSelectedIndexChange = { index ->
                            cacheLimitIndex = index
                            scope.launch {
                                updatingCacheLimit = true; cacheError = null
                                try {
                                    cacheBytes = withContext(Dispatchers.IO) {
                                        VideoCache.setMaxBytes(context, cacheLimitBytes[index])
                                        VideoCache.size(context)
                                    }
                                } catch (error: Exception) {
                                    if (error is kotlinx.coroutines.CancellationException) throw error
                                    cacheError = "更新缓存上限失败，请重试"
                                } finally { updatingCacheLimit = false }
                            }
                        })
                    BasicComponent(title = when {
                        clearingCache -> "正在清理…"
                        updatingCacheLimit -> "正在调整缓存上限…"
                        else -> "清理视频缓存"
                    }, summary = cacheError ?: "已使用 %.1f MB · 上限 %s".format(cacheBytes / 1048576.0, cacheLimitLabels[cacheLimitIndex]),
                        enabled = !clearingCache && !updatingCacheLimit, onClick = {
                            scope.launch {
                                clearingCache = true; cacheError = null
                                try { cacheBytes = withContext(Dispatchers.IO) { VideoCache.clear(context); VideoCache.size(context) } }
                                catch (error: Exception) {
                                    if (error is kotlinx.coroutines.CancellationException) throw error
                                    cacheError = "清理失败，请重试"
                                } finally { clearingCache = false }
                            }
                        })
                }
            }
            if (vm.account != null) item {
                SettingsLabel("账号")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    BasicComponent(title = "退出登录", summary = vm.account?.author?.name, onClick = { confirmLogout = true })
                }
            }
            item {
                SettingsLabel("日志")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    SettingsToggleRow(checked = logsEnabled,
                        onCheckedChange = { checked -> logsEnabled = checked; AppLogger.setEnabled(checked) },
                        title = "运行日志", summary = "记录网络请求、响应与错误到应用私有目录")
                    GlassDropdownPreference(items = logLimitLabels, backdrop = backdrop,
                        selectedIndex = logLimitIndex, title = "日志限制",
                        summary = "超过上限时截断旧日志，只保留最新内容",
                        onSelectedIndexChange = { index ->
                            logLimitIndex = index
                            AppLogger.setMaxBytes(logLimitValues[index])
                        })
                    SettingsActionRow(title = "分享日志", summary = "通过系统分享导出日志文件", onClick = {
                        scope.launch {
                            val shared = AppLogger.share(context)
                            Toast.makeText(context, if (shared) "已打开日志分享" else "日志分享失败", Toast.LENGTH_SHORT).show()
                        }
                    })
                }
            }
        }
        GlassDialog(show = confirmLogout, backdrop = backdrop, title = "退出登录？", summary = "将清除这台设备上流映保存的登录状态。",
            onDismissRequest = { confirmLogout = false }, renderInRootScaffold = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { confirmLogout = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                GlassDialogButton(onClick = { vm.logout(); confirmLogout = false }, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Destructive) { Text("退出登录") }
            }
        }
    }
}

/** Standard Miuix row geometry, with one Glass surface owned by the enclosing group. */
@Composable
private fun SettingsActionRow(title: String, summary: String? = null, startAction: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    BasicComponent(title = title, summary = summary, startAction = startAction, onClick = onClick,
        endActions = { Text("›", style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurfaceVariantActions) })
}

@Composable
internal fun SettingsToggleRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, title: String,
    summary: String? = null, startAction: (@Composable () -> Unit)? = null, enabled: Boolean = true) {
    BasicComponent(title = title, summary = summary, startAction = startAction, enabled = enabled,
        role = Role.Switch, onClick = { onCheckedChange(!checked) },
        endActions = { Switch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled) })
}

@Composable
internal fun ThemeSettingsPage(vm: QingyingViewModel, close: () -> Unit) {
    val appearance = vm.appearance
    var bottomExpanded by rememberSaveable { mutableStateOf(false) }
    var showColor by remember { mutableStateOf(false) }
    val colorText = rememberTextFieldState()
    var invalidColor by remember { mutableStateOf(false) }
    val paletteNames = listOf("柔和", "中性", "鲜明", "表现力", "彩虹", "果色", "单色")
    val paletteValues = listOf("TonalSpot", "Neutral", "Vibrant", "Expressive", "Rainbow", "FruitSalad", "Monochrome")
    SettingsScaffold("主题设置", close) { padding, modifier, backdrop ->
        LazyColumn(modifier, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                SettingsLabel("外观")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    GlassDropdownPreference(items = ThemeMode.entries.map { it.title }, backdrop = backdrop, selectedIndex = appearance.mode.ordinal,
                        title = "深色模式", onSelectedIndexChange = { vm.updateAppearance(appearance.copy(mode = ThemeMode.entries[it])) })
                    GlassDropdownPreference(items = AccentSource.entries.map { it.title }, backdrop = backdrop, selectedIndex = appearance.accent.ordinal,
                        title = "主题颜色", onSelectedIndexChange = { vm.updateAppearance(appearance.copy(accent = AccentSource.entries[it])) })
                    AnimatedVisibility(visible = appearance.accent != AccentSource.DEFAULT,
                        enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column {
                            GlassDropdownPreference(items = paletteNames, backdrop = backdrop,
                                selectedIndex = paletteValues.indexOf(appearance.palette).coerceAtLeast(0), title = "调色板风格",
                                onSelectedIndexChange = { vm.updateAppearance(appearance.copy(palette = paletteValues[it])) })
                            if (appearance.accent == AccentSource.CUSTOM) {
                                SettingsActionRow(title = "自定义颜色", summary = "#%06X".format(appearance.seed and 0xFFFFFF),
                                    startAction = { Box(Modifier.size(24.dp).background(Color(appearance.seed), CircleShape)) }, onClick = {
                                        colorText.setTextAndPlaceCursorAtEnd("%06X".format(appearance.seed and 0xFFFFFF)); invalidColor = false; showColor = true
                                    })
                            }
                        }
                    }
                }
            }
            item {
                SettingsLabel("交互")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    SettingsToggleRow(checked = appearance.predictiveBack,
                        onCheckedChange = { vm.updateAppearance(vm.appearance.copy(predictiveBack = it)) },
                        title = "预测性返回", summary = if (android.os.Build.VERSION.SDK_INT >= 34) "返回手势随手指预览上一页" else "需要 Android 14 及以上版本",
                        enabled = android.os.Build.VERSION.SDK_INT >= 34)
                }
            }
            item {
                SettingsLabel("底部导航")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    BasicComponent(title = "底栏自定义", onClick = { bottomExpanded = !bottomExpanded },
                        endActions = { Text("›", Modifier.graphicsLayer { rotationZ = if (bottomExpanded) -90f else 90f },
                            style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.onSurfaceVariantActions) })
                    AnimatedVisibility(bottomExpanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                        Column {
                            SettingsSlider("底栏大小", appearance.barScale, .8f..1.2f, 1f, true, backdrop) {
                                vm.updateAppearance(vm.appearance.copy(barScale = it))
                            }
                            SettingsSlider("底栏高度", appearance.barBottom, 8f..36f, 24f, false, backdrop) {
                                vm.updateAppearance(vm.appearance.copy(barBottom = it))
                            }
                            SettingsSlider("图标间距", appearance.barSpacing, 45f..75f, 65f, false, backdrop) {
                                vm.updateAppearance(vm.appearance.copy(barSpacing = it))
                            }
                        }
                    }
                }
            }
            item { SettingsLabel("底栏入口 · 长按拖动排序 · ${vm.visibleTabs.size}/5") }
            item {
                GlassCard(insideMargin = PaddingValues(0.dp)) { ReorderableNavigationTabs(vm) }
            }
            item {
                SettingsLabel("显示")
                GlassCard(insideMargin = PaddingValues(0.dp)) {
                    SettingsSlider("界面缩放", appearance.pageScale, .8f..1.1f, 1f, true, backdrop,
                        keyPoints = listOf(.8f, .9f, 1f, 1.1f)) {
                        vm.updateAppearance(vm.appearance.copy(pageScale = it))
                    }
                }
            }
        }
        GlassDialog(show = showColor, backdrop = backdrop, title = "自定义颜色", onDismissRequest = { showColor = false }, renderInRootScaffold = false) {
            InputLine(colorText, "六位颜色值，例如 FF6900", Modifier.fillMaxWidth(), maxLength = 7)
            if (invalidColor) Text("请输入六位十六进制颜色值", color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showColor = false }, modifier = Modifier.weight(1f)) { Text("取消") }
                GlassDialogButton(onClick = {
                    val raw = colorText.text.toString().trim().removePrefix("#")
                    val color = raw.takeIf { it.length == 6 }?.toLongOrNull(16)
                    if (color == null) invalidColor = true else { vm.updateAppearance(appearance.copy(seed = color or 0xFF000000)); showColor = false }
                }, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) { Text("应用") }
            }
        }
    }
}

/** Uses AppMarket's Miuix slider, ranges, magnets, haptics and release-to-save interaction. */
@Composable
private fun SettingsSlider(title: String, value: Float, range: ClosedFloatingPointRange<Float>, defaultValue: Float,
    isPercent: Boolean, backdrop: top.yukonga.miuix.kmp.blur.Backdrop, keyPoints: List<Float>? = null, save: (Float) -> Unit) {
    var current by remember(value) { mutableFloatStateOf(value) }
    var showDialog by rememberSaveable { mutableStateOf(false) }
    val input = rememberTextFieldState()
    val factor = if (isPercent) 100f else 1f
    val suffix = if (isPercent) "%" else "dp"
    val valueText = if (keyPoints == null && kotlin.math.abs(value - defaultValue) < .001f) "默认"
        else "${(value * factor).toInt()}$suffix"
    Column(Modifier.fillMaxWidth()) {
        BasicComponent(title = title, endActions = { Text(valueText, color = MiuixTheme.colorScheme.onSurfaceVariantActions) },
            onClick = { input.setTextAndPlaceCursorAtEnd((current * factor).toInt().toString()); showDialog = true })
        Slider(value = current, onValueChange = { current = it }, onValueChangeFinished = { save(current) }, valueRange = range,
            modifier = Modifier.padding(horizontal = 16.dp), showKeyPoints = keyPoints != null, keyPoints = keyPoints,
            magnetThreshold = if (keyPoints != null) .01f else 0f,
            hapticEffect = if (keyPoints != null) SliderDefaults.SliderHapticEffect.Step else SliderDefaults.DefaultHapticEffect)
    }
    GlassDialog(show = showDialog, backdrop = backdrop, title = title,
        summary = "${(range.start * factor).toInt()}$suffix - ${(range.endInclusive * factor).toInt()}$suffix",
        onDismissRequest = { showDialog = false }, renderInRootScaffold = false) {
        InputLine(input, suffix, Modifier.fillMaxWidth().padding(bottom = 16.dp), maxLength = 3)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = { current = defaultValue; save(defaultValue); showDialog = false }, modifier = Modifier.weight(1f)) { Text("恢复默认") }
            GlassDialogButton(onClick = {
                current = (input.text.toString().toIntOrNull()?.div(factor) ?: current).coerceIn(range)
                save(current); showDialog = false
            }, modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Primary) { Text("确定") }
        }
    }
}

@Composable
private fun SettingsLabel(title: String) {
    Text(title, Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp),
        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
}


/** Long-press sorting follows AppMarket's ReorderableBottomBarTabs; commit only on release. */
@Composable
private fun ReorderableNavigationTabs(vm: QingyingViewModel) {
    val available = vm.configurableTabs
    var tabs by remember(available) { mutableStateOf(available) }
    var draggingIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    var rowHeightPx by remember { mutableFloatStateOf(1f) }
    Column {
        tabs.forEachIndexed { index, tab ->
            val from = draggingIndex
            val dragging = index == from
            val target = from?.let { (it + (dragOffsetY / rowHeightPx).roundToInt()).coerceIn(0, tabs.lastIndex) }
            val offset = when {
                dragging -> dragOffsetY
                from != null && target != null && index > from && index <= target -> -rowHeightPx
                from != null && target != null && index < from && index >= target -> rowHeightPx
                else -> 0f
            }
            Box(Modifier.zIndex(if (dragging) 1f else 0f)
                .graphicsLayer { translationY = offset; scaleX = if (dragging) 1.02f else 1f; scaleY = scaleX }
                .onSizeChanged { rowHeightPx = it.height.toFloat().coerceAtLeast(1f) }
                .pointerInput(tab) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { draggingIndex = index; dragOffsetY = 0f },
                        onDrag = { change, amount -> change.consume(); dragOffsetY += amount.y },
                        onDragEnd = {
                            val start = draggingIndex
                            val end = start?.let { (it + (dragOffsetY / rowHeightPx).roundToInt()).coerceIn(0, tabs.lastIndex) }
                            if (start != null && end != null && start != end) {
                                tabs = tabs.toMutableList().apply { add(end, removeAt(start)) }
                                vm.updateTabOrder(tabs)
                            }
                            draggingIndex = null; dragOffsetY = 0f
                        },
                        onDragCancel = { draggingIndex = null; dragOffsetY = 0f },
                    )
                }) {
                val checked = tab in vm.tabs
                SettingsToggleRow(checked = checked, onCheckedChange = { vm.updateTabs(AppTab.toggle(vm.tabs, tab)) }, title = tab.title,
                    startAction = { Symbol(tab.icon, null, Modifier.size(24.dp), tint = MiuixTheme.colorScheme.onSurface) },
                    enabled = if (checked) vm.tabs.size > 1 else vm.tabs.size < 5)
            }
        }
    }
}
