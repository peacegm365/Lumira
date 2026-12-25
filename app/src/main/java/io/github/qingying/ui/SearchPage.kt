package io.github.qingying.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.qingying.domain.Author
import io.github.qingying.domain.Feed
import io.github.qingying.domain.Video
import io.github.qingying.domain.objects
import io.github.qingying.presentation.QingyingViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.InputField
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.LikeSelected
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchPage(vm: QingyingViewModel, open: (Video) -> Unit, bottomPadding: Dp = 0.dp, onBack: (() -> Unit)? = null) {
    var query by rememberSaveable { mutableStateOf(vm.keyword) }
    var searchType by rememberSaveable { mutableIntStateOf(0) }
    var searchExpanded by remember { mutableStateOf(false) }
    var clearHistoryDialog by remember { mutableStateOf(false) }
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val scroll = MiuixScrollBehavior()
    val videoListState = rememberLazyListState()
    val userListState = rememberLazyListState()

    var users by remember { mutableStateOf(emptyList<Author>()) }
    var usersCursor by remember { mutableStateOf("0") }
    var usersMore by remember { mutableStateOf(false) }
    var usersLoading by remember { mutableStateOf(false) }
    var usersError by remember { mutableStateOf<String?>(null) }
    var usersPage by remember { mutableIntStateOf(0) }

    LaunchedEffect(vm.keyword) {
        if (vm.keyword.isNotBlank() && query != vm.keyword) query = vm.keyword
        if (videoListState.firstVisibleItemIndex > 0) videoListState.scrollToItem(0)
        if (userListState.firstVisibleItemIndex > 0) userListState.scrollToItem(0)
    }
    LaunchedEffect(vm.keyword, searchType) { users = emptyList(); usersCursor = "0"; usersMore = false; usersPage = 0 }
    LaunchedEffect(vm.keyword, searchType, usersPage) {
        if (searchType != 1 || vm.keyword.isBlank()) return@LaunchedEffect
        usersLoading = true; usersError = null
        try {
            val result = vm.searchUsers(vm.keyword, usersCursor)
            users = (users + result.getJSONArray("items").objects().map(Author::parse)).distinctBy { it.id }
            usersCursor = result.optString("cursor", "0"); usersMore = result.optBoolean("has_more")
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            usersError = failure.message
        } finally { usersLoading = false }
    }
    val searchActive = isFocused || query.isNotBlank() || vm.keyword.isNotBlank()
    val submitSearch: (String) -> Unit = { value ->
        val clean = value.trim()
        if (clean.isNotEmpty()) {
            query = clean
            vm.search(clean)
            focusManager.clearFocus()
            keyboardController?.hide()
        }
    }
    val cancelSearch: () -> Unit = {
        query = ""
        vm.clearSearch()
        searchExpanded = false
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    BackHandler(enabled = searchActive) { cancelSearch() }

    val searchField: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InputField(
                query = query,
                onQueryChange = { query = it },
                onSearch = { submitSearch(query) },
                expanded = searchExpanded,
                onExpandedChange = { searchExpanded = it },
                label = "搜索感兴趣的内容",
                color = MiuixTheme.colorScheme.surfaceContainer,
                interactionSource = interactionSource,
                modifier = Modifier.weight(1f),
            )
            AnimatedVisibility(
                visible = searchActive,
                enter = expandHorizontally() + fadeIn(),
                exit = shrinkHorizontally() + fadeOut(),
            ) {
                Text(
                    "取消",
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 4.dp, end = 8.dp)
                        .clickable(interactionSource = null, indication = null, onClick = cancelSearch)
                        .padding(horizontal = 4.dp, vertical = 8.dp),
                )
            }
        }
    }

    val feed = vm.feeds["search"] ?: Feed()
    val visibleFeed = vm.filteredFeed(feed)
    val activeListState = if (searchType == 1) userListState else videoListState
    LaunchedEffect(videoListState, searchType, visibleFeed.items.size, visibleFeed.hasMore, visibleFeed.loading) {
        if (searchType != 0 || !visibleFeed.hasMore || visibleFeed.loading || visibleFeed.items.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val info = videoListState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            videoListState.isScrollInProgress && last >= 0 && last >= visibleFeed.items.size - 3
        }.distinctUntilChanged().collect { atBottom ->
            if (atBottom) vm.loadFeed("search", more = true)
        }
    }
    LaunchedEffect(userListState, searchType, users.size, usersMore, usersLoading) {
        if (searchType != 1 || !usersMore || usersLoading || users.isEmpty()) return@LaunchedEffect
        snapshotFlow {
            val info = userListState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            userListState.isScrollInProgress && last >= 0 && last >= users.size - 3
        }.distinctUntilChanged().collect { atBottom ->
            if (atBottom) usersPage++
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MiuixTheme.colorScheme.surface,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            GlassTopAppBar(
                title = "搜索",
                expandable = false,
                scrollBehavior = scroll,
                isContentScrolled = activeListState.canScrollBackward,
                progressiveBlur = true,
                backdrop = backdrop,
                navigationIcon = { if (onBack != null) GlassActionIcon(MiuixIcons.Symbol.Back, "返回", onBack) },
                bottomContent = { searchField() },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface)
                .navigationBarsPadding().padding(top = padding.calculateTopPadding()),
        ) {
            GlassSegmentedTabRow(
                tabs = listOf("视频", "用户"),
                selectedIndex = searchType,
                onSelect = { searchType = it },
                backdrop = backdrop,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 8.dp),
            )
            Box(Modifier.weight(1f)) {
                if (vm.keyword.isBlank()) {
                    if (query.isBlank() && vm.searchHistory.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("搜索历史", style = MiuixTheme.textStyles.title4, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "清空",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier.clickable(interactionSource = null, indication = null) {
                                        clearHistoryDialog = true
                                    }.padding(8.dp),
                                )
                            }
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                vm.searchHistory.forEach { item ->
                                    Box(
                                        Modifier.clip(RoundedCornerShape(16.dp))
                                            .background(MiuixTheme.colorScheme.surfaceContainer)
                                            .combinedClickable(
                                                interactionSource = null,
                                                indication = null,
                                                onClick = {
                                                    query = item
                                                    submitSearch(item)
                                                },
                                                onLongClickLabel = "删除搜索记录",
                                                onLongClick = { vm.removeSearchHistory(item) },
                                            ).padding(horizontal = 14.dp, vertical = 9.dp),
                                    ) {
                                        Text(item, style = MiuixTheme.textStyles.body2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Text(
                                "长按搜索记录可删除",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        StatusPanel(
                            if (query.isBlank()) "输入关键词，发现喜欢的视频" else "按回车或点击搜索",
                            icon = MiuixIcons.Symbol.Search,
                        )
                    }
                } else if (searchType == 1) {
                    LazyColumn(
                        state = userListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPadding + 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (usersLoading && users.isEmpty()) item {
                            Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() }
                        } else if (users.isEmpty() && usersError != null) item {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(usersError.orEmpty(), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                GlassButton("重试", { usersPage++ }, Modifier.padding(top = 12.dp))
                            }
                        } else if (users.isEmpty()) item {
                            Text("没有找到相关用户", Modifier.padding(24.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        items(users, key = { it.id }) { author ->
                            GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(0.dp)) {
                                UserRow(author) { vm.openAuthor(author) }
                            }
                        }
                        if (usersLoading && users.isNotEmpty()) item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() }
                        }
                        if (!usersLoading && usersError == null && usersMore && users.isNotEmpty()) item {
                            GlassButton("加载更多用户", { usersPage++ }, Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    LazyColumn(
                        state = videoListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = bottomPadding + 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (visibleFeed.loading && visibleFeed.items.isEmpty()) item {
                            Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() }
                        } else if (visibleFeed.items.isEmpty() && visibleFeed.error != null) item {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(visibleFeed.error.orEmpty(), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                GlassButton("重试", { vm.loadFeed("search", refresh = true) }, Modifier.padding(top = 12.dp))
                            }
                        } else if (visibleFeed.items.isEmpty()) item {
                            Text("没有找到相关视频", Modifier.padding(24.dp), color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        }
                        items(visibleFeed.items, key = { it.id }) { video ->
                            SearchVideoRow(video) { open(video) }
                        }
                        visibleFeed.error?.takeIf { visibleFeed.items.isNotEmpty() }?.let { error -> item {
                            Text(error, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                        } }
                        if (visibleFeed.loading && visibleFeed.items.isNotEmpty()) item {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() }
                        } else if (visibleFeed.hasMore && visibleFeed.items.isNotEmpty()) item {
                            GlassButton("加载更多", { vm.loadFeed("search", more = true) }, Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }
    }
    GlassDialog(
        show = clearHistoryDialog,
        backdrop = backdrop,
        title = "清空搜索历史？",
        summary = "清空后无法恢复。",
        onDismissRequest = { clearHistoryDialog = false },
        renderInRootScaffold = false,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(onClick = { clearHistoryDialog = false }, modifier = Modifier.weight(1f)) { Text("取消") }
            GlassDialogButton(
                onClick = { vm.clearSearchHistory(); clearHistoryDialog = false },
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Destructive,
            ) { Text("清空") }
        }
    }
}

@Composable
private fun SearchVideoRow(video: Video, open: () -> Unit) {
    GlassCard(
        modifier = Modifier.fillMaxWidth().clickable(interactionSource = null, indication = null, onClick = open),
        insideMargin = PaddingValues(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(104.dp).height(132.dp).clip(RoundedCornerShape(12.dp)).background(VideoBackground),
            ) {
                AsyncImage(
                    video.cover.ifEmpty { video.images.firstOrNull().orEmpty() },
                    video.description,
                    Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
                if (video.durationMs > 0) {
                    Text(
                        formatTime(video.durationMs),
                        Modifier.align(Alignment.BottomEnd).padding(4.dp)
                            .clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = .62f))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                        style = MiuixTheme.textStyles.footnote2,
                        color = Color.White,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    video.description.ifBlank { "无文案" },
                    style = MiuixTheme.textStyles.body2,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "@${video.author.name}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Symbol(MiuixIcons.Symbol.LikeSelected, null, Modifier.size(14.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(compactCount(video.likes), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Spacer(Modifier.width(6.dp))
                    Symbol(MiuixIcons.Symbol.Messages, null, Modifier.size(14.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    Text(compactCount(video.comments), style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
    }
}
