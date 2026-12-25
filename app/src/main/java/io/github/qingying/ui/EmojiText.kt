package io.github.qingying.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import io.github.qingying.domain.splitEmojiText
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun EmojiText(text: String, emojis: Map<String, String>, modifier: Modifier = Modifier, color: Color = MiuixTheme.colorScheme.onSurface) {
    val parts = remember(text, emojis) { splitEmojiText(text, emojis.keys) }
    val annotated = remember(parts) { buildAnnotatedString {
        parts.forEach { if (it.emoji) appendInlineContent(it.text, it.text) else append(it.text) }
    } }
    val inline = remember(parts, emojis) {
        parts.filter { it.emoji }.associate { part -> part.text to InlineTextContent(
            Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter),
        ) {
            var failed by remember(emojis[part.text]) { mutableStateOf(false) }
            if (failed) top.yukonga.miuix.kmp.basic.Text(part.text, style = MiuixTheme.textStyles.footnote2)
            else AsyncImage(emojis[part.text], part.text, Modifier.fillMaxSize(), onError = { failed = true })
        } }
    }
    BasicText(annotated, modifier, style = MiuixTheme.textStyles.body1.copy(color = color), inlineContent = inline)
}
