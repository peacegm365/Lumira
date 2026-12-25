package io.github.qingying.data

import io.github.qingying.domain.Video
import io.github.qingying.domain.VideoQuality
import io.github.qingying.domain.playbackUrls
import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.preload.DefaultPreloadManager
import androidx.media3.exoplayer.source.preload.TargetPreloadStatusControl
import java.io.File

enum class VideoDecoderMode(val label: String) { SMART("智能"), HARDWARE("硬解"), SOFTWARE("软解") }

internal fun decoderMatches(mode: VideoDecoderMode, hardwareAccelerated: Boolean, softwareOnly: Boolean): Boolean = when (mode) {
    VideoDecoderMode.SMART -> true
    VideoDecoderMode.HARDWARE -> hardwareAccelerated
    VideoDecoderMode.SOFTWARE -> softwareOnly
}

private fun decoderSelector(mode: VideoDecoderMode): MediaCodecSelector = when (mode) {
    VideoDecoderMode.SMART -> MediaCodecSelector.DEFAULT
    VideoDecoderMode.HARDWARE, VideoDecoderMode.SOFTWARE -> MediaCodecSelector { mimeType, secure, tunneling ->
        val decoders = MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, secure, tunneling)
        if (!mimeType.startsWith("video/")) decoders else decoders.filter {
            decoderMatches(mode, it.hardwareAccelerated, it.softwareOnly)
        }
    }
}

internal const val DEFAULT_VIDEO_CACHE_BYTES = 512L * 1024 * 1024
internal const val MAX_VIDEO_CACHE_BYTES = 5L * 1024 * 1024 * 1024
internal fun normalizeVideoCacheLimit(bytes: Long): Long = bytes.coerceIn(0L, MAX_VIDEO_CACHE_BYTES)

/** Shared disk cache: the video ID, rather than an expiring CDN URL, identifies its bytes. */
object VideoCache {
    private const val PREFS = "video-cache"
    private const val LIMIT_KEY = "max_bytes"
    @Volatile private var instance: SimpleCache? = null
    private var evictor: AdjustableCacheEvictor? = null

    fun maxBytes(context: Context): Long = normalizeVideoCacheLimit(context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(LIMIT_KEY, DEFAULT_VIDEO_CACHE_BYTES))

    @Synchronized fun setMaxBytes(context: Context, bytes: Long) {
        val normalized = normalizeVideoCacheLimit(bytes)
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong(LIMIT_KEY, normalized).apply()
        evictor?.setMaxBytes(normalized)
    }

    @Synchronized fun get(context: Context): SimpleCache {
        instance?.let { return it }
        val app = context.applicationContext
        val adjustable = AdjustableCacheEvictor(maxBytes(app))
        val cache = SimpleCache(File(app.filesDir, "videos"), adjustable, StandaloneDatabaseProvider(app))
        adjustable.attach(cache)
        evictor = adjustable
        instance = cache
        return cache
    }

    fun dataSource(context: Context): DataSource.Factory {
        val app = context.applicationContext
        val upstream = upstreamDataSource(app)
        return DataSource.Factory {
            val cache = initializedCache()
            if (cache == null) upstream.createDataSource() else cacheDataSourceFactory(cache, upstream).createDataSource()
        }
    }

    fun dataSource(context: Context, cache: Cache): CacheDataSource.Factory =
        cacheDataSourceFactory(cache, upstreamDataSource(context.applicationContext))

    private fun upstreamDataSource(context: Context): DataSource.Factory {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36")
            .setDefaultRequestProperties(mapOf("Referer" to "https://www.douyin.com/"))
        return DefaultDataSource.Factory(context, http)
    }

    private fun cacheDataSourceFactory(cache: Cache, upstream: DataSource.Factory): CacheDataSource.Factory =
        CacheDataSource.Factory().setCache(cache).setUpstreamDataSourceFactory(upstream)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

    private fun initializedCache(): SimpleCache? = instance
    fun size(context: Context): Long = get(context).cacheSpace
    fun clear(context: Context) { val cache = get(context); cache.keys.toList().forEach(cache::removeResource) }
    fun key(id: String, qualityId: String? = null): String = "video:$id" + (qualityId?.let { ":quality:$it" } ?: "")
}

private class AdjustableCacheEvictor(initialMaxBytes: Long) : CacheEvictor {
    private var maxBytes = initialMaxBytes
    private var cache: Cache? = null

    @Synchronized fun attach(cache: Cache) {
        this.cache = cache
        evict(cache)
    }

    @Synchronized fun setMaxBytes(bytes: Long) {
        maxBytes = bytes
        cache?.let(::evict)
    }

    @Synchronized override fun onCacheInitialized() { cache?.let(::evict) }

    @Synchronized override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        this.cache = cache
        evict(cache, length.coerceAtLeast(0))
    }

    @Synchronized override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        this.cache = cache
        evict(cache)
    }

    @Synchronized override fun onSpanRemoved(cache: Cache, span: CacheSpan) { this.cache = cache }
    @Synchronized override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) { this.cache = cache }
    override fun requiresCacheSpanTouches(): Boolean = true

    private fun evict(cache: Cache, incomingBytes: Long = 0) {
        val allowedBytes = (maxBytes - incomingBytes).coerceAtLeast(0)
        while (cache.cacheSpace > allowedBytes) {
            val oldest = cache.keys.asSequence().flatMap { cache.getCachedSpans(it).asSequence() }
                .minByOrNull { it.lastTouchTimestamp } ?: return
            cache.removeSpan(oldest)
        }
    }
}

/** One decoder, with the neighbouring sources prepared by Media3's preload manager. */
class VideoPlayback(
    context: Context,
    private val positions: MutableMap<String, Long>,
    decoderMode: VideoDecoderMode = VideoDecoderMode.SMART,
    cache: Cache? = null,
) {
    private var currentIndex = 0
    private var preloading = false
    private val media = mutableMapOf<String, MediaItem>()
    private val sourceUrls = mutableMapOf<String, List<String>>()
    private val sourceIndex = mutableMapOf<String, Int>()
    private val sourceKeys = mutableMapOf<String, String>()
    private val builder = DefaultPreloadManager.Builder(context.applicationContext, TargetPreloadStatusControl<Int> { index ->
        val distance = index - currentIndex
        when {
            !preloading || distance == 0 -> null
            distance == 1 || distance == 2 || distance == 3 -> DefaultPreloadManager.Status(DefaultPreloadManager.Status.STAGE_LOADED_FOR_DURATION_MS, 8000)
            else -> null
        }
    }).setRenderersFactory(DefaultRenderersFactory(context.applicationContext)
        .setMediaCodecSelector(decoderSelector(decoderMode)).setEnableDecoderFallback(true))
        .setMediaSourceFactory(DefaultMediaSourceFactory(
            if (cache == null) VideoCache.dataSource(context) else VideoCache.dataSource(context, cache)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4000, 20000, 400, 800).build())
    private val preload = builder.build()
    val player = builder.buildExoPlayer().apply {
        repeatMode = Player.REPEAT_MODE_ONE
        setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        setHandleAudioBecomingNoisy(true)
        addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) { refreshPreloading() }
        })
    }
    private var currentId: String? = null
    private var playbackEnabled = false
    private var preloadingAllowed = true

    private fun refreshPreloading() {
        val shouldPreload = playbackEnabled && preloadingAllowed && player.playbackState == Player.STATE_READY
        if (preloading != shouldPreload) {
            preloading = shouldPreload
            preload.invalidate()
        }
    }

    /** Lets the UI give the current video and open comments priority over background preloading. */
    fun setPreloadPriority(allowed: Boolean) {
        if (preloadingAllowed != allowed) { preloadingAllowed = allowed; refreshPreloading() }
    }

    fun select(videos: List<Video>, index: Int, qualityId: String? = null) {
        savePosition()
        if (preloading) { preloading = false; preload.invalidate() }
        currentIndex = index
        val current = videos.getOrNull(index)
        val window = videos.withIndex().filter { (i, video) -> i in index..(index + 3) && video.playUrl.isNotEmpty() && video.images.isEmpty() }
        val desired = window.map { it.value.id }.toSet()
        // Release old sources, keeping the currently attached source alive until it is replaced.
        val stale = media.keys.filter { it !in desired }
        window.forEach { (i, video) ->
            val selectedQuality = video.qualities.firstOrNull { i == index && it.id == qualityId }
            val urls = playbackUrls(video, selectedQuality?.id)
            val cacheKey = VideoCache.key(video.id, selectedQuality?.id)
            sourceKeys[video.id] = cacheKey
            if (sourceUrls[video.id] != urls) { sourceUrls[video.id] = urls; sourceIndex[video.id] = 0 }
            val url = urls[sourceIndex[video.id] ?: 0]
            if (i == index) {
                val uri = Uri.parse(url)
                AppLogger.log("[player] select id=${video.id} candidates=${urls.size} source=${uri.host ?: "none"}${uri.encodedPath.orEmpty()}")
            }
            val old = media[video.id]
            if (old == null || old.localConfiguration?.uri.toString() != url || old.localConfiguration?.customCacheKey != cacheKey) {
                old?.let(preload::remove)
                val item = MediaItem.Builder().setMediaId(video.id).setUri(url).setCustomCacheKey(cacheKey).build()
                media[video.id] = item
                preload.add(item, i)
            }
        }
        if (current == null || current.images.isNotEmpty() || current.playUrl.isEmpty()) {
            player.stop(); player.clearMediaItems(); currentId = null
        } else if (currentId != current.id || player.currentMediaItem != media[current.id]) {
            currentId = current.id
            val source = preload.getMediaSource(checkNotNull(media[current.id]))
            player.setMediaSource(checkNotNull(source), positions[current.id] ?: 0L)
            player.prepare()
        }
        stale.forEach { id -> media.remove(id)?.let(preload::remove) }
        preload.setCurrentPlayingIndex(index)
        preload.invalidate()
    }
    fun nextSource(): Boolean {
        val id = currentId ?: return false
        val urls = sourceUrls[id] ?: return false
        val next = (sourceIndex[id] ?: 0) + 1
        if (next >= urls.size) return false
        savePosition(); sourceIndex[id] = next
        media[id]?.let(preload::remove)
        val item = MediaItem.Builder().setMediaId(id).setUri(urls[next]).setCustomCacheKey(sourceKeys[id] ?: VideoCache.key(id)).build()
        media[id] = item; preload.add(item, currentIndex)
        player.setMediaSource(checkNotNull(preload.getMediaSource(item)), positions[id] ?: 0L)
        player.prepare(); return true
    }
    fun setEnabled(enabled: Boolean, paused: Boolean) {
        player.playWhenReady = enabled && !paused
        playbackEnabled = enabled
        refreshPreloading()
    }
    fun savePosition() { currentId?.let { positions[it] = player.currentPosition.coerceAtLeast(0) } }
    fun release() { savePosition(); player.release(); preload.release() }
}

fun seekPosition(fraction: Float, durationMs: Long): Long = (fraction.coerceIn(0f, 1f) * durationMs.coerceAtLeast(0)).toLong()
