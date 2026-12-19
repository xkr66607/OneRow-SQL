package cn.shiwen.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class LearningTest {
    private val e = Lessons.sample(Kind.RATIO)
    private val w = Work("10%", "以今年 2 月为分母")
    private val t =
        LocalDate.of(2026, 12, 17)
            .atTime(15, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    private val borrowed = Work("15%", "460 减去今年 4 月的 400，再除以400")
    private val open = Practice.submit(e, Work("10%"), 0, t)
    private val last = open.attempts.single()

    @Test
    fun resultOnlySuggestsOneQuestion() {
        assertEquals(Result.OK, last.original.result)
        assertEquals(Probe.OFFER, last.original.probe)
        val skipped = Practice.change(open, Grader.follow(last, null))
        assertEquals("依据待确认", Practice.level(skipped))
        assertTrue(skipped.plans.isEmpty())
        val a = skipped.attempts.single()
        assertEquals(a, Grader.follow(a, "32%"))
    }

    @Test
    fun correctBaseDoesNotInterrupt() {
        assertEquals(Grade(Result.OK, Reason.CLEAR, "结果正确。你指出了相邻月份，无需追加追问。"), Grader.ratio(w, 0))
        assertEquals(Reason.CLEAR, Grader.ratio(w.copy(response = "0.10"), 0).reason)
        assertEquals(Result.BAD, Grader.ratio(w.copy(response = "0.1%"), 0).result)
    }

    @Test
    fun numericCollisionIsNotMastery() {
        val wrong = Practice.submit(e, w.copy(reasoning = "我用去年3月 120 件作分母"), 0, t)
        val a = wrong.attempts.single()
        assertEquals(Result.OK, a.original.result)
        assertEquals(Reason.WRONG, a.original.reason)
        assertFalse(Practice.independent(wrong, a))
        assertEquals(Origin.ERROR, wrong.plans.single().origin)
    }

    @Test
    fun bareDenominatorIsAmbiguous() {
        assertEquals(Reason.MISSING, Grader.base("132-120 再除以120", 0))
        assertEquals(Reason.MISSING, Grader.follow(last, "不会").latest.reason)
        assertEquals(Reason.CLEAR, Grader.follow(last, "不变，因为比较今年2月和3月").latest.reason)
        assertEquals(Reason.WRONG, Grader.follow(last, "变成32%").latest.reason)
    }

    @Test
    fun masteryRequiresTwoDifferentContextsAndDays() {
        val first = Practice.submit(e, w, 0, t)
        fun add(v: Int, delta: Long, aid: Aid = Aid.NONE) =
            Practice.submit(first, (if (v == 0) w else borrowed).copy(help = aid), v, t + delta)
        assertEquals("独立完成", Practice.level(add(1, 1000)))
        assertEquals("独立完成", Practice.level(add(0, 86400000)))
        assertEquals("建议稳定掌握", Practice.level(add(1, 86400000)))
        assertEquals("借助帮助完成", Practice.level(add(1, 86400000, Aid.HINT)))
        assertEquals(day(t) + 2, add(1, 86400000, Aid.EXAMPLE).due)
    }

    @Test
    fun staleDraftCannotEraseHelp() {
        val started = e.copy(draft = Work(help = Aid.HINT))
        assertEquals(Aid.HINT, Practice.submit(started, w, 0).attempts.single().submitted.help)
    }

    @Test
    fun disputedAutomaticallyGradedAnswerStaysUnverified() {
        val done = Practice.submit(e, w, 0, t)
        val amended = Practice.change(done, done.attempts.last().copy(objection = "没有看清"))
        assertEquals("待核实", Practice.level(amended))
        assertTrue(amended.plans.isEmpty())
    }

    @Test
    fun humanitiesAreJudgedByReasoningNotStance() {
        for (sample in Lessons.history.first().examples) {
            val item = Lessons.sample(Kind.HISTORY)
            val work =
                Work(sample, lines = listOf("甲1", "乙1", "乙2"), link = "同源与访谈", limit = "范围未知")
            val r = Practice.submit(item, work, 0)
            val a = r.attempts.first()
            assertEquals(Result.OPEN, a.latest.result)
            assertTrue(a.latest.detail.contains("同源"))
            assertFalse(a.latest.detail.contains("还有一处独立"))
            assertFalse(Practice.independent(r, a))
            assertEquals(
                "自评 · 会了",
                Practice.level(Practice.change(r, a.copy(reflection = Reflection.GOOD))),
            )
        }
    }

    @Test
    fun scopeOfEvidenceIsPerSentence() {
        val hints = Lessons.discussion(Work("尚不确定", lines = listOf("甲1", "乙1", "甲2")), 0)
        assertTrue(hints.any { "评论" in it || "预测" in it })
        assertTrue(hints.any { "独立记录" in it })
        assertTrue(hints.any { "不能确定" in it })
    }

    @Test
    fun changesOnlyAffectedRecords() {
        val (a, b, c) = Corrections.demonstration(day(t))
        assertEquals(Result.BAD, a.before.attempts.first().original.result)
        assertEquals(Result.OK, a.after.grade(a.after.attempts.first()).result)
        assertEquals(a.before.attempts, a.after.attempts)
        assertEquals(setOf(Origin.STAR, Origin.PERSONAL), a.after.plans.map { it.origin }.toSet())
        assertEquals(a.before.due, a.after.due)
        assertEquals("建议稳定掌握", Practice.level(a.after))
        assertEquals(Corrections.starMessage, a.after.revisions.single().message)
        assertTrue(b.after.attempts.isEmpty())
        assertEquals("尚未验证", Practice.level(b.after))
        assertEquals(b.before.report, b.after.report)
        assertEquals(c.before, c.after)
        assertEquals(Corrections.apply(a.after, 1, "再次改动", "重放"), a.after)
    }

    @Test
    fun selfCorrectionIsVersioned() {
        val q = Entry(kind = Kind.CLOZE, question = "中国首都是 ____", answer = "天津")
        val r = Practice.submit(q, Work("北京"), 0, t).plan(Origin.PERSONAL, day(t) + 1)
        assertEquals(2, r.plans.size)
        val fixed = Corrections.apply(r, 1, "北京", "本人核对", at = t + 500)
        assertEquals(1, fixed.plans.size)
        assertEquals(Result.BAD, fixed.attempts.first().original.result)
        assertEquals(Result.OK, fixed.grade(fixed.attempts.first()).result)
        val withdrawn = Corrections.apply(r, 1, "北京", "题干错误", changedQuestion = true)
        assertEquals("尚未验证", Practice.level(withdrawn))
        assertEquals(
            fixed,
            codec.decodeFromString<Entry>(codec.encodeToString(Entry.serializer(), fixed)),
        )
    }

    @Test
    fun gapAndEdgeClamping() {
        assertEquals(Clip(0, 50000), Cut.window(20000, 180000))
        assertEquals(Clip(75000, 107000), Cut.window(80000, 200000, listOf(75000, 107000), 60000))
        assertEquals(Clip(100000, 170000), Cut.window(160000, 170000))
        assertEquals(Clip(40000, 170000), Cut.window(160000, 170000, extend = 60000))
    }

    @Test
    fun gapSeparatesTwoAdjacentMarks() {
        val stops = listOf(55000L, 100000L)
        val a = ClassMarker(part = 0)
        val b = ClassMarker(part = 1)
        val left = Cut.window(55000, 200000, stops, mark = a)
        val right = Cut.window(55000, 200000, stops, mark = b)
        assertEquals(Clip(0, 55000), left)
        assertEquals(Clip(55000, 85000), right)
        assertEquals(listOf(left, right), Cut.merge(listOf(left, right), stops))
        assertEquals(
            Clip(70000, 92000),
            Cut.window(90000, 200000, stops, mark = b.copy(selection = Clip(70000, 92000))),
        )
        assertEquals(
            Clip(55000, 100000),
            Cut.window(90000, 200000, stops, mark = b.copy(selection = Clip(0, 100100))),
        )
    }

    @Test
    fun overlappingClipsAreNotChargedTwice() {
        val marks = (1..8).map { Cut.window(120000L * it, 1200000L) }
        assertEquals(720000L, Cut.merge(marks + marks).sumOf { it.length })
        assertEquals(
            listOf(Clip(0, 180000)),
            Cut.merge(listOf(Clip(80000, 180000), Clip(0, 90000))),
        )
    }

    @Test
    fun localTutorHonoursSelectedScope() {
        val q = Entry(question = "月亮", source = "课堂上说潮汐和月球有关。叶子是绿色。")
        assertEquals("S1", Tutor.find(q, "月球和潮汐").first().id)
        assertTrue(Tutor.find(q, "微积分").isEmpty())
        assertTrue(
            runCatching { Tutor.request(q.copy(protected = true), "潮汐", Teaching.LEAD) }.isFailure,
        )
        val revoked = q.copy(status = SourceStatus.REVOKED)
        assertTrue(Tutor.find(revoked, "潮汐").isEmpty())
        assertTrue(runCatching { Tutor.request(revoked, "潮汐", Teaching.EXPLAIN) }.isFailure)
    }

    @Test
    fun gatewayRejectsNonLocalHttpAndFakeReferences() {
        val req = Tutor.request(e, "同比", Teaching.LEAD)
        assertFalse(Tutor.validate(req, Reply("回答", listOf("S99"))))
        assertFalse(Tutor.validate(req, Reply("回答", reference = "答案")))
        assertEquals("http://127.0.0.1:8787", Tutor.endpoint("http://127.0.0.1:8787/"))
        for (u in
            listOf(
                "http://study.invalid",
                "https://foo:bar@host",
                "https://example.org/a",
                "http://127.0.0.1.evil",
            )) {
            assertTrue(runCatching { Tutor.endpoint(u) }.isFailure)
        }
    }

    @Test
    fun homeSeparatesSamplesFromRealWork() {
        val a = Entry(question = "问题 A")
        val b = Entry(question = "问题 B").plan(Origin.PERSONAL, day())
        val s = Shelf(listOf(e, a, b), profile = Profile(pinned = a.id))
        assertEquals(a, s.resume(day()))
        assertEquals(2, s.real.size)
        assertEquals(listOf(b), s.review(day()))
        assertTrue(b.archive().plans.isEmpty())
    }
}
