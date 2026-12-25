package io.github.qingying.domain

data class EmojiPart(val text: String, val emoji: Boolean)

private val emojiToken = Regex("\\[[^\\[\\]\\r\\n]{1,32}]")

fun splitEmojiText(text: String, names: Set<String>): List<EmojiPart> = buildList {
    var start = 0
    for (match in emojiToken.findAll(text)) {
        if (match.value !in names) continue
        if (match.range.first > start) add(EmojiPart(text.substring(start, match.range.first), false))
        add(EmojiPart(match.value, true))
        start = match.range.last + 1
    }
    if (start < text.length) add(EmojiPart(text.substring(start), false))
}
