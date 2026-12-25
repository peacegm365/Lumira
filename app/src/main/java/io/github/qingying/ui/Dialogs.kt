package io.github.qingying.ui

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.crossfade
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.QingyingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val CommentImageWidth = 180.dp
private val CommentImageHeight = 132.dp

@Composable
internal fun CommentsDialog(vm: QingyingViewModel, backdrop: Backdrop) {
    var displayedVideo by remember { mutableStateOf<Video?>(null) }
    var imageActions by remember { mutableStateOf<CommentImageAction?>(null) }
    var deleting by remember { mutableStateOf<Pair<String, Comment>?>(null) }
    var images by remember { mutableStateOf(emptyList<String>()) }
    val commentsListState = rememberLazyListState()
    val context = LocalContext.current
    val commentVideoId = vm.commentVideo?.id
    val commentImageSize = with(LocalDensity.current) { CommentImageWidth.roundToPx() to CommentImageHeight.roundToPx() }
    val commentImageUrls = remember(vm.comments, vm.blockedWords) {
        vm.visibleComments().asSequence().flatMap { it.images.asSequence() }.distinct().take(12).toList()
    }
    LaunchedEffect(commentVideoId, commentImageUrls) {
        if (commentVideoId != null) {
            val loader = SingletonImageLoader.get(context)
            commentImageUrls.forEach { url ->
                loader.enqueue(commentImageRequest(context, url, commentImageSize.first, commentImageSize.second))
            }
        }
    }
    LaunchedEffect(vm.commentVideo?.id) { vm.commentVideo?.let { displayedVideo = it } }
    LaunchedEffect(vm.commentVideo?.id) {
        snapshotFlow {
            val layout = commentsListState.layoutInfo
            (layout.visibleItemsInfo.lastOrNull()?.index ?: -1) to layout.totalItemsCount
        }
            .distinctUntilChanged()
            .collect { (last, total) ->
                if (last >= 0 && total > 0 && last >= total - 4 && vm.commentsMore && !vm.commentsLoading) vm.loadComments()
            }
    }
    GlassBottomSheet(
        backdrop = backdrop,
        modifier = Modifier.height((androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 4f / 6f).dp),
        outsideMargin = DpSize(0.dp, 0.dp),
        // Keep the sheet surface behind transparent and rounded keyboards; only inset its content.
        defaultWindowInsetsPadding = false,
        show = vm.commentVideo != null,
        title = "",
        progressiveBlur = false,
        dragHandleColor = Color.Transparent,
        onDismissRequest = { vm.closeComments() },
        onDismissFinished = { if (vm.commentVideo == null) displayedVideo = null },
    ) { padding ->
        Column(Modifier.fillMaxWidth().fillMaxHeight().imePadding().padding(padding)) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).height(48.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("${compactCount(vm.commentVideo?.comments ?: displayedVideo?.comments ?: 0)} 条评论",
                    Modifier.weight(1f), style = MiuixTheme.textStyles.title3, color = MiuixTheme.colorScheme.onSurface)
                PlainActionIcon(MiuixIcons.Symbol.Close1, "关闭评论") { vm.closeComments() }
            }
            LazyColumn(state = commentsListState, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                vm.visibleComments().forEach { comment ->
                    val replies = vm.visibleReplies(comment)
                    item(key = "comment:${comment.id}") {
                        CommentRow(vm, comment.id, comment, reply = false, image = { images = it }, imageMenu = { imageActions = it }, delete = { deleting = comment.id to comment },
                            threadActions = {
                                if (vm.account != null && !replies.expanded && comment.replyCount > 0) Text("展开 ${compactCount(comment.replyCount)} 条回复",
                                    Modifier.padding(top = 2.dp).clickable(interactionSource = null, indication = null) { vm.toggleReplies(comment) },
                                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            })
                    }
                    if (vm.account != null && replies.expanded) {
                        items(replies.items, key = { "reply:${comment.id}:${it.id}" }) { reply ->
                            Box(Modifier.padding(start = 48.dp)) {
                                CommentRow(vm, comment.id, reply, reply = true, image = { images = it }, imageMenu = { imageActions = it }, delete = { deleting = comment.id to reply })
                            }
                        }
                    }
                    if (vm.account != null && replies.expanded && (comment.replyCount > 0 || replies.items.isNotEmpty() || replies.loading || replies.error != null)) item(key = "thread:${comment.id}") {
                        Column(Modifier.padding(start = 48.dp)) {
                            if (replies.loading) GlassLoadingBar(modifier = Modifier.fillMaxWidth())
                            replies.error?.let { error ->
                                Text(error, style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
                                Text("重试加载回复", Modifier.clickable(interactionSource = null, indication = null) { vm.loadReplies(comment.id) }.padding(vertical = 4.dp),
                                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                                if (replies.expanded && replies.hasMore && !replies.loading && replies.error == null) {
                                    Text("展开更多回复", Modifier.clickable(interactionSource = null, indication = null) { vm.loadReplies(comment.id) }.padding(vertical = 4.dp),
                                        style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
                                }
                                Text(if (replies.expanded) "收起回复" else "展开 ${compactCount(comment.replyCount)} 条回复",
                                    Modifier.clickable(interactionSource = null, indication = null) { vm.toggleReplies(comment) }.padding(vertical = 4.dp),
                                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            }
                        }
                    }
                }
                if (vm.commentsLoading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() } }
                if (!vm.commentsLoading && vm.visibleComments().isEmpty() && vm.commentsError == null) item {
                    Column(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Symbol(MiuixIcons.Symbol.Messages, null, Modifier.size(48.dp), tint = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                        Text("来聊聊你的看法", style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 16.dp))
                    }
                }
                vm.commentsError?.let { error -> item {
                    Text(error, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    GlassButton("重新加载", { vm.loadComments() }, Modifier.fillMaxWidth().padding(top = 12.dp))
                } }
            }
            if (vm.account != null) RichComposer(vm, vm.commentVideo?.id ?: displayedVideo?.id.orEmpty(), comment = true,
                enabled = "comment:${vm.commentVideo?.id}" !in vm.busyActions, backdrop = backdrop,
                replyTarget = vm.replyTarget, cancelReply = vm::cancelReply, send = vm::publishComment)
        }
        GlassDialog(show = deleting != null, backdrop = backdrop, title = "删除这条评论？", summary = "删除后无法恢复。",
            onDismissRequest = { deleting = null }, renderInRootScaffold = false) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                top.yukonga.miuix.kmp.glass.GlassDialogButton(onClick = { deleting = null }, modifier = Modifier.weight(1f)) { Text("取消") }
                top.yukonga.miuix.kmp.glass.GlassDialogButton(onClick = { deleting?.let { vm.deleteComment(it.first, it.second) }; deleting = null },
                    modifier = Modifier.weight(1f), role = GlassDialogButtonRole.Destructive) { Text("删除") }
            }
        }
    }
    CommentImageActions(imageActions, vm, backdrop) { imageActions = null }
    if (images.isNotEmpty()) ImageViewer(images, close = { images = emptyList() })
}

@Composable
private fun CommentRow(vm: QingyingViewModel, rootId: String, comment: Comment, reply: Boolean,
    image: (List<String>) -> Unit, imageMenu: (CommentImageAction) -> Unit, delete: () -> Unit, threadActions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AsyncImage(comment.author.avatar, comment.author.name,
            Modifier.size(if (reply) 28.dp else 36.dp).clip(CircleShape).background(MiuixTheme.colorScheme.secondaryContainer)
                .clickable(interactionSource = null, indication = null) { vm.closeComments(); vm.openAuthor(comment.author) }, contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f)) {
            Text(comment.author.name, Modifier.clickable(interactionSource = null, indication = null) { vm.closeComments(); vm.openAuthor(comment.author) },
                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            if (comment.replyToName.isNotBlank()) Text("回复 @${comment.replyToName}", style = MiuixTheme.textStyles.footnote2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 4.dp))
            EmojiText(comment.text, vm.emojis, Modifier.padding(top = 4.dp).clickable(enabled = vm.account != null,
                interactionSource = null, indication = null) { vm.replyTo(rootId, comment) })
            comment.images.forEach { url -> CommentImageThumbnail(url,
                onClick = { image(comment.images) },
                onLongClick = { imageMenu(CommentImageAction(url, comment.sticker?.takeIf { it.url == url })) }) }
            Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val details = listOfNotNull(comment.createTime.takeIf { it > 0 }?.let(::commentDate),
                    comment.ipLabel.takeIf { it.isNotBlank() }).joinToString(" · ")
                if (details.isNotEmpty()) Text(details, Modifier.weight(1f), style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                if (vm.account != null) Text("回复", Modifier.clickable(interactionSource = null, indication = null) { vm.replyTo(rootId, comment) }.padding(vertical = 2.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                if (vm.account?.author?.id == comment.author.id) Text("删除", Modifier.clickable(
                    enabled = "comment-delete:${comment.id}" !in vm.busyActions, interactionSource = null, indication = null,
                    onClick = delete).padding(vertical = 2.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
            }
            threadActions()
        }
        if (vm.account != null) Column(Modifier.clickable(enabled = "comment-like:${comment.id}" !in vm.busyActions,
            interactionSource = null, indication = null,
            onClickLabel = if (comment.liked) "取消点赞评论" else "点赞评论") { vm.toggleCommentLike(comment, reply) }.padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Symbol(MiuixIcons.Symbol.LikeSelected,
                if (comment.liked) "已点赞" else "点赞", Modifier.size(18.dp),
                tint = if (comment.liked) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary)
            Text(compactCount(comment.likes), style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
private fun CommentImageThumbnail(url: String, onClick: () -> Unit, onLongClick: () -> Unit) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val width = with(density) { CommentImageWidth.roundToPx() }
    val height = with(density) { CommentImageHeight.roundToPx() }
    val placeholder = MiuixTheme.colorScheme.surfaceVariant.copy(alpha = .55f)
    val request = remember(context, url, width, height) { commentImageRequest(context, url, width, height) }
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .96f else 1f, label = "评论图片按压")
    Box(
        Modifier.padding(top = 8.dp).size(CommentImageWidth, CommentImageHeight).clip(RoundedCornerShape(12.dp))
            .scale(scale).combinedClickable(interactionSource = interaction, indication = null,
                onClick = onClick, onLongClick = onLongClick),
        contentAlignment = Alignment.Center,
    ) {
        AsyncImage(model = request, contentDescription = "查看评论图片", modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Fit, placeholder = ColorPainter(placeholder), error = ColorPainter(placeholder))
    }
}

private fun commentImageRequest(context: android.content.Context, url: String, width: Int, height: Int) =
    ImageRequest.Builder(context).data(url).size(width, height).crossfade(180).build()

@Composable
internal fun LoginDialog(vm: QingyingViewModel, close: () -> Unit) {
    WebLogin(vm, close)
}

@Composable
private fun WebLogin(vm: QingyingViewModel, close: () -> Unit) {
    val context = LocalContext.current
    var method by remember { mutableIntStateOf(0) }
    val cookies = rememberTextFieldState()
    var importing by remember { mutableStateOf(false) }
    FullScreenPanel("登录", close, captureContent = false, bottomContent = { backdrop ->
        GlassSegmentedTabRow(
            tabs = listOf("官网登录", "导入登录"), selectedIndex = method,
            onSelect = { method = it },
            backdrop = backdrop,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 12.dp),
        )
    }) { padding ->
        Box(Modifier.fillMaxSize()) {
            OfficialLogin(vm, close,
                modifier = if (method == 0) Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding) else Modifier.size(0.dp),
                active = method == 0)
            if (method == 1) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding).consumeWindowInsets(padding).padding(horizontal = 12.dp).padding(bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                BrandMark(Modifier.padding(top = 20.dp).size(80.dp))
                Text("登录抖音账号", style = MiuixTheme.textStyles.title2, modifier = Modifier.padding(top = 20.dp))
                Text("让喜欢的内容，随时与你相伴", style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 8.dp, bottom = 28.dp))
                GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(24.dp)) {
                    Text("导入本人登录状态", style = MiuixTheme.textStyles.title4)
                    Text("将本人在抖音官网登录后的 Cookie 粘贴到这里。浏览器认证私钥不会一起导入，私信可能仍需扫码登录。",
                        style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 12.dp, bottom = 20.dp))
                    InputLine(cookies, "粘贴 Cookie", Modifier.fillMaxWidth().heightIn(min = 130.dp), singleLine = false, secret = true)
                    GlassButton(if (importing) "正在验证…" else "验证并登录", {
                        importing = true
                        vm.importSession(cookies.text.toString()) { cookies.setTextAndPlaceCursorAtEnd(""); close() }
                            .invokeOnCompletion { importing = false }
                    }, Modifier.fillMaxWidth().padding(top = 20.dp), enabled = !importing && cookies.text.isNotBlank(), colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
                }
                GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), insideMargin = PaddingValues(0.dp)) {
                    GlassActionRow(title = "在浏览器中打开抖音", startAction = { Symbol(MiuixIcons.Symbol.OpenWithOtherApp, null, tint = MiuixTheme.colorScheme.onSurface) }, onClick = {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.douyin.com/"))) }
                    })
                }
                Text("登录信息仅保存在这台设备上", style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(top = 24.dp))
            }
        }
    }
}

private fun commentDate(seconds: Long): String = java.time.Instant.ofEpochSecond(seconds)
    .atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
