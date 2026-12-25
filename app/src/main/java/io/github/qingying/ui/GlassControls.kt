package io.github.qingying.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.*
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI
import kotlin.math.sin

@Composable
internal fun GlassActionRow(title: String, summary: String? = null,
    startAction: (@Composable () -> Unit)? = null, endActions: (@Composable () -> Unit)? = null,
    onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth(), insideMargin = PaddingValues(20.dp), colors = GlassCardDefaults.colors(Color.Transparent), showIndication = true, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            startAction?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, style = MiuixTheme.textStyles.main)
                summary?.let { Text(it, Modifier.padding(top = 4.dp), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
            }
            endActions?.invoke()
            Text("›", style = MiuixTheme.textStyles.title2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        }
    }
}

@Composable
internal fun GlassToggleRow(checked: Boolean, onCheckedChange: (Boolean) -> Unit, title: String,
    summary: String? = null, startAction: (@Composable () -> Unit)? = null, enabled: Boolean = true) {
    GlassCard(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .4f)
        .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        insideMargin = PaddingValues(20.dp), colors = GlassCardDefaults.colors(Color.Transparent)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            startAction?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, style = MiuixTheme.textStyles.main)
                summary?.let { Text(it, Modifier.padding(top = 4.dp), style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary) }
            }
            val thumb by animateDpAsState(if (checked) 23.dp else 3.dp, label = "开关")
            val track = if (checked) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface.copy(alpha = .14f)
            Box(Modifier.size(width = 54.dp, height = 34.dp), contentAlignment = Alignment.CenterStart) {
                GlassCard(Modifier.fillMaxSize(), cornerRadius = 17.dp, insideMargin = PaddingValues(0.dp),
                    colors = GlassCardDefaults.colors(track)) {}
                GlassCard(Modifier.offset(x = thumb).size(28.dp), cornerRadius = 14.dp, insideMargin = PaddingValues(0.dp),
                    colors = GlassCardDefaults.colors(Color.White)) {}
            }
        }
    }
}

/** RC6 has no Glass Slider. Its track and thumb use official GlassCard surfaces. */
@Composable
internal fun GlassSeekBar(value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f, onValueChangeFinished: () -> Unit = {},
    height: Dp = 4.dp, color: Color = MiuixTheme.colorScheme.primary) {
    val change by rememberUpdatedState(onValueChange)
    val finish by rememberUpdatedState(onValueChangeFinished)
    val span = valueRange.endInclusive - valueRange.start
    val fraction = if (span > 0f) ((value - valueRange.start) / span).coerceIn(0f, 1f) else 0f
    BoxWithConstraints(modifier.heightIn(min = 40.dp).semantics {
        progressBarRangeInfo = ProgressBarRangeInfo(value.coerceIn(valueRange), valueRange)
        setProgress { requested -> change(requested.coerceIn(valueRange)); finish(); true }
    }.pointerInput(valueRange) {
        awaitEachGesture {
            val down = awaitFirstDown()
            fun update(x: Float) {
                val ratio = (x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                change(valueRange.start + ratio * span)
            }
            down.consume()
            update(down.position.x)
            try { drag(down.id) { event -> event.consume(); update(event.position.x) } }
            finally { finish() }
        }
    }) {
        GlassCard(Modifier.fillMaxWidth().height(height).align(Alignment.Center), cornerRadius = height / 2,
            insideMargin = PaddingValues(0.dp), colors = GlassCardDefaults.colors(color.copy(alpha = .22f))) {}
        if (fraction > 0f) GlassCard(Modifier.fillMaxWidth(fraction).height(height).align(Alignment.CenterStart),
            cornerRadius = height / 2, insideMargin = PaddingValues(0.dp), colors = GlassCardDefaults.colors(color)) {}
        GlassCard(Modifier.align(Alignment.CenterStart).offset(x = (maxWidth - 8.dp).coerceAtLeast(0.dp) * fraction).size(8.dp),
            cornerRadius = 4.dp, insideMargin = PaddingValues(0.dp), colors = GlassCardDefaults.colors(color)) {}
    }
}

@Composable
internal fun GlassLoadingIndicator(modifier: Modifier = Modifier.size(36.dp)) {
    val animation = rememberInfiniteTransition(label = "加载")
    val phase by animation.animateFloat(0f, 1f,
        infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart), label = "加载节奏")
    Row(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate },
        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        repeat(3) { index ->
            val opacity = (.3 + .7 * (sin(phase * 2 * PI - index * 2 * PI / 3) + 1) / 2).toFloat()
            GlassCard(Modifier.size(7.dp).alpha(opacity), cornerRadius = 3.5.dp,
                insideMargin = PaddingValues(0.dp), colors = GlassCardDefaults.colors(MiuixTheme.colorScheme.primary)) {}
        }
    }
}

@Composable
internal fun GlassLoadingBar(progress: (() -> Float)? = null, modifier: Modifier = Modifier) {
    val animation = rememberInfiniteTransition(label = "加载进度")
    val position by animation.animateFloat(0f, 1f,
        infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Reverse), label = "加载位置")
    val fraction = progress?.invoke()?.coerceIn(0f, 1f)
    BoxWithConstraints(modifier.height(5.dp).semantics {
        progressBarRangeInfo = fraction?.let { ProgressBarRangeInfo(it, 0f..1f) } ?: ProgressBarRangeInfo.Indeterminate
    }) {
        GlassCard(Modifier.fillMaxSize(), cornerRadius = 2.5.dp, insideMargin = PaddingValues(0.dp)) {}
        val width = fraction ?: .28f
        if (width > 0f) GlassCard(Modifier.offset(x = if (fraction == null) maxWidth * .72f * position else 0.dp)
            .fillMaxWidth(width).fillMaxHeight(), cornerRadius = 2.5.dp, insideMargin = PaddingValues(0.dp),
            colors = GlassCardDefaults.colors(MiuixTheme.colorScheme.primary)) {}
    }
}
