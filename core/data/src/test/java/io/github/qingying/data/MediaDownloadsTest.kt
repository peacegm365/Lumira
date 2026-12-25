package io.github.qingying.data

import org.junit.Assert.*
import org.junit.Test

class MediaDownloadsTest {
    @Test fun imageSavingKeepsAnimatedAndStaticFileTypes() {
        assertEquals(MediaFileType("image/gif", "gif"), mediaFileType("GIF89a".toByteArray(), false))
        assertEquals(MediaFileType("image/webp", "webp"), mediaFileType("RIFFxxxxWEBP".toByteArray(), false))
        assertEquals(MediaFileType("image/png", "png"), mediaFileType(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a), false))
        assertEquals(MediaFileType("image/jpeg", "jpg"), mediaFileType(byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte()), false))
    }
    @Test fun rejectedResponsesAreNeverSavedAsImagesOrVideo() {
        for (video in listOf(false, true)) assertThrows(IllegalStateException::class.java) { mediaFileType("<html>denied</html>".toByteArray(), video) }
        assertThrows(IllegalStateException::class.java) { mediaFileType("GIF89a".toByteArray(), true) }
    }
    @Test fun videosAndModernImageContainersReceiveDifferentMimeTypes() {
        assertEquals(MediaFileType("video/mp4", "mp4"), mediaFileType("xxxxftypisom".toByteArray(), true))
        assertEquals(MediaFileType("image/avif", "avif"), mediaFileType("xxxxftypavif".toByteArray(), false))
        assertEquals(MediaFileType("image/heic", "heic"), mediaFileType("xxxxftypheic".toByteArray(), false))
    }
}
