package io.github.qingying.ui

import androidx.compose.animation.core.tween

import androidx.compose.animation.core.spring

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.fadeOut

import androidx.compose.animation.fadeIn

import androidx.compose.animation.AnimatedVisibility

import kotlinx.coroutines.withContext

import kotlinx.coroutines.NonCancellable

import androidx.activity.compose.BackHandler
import android.app.Activity
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil3.compose.AsyncImage
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.*
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.material.GlassStyles
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.*
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.NavBackStack
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.utils.PagerNavigationSpringSpec
import top.yukonga.miuix.kmp.utils.springAnimateToPage
import top.yukonga.miuix.kmp.utils.overScrollVertical

private enum class Screen { MAIN, SEARCH, PREVIEW, CHAT, LOGIN, SETTINGS, THEME, PLAYBACK_SETTINGS, GENERAL_SETTINGS, BLOCKED_WORDS, ABOUT, LICENSES, POSTS, COLLECTION, AUTHOR, USERS, HISTORY }

private data class Destination(val screen: Screen, val video: Video? = null, val author: Author? = null, val relationKind: String = "following",
    val key: String = java.util.UUID.randomUUID().toString()) : NavKey, java.io.Serializable

@Composable
fun QingyingApp(vm: QingyingViewModel) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val stack = rememberSaveable(saver = listSaver<NavBackStack, java.io.Serializable>(
        save = { it.map { value -> value as Destination } },
        restore = { it.map { value -> value as NavKey }.toMutableStateList() },
    )) { navBackStackOf(Destination(Screen.MAIN)) }
    var chatTitle by remember { mutableStateOf("") }
    var foreground by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val currentDestination = stack.last() as Destination
    val current = currentDestination.screen
    val appearance = vm.appearance
    ApplyPredictiveBackPreference(appearance.predictiveBack)
    val wallpaperSeed = if (android.os.Build.VERSION.SDK_INT >= 31) Color(context.getColor(android.R.color.system_accent1_500)) else Color(0xFF6750A4)
    val theme = remember(appearance, wallpaperSeed) {
        val monet = appearance.accent != AccentSource.DEFAULT
        val mode = when (appearance.mode) {
            ThemeMode.SYSTEM -> if (monet) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
            ThemeMode.LIGHT -> if (monet) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
            ThemeMode.DARK -> if (monet) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
        }
        ThemeController(colorSchemeMode = mode, keyColor = when (appearance.accent) { AccentSource.CUSTOM -> Color(appearance.seed); AccentSource.WALLPAPER -> wallpaperSeed; else -> null },
            paletteStyle = ThemePaletteStyle.entries.firstOrNull { it.name == appearance.palette } ?: ThemePaletteStyle.TonalSpot)
    }
    val dark = when (appearance.mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val colors = theme.currentColors()
    val push: (Screen) -> Unit = { if ((stack.lastOrNull() as? Destination)?.screen != it) stack.add(Destination(it)) }
    val pop: () -> Unit = {
        if (stack.size > 1) {
            if ((stack.lastOrNull() as? Destination)?.screen == Screen.CHAT) vm.closeChat()
            if ((stack.lastOrNull() as? Destination)?.screen == Screen.AUTHOR) vm.closeAuthor()
            stack.removeLastOrNull()
        }
    }
    val relationships: (Author, String) -> Unit = { author, kind -> stack.add(Destination(Screen.USERS, author = author, relationKind = kind)) }
    val open: (Video) -> Unit = { stack.add(Destination(Screen.PREVIEW, video = it)) }
    LaunchedEffect(vm.authorRequest) {
        vm.selectedAuthor?.let { author ->
            if ((stack.last() as Destination).screen != Screen.AUTHOR || (stack.last() as Destination).author?.secId != author.secId)
                stack.add(Destination(Screen.AUTHOR, author = author))
        }
    }
    LaunchedEffect(currentDestination.key) {
        if (currentDestination.screen == Screen.AUTHOR) currentDestination.author?.let { if (vm.selectedAuthor?.secId != it.secId) vm.openAuthor(it) }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) foreground = true
            if (event == Lifecycle.Event.ON_PAUSE) foreground = false
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(vm.notice) { vm.notice?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.dismissNotice() } }
    LaunchedEffect(vm.chat?.id) { vm.chat?.let { chatTitle = it.title; push(Screen.CHAT) } }
    DisposableEffect(dark, current, vm.selected, vm.feeds[vm.selected.feedKind]?.items?.isNotEmpty()) {
        val video = current == Screen.PREVIEW || (current == Screen.MAIN && vm.selected.isVideoTab && !vm.feeds[vm.selected.feedKind]?.items.isNullOrEmpty())
        val window = (context as Activity).window
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark && !video
            isAppearanceLightNavigationBars = !dark && !video
        }
        onDispose { }
    }
    val density = LocalDensity.current
    MiuixTheme(colors = colors) {
        CompositionLocalProvider(
            LocalDensity provides Density(density.density * appearance.pageScale, density.fontScale),
            androidx.compose.foundation.LocalIndication provides NoIndication,
        ) {
            val previewBackdrop = rememberLayerBackdrop(backgroundColor = VideoBackground)
            val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
            Scaffold(contentWindowInsets = WindowInsets(0), bottomBar = {
                MainNavigationBar(vm, pageBackdrop, visible = current == Screen.MAIN && vm.commentVideo == null &&
                    !(vm.immersiveVideoId != null && appearance.hideBottomBar))
            }) { rootPadding ->
                NavDisplay(
                    backStack = stack,
                    modifier = Modifier.fillMaxSize(),
                    transition = NavTransitions.MiuixDefault,
                    onBack = pop,
                    effects = NavDisplayEffects(enableCornerClip = true,
                        cornerClipRadius = rememberNavSystemCornerRadius(), dimAmount = .5f),
                ) {
                    entry<Destination>(contentKey = { it.key }, swipeDismiss = if (appearance.predictiveBack && vm.immersiveVideoId == null) NavSwipeDirection.LeftToRight else NavSwipeDirection.None) { entry ->
                        when (entry.screen) {
                            Screen.MAIN -> MainPages(vm, current == Screen.MAIN && foreground, pageBackdrop,
                                rootPadding.calculateBottomPadding(), { push(Screen.SEARCH) }, { push(Screen.SETTINGS) },
                                { push(Screen.LOGIN) }, open, { vm.loadFeed("posts"); push(Screen.POSTS) }, { push(Screen.COLLECTION) }, relationships, { push(Screen.HISTORY) })
                            Screen.SEARCH -> SearchPage(vm, open, onBack = pop)
                            Screen.PREVIEW -> MiuixTheme(controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Dark) }) {
                                Box(Modifier.fillMaxSize().background(VideoBackground)) {
                                    entry.video?.let { selected ->
                                        val updated = (vm.feeds.values.asSequence().flatMap { it.items.asSequence() } + vm.authorFeed.items.asSequence())
                                            .firstOrNull { it.id == selected.id } ?: selected
                                        VideoPager(vm, Feed(listOf(updated), hasMore = false),
                                            foreground && current == Screen.PREVIEW, {}, {},
                                            modifier = Modifier.layerBackdrop(previewBackdrop),
                                            contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp,
                                                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()))
                                    }
                                    AnimatedVisibility(visible = !(vm.immersiveVideoId != null && appearance.hideTopBar),
                                        modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(start = 12.dp, top = 8.dp),
                                        enter = fadeIn(tween(180)) + slideInVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { -it },
                                        exit = fadeOut(tween(140)) + slideOutVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { -it }) {
                                        ActionIcon(MiuixIcons.Symbol.Back, "返回", color = Color.White, action = pop)
                                    }
                                }
                            }
                            Screen.AUTHOR -> entry.author?.let { AuthorPage(vm, it, pop, open, relationships) }
                            Screen.USERS -> entry.author?.let { RelationshipUsersPage(vm, it, entry.relationKind, pop) }
                            Screen.HISTORY -> FullScreenPanel("观看历史", pop) { padding ->
                                LaunchedEffect(Unit) { vm.loadFeed("history") }
                                Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                                    VideoGrid(vm, vm.feeds["history"] ?: Feed(), { vm.loadFeed("history", refresh = true) },
                                        { vm.loadFeed("history", more = true) }, open = open)
                                }
                            }
                            Screen.CHAT -> FullScreenPanel(chatTitle, pop) { padding ->
                                Box(Modifier.padding(padding).consumeWindowInsets(padding)) { ChatPage(vm, foreground && current == Screen.CHAT) }
                            }
                            Screen.LOGIN -> LoginDialog(vm, pop)
                            Screen.SETTINGS -> SettingsPage(pop, theme = { push(Screen.THEME) }, playback = { push(Screen.PLAYBACK_SETTINGS) },
                                general = { push(Screen.GENERAL_SETTINGS) }, filters = { push(Screen.BLOCKED_WORDS) }, about = { push(Screen.ABOUT) })
                            Screen.PLAYBACK_SETTINGS -> PlaybackSettingsPage(vm, pop)
                            Screen.GENERAL_SETTINGS -> GeneralSettingsPage(vm, pop)
                            Screen.BLOCKED_WORDS -> BlockedWordsSettingsPage(vm, pop)
                            Screen.THEME -> ThemeSettingsPage(vm, pop)
                            Screen.ABOUT -> AboutPage(pop)
                            Screen.LICENSES -> LicensesPage(pop)
                            Screen.POSTS -> FullScreenPanel("我的作品", pop) { padding ->
                                Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                                    VideoGrid(vm, vm.feeds["posts"] ?: Feed(), { vm.loadFeed("posts", refresh = true) },
                                        { vm.loadFeed("posts", more = true) }, open = open)
                                }
                            }
                            Screen.COLLECTION -> FullScreenPanel("我的收藏", pop) { padding ->
                                LaunchedEffect(Unit) { vm.loadFeed("collection") }
                                Box(Modifier.padding(padding).consumeWindowInsets(padding)) {
                                    VideoGrid(vm, vm.feeds["collection"] ?: Feed(), { vm.loadFeed("collection", refresh = true) },
                                        { vm.loadFeed("collection", more = true) }, open = open)
                                }
                            }
                        }
                    }
                }
                BackHandler(enabled = !appearance.predictiveBack && stack.size > 1 && vm.commentVideo == null && vm.immersiveVideoId == null, onBack = pop)
                BackHandler(enabled = vm.immersiveVideoId != null && vm.commentVideo == null, onBack = vm::exitImmersive)
                CommentsDialog(vm, if (current == Screen.PREVIEW) previewBackdrop else pageBackdrop)
            }
        }
    }
}

private val AppTab.isVideoTab: Boolean get() = this in listOf(AppTab.HOME, AppTab.FRIENDS, AppTab.FOLLOWING)
private val AppTab.feedKind: String get() = when (this) {
    AppTab.FRIENDS -> "friends"; AppTab.FOLLOWING -> "following"; AppTab.FEATURED -> "featured"; else -> "home"
}

@Composable
private fun MainPages(vm: QingyingViewModel, foreground: Boolean, backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop, bottomPadding: Dp,
    search: () -> Unit, settings: () -> Unit, login: () -> Unit, open: (Video) -> Unit, posts: () -> Unit, collection: () -> Unit, relationships: (Author, String) -> Unit, history: () -> Unit) {
    val tabs = vm.visibleTabs
    key(tabs) {
        val pager = rememberPagerState(initialPage = tabs.indexOf(vm.selected).coerceAtLeast(0)) { tabs.size }
        var pageOrder by remember { mutableStateOf(tabs) }
        var navigating by remember { mutableStateOf(false) }
        LaunchedEffect(vm.selected) {
            val target = vm.selected
            val from = pageOrder.getOrNull(pager.currentPage) ?: target
            if (from == target && !pager.isScrollInProgress) return@LaunchedEffect
            navigating = true
            try {
                // Retain AppMarket's Miuix spring, but animate only the two endpoint pages.
                pageOrder = AppTab.adjacentOrder(tabs, from, target)
                withFrameNanos { }
                pager.springAnimateToPage(pageOrder.indexOf(target))
            } finally {
                val actual = pageOrder.getOrNull(pager.currentPage) ?: target
                withContext(NonCancellable) {
                    pageOrder = tabs
                    pager.scrollToPage(tabs.indexOf(actual).coerceAtLeast(0))
                }
                navigating = false
            }
        }
        LaunchedEffect(pager.settledPage, navigating) {
            if (!navigating) pageOrder.getOrNull(pager.settledPage)?.let { if (vm.selected != it) vm.select(it) }
        }
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface)) {
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), key = { pageOrder[it].name },
                userScrollEnabled = !navigating && !vm.selected.isVideoTab, verticalAlignment = Alignment.Top, overscrollEffect = null,
                flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = PagerNavigationSpringSpec)) { index ->
                val tab = pageOrder[index]
                when (tab) {
                    AppTab.HOME -> RecommendationPage(vm,
                        foreground && vm.selected == tab && pager.settledPage == index,
                        bottomPadding, search, backdrop)
                    AppTab.FRIENDS, AppTab.FOLLOWING -> {
                        val kind = tab.feedKind
                        LaunchedEffect(tab, vm.account?.author?.id) { vm.loadFeed(kind) }
                        VideoPager(vm, vm.feeds[kind] ?: Feed(),
                            foreground && vm.selected == tab && pager.settledPage == index,
                            { vm.loadFeed(kind, more = true) }, { vm.loadFeed(kind, refresh = true) },
                            contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding(), bottom = bottomPadding))
                    }
                    AppTab.FEATURED -> FeaturedPage(vm, bottomPadding, search, open)
                    AppTab.MESSAGES -> MessagesPage(vm, login, bottomPadding)
                    AppTab.PROFILE -> ProfilePage(vm, login, settings, open, bottomPadding, posts, collection, relationships, history)
                    AppTab.SEARCH -> SearchPage(vm, open, bottomPadding)
                    AppTab.COLLECTION -> CollectionPage(vm, bottomPadding, open)
                }
            }
        }
    }
}

@Composable
private fun MainNavigationBar(vm: QingyingViewModel, backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop, visible: Boolean) {
    val tabs = vm.visibleTabs
    val items = remember(tabs) { tabs.map { GlassNavigationItem(it.icon.toImageVector(), it.title, it.title) } }
    val baseDensity = LocalDensity.current
    val barDensity = remember(baseDensity, vm.appearance.barScale) {
        Density(baseDensity.density * vm.appearance.barScale, baseDensity.fontScale * vm.appearance.barScale)
    }
    CompositionLocalProvider(LocalDensity provides barDensity) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
        val width = (vm.appearance.barSpacing.dp * tabs.size + 16.dp).coerceAtMost(maxWidth - 24.dp)
        GlassNavigationBar(items = items, selectedIndex = tabs.indexOf(vm.selected).coerceAtLeast(0),
            onSelect = { vm.select(tabs[it]) }, backdrop = backdrop, visible = visible,
            style = GlassStyles.BionicMediumRegular, defaultWindowInsetsPadding = false,
            modifier = Modifier.width(width).navigationBarsPadding().padding(bottom = vm.appearance.barBottom.dp))
    }
    }
}

@Composable
private fun RecommendationPage(vm: QingyingViewModel, foreground: Boolean, bottom: Dp, search: () -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop) {
    val kind = vm.homeFeed.takeIf { vm.account != null } ?: "home"
    LaunchedEffect(kind, vm.account?.author?.id) { vm.loadFeed(kind) }
    val hideTop = vm.immersiveVideoId != null && vm.appearance.hideTopBar
    MiuixTheme(controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Dark) }) {
        val videoBackdrop = rememberLayerBackdrop(backgroundColor = VideoBackground)
        Box(Modifier.fillMaxSize().background(VideoBackground)) {
            key(kind) {
                VideoPager(vm, vm.feeds[kind] ?: Feed(), foreground,
                    { vm.loadFeed(kind, more = true) }, { vm.loadFeed(kind, refresh = true) },
                    modifier = Modifier.layerBackdrop(videoBackdrop),
                    contentPadding = PaddingValues(top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp, bottom = bottom),
                    onWatch = if (kind == "home") vm::recordWatch else { _, _ -> })
            }
            AnimatedVisibility(visible = !hideTop, modifier = Modifier.align(Alignment.TopCenter),
                enter = fadeIn(tween(180)) + slideInVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { -it },
                exit = fadeOut(tween(140)) + slideOutVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { -it }) {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (vm.account != null) GlassSegmentedTabRow(tabs = listOf("推荐", "关注"),
                        selectedIndex = if (kind == "following") 1 else 0,
                        onSelect = { vm.selectHomeFeed(it == 1) }, backdrop = videoBackdrop,
                        modifier = Modifier.widthIn(max = 240.dp).weight(1f),
                        selectedContentColor = Color.White, contentColor = Color.White.copy(alpha = .7f))
                    else Spacer(Modifier.weight(1f))
                    PlainActionIcon(MiuixIcons.Symbol.Search, "搜索", color = Color.White, action = search)
                }
            }
        }
    }
}

@Composable
private fun FeaturedPage(vm: QingyingViewModel, bottom: Dp, search: () -> Unit, open: (Video) -> Unit) {
    val scroll = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    LaunchedEffect(vm.account?.author?.id) { vm.loadFeaturedCategories(); vm.loadFeed("featured") }
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        GlassTopAppBar(title = "精选", expandable = true, scrollBehavior = scroll,
            isContentScrolled = scroll.state.collapsedFraction * 3f >= 1f, backdrop = backdrop, progressiveBlur = true,
            actions = { PlainActionIcon(MiuixIcons.Symbol.Search, "搜索", action = search) },
            bottomContent = {
                if (vm.featuredCategories.isNotEmpty()) GlassScrollableTabRow(tabs = vm.featuredCategories.map { it.title },
                    selectedIndex = vm.featuredCategories.indexOfFirst { it.id == vm.featuredCategory }.coerceAtLeast(0),
                    onSelect = { vm.selectFeaturedCategory(vm.featuredCategories[it].id) }, backdrop = backdrop,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), contentPadding = PaddingValues(horizontal = 12.dp))
                vm.featuredCategoriesError?.let { error -> GlassDialogButton(onClick = vm::loadFeaturedCategories,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) { Text("$error · 重试分类") } }
            })
    }) { padding ->
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface).nestedScroll(scroll.nestedScrollConnection)) {
            key(vm.featuredCategory) {
                VideoGrid(vm, vm.feeds["featured"] ?: Feed(), { vm.loadFeed("featured", refresh = true) }, { vm.loadFeed("featured", more = true) },
                    contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = bottom + 12.dp), open = open)
            }
        }
    }
}

@Composable
private fun CollectionPage(vm: QingyingViewModel, bottom: Dp, open: (Video) -> Unit) {
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val scroll = MiuixScrollBehavior()
    LaunchedEffect(vm.account?.author?.id) { vm.loadFeed("collection") }
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = { PageHeader("我的收藏", backdrop, { vm.loadFeed("collection", refresh = true) }, scroll) }) { padding ->
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface).nestedScroll(scroll.nestedScrollConnection)) {
            VideoGrid(vm, vm.feeds["collection"] ?: Feed(), { vm.loadFeed("collection", refresh = true) }, { vm.loadFeed("collection", more = true) },
                contentPadding = PaddingValues(top = padding.calculateTopPadding() + 12.dp, bottom = bottom + 12.dp), open = open)
        }
    }
}

internal val AppTab.icon: VariableSymbol
    get() = when (this) {
        AppTab.HOME -> MiuixIcons.Symbol.HomeButton
        AppTab.FEATURED -> MiuixIcons.Symbol.ShortVideo
        AppTab.FRIENDS -> MiuixIcons.Symbol.Community
        AppTab.MESSAGES -> MiuixIcons.Symbol.Messages
        AppTab.PROFILE -> MiuixIcons.Symbol.Profile
        AppTab.FOLLOWING -> MiuixIcons.Symbol.LikeSelected
        AppTab.SEARCH -> MiuixIcons.Symbol.Search
        AppTab.COLLECTION -> MiuixIcons.Symbol.Bookmark
    }

@Composable
internal fun VideoGrid(vm: QingyingViewModel, feed: Feed, retry: () -> Unit, more: () -> Unit, contentPadding: PaddingValues = PaddingValues(12.dp), header: (@Composable () -> Unit)? = null, open: (Video) -> Unit, columns: Int = 2, showDetails: Boolean = true) {
    val visibleFeed = vm.filteredFeed(feed)
    LaunchedEffect(feed.items.size, feed.loading, vm.blockedWords) {
        if (feed.items.isNotEmpty() && visibleFeed.items.isEmpty() && feed.hasMore && !feed.loading && feed.error == null) more()
    }
    if (visibleFeed.items.isEmpty() && header == null) {
        Box(Modifier.fillMaxSize().padding(contentPadding)) {
            StatusPanel(if (visibleFeed.loading) "好内容马上就来" else visibleFeed.error ?: "喜欢的内容会出现在这里", if (visibleFeed.loading) null else retry, loading = visibleFeed.loading)
        }
        return
    }
    LazyVerticalGrid(
            GridCells.Fixed(columns), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = contentPadding.calculateTopPadding(), bottom = contentPadding.calculateBottomPadding()),
            horizontalArrangement = Arrangement.spacedBy(if (showDetails) 12.dp else 3.dp), verticalArrangement = Arrangement.spacedBy(if (showDetails) 12.dp else 3.dp),
        ) {
            header?.let { item(key = "header", span = { GridItemSpan(maxLineSpan) }) { Column { it() } } }
            if (visibleFeed.items.isEmpty()) item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                StatusPanel(if (visibleFeed.loading) "好内容马上就来" else visibleFeed.error ?: "暂无公开作品",
                    if (visibleFeed.loading) null else retry, loading = visibleFeed.loading,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp))
            }
            items(visibleFeed.items, key = { it.id }) { video ->
                GlassCard(modifier = Modifier.clickable { open(video) }, insideMargin = PaddingValues(0.dp)) {
                    Box {
                        AsyncImage(video.cover.ifEmpty { video.images.firstOrNull().orEmpty() }, video.description,
                            Modifier.fillMaxWidth().aspectRatio(.76f).background(VideoBackground), contentScale = ContentScale.Crop)
                        Box(Modifier.fillMaxWidth().height(60.dp).align(Alignment.BottomCenter).background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .5f)))))
                        Row(Modifier.align(Alignment.BottomStart).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Symbol(MiuixIcons.Symbol.LikeSelected, null, Modifier.size(14.dp), tint = Color.White)
                            Text(compactCount(video.likes), style = MiuixTheme.textStyles.footnote1, color = Color.White)
                        }
                    }
                    if (showDetails) Text(video.description, style = MiuixTheme.textStyles.body2, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp).padding(top = 10.dp))
                    if (showDetails) Text(video.author.name, style = MiuixTheme.textStyles.footnote2, maxLines = 1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(12.dp))
                }
            }
            visibleFeed.error?.takeIf { visibleFeed.items.isNotEmpty() }?.let { error -> item(span = { GridItemSpan(maxLineSpan) }) {
                Text(error, style = MiuixTheme.textStyles.footnote1, modifier = Modifier.fillMaxWidth().padding(12.dp), color = MiuixTheme.colorScheme.primary)
            } }
            if (visibleFeed.hasMore && visibleFeed.items.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                GlassButton(if (visibleFeed.loading) "正在加载…" else "加载更多", more, Modifier.fillMaxWidth(), enabled = !visibleFeed.loading)
            }
    }
}

@Composable
private fun ProfilePage(vm: QingyingViewModel, login: () -> Unit, settings: () -> Unit, open: (Video) -> Unit, bottomPadding: Dp, posts: () -> Unit, collection: () -> Unit, relationships: (Author, String) -> Unit, history: () -> Unit) {
    val scroll = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val account = vm.account
    var section by rememberSaveable { mutableIntStateOf(0) }
    val kind = listOf("posts", "liked", "collection")[section]
    LaunchedEffect(account?.author?.id, section) { if (account != null) vm.loadFeed(kind) }
    Scaffold(contentWindowInsets = WindowInsets(0), topBar = {
        GlassTopAppBar(title = "我的", expandable = true, scrollBehavior = scroll,
            isContentScrolled = scroll.state.collapsedFraction * 3f >= 1f, backdrop = backdrop, progressiveBlur = true,
            actions = { GlassActionIcon(MiuixIcons.Symbol.Settings, "设置", settings) })
    }) { padding ->
        val header: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 20.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (account == null) Box(Modifier.size(80.dp).clip(CircleShape).clickable(onClickLabel = "登录", onClick = login).background(MiuixTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Symbol(MiuixIcons.Symbol.Profile, null, Modifier.size(40.dp), tint = MiuixTheme.colorScheme.onSecondaryContainer)
                    } else AsyncImage(account.author.avatar, account.author.name, Modifier.size(80.dp).clip(CircleShape).clickable(onClickLabel = "切换账号", onClick = login), contentScale = ContentScale.Crop)
                    Column(Modifier.weight(1f)) {
                        Text(account?.author?.name ?: "点击头像登录", style = MiuixTheme.textStyles.title2,
                            modifier = if (account == null) Modifier.clickable(onClick = login) else Modifier)
                        if (account != null) Text("账号 ID：${account.author.id}", style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                if (account != null) {
                    Row(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        ProfileStat(compactCount(account.likes), "获赞")
                        Box(Modifier.clickable { relationships(account.author, "following") }) { ProfileStat(compactCount(account.following), "关注") }
                        Box(Modifier.clickable { relationships(account.author, "followers") }) { ProfileStat(compactCount(account.followers), "粉丝") }
                    }
                    Text(account.signature.ifBlank { "这个人很有趣，还没写简介" }, Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                        style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
                if (account != null) GlassButton("观看历史", history, Modifier.fillMaxWidth().padding(bottom = 12.dp))
                if (account != null) GlassSegmentedTabRow(tabs = listOf("作品", "点赞", "收藏"), selectedIndex = section,
                    onSelect = { section = it }, backdrop = backdrop, modifier = Modifier.fillMaxWidth().padding(top = 12.dp))

            }
        }
        Box(Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface).nestedScroll(scroll.nestedScrollConnection)) {
            if (account == null) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = padding.calculateTopPadding(), bottom = bottomPadding + 12.dp).padding(horizontal = 12.dp)) { header() }
            else key(kind) {
                VideoGrid(vm, vm.feeds[kind] ?: Feed(), { vm.loadFeed(kind, refresh = true) }, { vm.loadFeed(kind, more = true) },
                    contentPadding = PaddingValues(top = padding.calculateTopPadding() + 8.dp, bottom = bottomPadding + 12.dp),
                    header = header, open = open, columns = 3, showDetails = false)
            }
        }
    }
}

@Composable
private fun ProfileStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, style = MiuixTheme.textStyles.title2)
        Text(label, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}
