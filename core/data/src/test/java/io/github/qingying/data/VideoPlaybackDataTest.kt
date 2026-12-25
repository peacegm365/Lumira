package io.github.qingying.data

import io.github.qingying.domain.Author
import io.github.qingying.domain.Video
import io.github.qingying.domain.VideoQuality
import io.github.qingying.domain.playbackUrls
import org.junit.Assert.*
import org.junit.Test

class VideoPlaybackDataTest {
    @Test fun videoCacheLimitCanBeDisabledAndIsCappedAtFiveGiB() {
        assertEquals(0L, normalizeVideoCacheLimit(-1L))
        assertEquals(0L, normalizeVideoCacheLimit(0L))
        assertEquals(MAX_VIDEO_CACHE_BYTES, normalizeVideoCacheLimit(MAX_VIDEO_CACHE_BYTES + 1L))
    }

    @Test fun qualitySelectionNeverMixesDifferentEncodingsInTheSameCache() {
        val quality = VideoQuality("1080:2000000:avc", "1080p", listOf("https://cdn/1080.mp4", "https://cdn/1080.mp4"))
        val video = Video("42", "", Author("", "", "", ""), "https://cdn/default.mp4", "", emptyList(),
            0, 0, 0, 0, false, false, 10000, listOf("https://cdn/backup.mp4"), listOf(quality))
        assertEquals(listOf("https://cdn/1080.mp4"), playbackUrls(video, quality.id))
        assertEquals(listOf("https://cdn/default.mp4", "https://cdn/backup.mp4"), playbackUrls(video, null))
        assertNotEquals(VideoCache.key(video.id), VideoCache.key(video.id, quality.id))
    }

    @Test fun decoderModeFiltersOnlyVideoDecodersAsRequested() {
        assertTrue(decoderMatches(VideoDecoderMode.SMART, hardwareAccelerated = false, softwareOnly = true))
        assertTrue(decoderMatches(VideoDecoderMode.HARDWARE, hardwareAccelerated = true, softwareOnly = false))
        assertFalse(decoderMatches(VideoDecoderMode.HARDWARE, hardwareAccelerated = false, softwareOnly = true))
        assertTrue(decoderMatches(VideoDecoderMode.SOFTWARE, hardwareAccelerated = false, softwareOnly = true))
        assertFalse(decoderMatches(VideoDecoderMode.SOFTWARE, hardwareAccelerated = true, softwareOnly = false))
    }
}
