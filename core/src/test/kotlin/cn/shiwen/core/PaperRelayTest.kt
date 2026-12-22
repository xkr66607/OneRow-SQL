package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class PaperRelayTest {
    private val form = RelayForm("  幂级数\n先求半径。 ", "边界怎么算？", " 微积分 ", "14")
    private val e = PaperRelay.prepare(Shelf(), form)
    private val shelf = Shelf(items = listOf(e))
    private val chapter = ReviewChapter("calc1", "幂级数", "定义", e.source, "例题", "常见错误", emptyList())
    private val subjects =
        listOf(Subject("calc", "数学", "", "", emptyList(), emptyList(), listOf(chapter)))
    private val book =
        Volume(
            "私人课件",
            "数学",
            listOf(Edition.sections("第一页。\u000c不同例子。\n" + e.source, PaperMeta("一版", offset = 12))),
        )

    @Test
    fun confirmedShortTextOnly() {
        assertEquals("幂级数 先求半径。", e.source)
        assertEquals(Anchor(fileLabel = "纸面接力 · 第 14 页"), e.anchor)
        assertEquals("微积分", e.course)
        assertTrue(PaperRelay.allowed(e))
        assertTrue(e.plans.isEmpty() && e.attempts.isEmpty() && e.note.isEmpty())
        assertSame(e, PaperRelay.prepare(shelf, form.copy(quote = e.source)))
        for (f in
            listOf(
                form.copy(quote = " "),
                form.copy(quote = "文".repeat(281)),
                form.copy(question = "疑".repeat(161)),
                form.copy(course = "1".repeat(37)),
                form.copy(page = "0"),
                form.copy(page = "1.5"),
                form.copy(page = "100000"),
                form.copy(quote = "另一句"),
            )) {
            assertTrue(runCatching { PaperRelay.prepare(shelf, f) }.isFailure)
        }
        assertEquals("x²", PaperRelay.review(form.copy(quote = "x²")).quote)
    }

    @Test
    fun restrictedCannotRestartAndCorrectionDoesNotFork() {
        for (other in
            listOf(
                e.copy(protected = true),
                e.copy(hidden = true),
                e.copy(blockedBy = setOf("x")),
                e.copy(anchor = e.anchor.copy(image = "restricted")),
                e.copy(upstream = listOf("other")),
                e.copy(reviewSource = true),
            )) {
            val s = Shelf(items = listOf(other))
            assertFalse(PaperRelay.allowed(other))
            assertTrue(runCatching { PaperRelay.prepare(s, form) }.isFailure)
            assertTrue(PaperRelay.search(s, other, subjects, "幂级数").isEmpty())
        }
        val started = e.copy(note = "先看半径")
        val updated = PaperRelay.revise(Shelf(items = listOf(started)), started, "逐个代入", "15")
        assertEquals(e.id, updated.id)
        assertEquals(2, updated.version)
        assertEquals(started.note, updated.note)
        assertEquals(15, PaperRelay.page(updated))
        assertTrue(
            runCatching { PaperRelay.revise(shelf.copy(items = listOf(updated)), e, "旧页", "15") }
                .isFailure,
        )
        assertFalse(PaperRelay.canRevise(shelf, e.copy(answer = "已经核对")))
        assertFalse(
            PaperRelay.canRevise(
                shelf.copy(items = listOf(e, Entry(question = "其他", upstream = listOf(e.id)))),
                e,
            ),
        )
        val duplicate = PaperRelay.prepare(shelf, form.copy(page = "16"))
        assertTrue(
            runCatching {
                PaperRelay.revise(shelf.copy(items = listOf(e, duplicate)), e, "逐个代入", "16")
            }
                .isFailure,
        )
    }

    @Test
    fun requiresCurrentOpenPageOrAvailableChapter() {
        val locked = shelf.copy(volumes = listOf(book))
        val active = locked.copy(volumes = listOf(book.copy(lock = false)))
        assertTrue(PaperRelay.search(locked, e, subjects, "", true).isEmpty())
        val public = PaperRelay.search(locked, e, subjects, e.source).single()
        assertEquals("calc1", public.id)
        val pending =
            Booklet(
                book = "数学",
                name = "期末",
                mode = "考核",
                rows = listOf(AnswerSlip(ReviewItem("calc1-3", "问题", "答案", "依据"))),
            )
        val paused = locked.copy(booklets = listOf(pending))
        assertFalse(PaperRelay.current(paused, e, public))
        assertTrue(PaperRelay.search(paused, e, subjects, e.source).isEmpty())
        val position = PaperRelay.search(active, e, subjects, "", true).single()
        assertEquals("不同例子。", position.excerpt)
        val match = PaperRelay.search(active, e, subjects, "先求半径").single { it.book }
        assertTrue(PaperRelay.current(active, e, match))
        assertFalse(match.stamp.contains("私人") || match.stamp.contains("半径"))
        assertEquals(e.source, match.excerpt)
        assertFalse(PaperRelay.current(locked, e, match))
        assertFalse(PaperRelay.current(shelf, e, match))
        assertFalse(
            PaperRelay.current(active.copy(items = listOf(e.copy(protected = true))), e, match),
        )
        assertFalse(
            PaperRelay.current(
                active.copy(volumes = listOf(book.copy(lock = false, updated = book.updated + 1))),
                e,
                match,
            ),
        )
    }

    @Test
    fun onlyNotesWithSameQuestionAndVersionCanBeCompared() {
        val left = e.copy(note = "共同段\n手机")
        val right = e.copy(note = "共同段\n平板", touched = e.touched + 13)
        fun clash(next: Entry) =
            LibraryClash(
                "n/" + e.id,
                codec.encodeToString(left),
                codec.encodeToString(next),
                "stamp",
                true,
            )
        assertEquals(right.note, PaperRelay.other(left, clash(right)))
        val merged = PaperRelay.append(left.note, right.note)
        assertEquals("共同段\n手机\n平板", merged)
        assertEquals(merged, PaperRelay.append(merged, right.note))
        assertNull(PaperRelay.other(left, clash(right.copy(protected = true))))
        assertNull(PaperRelay.other(left, clash(right.copy(version = 2))))
        assertNull(PaperRelay.other(left, clash(right.copy(source = "不同原句"))))
        assertNull(PaperRelay.other(left, clash(right).copy(there = "")))
        assertNull(PaperRelay.other(left.copy(note = "另有草稿"), clash(right)))
    }
}
