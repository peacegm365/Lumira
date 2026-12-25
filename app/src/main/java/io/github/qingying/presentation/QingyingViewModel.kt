package io.github.qingying.presentation

import android.app.Application
import io.github.qingying.domain.*
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID
import java.io.File

internal fun preloadQueue(items: List<Video>, index: Int, existing: List<Video>): List<Video> {
    val current = items.getOrNull(index) ?: return existing
    val upcoming = items.drop(index + 1).filter { it.playUrl.isNotEmpty() && it.images.isEmpty() }.take(3)
    val kept = existing.filterNot { old -> old.id == current.id || upcoming.any { it.id == old.id } }
    return (upcoming + kept).distinctBy { it.id }.take(3)
}

class QingyingViewModel(
    application: Application,
    private val repository: NativeCommandPort,
    private val mediaRepository: MediaRepository,
    private val authorPageRepository: AuthorPageRepository,
    private val diagnostics: Diagnostics,
) : AndroidViewModel(application) {
    val playbackPositions = mutableMapOf<String, Long>()
    var immersiveVideoId by mutableStateOf<String?>(null); private set
    fun enterImmersive(videoId: String) { immersiveVideoId = videoId }
    fun exitImmersive() { immersiveVideoId = null }
    var homeFeed by mutableStateOf("home"); private set
    fun selectHomeFeed(following: Boolean) {
        homeFeed = if (following && account != null) "following" else "home"
        loadFeed(homeFeed)
    }
    private val preferences = application.getSharedPreferences("appearance", 0)
    private val searchPreferences = application.getSharedPreferences("search", 0)
    var appearance by mutableStateOf(Appearance.load(preferences)); private set
    var blockedWords by mutableStateOf(BlockedWords.load(preferences)); private set
    fun updateBlockedWords(target: BlockTarget, text: String) = saveBlockedWords(blockedWords.withWords(target, text))
    fun addBlockedWord(target: BlockTarget, word: String) = saveBlockedWords(blockedWords.withAddedWord(target, word))
    fun removeBlockedWord(target: BlockTarget, word: String) = saveBlockedWords(blockedWords.withRemovedWord(target, word))
    private fun saveBlockedWords(updated: BlockedWords) {
        if (updated == blockedWords) return
        blockedWords = updated
        blockedWords.save(preferences)
    }
    fun filteredFeed(feed: Feed): Feed = feed.copy(items = feed.items.filterNot { blockedWords.blocks(it.description, BlockTarget.VIDEO) })
    fun visibleComments(): List<Comment> = comments.filterNot { blockedWords.blocks(it.text, BlockTarget.COMMENT) }
    fun visibleReplies(comment: Comment): CommentReplies = repliesFor(comment).let { state ->
        state.copy(items = state.items.filterNot { blockedWords.blocks(it.text, BlockTarget.COMMENT) })
    }
    private val mediaJobs = mutableSetOf<String>()
    fun saveVideo(video: Video, qualityId: String? = null) = saveMedia("video:${video.id}", playbackUrls(video, qualityId), true)
    fun saveImage(url: String) = saveMedia("image:$url", listOf(url), false)
    private fun saveMedia(key: String, urls: List<String>, video: Boolean) {
        if (!mediaJobs.add(key)) return
        notice = if (video) "正在下载视频…" else "正在保存图片…"
        task {
            try {
                mediaRepository.save(urls, video)
                notice = if (video) "视频已保存到相册 / 流映" else "图片已保存到相册 / 流映"
            } finally { mediaJobs.remove(key) }
        }
    }
    fun saveImages(urls: List<String>) {
        val key = "images:" + urls.joinToString()
        if (!mediaJobs.add(key)) return
        notice = "正在保存图片…"
        task {
            try {
                var saved = 0
                for (url in urls.distinct()) {
                    try { mediaRepository.save(listOf(url), false); saved++ }
                    catch (error: Exception) { if (error is CancellationException) throw error }
                }
                notice = if (saved == urls.distinct().size) "已保存 $saved 张图片到相册 / 流映" else "已保存 $saved 张图片，${urls.distinct().size - saved} 张保存失败"
            } finally { mediaJobs.remove(key) }
        }
    }

    fun updateAppearance(value: Appearance) { appearance = value; value.save(preferences) }
    var tabs by mutableStateOf(AppTab.decode(preferences.getString("bottom_tabs", null))); private set
    var tabOrder by mutableStateOf(AppTab.decodeOrder(preferences.getString("bottom_tab_order", null), tabs)); private set
    val visibleTabs: List<AppTab> get() = AppTab.visible(tabs, account != null)
    val configurableTabs: List<AppTab> get() = AppTab.visible(tabOrder, account != null)
    var selected by mutableStateOf(AppTab.visible(tabs, false).first()); private set
    private val preloadPreferences = application.getSharedPreferences("preloaded-videos", 0)
    private var preloaded by mutableStateOf(runCatching {
        JSONArray(preloadPreferences.getString("home", "[]")).objects().map(Video::parse)
    }.getOrDefault(emptyList()))
    private var homeRestored = preloaded.isNotEmpty()
    var feeds by mutableStateOf(if (preloaded.isEmpty()) emptyMap() else mapOf("home" to Feed(items = preloaded, hasMore = true))); private set
    /** Marks the current video watched and keeps at most the three following videos as the persistent preload queue. */
    fun recordWatch(items: List<Video>, index: Int) {
        val queue = preloadQueue(items, index, preloaded)
        if (queue == preloaded) return
        preloaded = queue
        preloadPreferences.edit().putString("home", JSONArray(queue.map { it.json() }).toString()).apply()
    }
    var keyword by mutableStateOf(""); private set
    var searchHistory by mutableStateOf(searchPreferences.getString("search_history", "").orEmpty()
        .lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.take(12).toList()); private set
    var account by mutableStateOf<Account?>(null); private set
    var accountError by mutableStateOf<String?>(null); private set
    var notice by mutableStateOf<String?>(null); private set
    var busyActions by mutableStateOf(emptySet<String>()); private set
    var emojis by mutableStateOf(emptyMap<String, String>()); private set
    var emojiNames by mutableStateOf(emptyList<String>()); private set
    var emojisLoading by mutableStateOf(false); private set
    var emojisError by mutableStateOf<String?>(null); private set
    private val emojiDirectory = File(application.filesDir, "douyin-emojis")
    private val emojiPreferences = application.getSharedPreferences("emoji-input", 0)
    var favoriteEmojis by mutableStateOf(emojiPreferences.getStringSet("favorites", emptySet()).orEmpty().toSet()); private set
    var emojiUsage by mutableStateOf(readEmojiUsage()); private set
    var savedStickers by mutableStateOf(runCatching {
        JSONArray(emojiPreferences.getString("saved_stickers", "[]")).objects().map(SavedSticker::parse).filter { File(it.path).isFile }
    }.getOrDefault(emptyList())); private set
    private val addingStickers = mutableSetOf<String>()
    fun addSticker(sticker: Sticker) {
        if (savedStickers.any { it.sticker.id == sticker.id }) { notice = "表情已在收藏中"; return }
        if (!addingStickers.add(sticker.id)) return
        task {
            try {
                val path = File(getApplication<Application>().filesDir, "saved-stickers/${UUID.randomUUID()}.img")
                mediaRepository.cacheSticker(sticker.url, path.path)
                savedStickers = savedStickers + SavedSticker(sticker, path.path)
                emojiPreferences.edit().putString("saved_stickers", JSONArray(savedStickers.map { it.json() }).toString()).apply()
                notice = "已添加到表情收藏"
            } finally { addingStickers.remove(sticker.id) }
        }
    }
    fun removeSavedSticker(sticker: SavedSticker) {
        savedStickers = savedStickers - sticker
        emojiPreferences.edit().putString("saved_stickers", JSONArray(savedStickers.map { it.json() }).toString()).apply()
        File(sticker.path).delete()
    }

    private fun readEmojiUsage(): Map<String, Int> = runCatching {
        val data = JSONObject(emojiPreferences.getString("usage", "{}") ?: "{}")
        data.keys().asSequence().associateWith { data.getInt(it) }
    }.getOrDefault(emptyMap())
    fun toggleFavoriteEmoji(name: String) {
        favoriteEmojis = if (name in favoriteEmojis) favoriteEmojis - name else favoriteEmojis + name
        emojiPreferences.edit().putStringSet("favorites", favoriteEmojis).apply()
    }
    fun recordEmoji(name: String) {
        emojiUsage = emojiUsage + (name to ((emojiUsage[name] ?: 0) + 1))
        emojiPreferences.edit().putString("usage", JSONObject(emojiUsage).toString()).apply()
    }
    private var emojiJob: Job? = null
    private var emojiRefreshTime = 0L
    private fun applyEmojiCatalog(response: JSONObject) {
        check(response.getBoolean("complete"))
        val entries = response.getJSONArray("items").objects()
        emojis = entries.associate { it.getString("name") to it.getString("url") }
        emojiNames = entries.filter { !it.optBoolean("hidden") }.map { it.getString("name") }
    }
    fun loadEmojis(force: Boolean = false) {
        if (emojiJob?.isActive == true || (!force && System.currentTimeMillis() - emojiRefreshTime < 60 * 60 * 1000)) return
        emojiJob = viewModelScope.launch {
            emojisLoading = true; emojisError = null
            try {
                if (emojis.isEmpty()) {
                    val saved = withContext(Dispatchers.IO) {
                        runCatching { JSONObject(File(emojiDirectory, "catalog.json").readText()) }.getOrNull()
                    }
                    saved?.let(::applyEmojiCatalog)
                    if (emojis.isEmpty()) applyEmojiCatalog(repository.call("emojis"))
                }
                val response = repository.call("sync_emojis", JSONObject().put("directory", emojiDirectory.absolutePath))
                applyEmojiCatalog(response)
                emojiRefreshTime = System.currentTimeMillis()
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                emojisError = error.message ?: "表情暂时无法更新，已保留本地内容"
                diagnostics.log("[ui] emoji load failed: $emojisError")
            } finally { emojisLoading = false }
        }
    }
    suspend fun stickerPage(kind: String, query: String, cursor: String = "0"): JSONObject = repository.call("stickers",
        JSONObject().put("kind", kind).put("keyword", query).put("cursor", cursor).put("conversation", chat?.id.orEmpty()))
    suspend fun collectSticker(sticker: Sticker, enabled: Boolean) {
        repository.call("collect_sticker", sticker.json().put("enabled", enabled))
    }
    suspend fun danmaku(video: Video, startMs: Long, durationMs: Long): List<Danmaku> = repository.call("danmaku",
        JSONObject().put("id", video.id).put("start_time", startMs.coerceAtLeast(0)).put("duration", durationMs))
        .getJSONArray("items").objects().map(Danmaku::parse)
    fun restoreImmersive(videoId: String?) { immersiveVideoId = videoId }
    suspend fun mentionUsers(query: String): List<Author> = repository.call("mentions", JSONObject().put("query", query))
        .getJSONArray("items").objects().map(Author::parse)
    var comments by mutableStateOf(emptyList<Comment>()); private set
    var commentVideo by mutableStateOf<Video?>(null); private set
    var commentsError by mutableStateOf<String?>(null); private set
    var commentsLoading by mutableStateOf(false); private set
    var commentsMore by mutableStateOf(false); private set
    var replyThreads by mutableStateOf(emptyMap<String, CommentReplies>()); private set
    var replyTarget by mutableStateOf<ReplyTarget?>(null); private set
    private val replyJobs = mutableMapOf<String, Job>()
    private var commentsCursor = "0"
    var conversations by mutableStateOf(emptyList<Conversation>()); private set
    var conversationsError by mutableStateOf<String?>(null); private set
    var conversationsLoading by mutableStateOf(false); private set
    var conversationsMore by mutableStateOf(false); private set
    private var conversationsCursor = "0"
    var chat by mutableStateOf<Conversation?>(null); private set
    var messages by mutableStateOf(emptyList<ChatMessage>()); private set
    var messagesError by mutableStateOf<String?>(null); private set
    var messagesLoading by mutableStateOf(false); private set
    var messagesMore by mutableStateOf(false); private set
    private var messagesCursor = ""
    var sending by mutableStateOf(false); private set
    private var retryMessage: Triple<String, String, String>? = null
    private val feedJobs = mutableMapOf<String, Job>()
    private var commentsJob: Job? = null
    private var messagesJob: Job? = null
    private var accountJob: Job? = null
    private var conversationsJob: Job? = null

    var authorRequest by mutableIntStateOf(0); private set
    var selectedAuthor by mutableStateOf<Author?>(null); private set
    var authorProfile by mutableStateOf<Account?>(null); private set
    var authorFeed by mutableStateOf(Feed()); private set
    var authorError by mutableStateOf<String?>(null); private set
    private var authorJob: Job? = null
    private var authorPostsJob: Job? = null
    fun openAuthor(author: Author) {
        if (author.secId.isBlank()) { notice = "暂时无法打开这位作者的主页"; return }
        authorJob?.cancel(); authorPostsJob?.cancel()
        selectedAuthor = author; authorRequest++; authorProfile = null; authorError = null; authorFeed = Feed()
        val request = authorRequest
        val source = "web"
        val accountId = account?.author?.id.orEmpty()
        fun isCurrent() = authorRequest == request && selectedAuthor?.secId == author.secId
        authorJob = viewModelScope.launch {
            try {
                val cached = authorPageRepository.read(source, accountId, author.secId)
                if (!isCurrent()) return@launch
                if (cached != null) {
                    authorProfile = cached.profile
                    authorFeed = cached.feed
                }
                loadAuthorPosts(refresh = cached != null)
                try {
                    val result = repository.call("author", JSONObject().put("user_id", author.id).put("sec_id", author.secId))
                    if (isCurrent()) {
                        val profile = Account.parse(result)
                        authorProfile = profile
                        authorPageRepository.writeProfile(source, accountId, author.secId, profile)
                    }
                } catch (e: Exception) {
                    val error = failed(e)
                    if (isCurrent()) authorError = error
                }
            } catch (e: Exception) {
                val error = failed(e)
                if (isCurrent()) authorError = error
            }
        }
    }
    fun toggleFollow() {
        val profile = authorProfile ?: return
        if (profile.author.id == account?.author?.id) return
        val key = "follow:${profile.author.id}"
        if (key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                val desired = profile.followStatus == 0
                val result = repository.call("follow", JSONObject().put("user_id", profile.author.id).put("enabled", desired))
                if (selectedAuthor?.id == profile.author.id) authorProfile = authorProfile?.copy(followStatus = result.getInt("follow_status"),
                    followers = (profile.followers + if (desired) 1 else -1).coerceAtLeast(0))
                account = account?.let { it.copy(following = (it.following + if (desired) 1 else -1).coerceAtLeast(0)) }
            } finally { busyActions = busyActions - key }
        }
    }
    fun closeAuthor() { authorJob?.cancel(); authorPostsJob?.cancel(); selectedAuthor = null }
    fun loadAuthorPosts(more: Boolean = false, refresh: Boolean = false) {
        val author = selectedAuthor ?: return
        val old = authorFeed
        if (!refresh && (old.loading || (more && !old.hasMore) || (!more && old.items.isNotEmpty()))) return
        authorPostsJob?.cancel()
        authorFeed = old.copy(loading = true, error = null)
        val request = authorRequest
        val source = "web"
        val accountId = account?.author?.id.orEmpty()
        authorPostsJob = viewModelScope.launch {
            try {
                val result = repository.call("feed", JSONObject().put("kind", "posts").put("sec_id", author.secId).put("cursor", if (more) old.cursor else "0"))
                if (selectedAuthor?.secId == author.secId && authorRequest == request) {
                    val fresh = result.getJSONArray("items").objects().map(Video::parse)
                    val next = Feed(mergeAuthorPageVideos(old.items, fresh, more),
                        result.optString("cursor", "0"), result.optBoolean("has_more"))
                    authorFeed = next
                    authorPageRepository.writeFeed(source, accountId, author.secId, next)
                }
            } catch (e: Exception) {
                val error = failed(e)
                if (selectedAuthor?.secId == author.secId && authorRequest == request)
                    authorFeed = authorFeed.copy(loading = false, error = error)
            }
        }
    }
    var featuredCategories by mutableStateOf(runCatching {
        JSONArray(preferences.getString("featured_categories", "[]")).objects().map(FeaturedCategory::parse)
    }.getOrDefault(emptyList())); private set
    var featuredCategoriesLoading by mutableStateOf(false); private set
    var featuredCategoriesError by mutableStateOf<String?>(null); private set
    var featuredCategory by mutableStateOf(featuredCategories.firstOrNull()?.id.orEmpty()); private set
    fun loadFeaturedCategories() {
        if (featuredCategoriesLoading) return
        featuredCategoriesLoading = true; featuredCategoriesError = null
        viewModelScope.launch {
            try {
                val items = repository.call("featured_categories").getJSONArray("items")
                val next = items.objects().map(FeaturedCategory::parse)
                check(next.isNotEmpty()) { "官网暂未返回分类" }
                featuredCategories = next
                if (preferences.getString("featured_categories", null) != items.toString())
                    preferences.edit().putString("featured_categories", items.toString()).apply()
                if (next.none { it.id == featuredCategory }) selectFeaturedCategory(next.first().id)
            } catch (e: Exception) { featuredCategoriesError = failed(e) }
            finally { featuredCategoriesLoading = false }
        }
    }
    fun selectFeaturedCategory(id: String) {
        if (id == featuredCategory) return
        featuredCategory = id
        loadFeed("featured", refresh = true)
    }
    init {
        if (selected != AppTab.PROFILE) refreshAccount()
        select(selected)
    }

    private fun failed(e: Exception): String {
        if (e is CancellationException) throw e
        val message = e.message ?: "请求失败，请重试"
        diagnostics.log("[ui] request failed: $message")
        return message
    }
    private fun task(block: suspend () -> Unit) = viewModelScope.launch {
        try { block() } catch (e: Exception) { notice = failed(e) }
    }
    fun dismissNotice() { notice = null }
    fun select(tab: AppTab) {
        if (tab !in visibleTabs) return
        selected = tab
        when (tab) {
            AppTab.HOME -> loadFeed(homeFeed)
            AppTab.FEATURED -> loadFeed("featured")
            AppTab.FRIENDS -> loadFeed("friends")
            AppTab.FOLLOWING -> loadFeed("following")
            AppTab.COLLECTION -> loadFeed("collection")
            AppTab.MESSAGES -> loadConversations()
            AppTab.PROFILE -> refreshAccount()
            else -> Unit
        }
    }
    fun updateTabOrder(next: List<AppTab>) {
        tabOrder = AppTab.decodeOrder(AppTab.encode(next), tabs)
        tabs = tabOrder.filter { it in tabs }
        preferences.edit().putString("bottom_tab_order", AppTab.encode(tabOrder))
            .putString("bottom_tabs", AppTab.encode(tabs)).apply()
    }
    fun updateTabs(next: List<AppTab>) {
        val enabled = AppTab.decode(AppTab.encode(next))
        tabs = tabOrder.filter { it in enabled }
        preferences.edit().putString("bottom_tabs", AppTab.encode(tabs)).apply()
        if (selected !in visibleTabs) select(visibleTabs.first())
    }
    fun search(value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) return
        keyword = clean
        searchHistory = (listOf(clean) + searchHistory.filterNot { it.equals(clean, ignoreCase = true) }).take(12)
        searchPreferences.edit().putString("search_history", searchHistory.joinToString("\n")).apply()
        loadFeed("search", refresh = true)
    }
    fun clearSearch() {
        feedJobs["search"]?.cancel()
        keyword = ""
        feeds = feeds + ("search" to Feed())
    }
    fun removeSearchHistory(value: String) {
        searchHistory = searchHistory.filterNot { it.equals(value, ignoreCase = true) }
        searchPreferences.edit().putString("search_history", searchHistory.joinToString("\n")).apply()
    }
    fun clearSearchHistory() {
        searchHistory = emptyList()
        searchPreferences.edit().remove("search_history").apply()
    }
    fun loadFeed(kind: String, refresh: Boolean = false, more: Boolean = false) {
        val old = feeds[kind] ?: Feed()
        val restore = kind == "home" && homeRestored && !refresh && !more
        if (!restore && !refresh && (old.loading || (!more && old.items.isNotEmpty()) || (more && !old.hasMore))) return
        feedJobs[kind]?.cancel()
        feeds = feeds + (kind to if (refresh) Feed(loading = true) else old.copy(loading = true, error = null))
        val query = keyword
        feedJobs[kind] = viewModelScope.launch {
            try {
                val p = JSONObject().put("kind", kind).put("cursor", if (refresh) "0" else old.cursor)
                if (kind == "search") p.put("keyword", query)
                if (kind == "posts" || kind == "liked") p.put("sec_id", account?.author?.secId.orEmpty())
                if (kind == "featured") p.put("category", featuredCategory)
                val data = repository.call("feed", p)
                val items = data.getJSONArray("items").objects().map(Video::parse)
                val merged = when {
                    more -> old.items + items
                    restore -> {
                        val freshById = items.associateBy { it.id }
                        val restoredIds = old.items.mapTo(hashSetOf()) { it.id }
                        old.items.map { freshById[it.id] ?: it } + items.filterNot { it.id in restoredIds }
                    }
                    else -> items
                }.distinctBy { it.id }
                if (restore) { homeRestored = false; preloaded = emptyList() }
                val cursor = data.optString("cursor", "0").let {
                    if (kind == "home" || kind == "featured") ((if (refresh) 0 else old.cursor.toLongOrNull() ?: 0) + 1).toString() else it
                }
                feeds = feeds + (kind to Feed(merged, cursor, data.optBoolean("has_more")))
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val error = failed(e)
                val current = feeds[kind] ?: old
                feeds = feeds + (kind to current.copy(loading = false, error = if (restore && old.items.isNotEmpty()) null else error))
            }
        }
    }
    fun refreshAccount() {
        accountJob?.cancel()
        accountJob = viewModelScope.launch {
            try {
                account = Account.parse(repository.call("account")); accountError = null
            } catch (e: Exception) { accountError = failed(e) }
        }
    }
    private fun clearAccountContent() {
        closeAuthor(); authorProfile = null; authorFeed = Feed(); authorError = null; playbackPositions.clear()
        accountJob?.cancel()
        feedJobs.values.forEach { it.cancel() }
        feeds = emptyMap()
        closeComments()
        comments = emptyList()
        conversationsJob?.cancel()
        conversations = emptyList(); conversationsError = null; conversationsLoading = false; conversationsMore = false
        conversationsCursor = "0"
        closeChat()
        messages = emptyList(); messagesError = null; messagesMore = false
    }
    private fun signedIn(value: Account) {
        clearAccountContent()
        account = value; accountError = null
        select(selected)
    }
    private fun updateVideo(id: String, change: (Video) -> Video) {
        feeds = feeds.mapValues { (_, feed) -> feed.copy(items = feed.items.map { if (it.id == id) change(it) else it }) }
        commentVideo = commentVideo?.let { if (it.id == id) change(it) else it }
        authorFeed = authorFeed.copy(items = authorFeed.items.map { if (it.id == id) change(it) else it })
    }
    fun toggle(video: Video, collect: Boolean = false) {
        val command = if (collect) "collect" else "like"
        val key = "$command:${video.id}"
        if (key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                val desired = if (collect) !video.collected else !video.liked
                repository.call(command, JSONObject().put("id", video.id).put("enabled", desired))
                updateVideo(video.id) { if (collect) it.copy(collected = desired, collects = (it.collects + if (desired) 1 else -1).coerceAtLeast(0))
                    else it.copy(liked = desired, likes = (it.likes + if (desired) 1 else -1).coerceAtLeast(0)) }
            } finally { busyActions = busyActions - key }
        }
    }
    fun openComments(video: Video) {
        closeComments()
        commentVideo = video; comments = emptyList(); commentsError = null; commentsCursor = "0"; commentsMore = true
        loadComments()
        loadEmojis()
    }
    fun closeComments() {
        commentsJob?.cancel(); commentsJob = null
        replyJobs.values.forEach { it.cancel() }; replyJobs.clear()
        replyThreads = emptyMap(); replyTarget = null
        commentsLoading = false; commentVideo = null
    }
    fun loadComments() {
        val video = commentVideo ?: return
        if (commentsLoading) return
        commentsLoading = true; commentsError = null
        commentsJob = viewModelScope.launch {
            try {
                val data = repository.call("comments", JSONObject().put("id", video.id).put("cursor", commentsCursor)
                    .put("authentication_token", video.authenticationToken))
                if (commentVideo?.id == video.id) {
                    comments = (comments + data.getJSONArray("items").objects().map(Comment::parse)).distinctBy { it.id }
                    commentsCursor = data.optString("cursor"); commentsMore = data.optBoolean("has_more")
                }
            } catch (e: Exception) {
                val error = failed(e)
                if (commentVideo?.id == video.id) commentsError = error
            } finally { if (isActive) commentsLoading = false }
        }
    }
    fun replyTo(rootId: String, comment: Comment) { replyTarget = ReplyTarget(rootId, comment) }
    fun cancelReply() { replyTarget = null }
    fun repliesFor(comment: Comment) = replyThreads[comment.id]
        ?: CommentReplies(items = comment.replies, hasMore = comment.replyCount > comment.replies.size)
    fun toggleReplies(comment: Comment) {
        if (account == null) return
        val state = repliesFor(comment)
        replyThreads = replyThreads + (comment.id to state.copy(expanded = !state.expanded))
        if (!state.expanded && state.cursor == "0" && state.hasMore) loadReplies(comment.id)
    }
    fun loadReplies(rootId: String) {
        if (account == null) return
        val video = commentVideo ?: return
        val root = comments.firstOrNull { it.id == rootId } ?: return
        val old = repliesFor(root)
        if (old.loading || !old.hasMore) return
        replyThreads = replyThreads + (rootId to old.copy(expanded = true, loading = true, error = null))
        replyJobs[rootId] = viewModelScope.launch {
            try {
                val data = repository.call("comment_replies", JSONObject().put("id", video.id)
                    .put("comment_id", rootId).put("cursor", old.cursor).put("authentication_token", video.authenticationToken))
                if (commentVideo?.id == video.id) {
                    val fresh = data.getJSONArray("items").objects().map(Comment::parse)
                    val latest = replyThreads[rootId] ?: old
                    replyThreads = replyThreads + (rootId to latest.copy(items = (latest.items + fresh).distinctBy { it.id },
                        cursor = data.optString("cursor", "0"), hasMore = data.optBoolean("has_more"), loading = false, error = null))
                }
            } catch (e: Exception) {
                val error = failed(e)
                if (commentVideo?.id == video.id) replyThreads = replyThreads + (rootId to (replyThreads[rootId] ?: old).copy(loading = false, error = error))
            }
        }
    }
    private fun updateComment(id: String, change: (Comment) -> Comment) {
        fun update(comment: Comment): Comment = if (comment.id == id) change(comment)
            else comment.copy(replies = comment.replies.map { if (it.id == id) change(it) else it })
        comments = comments.map(::update)
        replyThreads = replyThreads.mapValues { (_, thread) -> thread.copy(items = thread.items.map(::update)) }
    }
    fun toggleCommentLike(comment: Comment, reply: Boolean) {
        val video = commentVideo ?: return
        val key = "comment-like:${comment.id}"
        if (key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                val desired = !comment.liked
                repository.call("comment_like", JSONObject().put("id", video.id).put("comment_id", comment.id)
                    .put("enabled", desired).put("reply", reply))
                if (commentVideo?.id == video.id) updateComment(comment.id) {
                    it.copy(liked = desired, likes = (it.likes + if (desired) 1 else -1).coerceAtLeast(0))
                }
            } finally { busyActions = busyActions - key }
        }
    }
    fun deleteComment(rootId: String, comment: Comment) {
        val video = commentVideo ?: return
        if (comment.author.id != account?.author?.id) return
        val key = "comment-delete:${comment.id}"
        if (key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                repository.call("delete_comment", JSONObject().put("comment_id", comment.id))
                if (commentVideo?.id == video.id) {
                    if (rootId == comment.id) {
                        replyJobs.remove(rootId)?.cancel()
                        comments = comments.filter { it.id != comment.id }; replyThreads = replyThreads - rootId
                    } else {
                        updateComment(rootId) { it.copy(replyCount = (it.replyCount - 1).coerceAtLeast(0), replies = it.replies.filter { reply -> reply.id != comment.id }) }
                        replyThreads[rootId]?.let { thread -> replyThreads = replyThreads + (rootId to thread.copy(items = thread.items.filter { it.id != comment.id })) }
                    }
                    if (replyTarget?.rootId == comment.id || replyTarget?.comment?.id == comment.id) replyTarget = null
                }
                updateVideo(video.id) { it.copy(comments = (it.comments - 1 - if (rootId == comment.id) comment.replyCount else 0).coerceAtLeast(0)) }
            } finally { busyActions = busyActions - key }
        }
    }
    fun publishComment(draft: OutgoingDraft, done: () -> Unit) {
        val video = commentVideo ?: return
        val target = replyTarget
        val key = "comment:${video.id}"
        if ((draft.text.isBlank() && draft.image == null && draft.sticker == null) || key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                val payload = draft.json().put("id", video.id)
                target?.let {
                    payload.put("reply_id", it.rootId)
                    if (it.comment.id != it.rootId) payload.put("reply_to_reply_id", it.comment.id)
                }
                val c = Comment.parse(repository.call("comment", payload))
                if (commentVideo?.id == video.id) {
                    if (target == null) comments = (listOf(c) + comments).distinctBy { it.id }
                    else {
                        val root = comments.firstOrNull { it.id == target.rootId }
                        val thread = replyThreads[target.rootId] ?: root?.let(::repliesFor) ?: CommentReplies()
                        val reply = c.copy(replyId = target.rootId,
                            replyToName = c.replyToName.ifBlank { if (target.comment.id != target.rootId) target.comment.author.name else "" })
                        replyThreads = replyThreads + (target.rootId to thread.copy(expanded = true, items = (listOf(reply) + thread.items).distinctBy { it.id }))
                        updateComment(target.rootId) { it.copy(replyCount = it.replyCount + 1) }
                    }
                    if (replyTarget == target) replyTarget = null
                }
                updateVideo(video.id) { it.copy(comments = it.comments + 1) }
                done()
            } finally { busyActions = busyActions - key }
        }
    }
    fun loadConversations(more: Boolean = false) {
        if (conversationsLoading) return
        conversationsLoading = true; conversationsError = null
        conversationsJob = viewModelScope.launch {
            try {
                val data = repository.call("conversations", JSONObject().put("cursor", if (more) conversationsCursor else "0"))
                val fresh = data.getJSONArray("items").objects().map(Conversation::parse)
                conversations = ((if (more) conversations else emptyList()) + fresh).distinctBy { it.id }
                conversationsCursor = data.optString("cursor"); conversationsMore = data.optBoolean("has_more")
            } catch (e: Exception) { conversationsError = failed(e) }
            finally { if (isActive) conversationsLoading = false }
        }
    }
    fun startConversation(author: Author) {
        val key = "chat:${author.id}"
        if (key in busyActions) return
        busyActions = busyActions + key
        task {
            try {
                val created = Conversation.parse(repository.call("create_conversation", JSONObject().put("user_id", author.id)
                    .put("name", author.name).put("avatar", author.avatar)))
                conversations = (listOf(created) + conversations).distinctBy { it.id }
                openChat(created)
            } finally { busyActions = busyActions - key }
        }
    }
    suspend fun searchUsers(keyword: String, cursor: String = "0") = repository.call("search_users", JSONObject().put("keyword", keyword).put("cursor", cursor))
    suspend fun relationshipUsers(author: Author, kind: String, cursor: String, maxTime: String) =
        repository.call("relationship_users", JSONObject().put("user_id", author.id).put("sec_id", author.secId)
            .put("kind", kind).put("cursor", cursor).put("max_time", maxTime))
    fun openChat(value: Conversation) {
        closeChat()
        chat = value; messages = emptyList(); messagesError = null; messagesCursor = ""; messagesMore = false
        loadMessages()
    }
    fun closeChat() {
        messagesJob?.cancel(); messagesJob = null
        messagesLoading = false; chat = null; retryMessage = null
    }
    fun loadMessages(more: Boolean = false) {
        val conversation = chat ?: return
        if (messagesLoading) return
        messagesLoading = true; messagesError = null
        val firstPage = messages.isEmpty()
        messagesJob = viewModelScope.launch {
            try {
                val payload = conversation.json()
                if (more) payload.put("cursor", messagesCursor)
                val data = repository.call("messages", payload)
                if (chat?.id == conversation.id) {
                    val fresh = data.getJSONArray("items").objects().map(ChatMessage::parse)
                    messages = (fresh + messages).distinctBy { it.id }.sortedBy { it.time }
                    if (more || firstPage) {
                        messagesCursor = data.optString("cursor"); messagesMore = data.optBoolean("has_more")
                    }
                }
            } catch (e: Exception) {
                val error = failed(e)
                if (chat?.id == conversation.id) messagesError = error
            } finally { if (isActive) messagesLoading = false }
        }
    }
    fun sendMessage(draft: OutgoingDraft, done: () -> Unit) {
        val conversation = chat ?: return
        if (sending || (draft.text.isBlank() && draft.image == null && draft.sticker == null)) return
        val content = draft.json().toString()
        val pending = retryMessage?.takeIf { it.first == conversation.id && it.second == content }
            ?: Triple(conversation.id, content, UUID.randomUUID().toString()).also { retryMessage = it }
        sending = true
        task {
            try {
                val result = repository.call("send_message", draft.json().apply { val chatPayload = conversation.json(); chatPayload.keys().forEach { put(it, chatPayload.get(it)) } }.put("client_id", pending.third))
                if (chat?.id == conversation.id) {
                    val images = draft.sticker?.let { listOf(it.url) } ?: draft.image?.let { selected ->
                        val copy = File(getApplication<Application>().cacheDir, "sent-image-${result.getString("id")}.img")
                        withContext(Dispatchers.IO) { runCatching { File(selected.path).copyTo(copy, overwrite = true) }.getOrNull() }
                            ?.let { listOf(it.toURI().toString()) }.orEmpty()
                    }.orEmpty()
                    messages = (messages + ChatMessage(result.getString("id"), account?.author?.id.orEmpty(), if (draft.image != null && images.isEmpty()) "[图片]" else draft.text,
                        System.currentTimeMillis(), result.optInt("type", 7), pending.third, images)).distinctBy { it.id }.sortedBy { it.time }
                    retryMessage = null
                }

            } finally { sending = false }
            if (chat?.id == conversation.id) done()
        }
    }
    fun importSession(text: String, done: () -> Unit) = task {
        val loggedIn = Account.parse(repository.call("import_session", JSONObject().put("cookies", text)))
        signedIn(loggedIn)
        done()
    }
    fun logout() = task {
        repository.call("logout")
        clearAccountContent()
        account = null; accountError = null; homeFeed = "home"
        select(selected.takeIf { it in visibleTabs } ?: visibleTabs.first())
    }
}
