package io.github.qingying.domain

import org.json.JSONArray
import org.json.JSONObject

fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
fun JSONArray.strings(): List<String> = (0 until length()).map { getString(it) }

data class Author(val id: String, val secId: String, val name: String, val avatar: String) : java.io.Serializable {
    fun json() = JSONObject().put("id", id).put("sec_id", secId).put("name", name).put("avatar", avatar)
    companion object {
        fun parse(o: JSONObject) = Author(o.optString("id"), o.optString("sec_id"),
            o.optString("name", "抖音用户"), o.optString("avatar"))
    }
}

data class Video(
    val id: String, val description: String, val author: Author,
    val playUrl: String, val cover: String, val images: List<String>,
    val likes: Long, val comments: Long, val collects: Long, val shares: Long,
    val liked: Boolean, val collected: Boolean, val durationMs: Long, val playUrls: List<String> = emptyList(),
    val qualities: List<VideoQuality> = emptyList(), val authenticationToken: String = ""
) : java.io.Serializable {
    fun json() = JSONObject().put("id", id).put("description", description).put("author", author.json())
        .put("play_url", playUrl).put("cover", cover).put("images", JSONArray(images))
        .put("likes", likes).put("comments", comments).put("collects", collects).put("shares", shares)
        .put("liked", liked).put("collected", collected).put("duration_ms", durationMs)
        .put("play_urls", JSONArray(playUrls)).put("qualities", JSONArray(qualities.map { it.json() }))
        .put("authentication_token", authenticationToken)
    companion object {
        fun parse(o: JSONObject) = Video(o.getString("id"), o.optString("description"),
            Author.parse(o.getJSONObject("author")), o.optString("play_url"), o.optString("cover"),
            o.optJSONArray("images")?.strings().orEmpty(), o.optLong("likes"), o.optLong("comments"),
            o.optLong("collects"), o.optLong("shares"), o.optBoolean("liked"), o.optBoolean("collected"),
            o.optLong("duration_ms"), o.optJSONArray("play_urls")?.strings().orEmpty(),
            o.optJSONArray("qualities")?.objects()?.map(VideoQuality::parse).orEmpty(), o.optString("authentication_token"))
    }
}

data class VideoQuality(val id: String, val label: String, val urls: List<String>) : java.io.Serializable {
    fun json() = JSONObject().put("id", id).put("label", label).put("urls", JSONArray(urls))
    companion object {
        fun parse(o: JSONObject) = VideoQuality(o.getString("id"), o.getString("label"), o.getJSONArray("urls").strings())
    }
}

data class Danmaku(val id: String, val text: String, val timeMs: Long) {
    companion object { fun parse(o: JSONObject) = Danmaku(o.getString("id"), o.getString("text"), o.getLong("time_ms")) }
}

data class Feed(val items: List<Video> = emptyList(), val cursor: String = "0", val hasMore: Boolean = true,
    val loading: Boolean = false, val error: String? = null)

data class Comment(val id: String, val author: Author, val text: String, val likes: Long, val images: List<String> = emptyList(),
    val createTime: Long = 0, val ipLabel: String = "", val replyCount: Long = 0, val liked: Boolean = false,
    val replies: List<Comment> = emptyList(), val replyId: String = "", val replyToId: String = "",
    val replyToName: String = "", val replyToSecId: String = "", val sticker: Sticker? = null) {
    companion object {
        fun parse(o: JSONObject): Comment = Comment(o.getString("id"), Author.parse(o.getJSONObject("author")),
            o.optString("text"), o.optLong("likes"), o.optJSONArray("images")?.strings().orEmpty(),
            o.optLong("create_time"), o.optString("ip_label").takeUnless { it == "null" }.orEmpty(),
            o.optLong("reply_count"), o.optBoolean("liked"), o.optJSONArray("replies")?.objects()?.map(::parse).orEmpty(),
            o.optString("reply_id"), o.optString("reply_to_id"), o.optString("reply_to_name").takeUnless { it == "null" }.orEmpty(),
            o.optString("reply_to_sec_id").takeUnless { it == "null" }.orEmpty(), o.optJSONObject("sticker")?.let(Sticker::parse))
    }
}

data class CommentReplies(val items: List<Comment> = emptyList(), val cursor: String = "0", val hasMore: Boolean = true,
    val expanded: Boolean = false, val loading: Boolean = false, val error: String? = null)
data class ReplyTarget(val rootId: String, val comment: Comment)

data class Conversation(val id: String, val shortId: String, val type: Int, val inbox: Int,
    val title: String, val avatar: String, val unread: Int, val ticket: String) {
    fun json() = JSONObject().put("id", id).put("short_id", shortId).put("type", type)
        .put("inbox", inbox).put("ticket", ticket)
    companion object {
        fun parse(o: JSONObject) = Conversation(o.getString("id"), o.getString("short_id"),
            o.optInt("type", 1), o.optInt("inbox", 1), o.optString("title", "私信"),
            o.optString("avatar"), o.optInt("unread"), o.optString("ticket"))
    }
}

data class ChatMessage(val id: String, val sender: String, val text: String, val time: Long,
    val type: Int, val clientId: String, val images: List<String> = emptyList()) {
    companion object {
        fun parse(o: JSONObject) = ChatMessage(o.getString("id"), o.optString("sender"),
            o.optString("text"), o.optLong("time"), o.optInt("type"), o.optString("client_id"), o.optJSONArray("images")?.strings().orEmpty())
    }
}

data class Account(val author: Author, val signature: String, val following: Long, val followers: Long, val likes: Long = 0, val followStatus: Int = 0) {
    fun json() = JSONObject().put("author", author.json()).put("signature", signature)
        .put("following", following).put("followers", followers).put("likes", likes).put("follow_status", followStatus)
    companion object {
        fun parse(o: JSONObject) = Account(Author.parse(o.getJSONObject("author")),
            o.optString("signature"), o.optLong("following"), o.optLong("followers"), o.optLong("likes"), o.optInt("follow_status"))
    }
}

data class QrLogin(val token: String, val url: String, val status: String = "请使用抖音扫一扫")


data class Sticker(val id: String, val name: String, val url: String, val uri: String, val width: Int, val height: Int,
    val type: Int = 2, val format: Int = 0, val authorSecId: String = "") {
    fun json() = JSONObject().put("id", id).put("name", name).put("url", url).put("uri", uri).put("width", width).put("height", height)
        .put("type", type).put("format", format).put("author_sec_id", authorSecId)
    companion object { fun parse(o: JSONObject) = Sticker(o.getString("id"), o.optString("name"), o.getString("url"),
        o.optString("uri"), o.optInt("width", 200), o.optInt("height", 200), o.optInt("type", 2), o.optInt("format"),
        o.optString("author_sec_id", "")) }
}
data class Mention(val start: Int, val end: Int, val author: Author)
data class AtQuery(val start: Int, val end: Int, val text: String)
fun atQuery(text: String, cursor: Int): AtQuery? {
    val end = cursor.coerceIn(0, text.length)
    val start = text.lastIndexOf('@', end - 1)
    if (start < 0) return null
    val query = text.substring(start + 1, end)
    return if (query.any { it.isWhitespace() || it == '@' } || query.length > 32) null else AtQuery(start, end, query)
}
fun moveMentions(before: String, after: String, mentions: List<Mention>): List<Mention> {
    var start = 0
    while (start < minOf(before.length, after.length) && before[start] == after[start]) start++
    var suffix = 0
    while (suffix < minOf(before.length, after.length) - start && before[before.lastIndex - suffix] == after[after.lastIndex - suffix]) suffix++
    val oldEnd = before.length - suffix
    val delta = after.length - before.length
    return mentions.mapNotNull { span -> when {
        span.end <= start -> span
        span.start >= oldEnd -> span.copy(start = span.start + delta, end = span.end + delta)
        else -> null
    } }
}
fun mentionJson(text: String, mentions: List<Mention>) = JSONArray(mentions.filter {
    it.start >= 0 && it.end <= text.length && text.substring(it.start, it.end) == "@${it.author.name}"
}.map { JSONObject().put("start", it.start).put("end", it.end).put("type", 0).put("user_id", it.author.id).put("sec_uid", it.author.secId) })

data class PendingImage(val path: String, val width: Int, val height: Int) {
    fun json() = JSONObject().put("path", path).put("width", width).put("height", height)
}
data class OutgoingDraft(val text: String, val mentions: List<Mention> = emptyList(), val image: PendingImage? = null, val sticker: Sticker? = null) {
    fun json() = JSONObject().put("text", text).put("text_extra", mentionJson(text, mentions))
        .apply { image?.let { put("image", it.json()) }; sticker?.let { put("sticker", it.json()) } }
}

data class FeaturedCategory(val id: String, val title: String) {
    companion object { fun parse(o: JSONObject) = FeaturedCategory(o.getString("id"), o.getString("title")) }
}

data class SavedSticker(val sticker: Sticker, val path: String) {
    fun json() = JSONObject().put("sticker", sticker.json()).put("path", path)
    companion object { fun parse(o: JSONObject) = SavedSticker(Sticker.parse(o.getJSONObject("sticker")), o.getString("path")) }
}

data class AuthorPageSnapshot(val profile: Account?, val feed: Feed)

fun mergeAuthorPageVideos(existing: List<Video>, fresh: List<Video>, more: Boolean): List<Video> {
    val freshIds = fresh.mapTo(hashSetOf()) { it.id }
    val combined = if (more) existing + fresh else fresh + existing.filterNot { it.id in freshIds }
    return combined.distinctBy { it.id }
}

fun playbackUrls(video: Video, qualityId: String?): List<String> =
    (video.qualities.firstOrNull { it.id == qualityId }?.urls ?: (listOf(video.playUrl) + video.playUrls))
        .filter { it.isNotBlank() }.distinct()
