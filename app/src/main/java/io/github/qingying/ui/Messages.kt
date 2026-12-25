package io.github.qingying.ui

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.qingying.presentation.QingyingViewModel
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Messages
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MessagesPage(vm: QingyingViewModel, login: () -> Unit, bottomPadding: Dp) {
    val scroll = MiuixScrollBehavior()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    Scaffold(topBar = { PageHeader("消息", backdrop, { vm.loadConversations() }, scroll) }, contentWindowInsets = WindowInsets(0)) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface)
                .overScrollVertical().nestedScroll(scroll.nestedScrollConnection),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding() + 12.dp, bottom = bottomPadding + 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (vm.account == null) item {
                GlassCard(insideMargin = PaddingValues(24.dp)) {
                    Symbol(MiuixIcons.Symbol.Messages, null, Modifier.align(Alignment.CenterHorizontally).padding(top = 16.dp).size(56.dp), tint = MiuixTheme.colorScheme.primary)
                    Text("和在意的人，聊聊日常", style = MiuixTheme.textStyles.title3, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 20.dp))
                    Text("登录抖音账号，查看会话和私信", style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 24.dp))
                }
            } else {
                if (vm.conversations.isEmpty()) item {
                    StatusPanel(if (vm.conversationsLoading) "正在同步会话" else vm.conversationsError ?: "新的对话，会在这里相遇",
                        if (vm.conversationsLoading) null else ({ vm.loadConversations() }), loading = vm.conversationsLoading,
                        icon = MiuixIcons.Symbol.Messages, modifier = Modifier.fillMaxWidth().heightIn(min = 260.dp))
                }
                items(vm.conversations, key = { it.id }) { conversation ->
                    GlassCard(insideMargin = PaddingValues(0.dp)) {
                        GlassActionRow(title = conversation.title, summary = "点击查看聊天记录", startAction = {
                            AsyncImage(conversation.avatar, null, Modifier.size(44.dp).clip(CircleShape).background(MiuixTheme.colorScheme.secondaryContainer), contentScale = ContentScale.Crop)
                        }, endActions = {
                            if (conversation.unread > 0) Text(if (conversation.unread > 99) "99+" else conversation.unread.toString(),
                                style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.onPrimary,
                                modifier = Modifier.background(MiuixTheme.colorScheme.primary, CircleShape).padding(horizontal = 7.dp, vertical = 3.dp))
                        }, onClick = { vm.openChat(conversation) })
                    }
                }
                if (vm.conversationsMore) item { GlassButton("加载更多会话", { vm.loadConversations(more = true) }, Modifier.fillMaxWidth(), enabled = !vm.conversationsLoading) }
                vm.conversationsError?.takeIf { vm.conversations.isNotEmpty() }?.let { error -> item {
                    Text(error, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary, modifier = Modifier.padding(16.dp))
                } }
            }
        }
    }
}

@Composable
internal fun ChatPage(vm: QingyingViewModel, foreground: Boolean) {
    LaunchedEffect(Unit) { vm.loadEmojis() }
    var displayedImages by remember { mutableStateOf(emptyList<String>()) }
    val scroll = rememberLazyListState()
    val backdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    LaunchedEffect(foreground, vm.chat?.id) {
        while (foreground) {
            delay(5000)
            if (vm.messagesError == null && !vm.messagesLoading && !vm.sending) vm.loadMessages()
        }
    }
    LaunchedEffect(vm.messages.lastOrNull()?.id) {
        if (scroll.firstVisibleItemIndex < 2 && vm.messages.isNotEmpty()) scroll.animateScrollToItem(0)
    }
    Column(Modifier.fillMaxSize()) {
        if (vm.messagesMore) GlassButton("加载更早消息", { vm.loadMessages(more = true) }, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        vm.messagesError?.let { error ->
            GlassCard(Modifier.fillMaxWidth().padding(12.dp), insideMargin = PaddingValues(16.dp)) {
                Text(error, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                GlassButton("重试", { vm.loadMessages() }, Modifier.padding(top = 12.dp))
            }
        }
        LazyColumn(Modifier.weight(1f).layerBackdrop(backdrop).background(MiuixTheme.colorScheme.surface), state = scroll, reverseLayout = true,
            contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            items(vm.messages.asReversed(), key = { it.id }) { message ->
                val mine = message.sender == vm.account?.author?.id
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Column(Modifier.widthIn(max = 300.dp)) {
                        if (!mine) Text(message.sender, style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                        message.images.forEach { image -> AsyncImage(image, "消息图片", Modifier.sizeIn(maxWidth = 240.dp, maxHeight = 280.dp).clip(RoundedCornerShape(16.dp)).clickable { displayedImages = message.images }) }
                        if (message.text.isNotEmpty()) EmojiText(message.text, vm.emojis,
                            color = if (mine) MiuixTheme.colorScheme.onPrimary else MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.clip(RoundedCornerShape(20.dp, 20.dp, if (mine) 6.dp else 20.dp, if (mine) 20.dp else 6.dp))
                                .background(if (mine) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.surfaceVariant)
                                .padding(horizontal = 18.dp, vertical = 14.dp))
                    }
                }
            }
            if (vm.messagesLoading) item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { GlassLoadingIndicator() } }
            if (!vm.messagesLoading && vm.messages.isEmpty() && vm.messagesError == null) item {
                Text("发送第一条消息吧", style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.padding(12.dp))
            }
        }
        Box(Modifier.padding(12.dp)) {
            RichComposer(vm, vm.chat?.id.orEmpty(), comment = false, enabled = !vm.sending, backdrop = backdrop, send = vm::sendMessage)
        }
    }
    if (displayedImages.isNotEmpty()) ImageViewer(displayedImages, close = { displayedImages = emptyList() })
}
