package cn.shiwen.core

import java.io.File
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CourseAidTest {
    private val c by lazy {
        val folder = File("../curriculum")
        val catalog =
            codec.decodeFromString<List<CourseInfo>>(File(folder, "directory.json").readText())
        catalog.single { it.id == "calculus" }.read(File(folder, "calculus.json").readBytes())
    }

    private val bank by lazy { c.bank() }
    private val start = 1_797_998_400_000L
    private val opened = start + 1000
    private val submitted = opened + 1000

    private val visit by lazy {
        CourseVisit(
            course = c.id,
            version = c.version,
            lesson = "1.1",
            section = "concept",
            at = opened,
        )
    }

    private fun draft(form: String, vararg keys: String): CourseDraft {
        val items = keys.map { bank.getValue(it) }
        val row = c.beginCourse(items, "随堂练习", form)
        return row.copy(
            at = start,
            started = start,
            items =
                row.items.map {
                    it.copy(pick = requireNotNull(bank.getValue(it.key).task.correct))
                },
        )
    }

    private val one by lazy { draft("class:one", "t:1.1") }
    private val two by lazy { draft("class:two", "v:1.1", "t:1.2") }
    private val base by lazy { Workbook(visits = listOf(visit)).saveDraft(one).saveDraft(two) }

    private fun reload(w: Workbook): Workbook = codec.decodeFromString(codec.encodeToString(w))

    @Test
    fun isolateClassSectionCourseVersionAndReadingTime() {
        for (outside in
            listOf(
                visit.copy(course = "physics"),
                visit.copy(lesson = "1.2"),
                visit.copy(version = "old"),
                visit.copy(at = start - 1),
            )) {
            val other = base.copy(visits = listOf(outside)).handIn(c, one, submitted)
            assertNull(other.sheets.single().results.single().support)
        }
        val w = reload(base.handIn(c, two, submitted))
        val sheet = w.sheets.single()
        val (same, control) = sheet.results
        assertEquals(listOf(one), w.drafts)
        assertFalse(same.help)
        assertTrue(same.uncertainEvidence())
        assertTrue(same.feedback(null).contains("查阅待确认"))
        assertNull(control.support)
        assertEquals(same.points + control.points, w.grading(sheet).score)
        assertTrue(
            w.follow().single { it.r == same }.due < w.follow().single { it.r == control }.due,
        )
    }

    @Test
    fun sameVisitDeclarationIsPerQuestionAndNewReadingNeedsConfirmation() {
        for (choice in listOf("", "yes", "no")) {
            val item = one.items.single().declareReading(opened, choice)
            val paper = one.copy(items = listOf(item))
            val w = reload(base.saveDraft(paper).handIn(c, paper, submitted))
            val r = w.sheets.single().results.single()
            assertEquals(choice == "yes", r.help)
            assertEquals(choice == "no", r.independentByReport())
            assertEquals(choice == "", r.uncertainEvidence())
            assertEquals(listOf(two), w.drafts)
            val later = base.copy(visits = listOf(visit.copy(at = opened + 1)))
            assertTrue(
                later
                    .handIn(c, paper, submitted)
                    .sheets
                    .single()
                    .results
                    .single()
                    .uncertainEvidence(),
            )
        }
    }

    @Test
    fun explicitHelpSurvivesAnOlderCopyAndLegacyStaysConservative() {
        val a = one.items.single()
        val aid = a.helpedBy("hint").helpedBy("lesson").helpedBy("transcript")
        assertEquals(aid, aid.declareReading(opened, "no"))
        val stale = one.copy(items = listOf(a.declareReading(opened, "no")))
        val saved = reload(base.saveDraft(one.copy(items = listOf(aid))).saveDraft(stale))
        val w = reload(saved.handIn(c, stale, submitted))
        val r = w.sheets.single().results.single()
        assertTrue(r.help)
        assertFalse(r.independentByReport())
        assertEquals(listOf("hint", "lesson", "transcript"), r.support?.sources)
        val old = base.saveDraft(one.copy(items = listOf(a.copy(help = true))))
        val legacy = old.handIn(c, one, submitted).sheets.single().results.single()
        assertTrue(legacy.help)
        assertTrue(legacy.evidenceNote().contains("早期记录"))
    }

    @Test
    fun sameItemReleasedInAnotherPaperDoesNotAffectOtherItems() {
        val paper = draft("exam", "t:1.1", "v:1.1", "t:1.2")
        val shown = Workbook().saveDraft(one).saveDraft(paper).handIn(c, one, submitted)
        val result = shown.handIn(c, paper, submitted + 1).sheets.first().results
        assertEquals(listOf(true, false, false), result.map { it.help })
        assertTrue(result.first().evidenceNote().contains("同题已出解析"))
        assertTrue(result.first().feedback(null).contains("原题重做"))
        val item = one.items.single()
        val old = one.copy(items = listOf(item.copy(help = true).helpedBy("repeat")))
        val legacy = Workbook().saveDraft(old).handIn(c, old, submitted)
        assertEquals("上次借助了帮助", legacy.follow().single().reason)
        val repeated = one.copy(items = listOf(item.helpedBy("repeat")))
        val next = Workbook().saveDraft(repeated).handIn(c, repeated, submitted)
        assertEquals("已出过本题解析，换题再试", next.follow().single().reason)
    }

    @Test
    fun accountReadingPositionSurvivesLaterGuestReading() {
        val early = visit.copy(id = uid(), at = start - 1, section = "trap")
        val imported = reload(Workbook(visits = listOf(early)).carryCourse(base, c.id))
        assertEquals(early.copy(alsoReadAt = opened), imported.visits.single())
        assertEquals(base.drafts, imported.drafts)
        val (related, control) = imported.handIn(c, two, submitted).sheets.single().results
        assertTrue(related.uncertainEvidence())
        assertNull(control.support)
    }
}
