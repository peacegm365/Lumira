package io.github.qingying.ui

import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

import top.yukonga.miuix.kmp.blur.layerBackdrop

import kotlinx.coroutines.CancellationException

import io.github.qingying.presentation.BlockTarget
import io.github.qingying.domain.Danmaku
import androidx.compose.foundation.combinedClickable

import top.yukonga.miuix.kmp.theme.ColorSchemeMode

import top.yukonga.miuix.kmp.theme.ThemeController

import androidx.compose.animation.core.tween

import androidx.compose.animation.core.animateDpAsState

import androidx.compose.animation.slideOutVertically

import androidx.compose.animation.slideInVertically

import androidx.compose.animation.slideOutHorizontally

import androidx.compose.animation.slideInHorizontally

import androidx.compose.animation.fadeOut

import androidx.compose.animation.fadeIn

import androidx.compose.animation.AnimatedVisibility

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialog

import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults

import android.content.Intent
import android.content.ClipData
import android.content.ClipboardManager
import android.widget.Toast
import android.view.ViewGroup
import android.view.LayoutInflater
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.github.qingying.R
import io.github.qingying.domain.Feed
import io.github.qingying.domain.Video
import io.github.qingying.presentation.QingyingViewModel
import io.github.qingying.data.AppLogger
import io.github.qingying.data.VideoCache
import io.github.qingying.data.VideoDecoderMode
import io.github.qingying.data.VideoPlayback
import io.github.qingying.data.seekPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LikeColor = Color(0xFFFF5263)
internal val VideoBackground = Color(0xFF080808)

@Composable
internal fun VideoPager(vm: QingyingViewModel, feed: Feed, enabled: Boolean,
    more: () -> Unit, retry: () -> Unit, modifier: Modifier = Modifier, contentPadding: PaddingValues = PaddingValues(),
    onWatch: (List<Video>, Int) -> Unit = { _, _ -> }) {
    val visibleFeed = vm.filteredFeed(feed)
    if (visibleFeed.items.isEmpty()) {
        MiuixTheme(controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Dark) }) {
            Box(modifier.fillMaxSize().background(VideoBackground).padding(contentPadding)) {
                StatusPanel(if (visibleFeed.loading) "好内容马上就来" else visibleFeed.error ?: "暂时还没有视频",
                    if (visibleFeed.loading) null else retry, loading = visibleFeed.loading, icon = MiuixIcons.Symbol.ShortVideo)
            }
        }
        return
    }
    MiuixTheme(controller = remember { ThemeController(colorSchemeMode = ColorSchemeMode.Dark) }) {
    val context = LocalContext.current
    LaunchedEffect(context) {
        val started = System.nanoTime()
        AppLogger.log("[player] cache_init started")
        try {
            withContext(Dispatchers.IO) { VideoCache.get(context) }
            AppLogger.log("[player] cache_init ready elapsedMs=${(System.nanoTime() - started) / 1_000_000}")
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            AppLogger.log("[player] cache_init failed type=${failure.javaClass.simpleName}")
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val pager = rememberPagerState { visibleFeed.items.size }
    val options = remember { PlaybackOptions() }
    val danmaku = remember { DanmakuSettings() }
    val playback = remember(options.decoderMode) {
        VideoPlayback(context, vm.playbackPositions, options.decoderMode)
    }
    val player = playback.player
    var resumed by remember { mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    var userPaused by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(false) }
    var position by remember { mutableLongStateOf(0L) }
    val current = visibleFeed.items.getOrNull(pager.settledPage)
    var pauseEnteredImmersive by remember(current?.id) { mutableStateOf(false) }
    val menuBackdrop = rememberLayerBackdrop(backgroundColor = VideoBackground)
    var menuOpen by remember(current?.id) { mutableStateOf(false) }
    var showDanmakuList by remember(current?.id) { mutableStateOf(false) }
    var qualityId by remember(current?.id) { mutableStateOf<String?>(null) }
    val danmakuCache = remember(current?.id) { mutableMapOf<Long, List<Danmaku>>() }
    var danmakuItems by remember(current?.id) { mutableStateOf(emptyList<Danmaku>()) }
    var danmakuLoading by remember(current?.id) { mutableStateOf(false) }
    var danmakuError by remember(current?.id) { mutableStateOf<String?>(null) }
    var danmakuRetry by remember { mutableIntStateOf(0) }
    var danmakuList by remember(current?.id) { mutableStateOf(emptyList<Danmaku>()) }
    var danmakuListLoading by remember(current?.id) { mutableStateOf(false) }
    var danmakuListError by remember(current?.id) { mutableStateOf<String?>(null) }
    var danmakuListRetry by remember(current?.id) { mutableIntStateOf(0) }
    fun stopEdgeHold() {
        if (options.holdingEdge) vm.restoreImmersive(options.endEdgeHold())
    }
    val segment = position / DANMAKU_SEGMENT_MS
    LaunchedEffect(current?.id, enabled, danmaku.enabled, segment, danmakuRetry) {
        danmakuLoading = false
        val video = current ?: return@LaunchedEffect
        if (!enabled || !danmaku.enabled || video.images.isNotEmpty()) return@LaunchedEffect
        danmakuError = null
        try {
            danmakuLoading = true
            for (part in 0L..segment) {
                if (part !in danmakuCache) {
                    danmakuCache[part] = vm.danmaku(video, part * DANMAKU_SEGMENT_MS, video.durationMs)
                }
            }
            danmakuItems = mergeDanmaku(danmakuCache.values.flatten())
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            danmakuError = failure.message ?: "弹幕加载失败"
        } finally { danmakuLoading = false }
    }
    LaunchedEffect(showDanmakuList, current?.id, danmakuListRetry) {
        val video = current ?: return@LaunchedEffect
        if (!showDanmakuList || video.images.isNotEmpty()) return@LaunchedEffect
        danmakuListError = null
        danmakuListLoading = true
        try {
            var loaded = mergeDanmaku(danmakuCache.values.flatten())
            danmakuList = loaded
            val segmentCount = ((video.durationMs.coerceAtLeast(0) + DANMAKU_SEGMENT_MS - 1) / DANMAKU_SEGMENT_MS).coerceAtLeast(1)
            for (part in 0L until segmentCount) {
                val items = danmakuCache[part] ?: vm.danmaku(video, part * DANMAKU_SEGMENT_MS, video.durationMs)
                    .also { danmakuCache[part] = it }
                loaded = mergeDanmaku(loaded + items)
                danmakuList = loaded
            }
        } catch (failure: Exception) {
            if (failure is CancellationException) throw failure
            danmakuListError = failure.message ?: "弹幕列表加载失败"
        } finally { danmakuListLoading = false }
    }
    LaunchedEffect(player, options.effectiveSpeed) { player.setPlaybackSpeed(options.effectiveSpeed) }
    LaunchedEffect(enabled) { if (!enabled) menuOpen = false }

    DisposableEffect(player, lifecycle) {
        val listener = object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val io = generateSequence<Throwable>(error) { it.cause }
                    .filterIsInstance<HttpDataSource.HttpDataSourceException>().firstOrNull()
                val http = io as? HttpDataSource.InvalidResponseCodeException
                AppLogger.log("[player] error id=${player.currentMediaItem?.mediaId} code=${error.errorCodeName} " +
                    "io=${io?.javaClass?.simpleName ?: "none"} http=${http?.responseCode ?: "none"}")
                if (io != null && playback.nextSource()) playerError = null
                else playerError = if (http != null) "视频地址暂时不可用（HTTP ${http.responseCode}），请刷新后重试" else "视频播放失败：${error.errorCodeName}"
            }
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_BUFFERING || state == Player.STATE_READY) {
                    AppLogger.log("[player] state=${if (buffering) "BUFFERING" else "READY"} id=${player.currentMediaItem?.mediaId}")
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumed = true
                if (player.mediaItemCount > 0 && (player.playbackState == Player.STATE_IDLE || player.playerError != null)) {
                    playerError = null
                    player.prepare()
                }
            }
            if (event == Lifecycle.Event.ON_PAUSE) {
                playback.savePosition()
                resumed = false
                player.pause()
            }
        }
        player.addListener(listener); lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); player.removeListener(listener); playback.release() }
    }
    var duration by remember { mutableLongStateOf(0L) }
    LaunchedEffect(current?.id) {
        playerError = null
        userPaused = false
        pauseEnteredImmersive = false
        duration = current?.durationMs ?: 0L
    }
    val media = remember(visibleFeed.items) { visibleFeed.items.map { Triple(it.id, it.playUrl, it.images.isNotEmpty()) } }
    LaunchedEffect(player, current?.id, pager.settledPage, media, qualityId) {
        playback.select(visibleFeed.items, pager.settledPage, qualityId)
        position = player.currentPosition.coerceAtLeast(0)
    }
    DisposableEffect(enabled, current?.id) {
        onDispose { if (enabled) { stopEdgeHold(); if (vm.immersiveVideoId == current?.id) vm.exitImmersive() } }
    }
    LaunchedEffect(current?.id, pager.settledPage, visibleFeed.items.size) {
        if (current != null) onWatch(visibleFeed.items, pager.settledPage)
    }
    LaunchedEffect(player, enabled, resumed, userPaused, current?.id, options.holdingEdge, vm.commentVideo?.id) {
        playback.setEnabled(enabled && resumed, userPaused && !options.holdingEdge)
        playback.setPreloadPriority(vm.commentVideo == null)
    }
    LaunchedEffect(player, resumed, current?.id) {
        while (resumed) {
            position = player.currentPosition.coerceAtLeast(0)
            duration = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: current?.durationMs ?: 0L
            playback.savePosition()
            delay(200)
        }
    }
    LaunchedEffect(pager.settledPage, feed.items.size, feed.loading, vm.blockedWords) {
        if (feed.items.isNotEmpty() && pager.settledPage >= visibleFeed.items.size - 3 && feed.hasMore && !feed.loading && feed.error == null) more()
    }
    Box(modifier.fillMaxSize().layerBackdrop(menuBackdrop).background(VideoBackground)) {
        if (visibleFeed.items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(contentPadding)) {
                StatusPanel(if (visibleFeed.loading) "好内容马上就来" else visibleFeed.error ?: "暂时还没有视频", if (visibleFeed.loading) null else retry, loading = visibleFeed.loading, icon = MiuixIcons.Symbol.ShortVideo)
            }
        } else {
            VerticalPager(state = pager, key = { visibleFeed.items[it].id }, modifier = Modifier.fillMaxSize(),
                userScrollEnabled = vm.commentVideo == null) { index ->
                val video = visibleFeed.items[index]
                val active = index == pager.settledPage
                VideoPage(vm, video, if (active) player else null, enabled && resumed && active,
                    if (active) playerError else null, active && buffering, active && userPaused && !options.holdingEdge,
                    if (active) position else 0L, if (active) duration else video.durationMs, {
                        if (!userPaused) {
                            pauseEnteredImmersive = vm.immersiveVideoId != video.id
                            userPaused = true
                            vm.enterImmersive(video.id)
                        } else {
                            userPaused = false
                            if (pauseEnteredImmersive && vm.immersiveVideoId == video.id) vm.exitImmersive()
                            pauseEnteredImmersive = false
                        }
                    }, { playerError = null; player.prepare() },
                    { target -> position = target; player.seekTo(target) }, contentPadding,
                    vm.commentVideo?.id == video.id,
                    options, danmaku, if (active) danmakuItems.filterNot { vm.blockedWords.blocks(it.text, BlockTarget.DANMAKU) } else emptyList(), openMenu = { menuOpen = true },
                    edgeHold = { held ->
                        if (held && enabled && active) {
                            options.beginEdgeHold(vm.immersiveVideoId); vm.enterImmersive(video.id)
                        } else if (!held) stopEdgeHold()
                    })
            }
            visibleFeed.error?.let { error -> Text(error, color = Color.White, fontSize = 12.sp,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = .65f))
                    .clickable(onClick = retry).padding(bottom = contentPadding.calculateBottomPadding()).padding(12.dp)) }
        }
    }
    current?.let { video ->
        PlaybackMenu(vm, menuOpen, video, menuBackdrop, options, qualityId, { qualityId = it }, danmaku,
            danmakuLoading, danmakuError, retry = { danmakuCache.remove(segment); danmakuRetry++ },
            danmakuList = danmakuList.filterNot { vm.blockedWords.blocks(it.text, BlockTarget.DANMAKU) },
            danmakuListLoading = danmakuListLoading, danmakuListError = danmakuListError,
            onDanmakuListVisibilityChange = { showDanmakuList = it }, retryDanmakuList = { danmakuListRetry++ },
            close = { menuOpen = false })
    }
    }
}

@Composable
private fun VideoPage(vm: QingyingViewModel, video: Video, player: ExoPlayer?, active: Boolean,
    error: String?, buffering: Boolean, paused: Boolean, position: Long, duration: Long, togglePause: () -> Unit, retry: () -> Unit, seek: (Long) -> Unit, contentPadding: PaddingValues,
    commentsOpen: Boolean, options: PlaybackOptions, danmaku: DanmakuSettings, danmakuItems: List<Danmaku>, openMenu: () -> Unit, edgeHold: (Boolean) -> Unit) {
    val context = LocalContext.current
    val latestVideo by rememberUpdatedState(video)
    var leftDrag by remember { mutableFloatStateOf(0f) }
    var seeking by remember(video.id) { mutableStateOf(false) }
    var seekFraction by remember(video.id) { mutableFloatStateOf(0f) }
    var previewImages by remember(video.id) { mutableStateOf(false) }
    var showDescription by remember(video.id) { mutableStateOf(false) }
    val isPhoto = video.images.isNotEmpty()
    val currentOpenMenu by rememberUpdatedState(openMenu)
    val currentEdgeHold by rememberUpdatedState(edgeHold)
    val currentTogglePause by rememberUpdatedState(togglePause)
    val zoom = remember(video.id) { VideoZoomState() }
    LaunchedEffect(vm.immersiveVideoId, commentsOpen) {
        if (commentsOpen || vm.immersiveVideoId != video.id) zoom.reset()
    }
    DisposableEffect(video.id, player) {
        onDispose { if (player != null) { edgeHold(false); if (vm.immersiveVideoId == video.id) vm.exitImmersive() } }
    }
    val immersed = vm.immersiveVideoId == video.id && !isPhoto
    val showSideBar = !commentsOpen && (!immersed || !vm.appearance.hideSideBar)
    val showCaption = !commentsOpen && (!immersed || !vm.appearance.hideCaption)
    val showProgress = !commentsOpen && (!immersed || !vm.appearance.hideProgress)
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomInset by animateDpAsState(
        targetValue = if (immersed && vm.appearance.hideBottomBar) navigationInset else contentPadding.calculateBottomPadding(),
        animationSpec = spring(stiffness = 322.2f, dampingRatio = .9f), label = "视频底部避让")
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()
        .pointerInput(video.author.secId, active, commentsOpen) {
            if (!active || isPhoto || commentsOpen) return@pointerInput
            val threshold = 72.dp.toPx()
            detectHorizontalDragGestures(
                onDragStart = { leftDrag = 0f },
                onHorizontalDrag = { change, amount -> leftDrag += amount; if (leftDrag < 0) change.consume() },
                onDragCancel = { leftDrag = 0f },
                onDragEnd = { if (leftDrag < -threshold) vm.openAuthor(video.author); leftDrag = 0f },
            )
        }
        .pointerInput(video.id, active, commentsOpen) {
        if (!active || isPhoto || commentsOpen) return@pointerInput
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val edgeWidth = minOf(72.dp.toPx(), size.width * .25f)
            if (!isPlaybackEdge(down.position.x, size.width, edgeWidth)) return@awaitEachGesture
            val movedOrReleased = withTimeoutOrNull(EdgeHoldDelayMs) {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed || event.changes.count { it.pressed } > 1 ||
                        (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                        return@withTimeoutOrNull true
                    }
                }
                true
            } ?: false
            if (!movedOrReleased) {
                currentEdgeHold(true)
                try {
                    var pressed = true
                    while (pressed) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                        pressed = event.changes.any { it.pressed }
                    }
                } finally { currentEdgeHold(false) }
            }
        }
    }) {
    val videoAreaHeight by animateDpAsState(
        targetValue = if (commentsOpen) maxHeight / 3f else maxHeight,
        animationSpec = spring(stiffness = 420f, dampingRatio = .88f), label = "评论视频上移")
    Box(Modifier.fillMaxWidth().height(videoAreaHeight).align(Alignment.TopCenter)
        .then(if (!isPhoto && !commentsOpen) Modifier.videoPinchZoom(zoom) { vm.enterImmersive(video.id) } else Modifier)) {
        Box(Modifier.fillMaxSize().graphicsLayer {
            scaleX = zoom.scale; scaleY = zoom.scale
            translationX = zoom.offset.x; translationY = zoom.offset.y
        }) {
        if (video.images.isNotEmpty()) {
            val images = rememberPagerState { video.images.size }
            HorizontalPager(images, modifier = Modifier.fillMaxSize()) { index ->
                AsyncImage(video.images[index], "图集 ${index + 1}", Modifier.fillMaxSize().combinedClickable(
                    onClick = { previewImages = true }, onLongClick = { currentOpenMenu() }), contentScale = ContentScale.Fit)
            }
            Text("${images.currentPage + 1} / ${video.images.size}", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.TopEnd).padding(top = contentPadding.calculateTopPadding() + 20.dp, end = 20.dp))
        } else if (player != null) {
            AndroidView(factory = { ctx -> (LayoutInflater.from(ctx).inflate(R.layout.video_player, null, false) as PlayerView).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                useController = false; resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                this.player = player
            } }, update = { it.player = player; it.keepScreenOn = active && !paused }, onReset = null, onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize())
        } else {
            AsyncImage(video.cover, "视频封面", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        }
        }
        if (video.images.isEmpty()) Box(Modifier.fillMaxSize().pointerInput(video.id) {
            val edgeWidth = minOf(72.dp.toPx(), size.width * .25f)
            detectTapGestures(
                onPress = { tryAwaitRelease() },
                onLongPress = { point -> if (!isPlaybackEdge(point.x, size.width, edgeWidth)) currentOpenMenu() },
                onTap = { currentTogglePause() },
                onDoubleTap = { if (vm.account != null && !latestVideo.liked) vm.toggle(latestVideo) })
        })
    }
        if (danmaku.enabled && player != null) DanmakuOverlay(danmakuItems, player, active, danmaku, contentPadding.calculateTopPadding(), video.id)
        AnimatedVisibility(showCaption || showSideBar, modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(180)), exit = fadeOut(tween(140))) {
            Box(Modifier.fillMaxWidth().height(220.dp)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .8f)))))
        }
        if (buffering && error == null) GlassLoadingIndicator(modifier = Modifier.align(Alignment.Center).size(40.dp))
        error?.let { message ->
            Column(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = .75f)).padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(message, color = Color.White, fontSize = 13.sp)
                GlassButton("重新播放", retry, Modifier.padding(top = 16.dp), colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
            }
        }
        AnimatedVisibility(showSideBar,
            modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = bottomInset + 74.dp),
            enter = fadeIn(tween(180)) + slideInHorizontally(spring(stiffness = 322.2f, dampingRatio = .9f)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutHorizontally(spring(stiffness = 322.2f, dampingRatio = .9f)) { it / 2 }) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AsyncImage(video.author.avatar, video.author.name, Modifier.size(48.dp).clip(CircleShape)
                .background(Color.DarkGray).clickable(interactionSource = null, indication = null) { vm.openAuthor(video.author) }, contentScale = ContentScale.Crop)
            if (vm.account != null) VideoAction(MiuixIcons.Symbol.LikeSelected, compactCount(video.likes), "点赞", if (video.liked) LikeColor else Color.White,
                "like:${video.id}" !in vm.busyActions) { vm.toggle(video) }
            VideoAction(MiuixIcons.Symbol.Messages, compactCount(video.comments), "评论") { vm.openComments(video) }
            if (vm.account != null) VideoAction(if (video.collected) MiuixIcons.Symbol.BookmarkSelected else MiuixIcons.Symbol.Bookmark, compactCount(video.collects), "收藏", if (video.collected) Color(0xFFFFD45C) else Color.White,
                "collect:${video.id}" !in vm.busyActions) { vm.toggle(video, collect = true) }
            VideoAction(MiuixIcons.Symbol.Share, compactCount(video.shares), "分享") {
                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "${video.description}\nhttps://www.douyin.com/video/${video.id}")
                }, "分享视频"))
            }
            }
        }
        AnimatedVisibility(showCaption,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 80.dp, bottom = bottomInset + 68.dp),
            enter = fadeIn(tween(180)) + slideInVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { it / 2 },
            exit = fadeOut(tween(140)) + slideOutVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { it / 2 }) {
            Column {
        Text("@${video.author.name}", color = Color.White, style = MiuixTheme.textStyles.headline1,
            modifier = Modifier.clickable(interactionSource = null, indication = null) { vm.openAuthor(video.author) })
        Spacer(Modifier.height(9.dp))
        Text(video.description, color = Color.White, style = MiuixTheme.textStyles.body2,
            maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth())
        Text("展开", color = Color.White.copy(alpha = .82f), style = MiuixTheme.textStyles.footnote1,
            modifier = Modifier.align(Alignment.End).clickable(interactionSource = null, indication = null) {
                showDescription = true
            }.padding(top = 5.dp))
            }
        }
        if (video.images.isEmpty() && player != null && duration > 0) {
            AnimatedVisibility(showProgress,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = bottomInset + 4.dp),
                enter = fadeIn(tween(180)) + slideInVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { it },
                exit = fadeOut(tween(140)) + slideOutVertically(spring(stiffness = 322.2f, dampingRatio = .9f)) { it }) {
            Column(Modifier.fillMaxWidth()) {
                Text("${formatTime(if (seeking) seekPosition(seekFraction, duration) else position)} / ${formatTime(duration)}", color = Color.White,
                    style = MiuixTheme.textStyles.footnote1, modifier = Modifier.align(Alignment.Start).padding(start = 4.dp, bottom = 2.dp).offset(y = 3.dp))
                GlassSeekBar(
                    value = if (seeking) seekFraction else (position.toFloat() / duration).coerceIn(0f, 1f),
                    onValueChange = { if (!seeking) player.pause(); seeking = true; seekFraction = it },
                    onValueChangeFinished = {
                        seek(seekPosition(seekFraction, duration))
                        seeking = false
                        player.playWhenReady = active && !paused
                    },
                    modifier = Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = "视频进度" },
                    height = 4.dp, color = Color.White,
                )
            }
            }
        }
    }
    if (previewImages) ImageViewer(video.images, close = { previewImages = false })
    GlassDialog(show = showDescription, title = "视频文案", backdrop = null,
        titleColor = Color(0xFF18263A), containerColor = Color(0xFFF4F7FC),
        onDismissRequest = { showDescription = false }, renderInRootScaffold = false) {
        Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(video.description, style = MiuixTheme.textStyles.body2, color = Color(0xFF202B3C))
            Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassDialogButton(onClick = { showDescription = false }, modifier = Modifier.weight(1f)) {
                    Text("关闭", color = Color(0xFF202B3C))
                }
                GlassButton("复制", {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(ClipData.newPlainText("视频文案", video.description))
                    Toast.makeText(context, "已复制文案", Toast.LENGTH_SHORT).show()
                }, Modifier.weight(1f), colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
            }
        }
    }
}

@Composable
private fun VideoAction(icon: VariableSymbol, count: String, label: String,
    color: Color = Color.White, enabled: Boolean = true, action: () -> Unit) {
    val scale by animateFloatAsState(if (color == LikeColor || color == Color(0xFFFFD45C)) 1.12f else 1f,
        animationSpec = spring(dampingRatio = .55f, stiffness = 480f), label = "视频操作")
    Column(Modifier.width(52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clickable(interactionSource = null, indication = null, enabled = enabled,
            onClickLabel = label, onClick = action), contentAlignment = Alignment.Center) {
            Symbol(icon, label, Modifier.size(30.dp).graphicsLayer { scaleX = scale; scaleY = scale }, tint = color.copy(alpha = if (enabled) 1f else .4f))
        }
        Text(count, color = Color.White, style = MiuixTheme.textStyles.footnote1)
    }
}

internal fun compactCount(value: Long): String = when {
    value >= 100_000_000 -> "%.1f亿".format(value / 100_000_000.0)
    value >= 10_000 -> "%.1f万".format(value / 10_000.0)
    else -> value.toString()
}

internal fun formatTime(milliseconds: Long): String {
    val total = milliseconds.coerceAtLeast(0) / 1000
    return "%02d:%02d".format(total / 60, total % 60)
}
