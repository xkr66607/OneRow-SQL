package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CampusFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private lateinit var vm: StudyModel
    private var prepared = false
    private var prior = Campus()
    private val created = mutableSetOf<String>()

    private fun until(fn: () -> Boolean) = app.waitUntil(12000, fn)

    private fun db() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    @Before
    fun start() {
        Assume.assumeTrue(
            "Use an isolated emulator",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        until { store.ready.value }
        app.waitForIdle()
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        val starting = latest.campus
        Assume.assumeTrue(
            "Do not replace existing campus data",
            latest.projects.isEmpty() && starting.copy(cleared = emptyMap()) == Campus(),
        )
        prior = starting
        prepared = true
        until { vm.contentReady }
    }

    @After
    fun cleanup() {
        if (!prepared) return
        app.runOnIdle { vm.home() }
        runBlocking {
            latest.projects.forEach { store.removeProject(it.id) }
            created.forEach { store.delete(it) }
            store.campus { prior }
        }
        assertEquals(prior, db().campus)
        assertTrue(db().projects.isEmpty())
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(s: String, partial: Boolean = false) {
        val n = node(hasText(s, partial) and hasClickAction())
        runCatching { n.performScrollTo() }
        app.waitForIdle()
        assertTrue("Button off screen: $s", n.isDisplayed())
        n.assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun see(s: String) = node(hasText(s, substring = true))

    private fun fill(index: Int, text: String) {
        val n = app.onAllNodes(hasSetTextAction())[index]
        n.performScrollTo().performTextReplacement(text)
        app.waitForIdle()
    }

    @Test
    fun projectOverSingleRowLimitEditsOnlyOnePageAndDropsItsOwnPages() {
        val rounds =
            List(175) {
                RoundNote(condition = "片段 $it", body = "丙".repeat(1700), review = "甲".repeat(1700))
            }
        val p = Project(ActivityKind.SKILL, goal = "长时间练习", rounds = rounds)
        val other = Project(ActivityKind.INQUIRY, goal = "独立的项目", rounds = rounds.take(1))
        fun pages() =
            runBlocking(Dispatchers.IO) {
                val result = mutableMapOf<String, ByteArray>()
                store.db.readableDatabase
                    .rawQuery("SELECT id,payload FROM content WHERE kind='project-page'", null)
                    .use { cursor ->
                        while (cursor.moveToNext()) result[cursor.getString(0)] = cursor.getBlob(1)
                    }
                result
            }
        runBlocking {
            store.beginProject(p)
            store.beginProject(other)
        }
        val old = pages()
        assertEquals(12, old.size)
        assertTrue(old.values.all { it.size < 500000 && !it.decodeToString().contains("丙丙丙丙") })
        assertEquals(p, db().projects.first { it.id == p.id })
        runBlocking { store.project(p.id) { it.copy(goal = "新的标题") } }
        assertTrue(pages().all { (key, value) -> value.contentEquals(old[key]) })
        runBlocking {
            store.project(p.id) {
                it.copy(
                    rounds =
                        it.rounds.mapIndexed { i, r -> if (i == 65) r.copy(review = "复核") else r },
                )
            }
        }
        assertEquals(1, pages().count { (key, value) -> !value.contentEquals(old[key]) })
        assertEquals("复核", db().projects.first { it.id == p.id }.rounds[65].review)
        runBlocking { store.project(p.id) { it.copy(rounds = it.rounds.take(13)) } }
        assertEquals(2, pages().size)
        runBlocking { store.removeProject(p.id) }
        assertEquals(1, pages().size)
        assertEquals(other, db().projects.single())
    }

    @Test
    fun handoffResumesAWebDraftAndReturnsTwoVerifiedRows() {
        val arguments = InstrumentationRegistry.getArguments()
        val bytes = arguments.getString("courseFixture")
        val pass = "两个设备·Study42"
        val index = vm.catalog
        val b = index.book("linear")!!
        val t = b.lessons.first()
        val first = index.practice(Campus(), t)!!
        val state = index.update(Campus(), t) { it.copy(step = 2, note = "网页记号 701") }
        val a =
            index.finish(
                state.attach(first.copy(answers = listOf(0), reasons = listOf("合成依据"))),
                first.id,
            )
        val second =
            index.practice(a, t)!!.copy(answers = listOf(1), help = listOf(true), hinted = true)
        val local = CourseFiles.select(index, b, a.attach(second), true)
        val data =
            if (bytes == null) CourseFiles.seal(local, pass)
            else android.util.Base64.decode(bytes, android.util.Base64.NO_WRAP)
        val doc = CourseFiles.read(index, b, data, pass)
        assertEquals("网页记号 701", doc.journals.single().note)
        assertEquals("合成依据", doc.records.single().reason)
        assertEquals("lin1-2", doc.session!!.ids.single())
        val plan = CourseFiles.merge(index, b, latest.campus, doc)
        assertTrue(plan.resume)
        runBlocking { store.campus { plan.next } }
        hit("继续未交练习", true)
        see(index.question("lin1-2")!!.hint)
        hit("提交答案")
        see("答卷回顾")
        until { latest.campus.records.size == 2 }
        val current = db().campus
        assertTrue(current.records.first().hinted)
        assertNull(current.session)
        assertEquals(0, CourseFiles.merge(index, b, current, doc).attempts)
        assertFalse(CourseFiles.merge(index, b, current, doc).resume)
        val updated = index.update(current, t) { it.copy(note = "网页记号 701 · 安卓已续写") }
        val payload = CourseFiles.select(index, b, updated, true)
        val outgoing = CourseFiles.seal(payload, pass)
        assertEquals(payload, CourseFiles.read(index, b, outgoing, pass))
        if (bytes != null) {
            val reply = android.os.Bundle()
            reply.putString(
                "courseReply",
                android.util.Base64.encodeToString(outgoing, android.util.Base64.NO_WRAP),
            )
            InstrumentationRegistry.getInstrumentation().sendStatus(2, reply)
        }
    }

    @Test
    fun cancelledPressPredictionHintAndResumedAnswer() {
        val start = node(hasText("开始这一课") and hasClickAction())
        start.performTouchInput {
            down(center)
            moveTo(center.copy(x = width * 2.0f))
            up()
        }
        app.waitForIdle()
        assertEquals(Place.TODAY, vm.route.place)
        hit("开始这一课")
        hit("一定无解")
        hit("试 a = 1，b = 2")
        see("重合")
        hit("试 a = 1，b = 3")
        see("b = 2 是反例")
        hit("看分步讲义")
        hit("自己做一道")
        hit("开始独立练习")
        app.onAllNodes(hasText("没有公共点。", true)).assertCountEquals(0)
        hit("给我一步提示")
        hit("无解，相减得到矛盾")
        fill(0, "两式相减为 0 = 1")
        until { latest.campus.session?.reasons?.first() == "两式相减为 0 = 1" }
        hit("稍后继续")
        hit("继续未交练习", true)
        see("把两行的常数也相减。")
        hit("提交答案")
        see("提示后答对")
        val saved = db().campus
        assertEquals(3, saved.journals.single().seenCases)
        assertTrue(saved.records.single().hinted)
        assertEquals("两式相减为 0 = 1", saved.records.single().reason)
        assertNull(saved.session)
    }

    @Test
    fun blindRecallCanBeDeferredAndNeedsBothChoices() {
        val t = vm.catalog.topic("lin1")!!
        val x = vm.catalog.practice(Campus(), t)!!.copy(answers = listOf(0))
        runBlocking { store.campus { vm.catalog.finish(it.attach(x), x.id, now() - 86400000) } }
        see("隔日复测")
        app.onAllNodes(hasText("开始这一课")).assertCountEquals(0)
        hit("本节复测 · 隔日建议")
        hit("推迟到后天")
        until { latest.campus.reminders[t.id] == day() + 2 }
        see("开始这一课")
        runBlocking { store.campus { it.remind(t.id, null) } }
        hit("隔日复测 · 方程组何时无解")
        app.onAllNodes(hasText("无解，相减得到矛盾", true)).assertCountEquals(0)
        hit("没有，方向相同而截距不同")
        hit("3 = 1，出现矛盾")
        until { latest.campus.session?.basis == 0 }
        hit("提交答案")
        see("隔日独立答对")
        val s = db().campus
        assertNotNull(vm.catalog.independent(s, t))
        assertFalse(s.records.first().consulted)
        assertTrue(s.records.first().proof!!.selected.contains("矛盾"))
    }

    @Test
    fun roomToCardsKeepsMissesAndSeparatesApplication() {
        hit("试试其他学法")
        hit("帮我记住")
        hit("藏起名称")
        hit("　数据链路层", true)
        hit("换成卡片")
        see("位置回忆 0/1")
        hit("只练门口")
        hit("　物理层", true)
        hit("试试应用题")
        node(hasText("　网络层", true) and hasClickAction()).assertIsNotEnabled()
        fill(1, "查网络地址选择下一跳")
        until { latest.projects.single().reason.isNotBlank() }
        hit("　网络层", true)
        see("情境应用 1/1")
        val p = db().projects.single()
        assertTrue(p.asCards)
        assertEquals(3, p.log.size)
        assertFalse(p.log.last().right)
        assertEquals("一根网线", p.cards.first().thing)
    }

    @Test
    fun attemptsRetainChangedConditionsUncertaintyAndOriginal() {
        hit("试试其他学法")
        hit("对比两次尝试")
        fill(0, "只练第 6 小节")
        fun record(n: Int, speed: String, observation: String, noise: Boolean = false) {
            fill(1, speed)
            fill(2, observation)
            fill(3, "本人回听")
            if (noise) node(hasContentDescription("有噪声、遮挡或记录不完整")).performScrollTo().performClick()
            until { latest.projects.first().canAdd }
            hit("保存这次尝试")
            until { latest.projects.first().rounds.size == n }
        }
        record(1, "80", "抢拍")
        record(2, "60", "整齐")
        see("两次条件不同")
        record(3, "80", "听不清", true)
        see("无法判断差异")
        record(4, "80", "第 6 小节稳定")
        see("条件记录一致")
        hit("把差异变成研究问题")
        see("这次探索从哪儿来")
        see("抢拍")
        see("第 6 小节稳定")
        app.onAllNodes(hasText("听不清", true)).assertCountEquals(0)
        val saved = db().projects
        val original = saved.single { it.kind == ActivityKind.SKILL }
        val derived = saved.single { it.kind == ActivityKind.INQUIRY }
        assertEquals(4, original.rounds.size)
        assertEquals(listOf("抢拍", "第 6 小节稳定"), derived.relatedRows(original).map { it?.body })
        assertNull(derived.relatedRows(original.copy(rounds = original.rounds.drop(1))).first())
        assertEquals(
            saved.single { it.kind == ActivityKind.SKILL }.id,
            saved.single { it.kind == ActivityKind.INQUIRY }.parent,
        )
        hit("回到两次尝试")
        see("条件记录一致")
    }

    @Test
    fun evidenceDetourPreservesSecondSentenceAndStopsWhenAccessChanges() {
        val e = Entry(question = "报道的材料来源", source = "先介绍一封信。另一段来自采访。", note = "尚未写完的讨论")
        created.add(e.id)
        runBlocking { store.insert(e) }
        app.runOnIdle { vm.item(e.id) }
        hit("用这份资料继续")
        hit("选择原句")
        hit("S2")
        hit("对照原句")
        see("另一段来自采访")
        hit("补充研究信息")
        fun field(label: String, text: String) {
            val row =
                node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
            row.performScrollTo().performTextReplacement(text)
            app.waitForIdle()
        }
        field("想弄清的问题", "两项材料的上游是否相同")
        field("上游来源", "馆藏信")
        field("证据摘记", "私人摘记一")
        hit("加入证据表")
        until { latest.projects.single().rounds.size == 1 }
        field("上游来源", "馆藏信")
        field("证据摘记", "私人摘记二")
        hit("加入证据表")
        see("同源转述")
        hit("补一下基础")
        hit("方程组何时无解")
        hit("回到原句")
        see("刚才选中的原句 · S2")
        see("尚未写完的讨论")
        hit("回到对照原句")
        hit("验证、反思与提纲")
        hit("预览研究提纲")
        val preview = hasAnyAncestor(isDialog())
        node(hasText("依据索引", true) and preview)
        for (secret in listOf("私人摘记", "馆藏信", "另一段来自采访", "尚未写完的讨论")) {
            app.onAllNodes(hasText(secret, true) and preview).assertCountEquals(0)
        }
        hit("取消")
        runBlocking { store.restrict(e.id, true) }
        see("暂停展示引用")
        runBlocking { store.restrict(e.id, false) }
        see("暂停展示引用")
        assertNull(db().projects.single().origin!!.lookup(latest))
        assertTrue(db().receipts.none { it.entry == e.id })
    }
}
