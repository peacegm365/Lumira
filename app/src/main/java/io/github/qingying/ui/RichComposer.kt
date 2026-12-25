package io.github.qingying.ui

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.graphics.BitmapFactory
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.qingying.data.*
import io.github.qingying.domain.*
import io.github.qingying.presentation.QingyingViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.icon.symbol.Keyboard
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RichComposer(vm: QingyingViewModel, draftKey: String, comment: Boolean, enabled: Boolean, backdrop: Backdrop,
    replyTarget: ReplyTarget? = null, cancelReply: () -> Unit = {},
    send: (OutgoingDraft, () -> Unit) -> Unit) {
    val state = remember(draftKey) { TextFieldState() }
    var mentions by remember(draftKey) { mutableStateOf(emptyList<Mention>()) }
    var previous by remember(draftKey) { mutableStateOf("") }
    var image by remember(draftKey) { mutableStateOf<PendingImage?>(null) }
    var sticker by remember(draftKey) { mutableStateOf<Sticker?>(null) }
    var panel by remember(draftKey) { mutableStateOf(false) }
    var error by remember(draftKey) { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = LocalFocusManager.current
    var editor by remember(draftKey) { mutableStateOf<EmojiEditView?>(null) }
    var active by remember(draftKey) { mutableStateOf(false) }
    val inputMethod = remember(context) { context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager }
    fun showKeyboard() {
        panel = false; active = true
        editor?.let { view -> view.showSoftInputOnFocus = true; view.requestFocus()
            view.post { inputMethod.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT) } }
    }
    fun collapse() {
        panel = false; active = false; editor?.clearFocus(); focus.clearFocus(); keyboard?.hide()
    }
    LaunchedEffect(replyTarget?.comment?.id, editor) { if (replyTarget != null && editor != null) showKeyboard() }
    val scope = rememberCoroutineScope()
    val limit = if (comment) 500 else 2000
    LaunchedEffect(state) { snapshotFlow { state.text.toString() }.collect { text ->
        mentions = moveMentions(previous, text, mentions); previous = text
    } }
    val query = if (state.selection.collapsed) atQuery(state.text.toString(), state.selection.end) else null
    var candidates by remember { mutableStateOf(emptyList<Author>()) }
    var mentionsError by remember { mutableStateOf<String?>(null) }
    var finding by remember { mutableStateOf(false) }
    var retryMention by remember { mutableIntStateOf(0) }
    LaunchedEffect(query, retryMention) {
        candidates = emptyList(); mentionsError = null; finding = false
        if (query != null) {
            delay(250); finding = true
            try { candidates = vm.mentionUsers(query.text) }
            catch (failure: Exception) { if (failure is CancellationException) throw failure; mentionsError = failure.message }
            finally { finding = false }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch {
            picking = true; error = null
            try {
                val selected = withContext(Dispatchers.IO) {
                    val file = File(context.cacheDir, "outgoing-${UUID.randomUUID()}.img")
                    try {
                        context.contentResolver.openInputStream(uri).use { input ->
                            requireNotNull(input)
                            file.outputStream().use { output ->
                                val buffer = ByteArray(8192); var total = 0
                                while (true) { val count = input.read(buffer); if (count < 0) break
                                    total += count; check(total <= 20 * 1024 * 1024) { "图片不能超过 20 MB" }; output.write(buffer, 0, count) }
                            }
                        }
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(file.path, bounds)
                        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "无法读取这张图片" }
                        PendingImage(file.path, bounds.outWidth, bounds.outHeight)
                    } catch (failure: Exception) { file.delete(); throw failure }
                }
                image?.let { File(it.path).delete() }; image = selected; sticker = null; active = true
            } catch (failure: Exception) { if (failure is CancellationException) throw failure; error = failure.message }
            finally { picking = false }
        }
    }
    val submit = {
        if (enabled && !picking && (state.text.isNotBlank() || image != null || sticker != null)) {
            val draft = OutgoingDraft(state.text.toString(), mentions, image, sticker)
            val clearText = {
                if (state.text.toString() == draft.text) { state.setTextAndPlaceCursorAtEnd(""); mentions = emptyList(); previous = "" }
            }
            if (!comment && (draft.image != null || draft.sticker != null)) {
                send(draft.copy(text = "", mentions = emptyList())) {
                    if (image == draft.image) { image?.let { File(it.path).delete() }; image = null }
                    if (sticker == draft.sticker) sticker = null
                    if (draft.text.isNotBlank()) send(OutgoingDraft(draft.text, draft.mentions), clearText)
                }
            } else send(draft) {
                clearText()
                if (image == draft.image) { image?.let { File(it.path).delete() }; image = null }
                if (sticker == draft.sticker) sticker = null
            }
        }
    }
    val imeVisible = WindowInsets.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0
    BackHandler(panel || (active && !imeVisible)) { collapse() }
    Column(Modifier.fillMaxWidth()) {
        if (query != null) {
            if (finding) GlassLoadingBar(modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 170.dp)) {
                items(candidates, key = { it.id }) { author ->
                    Row(Modifier.fillMaxWidth().clickable {
                        val before = state.text.toString(); val replacement = "@${author.name} "
                        if (before.length - (query.end - query.start) + replacement.length > limit) {
                            error = "最多输入 $limit 字"
                            return@clickable
                        }
                        state.edit { replace(query.start, query.end, replacement); selection = TextRange(query.start + replacement.length) }
                        val after = state.text.toString()
                        mentions = moveMentions(before, after, mentions) + Mention(query.start, query.start + replacement.length - 1, author)
                        previous = after
                    }.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(author.avatar, null, Modifier.size(36.dp))
                        Text(author.name, style = MiuixTheme.textStyles.body2)
                    }
                }
                mentionsError?.let { item { GlassButton(it, { retryMention++ }, Modifier.fillMaxWidth()) } }
                if (!finding && candidates.isEmpty() && mentionsError == null) item { Text("没有找到相关用户", Modifier.padding(12.dp)) }
            }
        }
        error?.let { Text(it, style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary) }
        GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
            replyTarget?.let { target ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("回复 ${target.comment.author.name}", Modifier.weight(1f), style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                    ComposerIcon(MiuixIcons.Symbol.Close1, "取消回复", enabled) { cancelReply() }
                }
            }
            if (image != null || sticker != null) Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(image?.let { File(it.path) } ?: sticker?.url, "待发送图片", Modifier.size(76.dp))
                Text("移除", Modifier.clickable(enabled = enabled) { image?.let { File(it.path).delete() }; image = null; sticker = null }.padding(12.dp),
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.primary)
            }
            key(draftKey) {
                EmojiEditor(state, vm.emojis, replyTarget?.let { "回复 ${it.comment.author.name}…" } ?: if (comment) "留下你的评论…" else "发送消息…",
                    expanded = active, enabled = enabled, limit = limit, modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                    onReady = { editor = it }, onFocus = { focused -> if (focused) active = true else if (!panel) active = false },
                    onTap = { panel = false; active = true }, onSend = submit)
            }
            AnimatedVisibility(active, enter = expandVertically(), exit = shrinkVertically()) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    ComposerIcon(if (panel) MiuixIcons.Symbol.Keyboard else MiuixIcons.Symbol.Smile,
                        if (panel) "切换键盘" else "表情", enabled) {
                        if (panel) showKeyboard() else {
                            panel = true; active = true
                            editor?.let { view -> view.showSoftInputOnFocus = false; inputMethod.hideSoftInputFromWindow(view.windowToken, 0) }
                            vm.loadEmojis()
                        }
                    }
                    ComposerIcon(MiuixIcons.Symbol.Photos, "选择照片", enabled && !picking) {
                        panel = false
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }
                    Spacer(Modifier.weight(1f))
                    val canSend = enabled && !picking && (state.text.isNotBlank() || image != null || sticker != null)
                    Text(if (picking) "读取中" else if (!enabled) "发送中" else "发送",
                        Modifier.clickable(enabled = canSend, onClick = submit).padding(horizontal = 14.dp, vertical = 10.dp),
                        style = MiuixTheme.textStyles.button, color = if (canSend) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }
        AnimatedVisibility(panel, enter = expandVertically(), exit = shrinkVertically()) {
            EmojiPanel(vm, backdrop, { name ->
                val range = state.selection
                if (state.text.length - (range.max - range.min) + name.length <= limit) {
                    state.edit { replace(range.min, range.max, name); selection = TextRange(range.min + name.length) }
                    vm.recordEmoji(name)
                }
            }, { sticker = it; image?.let { pending -> File(pending.path).delete() }; image = null })
        }
    }
}

@Composable
private fun ComposerIcon(icon: top.yukonga.miuix.kmp.symbol.VariableSymbol, label: String, enabled: Boolean, action: () -> Unit) {
    Box(Modifier.size(44.dp).clickable(enabled = enabled, onClickLabel = label, onClick = action), contentAlignment = Alignment.Center) {
        Symbol(icon, label, Modifier.size(25.dp), tint = MiuixTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else .4f))
    }
}

@Composable
private fun EmojiPanel(vm: QingyingViewModel, backdrop: Backdrop, insert: (String) -> Unit, chooseSticker: (Sticker) -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    val search = remember { TextFieldState() }
    val query = if (tab == 1) search.text.toString().trim() else ""
    var stickers by remember { mutableStateOf(emptyList<Sticker>()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var cursor by remember { mutableStateOf("0") }
    var more by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    var saved by remember { mutableStateOf(emptySet<String>()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(tab, query, refresh) { stickers = emptyList(); cursor = "0"; page = 0 }
    LaunchedEffect(tab, query, page, refresh) {
        error = null; loading = false; more = false
        if (tab == 1 || tab == 2) {
            delay(250); loading = true
            try {
                val response = vm.stickerPage(if (tab == 2) "favorites" else if (query.isNotBlank()) "search" else "trending", query, cursor)
                val fresh = response.getJSONArray("items").objects().map(Sticker::parse)
                stickers = ((if (page > 0) stickers else emptyList()) + fresh).distinctBy { it.id }
                cursor = response.optString("cursor", "0"); more = response.optBoolean("has_more")
                if (tab == 2 && query.isEmpty()) saved = stickers.map { it.id }.toSet()
            } catch (failure: Exception) { if (failure is CancellationException) throw failure; error = failure.message }
            finally { loading = false }
        }
    }
    val ordinary = remember { ((0x2600..0x27BF) + (0x1F000..0x1FAFF)).filter { UCharacter.hasBinaryProperty(it, UProperty.EMOJI) }
        .map { cp -> String(Character.toChars(cp)) to UCharacter.getName(cp).orEmpty() } }
    val names = when (tab) {
        2 -> vm.favoriteEmojis.filter { it in vm.emojis || ordinary.any { emoji -> emoji.first == it } }
        1 -> vm.emojiUsage.entries.sortedByDescending { it.value }.map { it.key }.filter { it in vm.emojis || ordinary.any { emoji -> emoji.first == it } }.take(16)
        else -> vm.emojiNames
    }.filter { query.isEmpty() || it.contains(query, ignoreCase = true) }
    Column(Modifier.fillMaxWidth().height(310.dp).padding(top = 8.dp)) {
        GlassSegmentedTabRow(tabs = listOf("抖音", "推荐", "收藏", "Emoji"), selectedIndex = tab,
            onSelect = { tab = it }, backdrop = backdrop, modifier = Modifier.fillMaxWidth())
        if (tab == 1) InputLine(search, "搜索表情", Modifier.fillMaxWidth().padding(vertical = 4.dp), search = true)
        if (loading || (tab == 0 && vm.emojisLoading)) GlassLoadingBar(modifier = Modifier.fillMaxWidth())
        LazyVerticalGrid(GridCells.Adaptive(if (tab == 0 || tab == 3) 48.dp else 76.dp), Modifier.weight(1f), contentPadding = PaddingValues(vertical = 8.dp)) {
            if (tab == 3) items(ordinary.filter { query.isEmpty() || it.first.contains(query) || it.second.contains(query, true) }, key = { it.first }) { item ->
                Box(Modifier.height(48.dp).combinedClickable(onClick = { insert(item.first) }, onLongClick = { vm.toggleFavoriteEmoji(item.first) }), contentAlignment = Alignment.Center) { Text(item.first, fontSize = 26.sp) }
            } else {
                items(names, key = { "emoji:$it" }) { name ->
                    Box(Modifier.height(50.dp).combinedClickable(onClick = { insert(name) }, onLongClick = { vm.toggleFavoriteEmoji(name) }), contentAlignment = Alignment.Center) {
                        if (name in vm.emojis) AsyncImage(vm.emojis[name], name, Modifier.size(30.dp)) else Text(name, fontSize = 26.sp)
                        if (name in vm.favoriteEmojis) Text("★", Modifier.align(Alignment.TopEnd), fontSize = 10.sp, color = MiuixTheme.colorScheme.primary)
                    }
                }
                if (tab == 2) items(vm.savedStickers, key = { "local-sticker:${it.sticker.id}" }) { savedSticker ->
                    Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(File(savedSticker.path), savedSticker.sticker.name,
                            Modifier.size(76.dp).combinedClickable(onClick = { chooseSticker(savedSticker.sticker) },
                                onLongClick = { vm.removeSavedSticker(savedSticker) }))
                        Text("已添加", style = MiuixTheme.textStyles.footnote2)
                    }
                }
                items(stickers.filterNot { tab == 2 && vm.savedStickers.any { saved -> saved.sticker.id == it.id } }, key = { "sticker:${it.id}" }) { item ->
                    Column(Modifier.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(item.url, item.name, Modifier.size(76.dp).clickable { chooseSticker(item) })
                        GlassButton(if (item.id in saved) "取消收藏" else "收藏", {
                            scope.launch {
                                try { val next = item.id !in saved; vm.collectSticker(item, next)
                                    saved = if (next) saved + item.id else saved - item.id
                                    if (!next && tab == 2) stickers = stickers.filter { it.id != item.id }
                                } catch (failure: Exception) { if (failure is CancellationException) throw failure; error = failure.message }
                            }
                        })
                    }
                }
                if (more && !loading) item(span = { GridItemSpan(maxLineSpan) }) { GlassButton("加载更多", { page++ }, Modifier.fillMaxWidth()) }
                if (names.isEmpty() && stickers.isEmpty() && (tab != 2 || vm.savedStickers.isEmpty()) && !loading) item(span = { GridItemSpan(maxLineSpan) }) {
                    Text(if (tab == 2) "长按普通表情可收藏" else "暂无匹配表情", Modifier.padding(12.dp), style = MiuixTheme.textStyles.footnote1)
                }
            }
            (error ?: vm.emojisError.takeIf { tab == 0 })?.let { message -> item(span = { GridItemSpan(maxLineSpan) }) {
                GlassButton("$message · 重试", { if (tab == 0) vm.loadEmojis(force = true) else refresh++ }, Modifier.fillMaxWidth())
            } }
        }
    }
}
