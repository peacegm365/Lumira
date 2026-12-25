package io.github.qingying.presentation

import org.junit.Assert.*
import org.junit.Test

class BlockedWordsTest {
    @Test fun commonWordsApplyAcrossTargetsAndCategoryWordsStayInTheirCategory() {
        val words = BlockedWords().withWords(BlockTarget.COMMON, "广告").withWords(BlockTarget.DANMAKU, "spoiler")
            .withWords(BlockTarget.VIDEO, "剧透").withWords(BlockTarget.COMMENT, "引战")
        for (target in listOf(BlockTarget.DANMAKU, BlockTarget.VIDEO, BlockTarget.COMMENT)) assertTrue(words.blocks("一段广告", target))
        assertTrue(words.blocks("SPOILER here", BlockTarget.DANMAKU))
        assertFalse(words.blocks("spoiler here", BlockTarget.VIDEO))
        assertTrue(words.blocks("有剧透", BlockTarget.VIDEO))
        assertFalse(words.blocks("有剧透", BlockTarget.COMMENT))
        assertTrue(words.blocks("引战内容", BlockTarget.COMMENT))
    }
    @Test fun editorsTrimEmptyLinesAndRoundTripWithoutAddingLiteralEscapeCharacters() {
        val words = BlockedWords().withWords(BlockTarget.COMMENT, "  Foo \n\nfoo\n  测试  \n")
        assertEquals(listOf("Foo", "测试"), words.comment)
        assertEquals(words, BlockedWords().withWords(BlockTarget.COMMENT, words.comment.joinToString("\n")))
    }
    @Test fun clearingWordsMakesPreviouslyHiddenContentVisibleWithoutDestroyingIt() {
        val captions = listOf("今天的日常", "含剧透的视频")
        val blocked = BlockedWords().withWords(BlockTarget.VIDEO, "剧透")
        assertEquals(listOf("今天的日常"), captions.filterNot { blocked.blocks(it, BlockTarget.VIDEO) })
        val cleared = blocked.withWords(BlockTarget.VIDEO, "")
        assertEquals(captions, captions.filterNot { cleared.blocks(it, BlockTarget.VIDEO) })
        assertFalse(cleared.blocks("任意内容", BlockTarget.DANMAKU))
    }
    @Test fun wordsCanBeAddedAndRemovedOneAtATimeWithoutDuplicates() {
        val words = BlockedWords().withAddedWord(BlockTarget.COMMON, "广告")
            .withAddedWord(BlockTarget.COMMON, "广告").withAddedWord(BlockTarget.COMMON, "剧透")
        assertEquals(listOf("广告", "剧透"), words.common)
        assertEquals(listOf("广告"), words.withRemovedWord(BlockTarget.COMMON, "剧透").common)
        assertEquals(words, words.withAddedWord(BlockTarget.COMMON, "  "))
    }
}
