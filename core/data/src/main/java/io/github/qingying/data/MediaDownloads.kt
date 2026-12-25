package io.github.qingying.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

internal data class MediaFileType(val mime: String, val extension: String)

/** Identify the actual bytes, so GIF/WebP stickers keep their format and error pages are rejected. */
internal fun mediaFileType(bytes: ByteArray, video: Boolean): MediaFileType {
    fun starts(vararg values: Int) = bytes.size >= values.size && values.indices.all { (bytes[it].toInt() and 255) == values[it] }
    fun word(start: Int, end: Int) = if (bytes.size >= end) bytes.copyOfRange(start, end).toString(Charsets.US_ASCII) else ""
    if (video) {
        if (word(4, 8) == "ftyp") return MediaFileType("video/mp4", "mp4")
        if (starts(0x1a, 0x45, 0xdf, 0xa3)) return MediaFileType("video/webm", "webm")
    } else {
        if (starts(0xff, 0xd8, 0xff)) return MediaFileType("image/jpeg", "jpg")
        if (starts(0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a)) return MediaFileType("image/png", "png")
        if (word(0, 6) in listOf("GIF87a", "GIF89a")) return MediaFileType("image/gif", "gif")
        if (word(0, 4) == "RIFF" && word(8, 12) == "WEBP") return MediaFileType("image/webp", "webp")
        if (word(4, 8) == "ftyp") {
            if (word(8, 12) in listOf("avif", "avis")) return MediaFileType("image/avif", "avif")
            if (word(8, 12) in listOf("heic", "heix", "mif1")) return MediaFileType("image/heic", "heic")
        }
    }
    error(if (video) "服务器未返回可保存的视频文件" else "服务器未返回可保存的图片")
}

object MediaDownloads {
    private suspend fun <T> read(context: Context, source: String, block: suspend (BufferedInputStream) -> T): T {
        val uri = Uri.parse(source)
        var connection: HttpURLConnection? = null
        val input: InputStream = when (uri.scheme) {
            "https" -> {
                val http = URL(source).openConnection() as HttpURLConnection
                connection = http
                http.connectTimeout = 15_000; http.readTimeout = 30_000
                http.setRequestProperty("Referer", "https://www.douyin.com/")
                http.setRequestProperty("User-Agent", "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
                try {
                    check(http.responseCode == 200) { "下载失败（HTTP ${http.responseCode}）" }
                    http.inputStream
                } catch (error: Throwable) { http.disconnect(); throw error }
            }
            "file", "content" -> checkNotNull(context.contentResolver.openInputStream(uri)) { "无法读取图片" }
            else -> error("无法保存这个媒体地址")
        }
        return try { input.buffered().use { block(it) } } finally { connection?.disconnect() }
    }
    private fun type(input: BufferedInputStream, video: Boolean): MediaFileType {
        input.mark(32)
        val header = ByteArray(32); var count = 0
        while (count < header.size) { val next = input.read(header, count, header.size - count); if (next < 0) break; count += next }
        input.reset()
        return mediaFileType(header.copyOf(count), video)
    }
    private suspend fun copy(input: InputStream, output: java.io.OutputStream) {
        val bytes = ByteArray(64 * 1024)
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(bytes); if (count < 0) break
            output.write(bytes, 0, count)
        }
    }
    suspend fun save(context: Context, urls: List<String>, video: Boolean): Uri = withContext(Dispatchers.IO) {
        var failure: Exception? = null
        for (url in urls.distinct()) {
            try {
                return@withContext read(context, url) { input ->
                    val type = type(input, video)
                    val resolver = context.contentResolver
                    val collection = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, "流映_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.${type.extension}")
                        put(MediaStore.MediaColumns.MIME_TYPE, type.mime)
                        put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/流映")
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                    val pending = checkNotNull(resolver.insert(collection, values)) { "无法创建相册文件" }
                    try {
                        checkNotNull(resolver.openOutputStream(pending)).use { copy(input, it) }
                        check(resolver.update(pending, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1) { "无法完成保存" }
                        pending
                    } catch (error: Throwable) { resolver.delete(pending, null, null); throw error }
                }
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                failure = error
            }
        }
        throw failure ?: IllegalArgumentException("没有可下载的媒体地址")
    }
    suspend fun cacheSticker(context: Context, source: String, destination: File) = withContext(Dispatchers.IO) {
        destination.parentFile?.mkdirs()
        val pending = File(destination.path + ".pending")
        try {
            read(context, source) { input ->
                type(input, false)
                pending.outputStream().use { copy(input, it) }
            }
            check(pending.renameTo(destination)) { "无法添加表情" }
        } finally { pending.delete() }
    }
}
