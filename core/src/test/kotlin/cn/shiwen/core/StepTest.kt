package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class StepTest {
    private val raw = Entry(question = "为什么积分是零？", source = "定积分会抵消。几何面积不抵消。")
    private val reply =
        Turn(
            "两块有什么不同？",
            Role.COACH,
            quotes = Tutor.lines(raw),
            next = "换个方向呢？",
            reference = "要相减",
            viaGateway = true,
            mode = Teaching.STEP.code,
            probe = StepProbe(raw.privacyEpoch, calculation = Calculation("motion", 3, 7)),
        )
    private val example = raw.copy(chat = listOf(Turn(raw.question, Role.STUDENT), reply))
    private val profile = Profile(enabled = true)

    @Test
    fun differentAttemptsGetSpecificFirstHintsWithoutChangingOtherSessions() {
        val entry = Entry(question = "曲线下的面积怎么求？", source = "定积分可能为零。几何面积为正。")
        fun ask(trial: String) =
            requireNotNull(LocalPractice.match(entry, Guidance.new(entry).copy(tried = trial)))
                .steps[1]
        val add = ask("我把面积直接相加")
        assertTrue(add.contains("相加"))
        assertTrue(ask("我先取绝对值再积分").contains("积分前还是积分后"))
        assertTrue(ask("先算 |x| 再积分").contains("积分前还是积分后"))
        assertTrue(ask("这是奇函数，所以抵消").contains("翻到上面"))
        assertFalse(Regex("相加|翻到上面|绝对值").containsMatchIn(ask("刚画出图")))
        assertEquals(add, ask("我把面积直接相加"))
    }

    @Test
    fun loopTracesAreSpecificAndRecomputedFromAmounts() {
        for (src in
            listOf(
                "原程序为 for (int j = 0; j < 5; ++j) { n += books[j]; }。",
                "for i in range(1,7):\n    owed += invoice[i]",
            )) {
            val raw = Entry(question = "这段程序先做了什么？", source = src)
            fun trial(attempt: String) =
                Guidance.new(raw).copy(tried = attempt, step = 1, pick = "topic")
            val wrong = trial("我写的第一轮下标是最后一项")
            val old = trial("它会覆盖前一项")
            assertTrue(requireNotNull(LocalPractice.match(raw, wrong)).steps[1].contains("下标"))
            assertTrue(requireNotNull(LocalPractice.match(raw, old)).steps[1].contains("更新前"))
            val result =
                LocalPractice.create(old.attach(raw, Aid.HINT), old, kotlin.random.Random(8))
            val turn = result.chat.last()
            val c = requireNotNull(turn.probe?.calculation)
            assertEquals("loop", c.kind)
            assertTrue(turn.reference.contains(c.answers().last().toInt().toString() + " 件"))
        }
        for (start in 1..4) for (initial in 2..36) {
            var running = initial
            val trays = listOf(9, 4, 7, 3, 8, 5)
            for (i in start..start + 1) running += trays[i]
            val c = Calculation("loop", start, initial)
            assertTrue(c.valid())
            assertEquals(listOf((start + 1).toDouble(), running.toDouble()), c.answers())
        }
        for (code in
            listOf(
                "for(i=0;i<3;i++) {x += a[k];}",
                "for i in range(2,2): n += u[i]",
                "for i in range(5): n += u[i]*2",
                "for(i=0;i<3;i++) {x = a[i];}",
            )) {
            val e = Entry(question = "循环怎样累加？", source = code)
            assertNull(LocalPractice.match(e, Guidance.new(e)))
        }
        assertFalse(Calculation("loop", 5, 10).valid())
    }

    @Test
    fun localQuestionsStayLocalAcrossOfflineResume() {
        val examples =
            listOf(
                Triple("定积分与面积相同吗？", "图中定积分按符号累计。面积要分开计算。", "motion"),
                Triple("位移可以是负数吗？", "规定向东为正，人的运动方向可能改变。", "motion"),
                Triple("路程能否抵消？", "速度积分给出位移，往返时注意方向。", "area"),
                Triple("人数变多是否一定参与率更高？", "参与人数和参与率不能混用。", "share"),
            )
        for ((q, src, kind) in examples) {
            val raw = Entry(question = q, source = src)
            val s = Guidance.new(raw).copy(tried = "只看总数", pick = "topic", step = 1)
            val e = s.attach(raw, Aid.HINT)
            val local = LocalPractice.create(e, s, kotlin.random.Random(17))
            val reply = Dialogue.history(local, false).single().reply
            assertFalse(Dialogue.usesGateway(reply))
            val probe = requireNotNull(reply.probe)
            assertEquals(kind, probe.calculation?.kind)
            assertEquals(s.id, probe.guide)
            assertTrue(runCatching { LocalPractice.create(local, s) }.isFailure)
            assertTrue(runCatching { LocalPractice.create(e.copy(protected = true), s) }.isFailure)
            assertTrue(runCatching { LocalPractice.create(e.copy(version = 5), s) }.isFailure)
            val saved = StepChecks.plan(local, reply, false, day() + 1)
            assertNotNull(StepChecks.next(Shelf(listOf(saved)), day() + 1))
            assertNull(StepChecks.next(Shelf(listOf(saved.copy(protected = true))), day() + 1))
        }
    }

    @Test
    fun publishOnlyTheAttemptChosenForDiagnosis() {
        val q = raw.question
        val req = Tutor.request(raw, q, Teaching.STEP, "  我直接相加  ", 1)
        assertEquals("我直接相加", req.attempt)
        assertEquals("S2", req.sources.first().id)
        for (mode in Teaching.entries - Teaching.STEP) assertNull(
            Tutor.request(raw, q, mode, "private").attempt,
        )
        for (trial in listOf("  ", "x".repeat(901))) assertTrue(
            runCatching {
                Tutor.request(raw, q, Teaching.STEP, trial)
            }
                .isFailure,
        )
        assertTrue(
            runCatching { Tutor.request(raw.copy(protected = true), q, Teaching.STEP, "试一步") }
                .isFailure,
        )
        assertTrue(runCatching { Tutor.offline(raw, q, Teaching.STEP) }.isFailure)
    }

    @Test
    fun holdBackAnUnfoundedQuestionOrUnknownCalculation() {
        val req = Tutor.request(raw, raw.question, Teaching.STEP, "我直接相加")
        val good =
            Reply(
                reply.text,
                listOf("S2"),
                "模型",
                reply.next,
                reply.reference,
                reply.probe?.calculation,
            )
        assertTrue(Tutor.validate(req, good))
        for (bad in
            listOf(
                good.copy(next = req.question),
                good.copy(citations = listOf("S9")),
                good.copy(citations = emptyList()),
                good.copy(answer = good.reference),
                good.copy(reference = ""),
                good.copy(calculation = Calculation("motion", 1, -2)),
                good.copy(calculation = Calculation("sum", 2, 3)),
            )) {
            assertFalse(Tutor.validate(req, bad))
        }
        assertTrue(Tutor.validate(req, Reply("请补充资料。")))
        assertFalse(Tutor.validate(Tutor.request(raw, raw.question, Teaching.EXPLAIN), good))
        assertFalse(Tutor.validate(req.copy(attempt = null), good))
    }

    @Test
    fun interruptedRevealDoesNotBecomeANewIndependentAttempt() {
        val later = day() + 1
        val planned = StepChecks.plan(example, reply, true, later)
        val shelf = Shelf(listOf(planned), profile = profile)
        assertNull(StepChecks.next(shelf, day()))
        assertNull(StepChecks.next(shelf.copy(profile = Profile()), later))
        val (_, blind) = requireNotNull(StepChecks.next(shelf, later))
        assertNull(blind.probe?.opened)
        assertTrue(
            runCatching { StepChecks.submit(planned, blind, true, "猜测", false, listOf("1", "2")) }
                .isFailure,
        )
        val opened = StepChecks.open(planned, blind, true, reply.at)
        val first = opened.chat.last()
        assertNotNull(StepChecks.next(Shelf(listOf(opened), profile = profile), day()))
        val resumed = StepChecks.open(opened, first, true, reply.at + 90000000)
        assertEquals(reply.at, resumed.chat.last().probe?.opened)
        assertTrue(runCatching { StepChecks.plan(opened, first, true, later) }.isFailure)
        assertTrue(runCatching { StepChecks.submit(opened, first, true, "向左为负", true) }.isFailure)
        assertTrue(
            runCatching {
                StepChecks.submit(opened, first, true, "向左为负", true, listOf("3+7", "10"))
            }
                .isFailure,
        )
        val done = StepChecks.submit(opened, first, true, "向左为负", true, listOf("−４", "11"))
        val saved = requireNotNull(done.chat.last().probe)
        assertTrue(saved.usedHelp)
        assertEquals(
            listOf("位移（米） · 数值相符", "路程（米） · 再核对"),
            saved.calculation?.results(saved.values),
        )
        assertEquals(example.copy(chat = done.chat), done)
        assertTrue(
            runCatching { StepChecks.submit(done, first, true, "重答", false, listOf("0", "10")) }
                .isFailure,
        )
        assertNull(StepChecks.next(Shelf(listOf(done), profile = profile), later))
    }

    @Test
    fun scrapsBelongToOneVisibleUnansweredExerciseOnly() {
        val opened = StepChecks.open(example, reply, true, reply.at)
        val a = opened.chat.last()
        assertNull(StepScratch.key(example, reply))
        val key = requireNotNull(StepScratch.key(opened, a))
        assertFalse(StepScratch().hasInput)
        assertTrue(StepScratch(help = false).hasInput)
        assertTrue(runCatching { StepScratch(first = "3".repeat(21)) }.isFailure)
        val base = listOf(opened)
        assertTrue(StepScratch.retired(base, base).isEmpty())
        for (after in
            listOf(
                emptyList(),
                listOf(opened.copy(hidden = true)),
                listOf(opened.copy(protected = true)),
                listOf(opened.copy(version = opened.version + 1)),
                listOf(opened.copy(privacyEpoch = 73)),
                listOf(opened.copy(chat = listOf(a.copy(pendingReview = true)))),
                listOf(StepChecks.submit(opened, a, true, "向左为负", false, listOf("−4", "10"))),
            )) assertEquals(setOf(key), StepScratch.retired(base, after))
    }

    @Test
    fun pendingPrivateArchivedAndStaleAnswersCannotResume() {
        for (e in
            listOf(
                example.copy(version = 2),
                example.copy(privacyEpoch = 1),
                example.copy(hidden = true),
                example.copy(protected = true),
                example.copy(chat = listOf(reply, reply)),
            )) {
            assertFalse(StepChecks.usable(e, reply, true))
        }
        val pending = reply.copy(pendingReview = true)
        assertFalse(StepChecks.usable(example.copy(chat = listOf(pending)), pending, true))
        assertFalse(StepChecks.usable(example, reply, false))
        assertTrue(
            runCatching { StepChecks.open(example, reply.copy(text = "改写的回答"), true) }.isFailure,
        )
    }

    @Test
    fun signedCountsAndPercentagePointsAreDifferentMeasures() {
        val diff = Calculation("share", 64, 124)
        assertEquals(listOf(60.0, -2.0), diff.answers())
        assertEquals(listOf(4.0, 10.0), Calculation("area", 7, 3).answers())
        assertEquals(listOf(-4.0, 10.0), Calculation("motion", 3, 7).answers())
        assertTrue(diff.accepts(listOf("＋６０", "−2.0")))
        for (bad in listOf("1e3", "3.2.1", "NaN", "", "-2%", "1234567", "1/2")) assertNull(
            Calculation.numeric(bad),
        )
    }
}
