package io.github.qingying.data

import io.github.qingying.domain.*
import io.github.qingying.presentation.preloadQueue
import org.junit.Assert.*
import org.junit.Test

class PlaybackAndEmojiTest {
    @Test fun commentsKeepTextAroundAdjacentAndRepeatedOfficialEmojis() {
        val parts = splitEmojiText("你好[微笑][色] [未知]\n[微笑]", setOf("[微笑]", "[色]"))
        assertEquals(listOf(EmojiPart("你好", false), EmojiPart("[微笑]", true), EmojiPart("[色]", true),
            EmojiPart(" [未知]\n", false), EmojiPart("[微笑]", true)), parts)
        assertEquals("你好[微笑][色] [未知]\n[微笑]", parts.joinToString("") { it.text })
        assertEquals(listOf(EmojiPart("普通评论 [未完成", false)), splitEmojiText("普通评论 [未完成", setOf("[微笑]")))
    }
    @Test fun draggingSeeksToTheRequestedTimeWithinTheVideo() {
        assertEquals(25_000L, seekPosition(.25f, 100_000))
        assertEquals(0L, seekPosition(-1f, 100_000))
        assertEquals(100_000L, seekPosition(2f, 100_000))
        assertEquals(0L, seekPosition(.5f, 0))
    }
    @Test fun manuallyTypedAtOpensTheCurrentUserQuery() {
        assertEquals(AtQuery(3, 6, "小明"), atQuery("你好 @小明", 6))
        assertEquals(AtQuery(0, 1, ""), atQuery("@", 1))
        assertEquals(AtQuery(2, 5, "小明"), atQuery("你好@小明", 5))
        assertNull(atQuery("@小 明", 4))
    }
    @Test fun authorProfileCachePayloadRoundTrips() {
        val profile = Account(Author("1", "sec", "作者", "https://example/avatar"), "简介", 2, 3, 4, 1)
        assertEquals(profile, Account.parse(profile.json()))
    }
    @Test fun authorRefreshKeepsCachedOlderPostsAndPaginationAppendsNewOnes() {
        fun video(id: String) = Video(id, "", Author("1", "sec", "作者", ""), "", "", emptyList(),
            0, 0, 0, 0, false, false, 0)
        assertEquals(listOf("fresh", "same", "cached"),
            mergeAuthorPageVideos(listOf(video("same"), video("cached")), listOf(video("fresh"), video("same")), more = false).map { it.id })
        assertEquals(listOf("same", "cached", "next"),
            mergeAuthorPageVideos(listOf(video("same"), video("cached")), listOf(video("next")), more = true).map { it.id })
    }
    @Test fun preloadQueueKeepsOnlyTheThreeFollowingVideosAndDropsWatchedOnes() {
        fun video(id: String, playUrl: String = "https://example/$id.mp4", images: List<String> = emptyList()) =
            Video(id, "", Author("1", "sec", "作者", ""), playUrl, "", images, 0, 0, 0, 0, false, false, 0)
        val items = listOf(video("a"), video("b"), video("c", images = listOf("cover")), video("d"), video("e"), video("f"))
        // The photo post "c" is skipped; the three following playable videos are kept in order.
        assertEquals(listOf("b", "d", "e"), preloadQueue(items, 0, emptyList()).map { it.id })
        // Unwatched videos carried over from the last launch stay behind the fresh ones.
        val existing = listOf(video("old1"), video("old2"), video("a"))
        assertEquals(listOf("b", "d", "e"), preloadQueue(items, 0, existing).map { it.id })
        // Watching "b" drops it and promotes the next video.
        assertEquals(listOf("d", "e", "f"), preloadQueue(items, 1, listOf(video("b"), video("d"), video("e"))).map { it.id })
        // Existing videos not in this feed are retained to fill the queue.
        assertEquals(listOf("e", "f", "old1"), preloadQueue(items, 3, listOf(video("old1"), video("old2"))).map { it.id })
    }
    @Test fun editsMoveMentionsAndInvalidateEditedNames() {
        val author = Author("1", "sec", "小明", "")
        val span = Mention(0, 3, author)
        assertEquals(listOf(span.copy(start = 3, end = 6)), moveMentions("@小明 hi", "😀 @小明 hi", listOf(span)))
        assertTrue(moveMentions("@小明 hi", "@小红 hi", listOf(span)).isEmpty())
        assertEquals(listOf(span), moveMentions("@小明 hi", "@小明 hello", listOf(span)))
    }
}
