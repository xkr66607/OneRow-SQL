package cn.shiwen.core

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class CampusTest {
    private val root =
        listOf(File(".."), File(".")).first { File(it, "courses/linear.json").isFile }
    private val json = Json { ignoreUnknownKeys = true }
    private val catalog =
        Catalogue(
            listOf("linear", "calculus", "physics", "policy", "systems").map {
                json.decodeFromString<Book>(File(root, "courses/$it.json").readText())
            },
        )
    private val packs =
        json.decodeFromString<Map<String, RoomPack>>(File(root, "activities/paths.json").readText())
    private val topic = catalog.topic("lin1")!!

    @Test
    fun noEmbeddedAreaOrCourseHomographs() {
        for (q in listOf("曲面积分", "微积分基本公式", "定积分与面积", "不定积分")) assertTrue(
            catalog.search(q).isEmpty(),
        )
        assertEquals("lin3", catalog.search("行列式的面积").first().id)
        assertEquals(7, catalog.search("线代期末").size)
    }

    private fun instant(days: Long) =
        LocalDate.of(2026, 12, 18)
            .plusDays(days)
            .atTime(12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()

    private fun answer(
        state: Campus = Campus(),
        offset: Long = 0,
        delayed: Boolean = false,
        basis: Int? = null,
        help: Boolean = false,
    ): Campus {
        val x = catalog.practice(state, topic, delayed, day(instant(offset)))!!
        val q = catalog.question(x.ids.single())!!
        val y =
            x.copy(
                answers = listOf(q.answer),
                basis = basis ?: q.basis?.answer ?: -1,
                help = listOf(help || x.help.single()),
                hinted = help,
            )
        return catalog.finish(state.attach(y), y.id, instant(offset))
    }

    @Test
    fun everyLessonHasInteractiveExamplesAndAnIndependentReasonCheck() {
        assertEquals(15, catalog.lessons.size)
        assertEquals(117, catalog.books.sumOf { it.size })
        assertEquals(catalog.lessons.map { it.id }.toSet(), Experiments.axes.keys)
        for (t in catalog.lessons) {
            assertEquals(2, t.examples.size)
            for (q in t.questions) {
                assertEquals(3, q.options.toSet().size)
                assertEquals(q.type == "transfer", q.basis != null)
                q.basis?.let {
                    assertEquals(3, it.options.toSet().size)
                    assertTrue(it.why.isNotBlank())
                }
            }
            val axes = Experiments.axes.getValue(t.id)
            for (v in listOf(axes.map { it.min }, axes.map { it.max }, axes.map { Double.NaN })) {
                val result = Experiments.observe(t.id, v)
                assertTrue(result.heading.isNotBlank())
                assertFalse(result.toString().contains("NaN"))
            }
        }
        assertTrue(Experiments.observe("lin1", listOf(1.0, 2.0)).heading.contains("无穷多解"))
        assertTrue(Experiments.observe("lin1", listOf(1.0, 3.0)).heading.contains("无解"))
        assertTrue(Experiments.observe("lin1", listOf(2.0, 3.0)).heading.contains("唯一解"))
    }

    @Test
    fun broadAndConflictingTermsNeverInventACourseOrTeacherScope() {
        assertEquals("lin1", catalog.search("方程组什么时候无解").first().id)
        assertEquals("os1", catalog.match("线程为什么还要独立的栈？")?.id)
        assertNull(catalog.match("高等数学"))
        assertTrue(catalog.isScope("期末考试范围有二次型吗？"))
        assertNull(catalog.match("这里有没有比赛规则"))
    }

    @Test
    fun delayedRequiresAnotherDayDifferentScenarioReasonAndNoHelp() {
        val base = answer()
        val tomorrow = day(instant(1))
        assertEquals(listOf(topic), catalog.due(base, tomorrow))
        assertNull(catalog.independent(answer(base, 0, true), topic))
        assertNull(catalog.independent(answer(base, 1, true, -1), topic))
        assertNull(catalog.independent(answer(base, 1, true, 1), topic))
        assertNull(catalog.independent(answer(base, 1, true, help = true), topic))
        val viewed = base.consult(setOf(topic.id), tomorrow)
        val guided = answer(viewed, 1, true)
        assertNull(catalog.independent(guided, topic))
        assertTrue(guided.records.first().consulted)
        assertFalse(guided.records.first().hinted)
        val clean = answer(base, 1, true)
        assertEquals("lin1-10", catalog.independent(clean, topic)?.question)
        assertTrue(catalog.due(clean, tomorrow + 1).isEmpty())
        val reread =
            base
                .attach(catalog.practice(base, topic, true, tomorrow)!!)
                .consult(setOf(topic.id), tomorrow)
        val test = reread.session!!
        assertTrue(test.consulted && test.help.single())
        assertTrue(
            runCatching { reread.revise(test.id) { it.copy(help = listOf(false)) } }.isFailure,
        )
        val cheated =
            clean.records
                .first()
                .copy(proof = clean.records.first().proof!!.copy(key = "伪造", selected = "伪造"))
        assertNull(catalog.independent(clean.copy(records = listOf(cheated) + base.records), topic))
    }

    @Test
    fun deferralDisputeAndDeletionDoNotChangeNotesOrOtherResults() {
        val tomorrow = day(instant(1))
        val base = answer(catalog.update(Campus(), topic) { it.copy(note = "保留这条观察") })
        val later = base.remind(topic.id, tomorrow + 1)
        assertTrue(catalog.due(later, tomorrow).isEmpty())
        assertEquals(1, catalog.due(later, tomorrow + 1).size)
        assertTrue(catalog.due(later.remind(topic.id, Long.MAX_VALUE), tomorrow + 1).isEmpty())
        assertTrue(catalog.due(base.join("linear", false), tomorrow).isEmpty())
        val result = answer(base, 1, true)
        val r = result.records.first()
        val questioned = result.flag(r.question, r.edition, "核对两条道路")
        assertNull(catalog.independent(questioned, topic))
        assertNotNull(catalog.independent(questioned.flag(r.question, r.edition, ""), topic))
        val removed = questioned.forget(r.batch)
        assertTrue(removed.flags.isEmpty())
        assertEquals(base.records, removed.records)
        assertEquals("保留这条观察", catalog.journal(removed, topic).note)
        assertTrue(removed.removed.contains(r.batch))
        val book = catalog.book("linear")!!
        val oldFile = CourseFiles.select(catalog, book, removed, true)
        val cleared = removed.clearReading(topic.id)
        val rejected = CourseFiles.merge(catalog, book, cleared, oldFile, true)
        assertEquals(1, rejected.ignoredNotes)
        assertTrue(rejected.next.journals.isEmpty())
        assertEquals(removed.records, rejected.next.records)
        val fresh = catalog.update(cleared, topic) { it.copy(note = "重新记录") }
        assertTrue(fresh.journals.first().updated > cleared.cleared.getValue(topic.id))
        assertEquals(
            "重新记录",
            CourseFiles.merge(catalog, book, fresh, oldFile, true).next.journals.single().note,
        )
    }

    @Test
    fun papersStayWithinScopeAndTimerSurvivesRestart() {
        val b = catalog.book("linear")!!
        val ids = b.lessons.take(2).map { it.id }.toSet()
        val a = catalog.paper(Campus(), b, PaperForm.MIDDLE, ids)
        val alt = catalog.paper(Campus(), b, PaperForm.MIDDLE, ids, true)
        assertEquals(10, a.size)
        assertEquals(8, alt.size)
        assertTrue(a.intersect(alt.toSet()).isEmpty())
        assertTrue(
            (a + alt).all {
                catalog.question(it)!!.type != "transfer" && it.substringBefore('-') in ids
            },
        )
        val x = catalog.open(a, "exam", "自定两章", 1, instant(0))
        val active =
            Campus().attach(x).revise(x.id, x.until - 1) {
                it.copy(answers = listOf(2) + it.answers.drop(1))
            }
        val resumed = json.decodeFromString<Campus>(json.encodeToString(active))
        assertEquals(active, resumed)
        assertSame(resumed, resumed.revise(x.id, x.until) { it.copy(answers = a.map { 0 }) })
        val done = catalog.finish(resumed, x.id, instant(1))
        assertEquals(x.until, done.records.first().at)
        assertEquals(9, done.records.count { it.chosen < 0 })
        assertEquals(listOf(a.first()), catalog.wrong(done).map { it.question })
        assertSame(done, catalog.finish(done, x.id))
        assertTrue(runCatching { done.attach(x) }.isFailure)
        assertFalse(catalog.compatible(x.copy(edition = "未知版本")))
    }

    @Test
    fun roomAndCardsShareMistakesButNeverMergeApplicationAndRecall() {
        val a = Project.create(ActivityKind.MEMORY, packs).turn(Phase.CLUE)
        val b = a.choose(1)
        assertSame(b, b.choose(0))
        assertEquals(listOf(0), b.misses)
        val c = b.copy(asCards = true).turn(Phase.BLIND).choose(0)
        assertTrue(c.misses.isEmpty())
        val d = c.turn(Phase.APPLY)
        assertSame(d, d.choose(2))
        val e = d.copy(reason = "按目的网络决定转发").choose(2)
        assertEquals(2, e.log.count { it.phase != Phase.APPLY })
        assertEquals(1, e.log.count { it.phase == Phase.APPLY && it.right })
        assertEquals(3, e.revised().log.size)
        assertTrue(e.revised().current.isEmpty())
        assertEquals(e, json.decodeFromString<Project>(json.encodeToString(e)))
    }

    @Test
    fun performanceComparisonBlocksChangedSpeedSupportAndNoise() {
        val a = RoundNote(condition = "原速 80", body = "起拍\n抢拍", review = "先听第六小节")
        val b = a.copy(condition = "原速 ８０", body = "起拍\n跟拍")
        assertEquals(2, Project.compare(a, b).rows.single().first)
        assertTrue(Project.compare(a, b).message.contains("自评"))
        assertTrue(Project.compare(a, b.copy(condition = "慢速 60")).message.contains("条件不同"))
        assertTrue(Project.compare(a, b.copy(help = true)).message.contains("帮助程度不同"))
        assertTrue(Project.compare(a, b.copy(uncertain = true)).message.contains("无法判断"))
        assertFalse(Project(ActivityKind.SKILL, goal = "第六小节", draft = a.copy(review = "")).canAdd)
    }

    @Test
    fun evidenceLookupRequiresCurrentRightsAndReportExcludesSourceText() {
        val e = Entry(question = "访谈", source = "信件。单独采访。")
        val pin = Pinpoint.from(e, 1)
        fun get(x: Entry) = pin.lookup(Shelf(listOf(x)))
        assertEquals(e, get(e))
        assertNull(get(e.copy(protected = true)))
        assertNull(get(e.copy(version = 2)))
        assertNull(get(e.copy(privacyEpoch = 2)))
        assertNull(get(e.copy(reviewSource = true)))
        val r =
            RoundNote(body = "原件摘记", ref = pin, review = "原件批注", family = "上游 A", extent = "仅摘要")
        val p = Project(ActivityKind.INQUIRY, goal = "报道的依据是否独立", draft = r).record()
        val q = p.copy(draft = RoundNote(family = "上游 Ａ", body = "另一原句")).record()
        assertTrue(Project.relation(q.rounds.first(), q.rounds.last()).contains("同源"))
        val report = q.copy(question = "回查上游", test = "不能支持原结论", status = "推翻").verify().outline()
        assertFalse(listOf("原件摘记", "原件批注", "上游 A", "另一原句", e.id).any { it in report })
        assertTrue("推翻" in report && "仅摘要" in report)
    }

    @Test
    fun simultaneousAnswersAndNotesRoundTripWithoutExtraReminders() {
        val book = catalog.book("linear")!!
        fun own(text: String) = answer(catalog.update(Campus(), topic) { it.copy(note = text) })
        fun merge(local: Campus, other: Campus) =
            CourseFiles.merge(
                catalog,
                book,
                local,
                CourseFiles.select(catalog, book, other, true),
                selected = setOf(topic.id),
            )
        val a = own("分母先确定\n\n写出样本量")
        val b = own("分母先确定\n\n检查抽样范围")
        assertEquals(a.records.single().question, b.records.single().question)
        assertNotEquals(a.records.single().batch, b.records.single().batch)
        val x = merge(a, b)
        assertEquals("检查抽样范围", x.differences.single().addition)
        val y = merge(b, x.next)
        assertEquals("写出样本量", y.differences.single().addition)
        for (r in listOf(merge(x.next, y.next), merge(y.next, x.next))) {
            assertEquals(0, r.attempts)
            assertEquals(2, r.skipped)
            assertEquals(0, r.joined)
            assertEquals(0, r.conflicts)
            assertEquals(2, r.next.records.size)
            assertEquals(
                listOf("分母先确定", "写出样本量", "检查抽样范围").sorted(),
                r.next.journals.single().note.split("\n\n").sorted(),
            )
            assertEquals(listOf(topic), catalog.due(r.next, day(instant(1))))
            assertNull(catalog.independent(r.next, topic))
        }
    }

    @Test
    fun noteReviewPreservesBoundariesAndSpacingAndIsOptInPerLesson() {
        val book = catalog.book("linear")!!
        val second = book.lessons[1]
        fun make(a: String, b: String) =
            catalog.update(catalog.update(Campus(), topic) { it.copy(note = a) }, second) {
                it.copy(note = b)
            }
        val local = make("mW\n\nMW 不能和 mW 混写", "先圈题面")
        val incoming = make("mW\r\n\r\nMW\r\n\r\n第三行\n第三行", "先看题意")
        val doc = CourseFiles.select(catalog, book, incoming, true)
        val plan = CourseFiles.merge(catalog, book, local, doc, selected = setOf(topic.id))
        assertEquals(1, plan.joined)
        assertEquals(1, plan.conflicts)
        val original = catalog.journal(plan.next, topic).note
        assertEquals("mW\n\nMW 不能和 mW 混写\n\nMW\n\n第三行\n第三行", original)
        assertEquals("先圈题面", catalog.journal(plan.next, second).note)
        assertEquals(1, CourseFiles.merge(catalog, book, plan.next, doc, true).joined)
        val third = catalog.update(plan.next, topic) { it.copy(note = original + "\n\n第三台的补充") }
        assertEquals(
            0,
            CourseFiles.merge(catalog, book, third, doc, selected = setOf(topic.id)).joined,
        )
        val long = "学".repeat(1795)
        assertTrue(NoteDifference.compare(topic.id, long, long + "\n\n123", true).selected)
        assertFalse(NoteDifference.compare(topic.id, long, "1234", true).fits)
        assertEquals("a\n\na", NoteDifference.compare(topic.id, "其他", "a\n\na", true).addition)
        val hidden = CourseFiles.select(catalog, book, incoming, false)
        assertTrue(CourseFiles.merge(catalog, book, local, hidden, true).differences.isEmpty())
    }
}
