package cn.shiwen.core

import java.io.File
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CourseBankTest {
    private val dir = File("../curriculum")
    private val catalog by lazy {
        codec.decodeFromString<List<CourseInfo>>(File(dir, "directory.json").readText())
    }

    @Test
    fun partialOptionsSurviveIndexAndReading() {
        val topic = catalog.coursesMatching(Workbook(), "高数一致连续性").single()
        assertEquals("1.10", topic.target)
        assertTrue(topic.detail.contains("选读 · 一致连续性"))
        val indexed = catalog.flatMap { it.chapters }.flatMap { it.lessons }
        assertEquals(35, indexed.count { it.electivePart.isNotEmpty() })
        for (row in catalog) {
            val lessons = row.read(File(dir, row.id + ".json").readBytes()).lessons
            assertEquals(
                row.chapters.flatMap { it.lessons }.map { it.id to it.electivePart },
                lessons.map { it.id to it.electivePart },
            )
        }
    }

    @Test
    fun migratedPromptsAndAmbiguousDraftsAreNotNew() {
        val c = catalog.single { it.id == "calculus" }.read(File(dir, "calculus.json").readBytes())
        val bank = c.bank()
        val first = bank.getValue("t:1.1")
        val transfer = bank.getValue("v:1.1")
        val start = c.beginCourse(listOf(first), "第一课", "single")
        val draft =
            start.copy(
                items = listOf(ChosenItem(first.key, pick = requireNotNull(first.task.correct))),
            )
        val w = Workbook().saveDraft(draft).handIn(c, draft)
        assertEquals(CourseExposure.SAME, QuestionHistory(w, c, bank).kind(first.key))
        assertEquals(CourseExposure.RELATED, QuestionHistory(w, c, bank).kind(transfer.key))
        assertEquals(CourseExposure.NEW, QuestionHistory(w, c, bank).kind("t:1.2"))
        val pending = c.beginCourse(listOf(transfer), "下一课", "single")
        assertFalse(QuestionHistory(w.saveDraft(pending), c, bank).fresh(transfer.key))
        val sheet = w.sheets.single()
        val moved =
            sheet.results.single().copy(key = "b:4:4", question = first.task.question + "  ")
        val prior =
            w.copy(sheets = listOf(sheet.copy(version = "earlier", results = listOf(moved))))
                .saveDraft(pending.copy(version = "earlier"))
        val changed = QuestionHistory(prior, c, bank)
        assertEquals(CourseExposure.SAME, changed.kind(first.key))
        assertEquals(CourseExposure.UNKNOWN, changed.kind(transfer.key))
        assertFalse(changed.fresh(transfer.key))
        assertTrue(changed.fresh("t:1.2"))
        val other =
            Workbook(
                drafts = listOf(pending.copy(course = "control")),
                sheets = listOf(sheet.copy(course = "control")),
            )
        assertTrue(QuestionHistory(other, c, bank).fresh(first.key))
        assertTrue(QuestionHistory(other, c, bank).fresh(transfer.key))
    }

    private fun reload(w: Workbook) = codec.decodeFromString<Workbook>(codec.encodeToString(w))

    @Test
    fun everyShippedItemSurvivesShuffleResumeAndGrading() {
        var total = 0
        for (entry in catalog) {
            val c = entry.read(File(dir, entry.id + ".json").readBytes())
            val bank = c.bank()
            assertEquals(entry.training + entry.examItems, bank.size)
            val allKeys = mutableSetOf<String>()
            for (block in bank.values.chunked(60)) {
                val max = block.maxOf { it.task.options?.size ?: 1 }
                for (step in -1 until max) {
                    val start = c.beginCourse(block, "重开再交", "practice")
                    val replies =
                        start.items.mapIndexed { i, q ->
                            val options = block[i].task.options
                            val help = i % 3 == 1
                            if (step < 0) q.copy(help = help)
                            else if (options == null) q.copy(answer = "尚缺一项推导 " + step, help = help)
                            else {
                                val order = displayOrder(start.id, q.key, options.size)
                                assertEquals(options.indices.toList(), order.sorted())
                                val pick = order[order.indexOf(step % options.size)]
                                q.copy(pick = pick, pickedText = options[pick], help = help)
                            }
                        }
                    val saved = reload(Workbook().saveDraft(start.copy(items = replies)))
                    val draft = saved.drafts.single()
                    val result = reload(saved.handIn(c, draft))
                    assertSame(result, result.handIn(c, draft))
                    assertSame(result, result.saveDraft(draft))
                    assertTrue(result.drafts.isEmpty())
                    val sheet = result.sheets.single()
                    val g = result.grading(sheet)
                    assertEquals(if (step < 0) block.size else 0, g.skipped)
                    assertEquals(
                        block.filter { it.task.options == null }.sumOf { it.task.points },
                        g.open,
                    )
                    assertEquals(
                        block.filter { it.task.options != null }.sumOf { it.task.points },
                        g.max,
                    )
                    var points = 0
                    sheet.results.forEachIndexed { i, r ->
                        val a = replies[i]
                        val t = block[i].task
                        val status =
                            when {
                                step < 0 -> "skip"
                                t.options == null -> "self"
                                a.pick == t.correct -> {
                                    allKeys.add(a.key)
                                    points += t.points
                                    "yes"
                                }
                                else -> "no"
                            }
                        assertEquals(status, r.status)
                        assertEquals(a.help, r.help)
                        assertEquals(a.key, r.key)
                        assertEquals(block[i].lesson, r.lesson)
                        assertEquals(t.options?.getOrNull(a.pick) ?: a.answer, r.chosen)
                        assertEquals(t.options?.getOrNull(t.correct ?: -1).orEmpty(), r.right)
                        assertEquals(t.feedback?.getOrNull(a.pick).orEmpty(), r.why)
                        assertEquals(t.explain, r.explain)
                        assertEquals(t.rubric, r.rubric)
                        t.options?.let {
                            assertEquals(
                                displayOrder(start.id, a.key, it.size),
                                displayOrder(sheet.id, r.key, it.size),
                            )
                        }
                    }
                    assertEquals(points, g.score)
                }
            }
            assertEquals(bank.values.count { it.task.options != null }, allKeys.size)
            total += bank.size
        }
        assertTrue(total >= 3418)
    }
}
