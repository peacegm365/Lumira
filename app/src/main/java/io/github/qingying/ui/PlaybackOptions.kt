package io.github.qingying.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.qingying.data.VideoDecoderMode

/** Edge hold starts well before the platform's ~500 ms long-press timeout. */
internal const val EdgeHoldDelayMs = 180L

internal class PlaybackOptions {
    var speed by mutableFloatStateOf(1f)
    var decoderMode by mutableStateOf(VideoDecoderMode.SMART)
    var holdingEdge by mutableStateOf(false); private set
    private var previousImmersion: String? = null
    val effectiveSpeed: Float get() = if (holdingEdge) 2f else speed
    fun beginEdgeHold(immersion: String?) {
        if (holdingEdge) return
        previousImmersion = immersion
        holdingEdge = true
    }
    fun endEdgeHold(): String? {
        holdingEdge = false
        return previousImmersion.also { previousImmersion = null }
    }
}

internal fun isPlaybackEdge(x: Float, width: Int, edgeWidth: Float): Boolean =
    x <= edgeWidth || x >= width - edgeWidth

internal class DanmakuSettings {
    var enabled by mutableStateOf(false)
    var deduplicate by mutableStateOf(true)
    var opacity by mutableFloatStateOf(.8f)
    var fontSize by mutableFloatStateOf(18f)
    var maxRows by androidx.compose.runtime.mutableIntStateOf(4)
    var travelMs by mutableStateOf(7000L)
}
