package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class AccessTest {
    private val first = Entry(question = "一", source = "原甲。")
    private val second = Entry(question = "二", source = "原乙。")
    private val refs = listOf(first, second).map { Evidence.cite(it, Tutor.lines(it).single()) }
    private val data = Shelf(listOf(first, second))
    private val report =
        Evidence.compare(data, refs, "问题", "个人原稿", "待核实").plan(Origin.PERSONAL, day())
    private val start = data.copy(items = data.items + report)

    private fun update(s: Shelf, id: String, pause: Boolean): Shelf {
        val edits = Access.apply(s, id, pause).associateBy { it.id }
        return s.copy(items = s.items.map { edits[it.id] ?: it })
    }

    @Test
    fun allOwnersMustBeAvailableBeforeRestoringAReport() {
        val paused = update(start, first.id, true)
        val current = paused.entry(report.id)!!
        assertFalse(current.accessible)
        assertTrue(Tutor.find(current, "原甲").isEmpty())
        assertTrue(runCatching { Tutor.request(current, "原甲", Teaching.EXPLAIN) }.isFailure)
        assertEquals(report.plans, current.plans)
        assertTrue(paused.review(day()).isEmpty())
        assertEquals(listOf(second), Access.exportable(paused))
        val off = update(paused, second.id, true)
        assertNull(off.resume(day()))
        val one = update(off, first.id, false)
        assertEquals(setOf(second.id), one.entry(report.id)!!.blockedBy)
        assertTrue(one.review(day()).isEmpty())
        assertTrue(runCatching { Access.apply(one, report.id, false) }.isFailure)
        val both = update(one, second.id, false)
        assertEquals(start, both)
        assertEquals(listOf(report), both.review(day()))
    }

    @Test
    fun privateContentDraftsAndForeignKeysStayOnDevice() {
        val x =
            first.copy(
                chat = listOf(Turn("提问", Role.STUDENT)),
                memo = "私人",
                draft = Work("草稿"),
                anchor = Anchor(document = uid(), image = uid(), recording = uid()),
            )
        val safe =
            Access.exportable(
                Shelf(listOf(x, second.copy(protected = true), Lessons.sample(Kind.RATIO))),
            )
        assertEquals(listOf(first), safe)
    }

    @Test
    fun missingRevokedOrCircularParentsExcludeDerivedNamesAndBodiesWithoutLosingOwnNotes() {
        val copy = Entry(question = "派生标题", source = "派生原句", upstream = listOf(report.id))
        val all = start.copy(items = listOf(copy, report, first, second))
        val pin = Pinpoint.from(copy)
        assertEquals(copy, pin.lookup(all))
        assertEquals(4, Access.exportable(all).size)
        val paused = update(all, first.id, true)
        assertFalse(checkNotNull(paused.entry(copy.id)).accessible)
        assertEquals(all, update(paused, first.id, false))
        val withdrawn =
            listOf(
                first.copy(hidden = true),
                first.copy(protected = true),
                first.copy(reviewSource = true),
                first.copy(source = "更正原句。", version = 2),
                null,
            )
        for (case in withdrawn) {
            val s = all.copy(items = listOfNotNull(copy, report, case, second))
            assertNull(pin.lookup(s))
            val projected = Access.exportable(s)
            assertTrue(second in projected)
            assertFalse(projected.any { it.id == copy.id || it.id == report.id })
            val work = Portfolio.sources(s)
            assertFalse(work.any { it.ref.id == copy.id || it.ref.id == report.id })
            val synced = portableRows(s)
            assertTrue("n/" + copy.id in synced.privateIds)
            assertTrue("n/" + report.id in synced.privateIds)
            assertTrue("n/" + second.id in synced.rows)
            assertFalse(synced.rows.values.any { "派生标题" in it || "派生原句" in it })
            val locked = s.restrictOrphans()
            assertTrue(checkNotNull(locked.entry(copy.id)).protected)
            val reopened = locked.copy(items = locked.items.filterNot { it.id == first.id } + first)
            assertNull(pin.lookup(reopened))
            assertFalse(Access.exportable(reopened).any { it.id == copy.id })
        }
        val loop =
            all.copy(items = listOf(first.copy(upstream = listOf(copy.id)), copy, report, second))
        assertEquals(setOf(second.id), loop.usableSources())
        assertEquals(listOf(second), Access.exportable(loop))
        assertEquals(setOf("n/" + second.id), portableRows(loop).rows.keys)
    }

    @Test
    fun manualDateIsFiniteAndStarSurvivesCompletion() {
        val original = first.plan(Origin.PERSONAL, day() - 2).plan(Origin.STAR, day() - 2)
        val done = Practice.submit(original, Work("独立尝试"), 0)
        assertTrue(done.starred)
        assertNull(done.due)
        assertTrue(done.plans.all { it.done == day() && it.due == day() - 2 })
        val repeat = done.plan(Origin.PERSONAL, day() + 9)
        assertTrue(repeat.starred)
        assertEquals(day() + 9, repeat.due)
    }

    @Test
    fun reflectionDoesNotRecreateDismissedHomework() {
        val bad =
            Practice.submit(first.copy(kind = Kind.CLOZE, answer = "甲"), Work("乙"), 0)
                .cancel(Origin.ERROR)
        val changed =
            Practice.change(bad, bad.attempts.single().copy(mistake = "概念混淆", takeaway = "先读题干"))
        assertTrue(changed.plans.isEmpty())
    }
}
