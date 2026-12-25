package io.github.qingying.presentation

import android.content.SharedPreferences
import java.util.Locale

enum class BlockTarget(val title: String) { COMMON("通用屏蔽词"), DANMAKU("弹幕屏蔽词"), VIDEO("视频文案屏蔽词"), COMMENT("评论屏蔽词") }

data class BlockedWords(val common: List<String> = emptyList(), val danmaku: List<String> = emptyList(),
    val video: List<String> = emptyList(), val comment: List<String> = emptyList()) {
    fun words(target: BlockTarget): List<String> = when (target) {
        BlockTarget.COMMON -> common; BlockTarget.DANMAKU -> danmaku; BlockTarget.VIDEO -> video; BlockTarget.COMMENT -> comment
    }
    fun withWords(target: BlockTarget, text: String): BlockedWords {
        val words = parse(text)
        return when (target) {
            BlockTarget.COMMON -> copy(common = words); BlockTarget.DANMAKU -> copy(danmaku = words)
            BlockTarget.VIDEO -> copy(video = words); BlockTarget.COMMENT -> copy(comment = words)
        }
    }
    fun withAddedWord(target: BlockTarget, word: String): BlockedWords {
        val newWord = parse(word).singleOrNull() ?: return this
        if (words(target).any { it.equals(newWord, ignoreCase = true) }) return this
        return withWords(target, (words(target) + newWord).joinToString("\n"))
    }
    fun withRemovedWord(target: BlockTarget, word: String): BlockedWords =
        withWords(target, words(target).filterNot { it.equals(word, ignoreCase = true) }.joinToString("\n"))
    fun blocks(text: String, target: BlockTarget): Boolean = (common + if (target == BlockTarget.COMMON) emptyList() else words(target))
        .any { text.contains(it, ignoreCase = true) }
    fun save(preferences: SharedPreferences) {
        val editor = preferences.edit()
        BlockTarget.entries.forEach { editor.putString("blocked_${it.name}", words(it).joinToString("\n")) }
        editor.apply()
    }
    companion object {
        fun parse(text: String): List<String> = text.lineSequence().map(String::trim).filter(String::isNotBlank)
            .distinctBy { it.lowercase(Locale.ROOT) }.toList()
        fun load(preferences: SharedPreferences): BlockedWords = BlockTarget.entries.fold(BlockedWords()) { result, target ->
            result.withWords(target, preferences.getString("blocked_${target.name}", "").orEmpty())
        }
    }
}
