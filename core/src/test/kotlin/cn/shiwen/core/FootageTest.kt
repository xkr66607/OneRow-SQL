package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class FootageTest {
    @Test
    fun translatedHitsUseShiftButNotesKeepTheirMediaPosition() {
        val cue = CaptionLine(SectionTime(0, 2000), "原名").correct("人名", "Qu Li")
        val memo = Bookmark(SectionTime(4000, 5600), SegmentDraft(note = "Qu Li 的展示"), "")
        val file =
            Footage(
                "课",
                "local",
                "x",
                9000,
                1024,
                cues = listOf(cue),
                notes = listOf(memo),
                shift = 500,
            )
        val hits = file.findFilmHits("Qu li")
        assertEquals(listOf(500L, 4000L), hits.map { it.span.start })
        assertEquals(4000L, file.jumpToHit(hits.last()).position)
        assertEquals("片段笔记", file.copy(shift = -2500).findFilmHits("qu li").single().kind)
    }

    @Test
    fun repeatedBilingualTrackKeepsOnlyUnambiguousLinks() {
        val start = SectionTime(800, 3000)
        val c = CaptionLine(start, "校对前").correct("图书馆扩建", "Our library has expanded.")
        val raw = Footage("课", "local", "x", 9000, 1024, cues = listOf(c)).bindVoice(0, c, "p")
        val rows = Footage.parse(raw.vtt(), raw.duration).first
        val same = raw.reviewCaptions(rows)
        assertEquals(1, same.kept)
        assertTrue(same.cues.single().checked)
        assertEquals(c.translation, same.cues.single().translation)
        assertEquals("p", same.cues.single().shadow?.project)
        val renamed = raw.reviewCaptions(rows.map { it.copy(text = "校对后") })
        assertEquals(1, renamed.pending)
        assertTrue(renamed.cues.single().outdated)
        assertFalse(renamed.cues.single().checked)
        val moved = raw.reviewCaptions(rows.map { it.copy(range = SectionTime(900, 3100)) })
        assertEquals(1, moved.pending)
        assertTrue(moved.cues.single().outdated)
        val duplicate = raw.reviewCaptions(rows + rows)
        assertEquals(1, duplicate.detached)
        assertTrue(duplicate.cues.none { it.shadow != null })
        val other = rows.map {
            it.copy(
                text = "无关句子",
                range = SectionTime(3500, 5000),
                shadow = ShadowLink("injected", start),
            )
        }
        assertNull(raw.reviewCaptions(other).cues.single().shadow)
    }

    @Test
    fun captionCorrectionAndShiftInvalidateVoiceWithoutCopyingTheSource() {
        val span = SectionTime(800, 3000)
        val c = CaptionLine(span, "校对前")
        val raw = Footage("课", "local", "x", 9000, 1024, cues = listOf(c))
        assertTrue(runCatching { raw.bindVoice(0, c, "a") }.isFailure)
        val fixed = c.correct("图书馆有变", "The library changed.")
        val v = raw.copy(cues = listOf(fixed)).bindVoice(0, fixed, "a")
        assertTrue(v.vtt().contains("图书馆有变\nThe library changed."))
        assertFalse(v.cues.single().outdated)
        val changed = v.cues.single().correct("变化", fixed.translation)
        assertTrue(changed.outdated)
        val shifted = v.copy(shift = 500)
        assertTrue(shifted.timeline().single().second.outdated)
        assertTrue(runCatching { shifted.bindVoice(0, fixed, "a") }.isFailure)
        val renewed = shifted.bindVoice(0, shifted.timeline().single().second, "a")
        assertEquals(1300L, renewed.position)
        assertFalse(renewed.timeline().single().second.outdated)
    }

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
