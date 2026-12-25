package io.github.qingying.data

import io.github.qingying.domain.Account
import io.github.qingying.domain.AuthorPageSnapshot
import io.github.qingying.domain.Feed
import io.github.qingying.domain.Video
import io.github.qingying.domain.objects
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Small persistent snapshot for the most recently visited author pages. */
object AuthorPageCache {
    private const val DIRECTORY = "author-pages"
    private const val MAX_ENTRIES = 64
    private const val MAX_BYTES = 64L * 1024 * 1024

    @Synchronized
    fun read(context: Context, source: String, accountId: String, secId: String): AuthorPageSnapshot? {
        val file = cacheFile(context, source, accountId, secId)
        if (!file.isFile) return null
        return try {
            val json = JSONObject(file.readText())
            val profile = json.optJSONObject("profile")?.let { runCatching { Account.parse(it) }.getOrNull() }
            val items = json.optJSONArray("items")?.objects().orEmpty().mapNotNull { item ->
                runCatching { Video.parse(item) }.getOrNull()
            }
            if (profile == null && !json.has("items")) return null
            file.setLastModified(System.currentTimeMillis())
            AuthorPageSnapshot(profile, Feed(items, json.optString("cursor", "0"), json.optBoolean("has_more")))
        } catch (_: Exception) {
            file.delete()
            null
        }
    }

    @Synchronized
    fun writeProfile(context: Context, source: String, accountId: String, secId: String, profile: Account) {
        val file = cacheFile(context, source, accountId, secId)
        val json = readJson(file) ?: JSONObject()
        json.put("profile", profile.json())
        write(file, json)
    }

    @Synchronized
    fun writeFeed(context: Context, source: String, accountId: String, secId: String, feed: Feed) {
        val file = cacheFile(context, source, accountId, secId)
        val json = readJson(file) ?: JSONObject()
        json.put("items", JSONArray(feed.items.map(Video::json)))
            .put("cursor", feed.cursor)
            .put("has_more", feed.hasMore)
        write(file, json)
    }

    private fun cacheFile(context: Context, source: String, accountId: String, secId: String): File {
        val key = "$source\u0000$accountId\u0000$secId"
        val name = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return File(File(context.applicationContext.filesDir, DIRECTORY), "$name.json")
    }

    private fun readJson(file: File): JSONObject? = if (file.isFile) {
        runCatching { JSONObject(file.readText()) }.getOrNull()
    } else null

    private fun write(file: File, json: JSONObject) {
        val directory = checkNotNull(file.parentFile)
        if (!directory.isDirectory && !directory.mkdirs()) return
        val pending = File(directory, "${file.name}.pending")
        try {
            pending.writeText(json.toString())
            if (file.exists()) file.delete()
            if (pending.renameTo(file)) prune(directory) else pending.delete()
        } catch (_: Exception) {
            pending.delete()
        }
    }

    private fun prune(directory: File) {
        val files = directory.listFiles { file -> file.isFile && file.extension == "json" }
            ?.sortedBy { it.lastModified() }.orEmpty()
        var bytes = files.sumOf { it.length() }
        var count = files.size
        for (file in files) {
            if (count <= MAX_ENTRIES && bytes <= MAX_BYTES) break
            bytes -= file.length()
            count--
            file.delete()
        }
    }
}
