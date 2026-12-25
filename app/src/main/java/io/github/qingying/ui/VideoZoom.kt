package io.github.qingying.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs

/** The media layer retains its transform after the fingers are lifted. */
internal class VideoZoomState {
    var scale by mutableFloatStateOf(1f); private set
    var offset by mutableStateOf(Offset.Zero); private set

    fun transform(zoom: Float, pan: Offset, centroid: Offset, viewport: IntSize) {
        val nextScale = (scale * zoom).coerceIn(1f, 5f)
        val ratio = nextScale / scale
        val focus = centroid - Offset(viewport.width / 2f, viewport.height / 2f)
        val nextOffset = offset * ratio + focus * (1f - ratio) + pan
        val maxX = viewport.width * (nextScale - 1f) / 2f
        val maxY = viewport.height * (nextScale - 1f) / 2f
        offset = Offset(nextOffset.x.coerceIn(-maxX, maxX), nextOffset.y.coerceIn(-maxY, maxY))
        scale = nextScale
    }

    fun reset() { scale = 1f; offset = Offset.Zero }
}

/** Leave ordinary one-finger paging alone; claim pinches and panning while magnified. */
internal fun Modifier.videoPinchZoom(state: VideoZoomState, enterImmersive: () -> Unit): Modifier =
    pointerInput(state) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var hadMultiplePointers = false
            var transforming = false
            var accumulatedZoom = 1f
            var accumulatedPan = Offset.Zero
            do {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val fingers = event.changes.count { it.pressed }
                val pan = event.calculatePan()
                if (fingers >= 2) {
                    hadMultiplePointers = true
                    val zoom = event.calculateZoom()
                    accumulatedZoom *= zoom
                    val zoomMotion = abs(1f - accumulatedZoom) * event.calculateCentroidSize(useCurrent = false)
                    val starting = !transforming && (state.scale > 1f || zoomMotion > viewConfiguration.touchSlop)
                    if (starting) { transforming = true; enterImmersive() }
                    if (transforming) {
                        state.transform(if (starting) accumulatedZoom else zoom, pan,
                            event.calculateCentroid(useCurrent = false), size)
                    }
                    event.changes.forEach { it.consume() }
                } else if (hadMultiplePointers) {
                    // Do not turn the last finger of a pinch into a page swipe or tap.
                    event.changes.forEach { it.consume() }
                } else if (state.scale > 1f && fingers > 0) {
                    accumulatedPan += pan
                    if (!transforming && accumulatedPan.getDistance() > viewConfiguration.touchSlop) transforming = true
                    if (transforming) {
                        state.transform(1f, pan, event.calculateCentroid(useCurrent = false), size)
                        event.changes.forEach { it.consume() }
                    }
                }
            } while (event.changes.any { it.pressed })
        }
    }
