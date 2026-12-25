package io.github.qingying.ui

import io.github.qingying.domain.Danmaku
import org.junit.Assert.*
import org.junit.Test

class PlaybackMenuTest {
    @Test fun edgeHoldRestoresSpeedAndPriorImmersion() {
        val options = PlaybackOptions()
        options.speed = 1.5f
        options.beginEdgeHold("pinched-video")
        options.beginEdgeHold("must-not-overwrite")
        assertEquals(2f, options.effectiveSpeed, .001f)
        assertEquals("pinched-video", options.endEdgeHold())
        assertEquals(1.5f, options.effectiveSpeed, .001f)
        assertFalse(options.holdingEdge)
        options.beginEdgeHold(null)
        assertNull(options.endEdgeHold())
    }
    @Test fun danmakuLanesDoNotOverlapAndSeekingRecomputesFromVideoTime() {
        val items = listOf(Danmaku("1", "first", 0), Danmaku("2", "second", 100), Danmaku("3", "third", 1200))
        val layout = layoutDanmaku(items, 1000f, 1, 7000, 20f) { 100f }
        assertEquals(listOf("1", "3"), layout.map { it.item.id })
        assertEquals(500f, danmakuX(layout.first(), 3500, 1000f, 7000)!!, .001f)
        assertEquals(1000f, danmakuX(layout.first(), 0, 1000f, 7000)!!, .001f)
        assertNull(danmakuX(layout.first(), 8000, 1000f, 7000))
        assertNull(danmakuX(layout.last(), 1000, 1000f, 7000))
    }
    @Test fun changingDanmakuSpeedKeepsVisibleTextInPlace() {
        val item = DanmakuPlacement(Danmaku("1", "first", 0), lane = 0, width = 100f)
        val before = danmakuX(item, 3000, 1000f, 7000)!!
        val motion = DanmakuMotion(7000, 7000).changeAt(3000, 10000)
        assertEquals(before, danmakuX(item, 3000, 1000f, motion)!!, .001f)
        assertEquals(before - 100f, danmakuX(item, 4000, 1000f, motion)!!, .001f)
    }
    @Test fun playbackEdgeDetectionIncludesBothSides() {
        assertTrue(isPlaybackEdge(10f, 1000, 56f))
        assertTrue(isPlaybackEdge(990f, 1000, 56f))
        assertFalse(isPlaybackEdge(500f, 1000, 56f))
    }
    @Test fun maximumDanmakuRowsRespectTheScreenAndAllowNoAvailableSpace() {
        assertEquals(3, danmakuLaneCount(3, 800f, 30f))
        assertEquals(2, danmakuLaneCount(8, 75f, 30f))
        assertEquals(0, danmakuLaneCount(4, -10f, 30f))
    }
    @Test fun duplicateDanmakuKeepsTheEarliestMatchingTextOnly() {
        val items = listOf(Danmaku("later", "你好", 2000), Danmaku("other", "再见", 500),
            Danmaku("first", " 你好 ", 1000))
        assertEquals(listOf("other", "first"), deduplicateDanmaku(items).map { it.id })
    }
    @Test fun deduplicateSettingControlsOverlayDuplicates() {
        val items = listOf(Danmaku("first", "你好", 1000), Danmaku("later", " 你好 ", 2000))
        assertEquals(listOf("first"), visibleDanmaku(items, deduplicate = true).map { it.id })
        assertEquals(listOf("first", "later"), visibleDanmaku(items, deduplicate = false).map { it.id })
    }
}
