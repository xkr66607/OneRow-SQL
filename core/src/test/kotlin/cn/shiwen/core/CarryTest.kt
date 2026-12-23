package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class CarryTest {
    @Test
    fun openingAloneDoesNotBlockCopyOrHideHelp() {
        val d = source.drafts.single()
        val work =
            source.copy(drafts = listOf(d.copy(items = d.items.map { it.copy(help = false) })))
        val after =
            CourseVisit(course = "english", lesson = "5.2", version = "2026", at = d.started + 1)
        val learner = Workbook(visits = listOf(after))
        val incoming = work.copy(visits = listOf(after.copy(id = uid(), at = d.started - 1)))
        val next = learner.carryCourse(incoming, "english")
        assertEquals(listOf(after), next.visits)
        assertFalse(next.drafts.single().items.single().help)
        assertEquals(mapOf("5.2" to after.at), next.courseReadings(next.drafts.single()))
        assertFalse(work.drafts.single().items.single().help)
        assertTrue(runCatching { next.carryCourse(incoming, "english") }.isFailure)
        assertFalse(
            Workbook(visits = listOf(after.copy(at = d.started - 1)))
                .carryCourse(incoming, "english")
                .drafts
                .single()
                .items
                .single()
                .help,
        )
    }

    private val memo =
        LessonMemo(course = "english", version = "2026", lesson = "5.2", body = "核对指代")
    private val old = memo.copy(id = uid(), course = "logic", body = "别的账号课内记录")
    private val source =
        Workbook(
            joins = listOf(CourseJoin(course = "english", notice = "本人班级安排")),
            notes = listOf(memo, old),
            drafts =
                listOf(
                    CourseDraft(
                        course = "english",
                        version = "2026",
                        lesson = "5.2",
                        name = "听力",
                        form = "test",
                        spent = 19530,
                        items = listOf(ChosenItem("t:5.2", answer = "they", help = true)),
                    ),
                ),
            focus = BookFocus("lab/private", "", ""),
        )

    @Test
    fun onlyTheSelectedCourseAndItsOwnEvidenceMove() {
        val selected = source.pickCarry("english")
        assertTrue(selected.joins.isEmpty())
        assertEquals(BookFocus(), selected.focus)
        assertEquals(listOf(memo), selected.notes)
        val base = Workbook(notes = listOf(old))
        val merged = base.carryCourse(selected, "english")
        assertTrue(merged.notes.containsAll(listOf(old, memo)))
        assertTrue(merged.drafts.single().items.single().help)
        assertEquals(19530, merged.drafts.single().spent)
        assertEquals("本人班级安排", source.joins.single().notice)
    }

    @Test
    fun duplicatesAndForeignIdCollisionsNeverWin() {
        val target = Workbook(notes = listOf(memo.copy(body = "已有批注")))
        assertTrue(runCatching { target.carryCourse(source, "english") }.isFailure)
        assertTrue(
            runCatching {
                Workbook(notes = listOf(old.copy(id = memo.id.uppercase())))
                    .carryCourse(source, "english")
            }
                .isFailure,
        )
        assertTrue(runCatching { Workbook().carryCourse(source, "new") }.isFailure)
    }
}
