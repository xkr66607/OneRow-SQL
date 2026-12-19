package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class FootageTest {
    @Test
    fun fullExamples() {
        val file =
            Footage(
                "Session",
                "local",
                "a",
                45 * 60000,
                1024,
                cues =
                    listOf(
                        CaptionLine(SectionTime(500, 9200), "第一节"),
                        CaptionLine(SectionTime(420000, 425000), "例题 前提"),
                        CaptionLine(SectionTime(900000, 901000), "定理一"),
                        CaptionLine(SectionTime(1980000, 2000000), "例题 回顾"),
                    ),
            )
        val rows = file.chapters()
        assertEquals(listOf("讲解", "例题", "推导", "例题"), rows.map { it.kind })
        assertEquals(listOf(1), Footage.select(rows, "例题", 600000))
        assertEquals(emptyList<Int>(), Footage.select(rows, "例题", 420000))
        assertEquals(file.duration, rows.sumOf { it.span.length })
    }

    @Test
    fun subtitleRoundTripPreservesLiteralsAndCropping() {
        val first = CaptionLine(SectionTime(100, 3000), "<b> &lt;  3 > 2 & 第一节")
        val seconds = CaptionLine(SectionTime(6800, 7400), "片外")
        val f = Footage("手记", "local", "b", 8000, 1024, cues = listOf(first, seconds), shift = 1300)
        val again =
            Footage.parse(
                "\uFEFF" +
                    f.vtt().replace("\n", "\r\n") +
                    "\n\n1\n00:00:07.100 --> 00:00:06.100\n坏行\n",
                8000,
            )
        assertEquals(listOf(first.copy(range = SectionTime(1400, 4300))), again.first)
        assertEquals(1, again.second)
        assertEquals(2, f.copy(shift = 0).timeline().size)
        assertEquals("01:00:00.501", Footage.time(3600501, true))
        assertNull(Footage.parseTime("00:60:00"))
        assertTrue(runCatching { Footage.parse("x", 8000) }.isFailure)
    }

    @Test
    fun quizPreservesMistakesAndSnapshots() {
        val clip =
            Bookmark(SectionTime(500, 750), SegmentDraft(question = "填一个数", answer = "8"), "3 + 5")
        val checked = clip.mark("7").mark(" ８ ")
        assertTrue(clip.tries.isEmpty())
        assertEquals("7", checked.tries.first().reply)
        assertEquals(listOf(false, true), checked.tries.map { it.right })
        assertFalse(checked.mark("八").tries.last().right)
    }

    @Test
    fun readEachPageExactlyOnce() {
        val f = Footage("共享课堂", "local", "c", 8000, 1024)
        val rows = listOf(CaptionLine(SectionTime(2000, 6000), "原标题"))
        val pages = mutableMapOf("film/" + f.id + "/cue/0" to codec.encodeToString(rows))
        val index = MovieIndex(f, 1, 0, 0, 0)
        assertEquals(rows, index.restore(pages).cues)
        assertTrue(pages.isEmpty())
        assertTrue(runCatching { index.restore(pages) }.isFailure)
    }
}
