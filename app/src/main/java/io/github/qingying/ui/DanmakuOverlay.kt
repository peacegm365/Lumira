package io.github.qingying.ui

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.sp
import androidx.media3.exoplayer.ExoPlayer
import io.github.qingying.domain.Danmaku
import java.util.Locale
import kotlinx.coroutines.isActive

internal const val DANMAKU_SEGMENT_MS = 30_000L
internal data class DanmakuPlacement(val item: Danmaku, val lane: Int, val width: Float)

internal fun mergeDanmaku(items: List<Danmaku>): List<Danmaku> = items.sortedBy { it.timeMs }.distinctBy { it.id }

/** Keep only the earliest timed instance of each message for the on-video overlay. */
internal fun deduplicateDanmaku(items: List<Danmaku>): List<Danmaku> =
    mergeDanmaku(items).distinctBy { it.text.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT) }

internal fun visibleDanmaku(items: List<Danmaku>, deduplicate: Boolean): List<Danmaku> =
    if (deduplicate) deduplicateDanmaku(items) else mergeDanmaku(items)

/** A speed change is a boundary in the danmaku motion timeline, not a new start time. */
internal data class DanmakuSpeedTransition(val positionMs: Long, val travelMs: Long)
internal data class DanmakuMotion(
    val initialTravelMs: Long,
    val currentTravelMs: Long,
    val transitions: List<DanmakuSpeedTransition> = emptyList(),
) {
    fun changeAt(positionMs: Long, travelMs: Long): DanmakuMotion {
        val next = travelMs.coerceAtLeast(1L)
        if (next == currentTravelMs) return this
        return copy(currentTravelMs = next,
            transitions = transitions + DanmakuSpeedTransition(positionMs.coerceAtLeast(0L), next))
    }
}

/** Every lane has one pixel speed, so later text cannot catch the text in front of it. */
internal fun layoutDanmaku(items: List<Danmaku>, viewportWidth: Float, lanes: Int, travelMs: Long,
    gap: Float, measure: (String) -> Float): List<DanmakuPlacement> {
    if (viewportWidth <= 0 || lanes <= 0) return emptyList()
    val available = DoubleArray(lanes) { Double.NEGATIVE_INFINITY }
    return items.sortedBy { it.timeMs }.mapNotNull { item ->
        val lane = available.indexOfFirst { it <= item.timeMs }
        if (lane < 0) null else {
            val width = measure(item.text)
            available[lane] = item.timeMs + (width + gap) * travelMs / viewportWidth.toDouble()
            DanmakuPlacement(item, lane, width)
        }
    }
}

private fun danmakuTravelRatio(itemTimeMs: Long, positionMs: Long, motion: DanmakuMotion): Double {
    if (positionMs <= itemTimeMs) return 0.0
    var cursor = itemTimeMs
    var travel = motion.initialTravelMs.coerceAtLeast(1L)
    var ratio = 0.0
    for (transition in motion.transitions.sortedBy { it.positionMs }) {
        val boundary = transition.positionMs
        if (boundary <= itemTimeMs) {
            travel = transition.travelMs.coerceAtLeast(1L)
            continue
        }
        if (boundary >= positionMs) break
        ratio += (boundary - cursor).coerceAtLeast(0L).toDouble() / travel
        cursor = boundary
        travel = transition.travelMs.coerceAtLeast(1L)
    }
    return ratio + (positionMs - cursor).coerceAtLeast(0L).toDouble() / travel
}

internal fun danmakuX(item: DanmakuPlacement, positionMs: Long, viewportWidth: Float, travelMs: Long): Float? =
    danmakuX(item, positionMs, viewportWidth, DanmakuMotion(travelMs.coerceAtLeast(1L), travelMs.coerceAtLeast(1L)))

/** Calculate position from piecewise motion so changing speed keeps visible text in place. */
internal fun danmakuX(item: DanmakuPlacement, positionMs: Long, viewportWidth: Float, motion: DanmakuMotion): Float? {
    if (positionMs < item.item.timeMs) return null
    val ratio = danmakuTravelRatio(item.item.timeMs, positionMs, motion)
    val x = viewportWidth - viewportWidth * ratio.toFloat()
    return x.takeIf { it + item.width >= 0 }
}

internal fun danmakuLaneCount(maxRows: Int, availableHeight: Float, lineHeight: Float): Int =
    if (lineHeight <= 0f) 0 else minOf(maxRows.coerceAtLeast(0), (availableHeight / lineHeight).toInt().coerceAtLeast(0))

@Composable
internal fun DanmakuOverlay(items: List<Danmaku>, player: ExoPlayer, active: Boolean,
    settings: DanmakuSettings, topPadding: Dp, timelineKey: Any = Unit) {
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    val position = remember(player) { mutableLongStateOf(0L) }
    var motion by remember(player, timelineKey) {
        mutableStateOf(DanmakuMotion(settings.travelMs.coerceAtLeast(1L), settings.travelMs.coerceAtLeast(1L)))
    }
    val layoutTravelMs = remember(player, timelineKey) { settings.travelMs.coerceAtLeast(1L) }
    LaunchedEffect(player, active) {
        while (active && isActive) withFrameNanos { position.longValue = player.currentPosition.coerceAtLeast(0) }
    }
    LaunchedEffect(settings.travelMs) {
        val desired = settings.travelMs.coerceAtLeast(1L)
        if (desired != motion.currentTravelMs) motion = motion.changeAt(position.longValue, desired)
    }
    val density = LocalDensity.current
    val fontSize = with(density) { settings.fontSize.sp.toPx() }
    val top = with(density) { topPadding.toPx() }
    val lineHeight = fontSize * 1.5f
    val lanes = danmakuLaneCount(settings.maxRows, viewport.height - top, lineHeight)
    val paint = remember(fontSize) { Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE; textSize = fontSize
        setShadowLayer(3f, 0f, 1f, android.graphics.Color.BLACK)
    } }
    val placements = remember(items, viewport.width, lanes, layoutTravelMs, settings.deduplicate, paint) {
        val visibleItems = visibleDanmaku(items, settings.deduplicate)
        layoutDanmaku(visibleItems, viewport.width.toFloat(), lanes, layoutTravelMs, fontSize, paint::measureText)
    }
    val opacity = settings.opacity
    Canvas(Modifier.fillMaxSize().clipToBounds().onSizeChanged { viewport = it }) {
        paint.alpha = (opacity * 255).toInt()
        val now = position.longValue
        placements.forEach { item ->
            danmakuX(item, now, size.width, motion)?.let { x ->
                drawContext.canvas.nativeCanvas.drawText(item.item.text, x, top + (item.lane + 1) * lineHeight, paint)
            }
        }
    }
}
