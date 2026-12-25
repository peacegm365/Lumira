package io.github.qingying.ui

import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.OutputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.qingying.R
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.basic.ButtonColors
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.NoContent
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Search
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.symbol.Symbol
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.ui.node.DelegatableNode

/** Removes the default ripple / pressed overlay from clickables that do not opt out individually. */
internal object NoIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {}
    override fun equals(other: Any?): Boolean = other === this
    override fun hashCode(): Int = System.identityHashCode(this)
}

@Composable
internal fun ActionIcon(symbol: VariableSymbol, label: String, color: Color = MiuixTheme.colorScheme.onSurface,
    enabled: Boolean = true, action: () -> Unit) {
    GlassIconButton(onClick = { if (enabled) action() }, modifier = Modifier.size(48.dp)) {
        Symbol(symbol, label, Modifier.size(24.dp), tint = color.copy(alpha = if (enabled) 1f else .3f))
    }
}

@Composable
internal fun PlainActionIcon(symbol: VariableSymbol, label: String, color: Color = MiuixTheme.colorScheme.onSurface, action: () -> Unit) {
    Box(Modifier.size(48.dp).clickable(onClickLabel = label, onClick = action), contentAlignment = Alignment.Center) {
        Symbol(symbol, label, Modifier.size(24.dp), tint = color)
    }
}

@Composable
internal fun GlassActionIcon(symbol: VariableSymbol, label: String, action: () -> Unit) {
    GlassIconButton(onClick = action) {
        Symbol(symbol, label, Modifier.size(28.dp), tint = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun BrandMark(modifier: Modifier = Modifier.size(72.dp)) {
    Image(painterResource(R.drawable.app_mark), "流映", modifier)
}

@Composable
internal fun FullScreenPanel(
    title: String,
    close: () -> Unit,
    video: Boolean = false,
    captureContent: Boolean = true,
    showTopBar: Boolean = true,
    backdrop: LayerBackdrop = rememberLayerBackdrop(backgroundColor = if (video) VideoBackground else MiuixTheme.colorScheme.surface),
    bottomContent: @Composable (Backdrop) -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val scroll = MiuixScrollBehavior()
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = if (video) VideoBackground else MiuixTheme.colorScheme.surface,
        topBar = {
            if (showTopBar) GlassTopAppBar(
                title = title,
                expandable = !video && captureContent,
                scrollBehavior = scroll,
                isContentScrolled = scroll.state.collapsedFraction * 3f >= 1f,
                progressiveBlur = true,
                backdrop = backdrop,
                navigationIcon = { GlassActionIcon(MiuixIcons.Symbol.Back, "返回", close) },
                bottomContent = { bottomContent(backdrop) },
            )
        },
    ) { padding ->
        // Draw the full panel behind the IME; apply avoidance only after recording and painting its surface.
        Box(Modifier.fillMaxSize().then(if (captureContent) Modifier.nestedScroll(scroll.nestedScrollConnection) else Modifier).then(if (captureContent) Modifier.layerBackdrop(backdrop) else Modifier)
            .background(if (video) VideoBackground else MiuixTheme.colorScheme.surface).imePadding()) { content(padding) }
    }
}

@Composable
internal fun PageHeader(
    title: String,
    backdrop: Backdrop,
    refresh: (() -> Unit)? = null,
    scroll: ScrollBehavior? = null,
    bottomContent: @Composable () -> Unit = {},
) {
    val behavior = scroll ?: MiuixScrollBehavior()
    GlassTopAppBar(
        title = title, expandable = true, scrollBehavior = behavior,
        isContentScrolled = behavior.state.collapsedFraction * 3f >= 1f, progressiveBlur = true, backdrop = backdrop,
        actions = { refresh?.let { GlassActionIcon(MiuixIcons.Symbol.Refresh, "刷新", it) } },
        bottomContent = bottomContent,
    )
}

@Composable
internal fun StatusPanel(message: String, retry: (() -> Unit)? = null, onDark: Boolean = false,
    loading: Boolean = false, icon: VariableSymbol = MiuixIcons.Symbol.NoContent, modifier: Modifier = Modifier.fillMaxSize()) {
    val colors = MiuixTheme.colorScheme
    Column(modifier.padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        if (loading) GlassLoadingIndicator(Modifier.size(36.dp))
        else Symbol(icon, null, Modifier.size(60.dp), tint = if (onDark) Color.White.copy(alpha = .6f) else colors.onSurfaceVariantSummary)
        Spacer(Modifier.height(20.dp))
        Text(if (loading) "正在加载" else if (retry != null) "暂时无法加载" else "期待更多精彩",
            style = MiuixTheme.textStyles.title3, color = if (onDark) Color.White else colors.onSurface)
        Spacer(Modifier.height(10.dp))
        Text(message, style = MiuixTheme.textStyles.body2, textAlign = TextAlign.Center, maxLines = 6, overflow = TextOverflow.Ellipsis,
            color = if (onDark) Color.White.copy(alpha = .65f) else colors.onSurfaceVariantSummary)
        retry?.let {
            Spacer(Modifier.height(24.dp))
            GlassButton("重新加载", it, colors = GlassDialogButtonDefaults.buttonColors(GlassDialogButtonRole.Primary))
        }
    }
}

@Composable
internal fun InputLine(state: TextFieldState, placeholder: String, modifier: Modifier = Modifier,
    send: (() -> Unit)? = null, singleLine: Boolean = true, secret: Boolean = false,
    search: Boolean = false, maxLength: Int = Int.MAX_VALUE, trailingIcon: (@Composable () -> Unit)? = null) {
    GlassTextField(
        state = state,
        modifier = modifier,
        label = placeholder,
        useLabelAsPlaceholder = true,
        inputTransformation = InputTransformation.maxLength(maxLength),
        lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
            imeAction = when { search -> ImeAction.Search; send != null -> ImeAction.Send; else -> ImeAction.Default },
        ),
        onKeyboardAction = if (send != null) { { send() } } else null,
        trailingIcon = trailingIcon,
        leadingIcon = if (search) { { Symbol(MiuixIcons.Symbol.Search, null, tint = MiuixTheme.colorScheme.onSurfaceVariantSummary) } } else null,
        outputTransformation = if (secret) OutputTransformation { replace(0, length, "•".repeat(length)) } else null,
    )
}

@Composable
internal fun GlassButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, colors: ButtonColors = GlassDialogButtonDefaults.buttonColors()) {
    GlassDialogButton(onClick = onClick, modifier = modifier, enabled = enabled, colors = colors,
        pressedColor = Color.Transparent) { Text(text) }
}
