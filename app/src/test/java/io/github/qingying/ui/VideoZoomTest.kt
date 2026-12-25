package io.github.qingying.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import io.github.qingying.presentation.Appearance
import org.junit.Assert.*
import org.junit.Test

class VideoZoomTest {
    @Test fun zoomAndPanRemainUntilExplicitReset() {
        val zoom = VideoZoomState()
        val viewport = IntSize(1000, 800)
        zoom.transform(2f, Offset.Zero, Offset(500f, 400f), viewport)
        zoom.transform(1f, Offset(120f, -80f), Offset(500f, 400f), viewport)
        assertEquals(2f, zoom.scale, .001f)
        assertEquals(Offset(120f, -80f), zoom.offset)
        zoom.reset()
        assertEquals(1f, zoom.scale, .001f)
        assertEquals(0f, zoom.offset.x, .001f)
        assertEquals(0f, zoom.offset.y, .001f)
    }

    @Test fun pinchKeepsItsFocalPointAndCannotPanPastTheMediaLayer() {
        val zoom = VideoZoomState()
        val viewport = IntSize(1000, 800)
        zoom.transform(2f, Offset.Zero, Offset(600f, 300f), viewport)
        assertEquals(Offset(-100f, 100f), zoom.offset)
        zoom.transform(1f, Offset(10000f, -10000f), Offset(500f, 400f), viewport)
        assertEquals(Offset(500f, -400f), zoom.offset)
        zoom.transform(.1f, Offset.Zero, Offset(500f, 400f), viewport)
        assertEquals(1f, zoom.scale, .001f)
        assertEquals(0f, zoom.offset.x, .001f)
        assertEquals(0f, zoom.offset.y, .001f)
    }

    @Test fun immersiveDefaultsHideOverlaysAndKeepTheProgressBar() {
        val appearance = Appearance()
        assertTrue(appearance.hideBottomBar && appearance.hideSideBar && appearance.hideCaption && appearance.hideTopBar)
        assertFalse(appearance.hideProgress)
    }
}
