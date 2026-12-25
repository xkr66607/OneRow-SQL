package cn.shiwen.core

import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LearningDeskTest {
    private val day = "2026-12-25"
    private fun source(name: String) = listOf(File(".."), File(".")).map { File(it, name) }.first { it.isFile }.readText()
    private val policy by lazy { Json.decodeFromString<StudyPolicy>(source("activities/study-actions.json")) }

    @Serializable
    private data class Case(
        val name: String, val goal: String, val budget: Int, val state: String,
        val want: String, val minutes: Int,
    )

    @Test fun decisionsMatchSharedFixtures() {
        val scenarios = Json.decodeFromString<List<Case>>(source("tools/study-scenarios.json"))
        for (c in scenarios) {
            var e = Entry(question = c.name, source = if (c.state == "text") "这是新的材料。" else "")
            var p = e.studyPage().copy(goal = c.goal, budget = c.budget)
            val parts = c.state.split(":")
            fun once(method: String, help: Boolean = "help" in parts, second: String = if ("second" in parts) "比较" else "") {
                p = p.write(p.blank(method).copy(first = "记录", at = 1100, help = help, second = second), "gap" in parts)
            }
            when (parts[0]) {
                "incorrect" -> e = e.copy(attempts = listOf(Attempt(prompt = c.name, at = 1100,
                    submitted = Work(), original = Grade(Result.BAD))))
                "twice" -> { once("explain"); once("vary") }
                "other" -> { once("rebuild", true); p = p.copy(segment = 1) }
                "otherTrack" -> {
                    p = p.copy(goal = "study")
                    once("compare", second = "重练")
                    p = p.copy(goal = c.goal)
                }
                "inquire", "explain", "compare" -> once(parts[0])
                "old" -> p = p.copy(version = p.version + 1)
                "skip" -> p = p.copy(skip = day)
                "past" -> p = p.copy(skip = "2026-12-24")
                "pause" -> p = p.copy(paused = true)
                "manual" -> p = p.copy(chosen = "vary")
            }
            val advice = policy.plan(e, p, "linked" in parts, day)
            assertEquals(c.name, c.want, advice?.action?.id.orEmpty())
            assertEquals(c.name, c.minutes, advice?.minutes ?: 0)
            if (advice != null) assertTrue(c.name,
                advice.label.isNotBlank() && advice.reason.isNotBlank() && advice.minutes <= p.budget)
        }
    }

    @Test fun perSourceGoalAndMethodDraftSurvivesStorage() {
        val e = Entry(question = "核对原句", source = "甲。乙。")
        val s = Shelf(items = listOf(e))
        assertEquals(e, StudyTasks(s).current())
        val old = s.desk.page(e)
        val p = old.write(old.blank("vary").copy(first = "原来的预测"))
        val b = p.switchGoal("skill")
        val c = b.write(b.blank("compare").copy(first = "先记录标准")).switchGoal("study")
        assertEquals("vary", c.chosen)
        val d = c.copy(segment = 1)
        val saved = StudyTasks(s).edit(e) { d.write(d.blank("vary").copy(first = "新预测")) }
        val read = Json.decodeFromString<LearningDesk>(Json.encodeToString(saved)).page(e)
        assertEquals(3, read.drafts.size)
        assertEquals("新预测", read.draft("vary")?.first)
        assertEquals("原来的预测", read.copy(segment = 0).draft("vary")?.first)
        assertNull(read.draft("compare"))
        assertTrue(runCatching { read.write(old.blank("vary")) }.isFailure)
        assertTrue(runCatching { read.write(read.blank("vary"), false) }.isFailure)
    }

    @Test fun claimsNeverScoreOrOverwriteAnAttempt() {
        val e = Entry(question = "预测")
        val p = e.studyPage()
        val piece = p.blank("vary").copy(first = "一次尝试")
        assertEquals("暂无表现记录", p.evidence(e))
        val final = p.write(piece).write(piece, false)
        assertEquals("自述记录，待验证", final.evidence(e))
        assertTrue(final.drafts.isEmpty())
        assertEquals("有帮助的练习记录", p.write(piece.copy(help = true), false).evidence(e))
        assertEquals("自己标记了疑问", p.write(piece, true).evidence(e))
        assertTrue(e.attempts.isEmpty())
        assertNull(e.draft)
    }

    @Test fun blockedParentDraftAndLocalMaterialCannotAppear() {
        val a = Entry(question = "原件")
        val b = Entry(question = "转述", upstream = listOf(a.id))
        val c = Entry(question = "第二份")
        val base = Shelf(listOf(a,b,c))
        val edge = StudyTasks(base).connect(StudyEdge(c.id,b.id,"prior"))
        for (hidden in listOf(a.copy(protected = true),a.copy(hidden = true),a.copy(reviewSource = true),a.copy(sample = true))) {
            val tasks = StudyTasks(base.copy(items = listOf(hidden,b,c), desk = edge))
            assertEquals(listOf(c), tasks.entries)
            assertTrue(tasks.neighbors(c.id).isEmpty())
            assertNull(tasks.entry(b.id))
        }
        assertNull(StudyTasks(Shelf(listOf(c.copy(draft = Work())))).current())
        assertEquals(c.id, StudyTasks(Shelf(listOf(c.copy(draft = Work(help = Aid.HINT))))).current()?.id)
    }

    @Test fun noSelfPrerequisitesCyclesOrDuplicates() {
        val a = Entry(question = "学科一")
        val b = Entry(question = "学科二")
        val c = Entry(question = "学科三")
        var shelf = Shelf(listOf(a,b,c))
        fun add(x: Entry, y: Entry, kind: String = "prior", remove: Boolean = false) {
            shelf = shelf.copy(desk = StudyTasks(shelf).connect(StudyEdge(x.id,y.id,kind),remove))
        }
        add(a,b)
        add(b,c)
        add(a,b)
        assertEquals(2,shelf.desk.edges.size)
        assertTrue(runCatching { add(c,a) }.isFailure)
        assertTrue(runCatching { add(a,a) }.isFailure)
        add(c,a,"contrast")
        assertEquals(2,StudyTasks(shelf).neighbors(c.id).size)
        add(a,b,remove = true)
        assertEquals(3,shelf.items.size)
        assertEquals(1,StudyTasks(shelf).neighbors(b.id).size)
        add(a,b)
        assertEquals(3,shelf.desk.edges.size)
    }

    @Test fun staleVersionsAndDeletesNeverRebindEvidence() {
        val a = Entry(question = "甲")
        val b = Entry(question = "乙")
        val shelf = Shelf(listOf(a,b))
        val saved = StudyTasks(shelf).edit(a) { it.write(it.blank("explain").copy(first = "旧稿")) }
        val edge = StudyEdge(a.id,b.id,"prior")
        val desk = StudyTasks(shelf.copy(desk = saved)).connect(edge)
        for (current in listOf(a.copy(version = 2),a.copy(privacyEpoch = 1))) {
            val items = listOf(current,b)
            val tasks = StudyTasks(Shelf(items, desk = desk.prune(items)))
            assertTrue(tasks.desk.edges.isEmpty())
            assertTrue(runCatching { tasks.edit(a) { it } }.isFailure)
            assertTrue(runCatching { tasks.edit(current) { it } }.isFailure)
            assertTrue(runCatching { tasks.connect(edge) }.isFailure)
            val p = tasks.edit(current,rebind = true) { it }.page(current)
            assertEquals("旧稿",p.drafts.single().first)
            assertNull(p.draft("explain"))
            assertEquals("",p.chosen)
        }
        val gone = desk.prune(listOf(b))
        assertFalse(gone.pages.any { it.id == a.id })
        assertTrue(gone.edges.isEmpty())
    }

    @Test fun pinnedTeacherPreviewsOnlyOneOriginalSentence() {
        val e = Entry(question = "解释原句", source = "甲的私密描述。乙的记录。第三句。")
        val r = Tutor.request(e, e.question, Teaching.LEAD, selected = 1, restrictToSelected = true)
        assertEquals(listOf(Tutor.lines(e)[1]),r.sources)
        assertNull(r.attempt)
        assertTrue(runCatching { Tutor.request(e, e.question, Teaching.LEAD, selected = 8, restrictToSelected = true) }.isFailure)
        assertTrue(runCatching { Tutor.request(e.copy(protected = true), e.question, Teaching.LEAD,
            selected = 1, restrictToSelected = true) }.isFailure)
    }
}
