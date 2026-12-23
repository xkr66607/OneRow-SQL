package cn.shiwen.core

import java.io.File
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CourseReviewTest {
    private val older =
        codec.decodeFromString<Workbook>(
            File("../tools/fixtures/course-review-beta5.json").readText(),
        )
    private val current =
        codec.decodeFromString<Syllabus>(File("../curriculum/calculus.json").readText())
    private val bank = current.bank()
    private val first = older.sheets.first()
    private val original = first.results.single()

    private fun Workbook.attempt(key: String, correct: Boolean = true): Workbook {
        val item = bank.getValue(key)
        val answer = item.task.correct!!
        val pick = if (correct) answer else (answer + 1) % item.task.options!!.size
        val time = (sheets.maxOfOrNull { it.at } ?: 0L) + 10000L
        val draft =
            current
                .beginCourse(listOf(item), item.name, "review")
                .copy(started = time, at = time, items = listOf(ChosenItem(key, pick)))
        return saveDraft(draft).handIn(current, draft, time + 1000L)
    }

    @Test
    fun exactPreviousPromptAndSelectedTextAreRequired() {
        assertEquals(CourseGrade(0, 0, 0, 0, 1), older.grading(first))
        val only = Workbook(sheets = listOf(first))
        assertTrue(only.follow().isEmpty())
        assertTrue(only.courseProofs().isEmpty())
        val plan = older.follow().first { it.sheet.id == first.id }
        assertEquals("2027-01-07", plan.due)
        assertTrue(plan.paused)
        assertTrue(plan.pending.isEmpty())
        assertTrue(current.changes(older).single().reason.contains("不扣分"))
        assertTrue(
            older.sheets
                .last()
                .advisory(older.sheets.last().results.single())!!
                .detail
                .contains("重复值"),
        )
        assertEquals(1, older.grading(older.sheets.last()).open)
        for ((s, r) in
            listOf(
                first.copy(course = "physics") to original,
                first.copy(version = current.version) to original,
                first to original.copy(question = "求精确收敛域"),
                first to original.copy(key = "v:12.3"),
                first to original.copy(pick = 1, chosen = "(−1,1)"),
                first to original.copy(pick = 3, chosen = "(−1,1]"),
            )) assertFalse(s.advisory(r)?.exempt == true)
        val mixed =
            first.copy(
                results = first.results + Workbook().attempt("v:12.3").sheets.first().results,
            )
        val w = Workbook(sheets = listOf(mixed))
        assertEquals(CourseGrade(1, 1, 0, 0, 1), w.grading(mixed))
        assertEquals(QuizFacts(1, 1, 0, 0, 0, 0), w.courseProofs().single().quiz)
    }

    @Test
    fun retryAddsEvidenceWithoutOverwritingAPlanOrBookmark() {
        val w = codec.decodeFromString<Workbook>(codec.encodeToString(older.attempt("t:12.3")))
        assertEquals(older.sheets, w.sheets.drop(1))
        assertEquals(older.notes, w.notes)
        assertEquals(older.dates, w.dates)
        val latest = w.sheets.first()
        assertNotEquals(original.question, latest.results.single().question)
        assertFalse(latest.results.single().help)
        assertEquals(1, w.courseProofs().single { it.ref.id == latest.id }.quiz!!.correct)
        assertEquals(1, w.grading(latest).score)
        val wrong = Workbook().attempt("t:12.3", false)
        assertEquals(1, wrong.courseProofs().single().quiz!!.retry)
    }

    @Test
    fun theSpecificUnresolvedStepSurvivesAnUnrelatedSuccessInEitherOrder() {
        val tasks = listOf("s:12.3:1" to false, "s:12.3:0" to true, "v:12.3" to true)
        for (order in listOf(tasks, tasks.reversed())) {
            val w = order.fold(Workbook()) { book, (key, good) -> book.attempt(key, good) }
            val row = w.follow().single()
            assertEquals("s:12.3:1", row.r.key)
            assertEquals(day(row.sheet.at).date().toString(), row.due)
            val both = w.attempt("t:12.3", false)
            assertEquals(
                listOf("s:12.3:1", "t:12.3"),
                both.follow().single().pending.map { it.r.key },
            )
            val held = both.marked(row.sheet, row.r, "hold", "保留异议")
            assertEquals("t:12.3", held.follow().single().r.key)
            assertEquals(1, held.follow().single().pending.size)
            val retry = both.attempt(row.r.key)
            assertEquals("t:12.3", retry.follow().single().r.key)
            val settled = retry.attempt("t:12.3").follow().single()
            assertTrue(settled.pending.isEmpty())
            assertEquals((day(settled.sheet.at) + 3).date().toString(), settled.due)
        }
    }

    @Test
    fun uncertainReadingIsNeitherHintNorIndependentProof() {
        val s = Workbook().attempt("v:12.3").sheets.single()
        val r = s.results.single().copy(support = CourseSupport(emptyList(), s.started + 1, ""))
        val w = Workbook(sheets = listOf(s.copy(results = listOf(r))))
        assertEquals((day(s.at) + 1).date().toString(), w.follow().single().due)
        assertEquals(QuizFacts(1, 0, 0, 0, 0, 0, 1), w.courseProofs().single().quiz)
        assertTrue(w.marked(s, r, "exclude", "本人撤销").courseProofs().isEmpty())
        val date = older.dates.single().copy(version = s.version, at = s.at + 1)
        val plan = w.copy(dates = listOf(date)).attempt("s:12.3:0").follow().single()
        assertEquals(date.due, plan.due)
        assertTrue(plan.paused)
    }
}
