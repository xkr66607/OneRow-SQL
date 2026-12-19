package cn.shiwen.core

import java.io.File
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class AppliedLearningTest {
    private val file =
        listOf(File(".."), File("."))
            .map { File(it, "resources/handbook.json") }
            .first { it.isFile }
    private val handbook = Handbook(Json.decodeFromString<List<Subject>>(file.readText()))

    @Test
    fun publicationHasUniqueStandAloneQuestionsAndTwoDifferentPapers() {
        assertEquals(76, handbook.chapters.size)
        assertEquals(228, handbook.questions.size)
        assertEquals(12, handbook.subjects.size)
        for (b in handbook.subjects) {
            val ids = b.chapters.map { it.id }
            val mid = handbook.make(b, "期中模拟", ids)
            val last = handbook.make(b, "期末模拟", ids)
            assertEquals(ids.size, mid.rows.size)
            assertTrue(last.rows.size > ids.size)
            assertTrue(mid.rows.none { it in last.rows })
            val saved = codec.decodeFromString<Booklet>(codec.encodeToString(last))
            assertEquals(last, saved)
        }
        assertTrue(handbook.matching("线代公式表").single().second.size == 8)
        assertTrue(handbook.matching("论文").isNotEmpty())
    }

    @Test
    fun savedPartialPaperConsultsOnlyRelatedChapterAndRetakeRetiresWrong() {
        val b = handbook.subjects.first { it.id == "lin" }
        val p = handbook.make(b, "期末模拟", b.chapters.map { it.id })
        assertFalse(p.finish().done)
        val next =
            p.edit(0) { it.copy(reply = "999") }
                .edit(1) { it.copy(reply = "16") }
                .consult("rlin2")
                .finish(20)
        assertFalse(next.rows[0].help)
        assertTrue(next.rows[1].help)
        assertEquals(DeskMark.PASS, next.rows[1].result)
        assertEquals(DeskMark.RETRY, next.rows[0].result)
        assertEquals(1, handbook.wrong(listOf(next), b.id).size)
        assertTrue(next.summary().contains("999"))
        val again =
            handbook
                .make(b, "薄弱点重练", b.chapters.map { it.id }, setOf("rlin1-2"))
                .edit(0) { it.copy(reply = "4") }
                .finish(21)
        assertTrue(handbook.wrong(listOf(next, again), b.id).isEmpty())
        assertTrue(runCatching { next.edit(0) { it.copy(reply = "4") } }.isFailure)
    }

    @Test
    fun proseRequiresSelfCheckAndFractionsRemainExact() {
        val q = ReviewItem("ex-1", "问题", "1/2", "参考")
        assertEquals(DeskMark.PASS, AnswerSlip(q, "0.5").result)
        assertEquals(DeskMark.CHECK, AnswerSlip(q, "一半").result)
        assertEquals(DeskMark.SKIP, AnswerSlip(q).result)
        assertNull(Handbook.number("1/0"))
        assertNull(Handbook.number("sqrt(2)"))
        assertEquals(-3.0, Handbook.number("−3")!!, 0.0)
    }

    @Test
    fun traceDetectsFirstMissWithoutCountingReplayAsPrediction() {
        val l = Loop().at(1, "3").at(2, "5").at(0).at(1, "7")
        assertEquals(2, l.firstMiss()?.round)
        assertTrue(l.guesses.last().seen)
        assertEquals(3, l.copy(paper = "3,8,11,18").different())
        assertEquals(0, l.copy(paper = "3 8 10 17").different())
        assertEquals("-0.1", Loop.show(Loop("[0.1，0.2,−0.4]").state().last().total))
        listOf("", "1,,2", "1,,", "1 2x", "1.23456", "1e9", List(31) { "5" }.joinToString(" "))
            .forEach { assertTrue(Loop.numbers(it).isEmpty()) }
    }

    @Test
    fun equalNumbersDoNotJustifySelectingAnIncorrectMonth() {
        val r = Rate(reply = "10%")
        assertEquals(Verdict.ASK, r.checkAnswer().verdict)
        assertEquals(Verdict.PASS, r.copy(chosen = Base.LAST).checkAnswer().verdict)
        assertEquals(Verdict.PASS, r.copy(why = "使用今年二月而不是去年同期").checkAnswer().verdict)
        assertEquals(Verdict.BASIS, r.copy(chosen = Base.YEAR).checkAnswer().verdict)
        assertEquals(Verdict.LIMIT, r.checkAnswer().copy(follow = "不清楚").checkAnswer().verdict)
        assertEquals(
            Verdict.PASS,
            Rate(listOf("3", "0", "7"), reply = "无定义", chosen = Base.LAST).checkAnswer().verdict,
        )
        assertEquals("−33.33%".replace('−', '-'), Rate.pct(2, 3))
        assertEquals("-3.13%", Rate.pct(31, 32))
        repeat(50) {
            val x = Rate.fresh()
            assertTrue(x.transfer && x.values[0] != x.values[1])
            assertEquals(
                Verdict.PASS,
                x.copy(reply = x.result, chosen = x.target).checkAnswer().verdict,
            )
        }
    }

    @Test
    fun pairAndInterviewUseOriginalSegmentsAndStopWhenProtected() {
        val a = Entry(question = "采访甲", source = "据甲信，开门。")
        val b = Entry(question = "采访乙", source = "乙报转述甲信。实地见一人。")
        val p = Pinpoint.from(a)
        val q = Pinpoint.from(b)
        val r = Pinpoint.from(b, 1)
        val both =
            Project(ActivityKind.INQUIRY, goal = "范围", documents = listOf(p, q), upstream = "甲信")
                .tag(p)
                .tag(q)
                .cite()
        val all = both.tag(r).copy(interview = true, upstream = "目击").cite()
        assertEquals(3, all.rounds.size)
        assertEquals(2, all.rounds.map { it.family }.distinct().size)
        assertEquals(r, all.activeEvidence!!.ref)
        assertNull(r.lookup(Shelf(items = listOf(a, b.copy(protected = true)))))
        assertNull(r.lookup(Shelf(items = listOf(a, b.copy(privacyEpoch = 2)))))
        assertTrue(runCatching { all.tag(r).copy(upstream = "重复").cite() }.isFailure)
    }
}
