package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PassageFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private lateinit var vm: StudyModel
    private var ready = false
    private val made = mutableSetOf<String>()
    private var prior = Campus()

    private fun snapshot() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    private fun until(fn: () -> Boolean) = app.waitUntil(12000, fn)

    @Before
    fun start() {
        Assume.assumeTrue(
            "Use a clean emulator",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        until { store.ready.value }
        app.waitForIdle()
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        Assume.assumeTrue("Do not replace existing projects", latest.projects.isEmpty())
        prior = latest.campus
        ready = true
    }

    @After
    fun cleanup() {
        if (!ready) return
        app.runOnIdle { vm.home() }
        runBlocking {
            latest.projects.forEach { store.removeProject(it.id) }
            made.forEach { store.delete(it) }
            store.campus { prior }
        }
        assertTrue(snapshot().projects.isEmpty())
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(name: String) {
        val row = node(hasText(name) and hasClickAction())
        runCatching { row.performScrollTo() }
        row.assertIsEnabled().assertIsDisplayed().performClick()
        app.waitForIdle()
    }

    private fun see(name: String) = node(hasText(name, true))

    private fun field(label: String, text: String) {
        val row = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        row.performScrollTo().performTextReplacement(text)
        app.waitForIdle()
    }

    private fun source(name: String, raw: String): Entry {
        val e = Entry(question = name, source = raw)
        made.add(e.id)
        runBlocking { store.insert(e) }
        app.runOnIdle { vm.item(e.id) }
        return e
    }

    @Test
    fun personalPairResumesAtBAndRespectsRevocation() {
        val a = source("新资料甲", "据《活动简报》，2023年大学生参与人数增长20%。")
        hit("加入对照")
        until { latest.projects.singleOrNull()?.rounds?.size == 1 }
        val p = snapshot().projects.single()
        assertEquals(a.id, p.activeEvidence?.ref?.id)
        assertEquals("", p.goal)
        app.onAllNodes(hasText("想弄清的问题")).assertCountEquals(0)
        val b = source("新资料乙", "据《活动简报》，2024年大学生参与率下降。")
        hit("加入上次对照")
        see("比例要看分母")
        see("可能用了同一份数据")
        hit("同一来源")
        until { latest.projects.single().comparisonOf()?.source == "same" }
        hit("暂不确定")
        until { latest.projects.single().comparisonOf()?.source == "unknown" }
        field("我的判断", "还要查分母")
        until { latest.projects.single().comparisonOf()?.thought == "还要查分母" }
        hit("存到笔记")
        hit("加入报告")
        until { latest.projects.single().manuscript != null }
        val saved = snapshot().projects.single()
        assertEquals(b.id, saved.activeEvidence?.ref?.id)
        assertEquals("还要查分母", saved.comparisonOf()?.note)
        assertEquals(2, saved.manuscript!!.draft.paragraphs.single().links.size)
        hit("回原文 乙")
        see("刚才选中的原句")
        hit("回到对照原句")
        see("回到材料 2").assertIsDisplayed()
        see("把两句放在一起读").assertIsDisplayed()
        see("已写对照判断")
        runBlocking { store.restrict(b.id, true) }
        see("暂停展示原句")
        app.onAllNodes(hasText("参与率下降", true)).assertCountEquals(0)
        assertEquals("还要查分母", snapshot().projects.single().comparisonOf()?.note)
    }

    @Test
    fun threeSourcesPauseWhenChoicesConflictAndKeepBothNotes() {
        val lines =
            listOf(
                "据《学习周报》，北区参与率同比下降。",
                "据《学习周报》，南区参与率环比未下降。",
                "据《学习周报》，东区参与率增长。",
            )
        val entries = lines.mapIndexed { i, raw ->
            Entry(question = "新简讯 " + (i + 1), source = raw)
        }
        made.addAll(entries.map { it.id })
        val pins = entries.map { Pinpoint.from(it) }
        val study = latest.copy(items = entries + latest.items)
        var p =
            Project(ActivityKind.INQUIRY)
                .addEvidence(study, pins.take(2))
                .confirmOrigin(study, "same")
                .updateComparison(study) { it.copy(thought = "北区与南区的基期还要复核。") }
        p =
            p.addEvidence(study, pins.drop(1)).confirmOrigin(study, "same").updateComparison(
                study,
            ) {
                it.copy(thought = "南区和东区的统计范围待查。")
            }
        runBlocking {
            entries.forEach { store.insert(it) }
            store.beginProject(p)
        }
        app.runOnIdle { vm.go(Place.PROJECT, p.id) }
        hit("切换已存依据 · 3 条")
        hit("换甲 · 材料 1")
        see("其他两两标注连接到同一来源")
        hit("不同来源")
        see("已暂停合并")
        assertEquals(3, snapshot().projects.single().originMap(latest).conflicts.size)
        hit("暂不确定")
        see("其他两两标注连接到同一来源")
        hit("换乙 · 材料 2")
        see("同比和环比的基期不同")
        see("北区与南区的基期还要复核")
        val result = snapshot().projects.single()
        assertEquals("南区和东区的统计范围待查。", result.comparisonOf(pins.drop(1))?.thought)
        assertEquals(1, result.rounds.map { it.family }.distinct().size)
    }

    @Test
    fun recallWithAndWithoutHelp() {
        source("经济学新定义", "机会成本是选择一项方案时放弃的最佳替代收益。")
        hit("机会成本")
        see("主动回忆")
        app.onAllNodes(hasText("机会成本", true)).assertCountEquals(0)
        hit("给一步提示")
        hit("换成卡片")
        field("回忆原词", "机会成本")
        hit("核对这次回忆")
        see("借助提示")
        hit("只练这个词")
        field("回忆原词", "机会成本")
        hit("核对这次回忆")
        see("未用提示写对 1 / 1")
        hit("取消这次安排")
        until { latest.projects.single().retrieval?.cues?.single()?.due == null }
        val review = snapshot().projects.single().retrieval!!
        assertEquals(listOf(false, true), review.log.map { it.help })
        assertTrue(review.log.all { it.right })
        assertTrue(review.typed.isEmpty())
    }

    @Test
    fun arrowAndSystemBackToOriginalRecordAssistance() {
        val e = source("本组月报指标", "本组到课率是实到人数除以应到人数。")
        hit("本组到课率")
        see("看见空缺")
        node(hasContentDescription("返回")).performClick()
        until { vm.route.place == Place.ITEM && vm.route.id == e.id }
        assertTrue(snapshot().projects.single().retrieval!!.hint)
        hit("继续上次回忆")
        see("已记下使用帮助")
        field("回忆原词", "本组到课率")
        hit("核对这次回忆")
        see("借助提示 · 原词一致")
        hit("只练这个词")
        see("上次看了提示")
        app.runOnIdle { app.activity.onBackPressedDispatcher.onBackPressed() }
        until { vm.route.place == Place.ITEM && vm.route.id == e.id }
        val saved = snapshot().projects.single().retrieval!!
        assertTrue(saved.hint)
        assertEquals(1, saved.log.size)
        assertTrue(saved.log.single().help)
    }

    @Test
    fun projectListDoesNotShowYesterdaysAnswer() {
        val e = source("送达用时", "本月中位数是全部记录按时长排序后的中间值。")
        val cue = KeywordReview.terms(e.source).first()
        val word = e.source.substring(cue.begin, cue.end)
        val review = KeywordReview(listOf(cue), typed = word).evaluate(e.source, now() - 86400000L)
        val p = KeywordReview.project(Pinpoint.from(e), "", listOf(cue)).copy(retrieval = review)
        runBlocking { store.beginProject(p) }
        app.runOnIdle { vm.home(Place.PROJECTS) }
        node(hasText("主动回忆 · 第 1 句", substring = true) and hasClickAction()).performClick()
        see("看见空缺")
        app.onAllNodes(hasText(word, substring = true)).assertCountEquals(0)
        field("回忆原词", word)
        hit("核对这次回忆")
        see("未用提示写对 2 / 2")
        assertEquals(day() + 3L, snapshot().projects.single().retrieval!!.cues.single().due)
    }

    @Test
    fun privateRecallResumesFromReviewWithoutPublishing() {
        Assume.assumeTrue("Keep existing review tasks", latest.privateQueue().isEmpty())
        val e = Entry(question = "这项成本怎么算？", source = "单位边际贡献等于单价减去单位变动成本。", protected = true)
        made.add(e.id)
        runBlocking { store.insert(e) }
        app.runOnIdle { vm.item(e.id) }
        see("只在本机练")
        app.onAllNodes(hasText("加入对照")).assertCountEquals(0)
        hit("单位边际贡献")
        see("本机回忆")
        hit("给一步提示")
        until { latest.entry(e.id)?.privateCues()?.singleOrNull()?.hint == true }
        field("回忆原词", "单位边际贡献")
        hit("核对这次回忆")
        see("借助提示 · 原词一致")
        hit("结束本机回忆")
        val first = snapshot()
        assertTrue(first.projects.isEmpty())
        assertFalse(portableRows(first).rows.containsKey("n/" + e.id))
        assertTrue(Access.exportable(first).none { it.id == e.id })
        assertEquals(e.id, first.privateQueue().single().id)
        app.runOnIdle { vm.home(Place.REVIEW) }
        hit("本机回忆 · 1 项待练")
        see("输入内容不保存")
        app.onAllNodes(hasText("单位边际贡献", true)).assertCountEquals(0)
        field("回忆原词", "单位边际贡献")
        hit("核对这次回忆")
        see("未用提示 · 原词一致")
        val saved = snapshot().entry(e.id)!!
        assertTrue(saved.protected)
        val record = saved.privateCues().single()
        assertEquals(day() + 1L, record.due)
        assertEquals(listOf(false, true), record.log.map { it.help })
        assertTrue(saved.plans.isEmpty() && saved.attempts.isEmpty())
        hit("取消这次安排")
        see("已取消安排")
        hit("移除这项回忆")
        hit("确认移除")
        until { latest.entry(e.id)?.privateRecall == null }
        assertEquals(e.source, snapshot().entry(e.id)?.source)
        assertTrue(snapshot().projects.isEmpty())
    }

    @Test
    fun regularAndProtectedQueuesAreSeparateAndHideAfterSuccess() {
        Assume.assumeTrue("Keep existing review tasks", latest.privateQueue().isEmpty())
        app.runOnIdle { vm.home(Place.REVIEW) }
        app.onAllNodes(hasText("本机回忆 · 1 项待练")).assertCountEquals(0)
        app.onAllNodes(hasText("到期回忆 · 先独立试试")).assertCountEquals(0)
        val regular = source("社团月报", "社团出勤率是实到人数除以应到人数。")
        val raw = "这次要按项目拆分间接费用。"
        val secret = Entry(question = "保密的练习", source = raw, protected = true)
        made.add(secret.id)
        runBlocking { store.insert(secret) }
        app.runOnIdle { vm.item(secret.id) }
        hit("S1 · 换一句")
        val offset = raw.indexOf("项目拆分")
        node(hasContentDescription("在原句里划词")).performSemanticsAction(
            SemanticsActions.SetSelection,
        ) {
            it(offset, offset + 4, false)
        }
        hit("遮住所选词")
        see("本机回忆")
        hit("给一步提示")
        until { latest.privateQueue().size == 1 }
        hit("结束本机回忆")
        app.runOnIdle { vm.item(regular.id) }
        hit("社团出勤率")
        hit("给一步提示")
        field("回忆原词", "社团出勤率")
        hit("核对这次回忆")
        see("借助提示 · 原词一致")
        app.runOnIdle { vm.home(Place.REVIEW) }
        app.onAllNodes(hasText("到期回忆 · 先独立试试")).assertCountEquals(1)
        app.onAllNodes(hasText("本机回忆 · 1 项待练")).assertCountEquals(1)
        hit("到期回忆 · 先独立试试")
        see("上次看了提示")
        app.onAllNodes(hasText("社团出勤率", true)).assertCountEquals(0)
        field("回忆原词", "社团出勤率")
        hit("核对这次回忆")
        see("未用提示写对 1 / 1")
        app.runOnIdle { vm.home(Place.REVIEW) }
        app.onAllNodes(hasText("到期回忆 · 先独立试试")).assertCountEquals(0)
        hit("本机回忆 · 1 项待练")
        field("回忆原词", "项目拆分")
        hit("核对这次回忆")
        see("借助提示 · 原词一致")
        val stored = snapshot()
        assertEquals(1, stored.projects.size)
        assertFalse(portableRows(stored).rows.containsKey("n/" + secret.id))
        hit("结束本机回忆")
    }

    @Test
    fun secondInputKeepsTheFirstPinnedSource() {
        val before = latest.items.map { it.id }
        val first = source("甲的月报", "据《活动周报》，2024年大学生参与人数下降。")
        try {
            hit("加入对照")
            hit("加第二份原文")
            see("材料甲 · 已保留 S1")
            app.onAllNodes(hasText("材料甲正文")).assertCountEquals(0)
            field("材料乙标题", "乙的周报")
            field("材料乙正文", "这是背景。据《活动周报》，2024年大学生参与率上升。")
            hit("放入对读区")
            see("比例要看分母")
            val preview = snapshot().projects.single().displayPins()
            assertEquals(first.id, preview.first().id)
            assertEquals(1, preview.last().segment)
            hit("加入对照")
            until { latest.projects.singleOrNull()?.rounds?.size == 2 }
            assertEquals(2, snapshot().projects.single().documents.size)
        } finally {
            latest.items
                .filter { it.id !in before && it.question == "乙的周报" }
                .forEach { made.add(it.id) }
        }
    }

    @Test
    fun semesterRecallMasksTheTitleAndReturnsToTheExactLesson() {
        val start = latest.workbook
        Assume.assumeTrue("Keep existing course work", start == Workbook())
        val before = latest.items.map { it.id }
        try {
            app.runOnIdle { vm.go(Place.SEMESTER, "enterprise", "6.2") }
            hit("单位边际贡献")
            see("看见空缺")
            app.onAllNodes(hasText("单位边际贡献", true)).assertCountEquals(0)
            assertEquals("course:enterprise~6.2", snapshot().projects.single().topic)
            hit("回本节 · 记为帮助")
            until {
                vm.route.place == Place.SEMESTER &&
                    vm.route.id == "enterprise" &&
                    vm.route.opt == "6.2"
            }
            assertEquals(true, snapshot().projects.single().retrieval?.hint)
            hit("继续上次回忆")
            field("回忆原词", "单位边际贡献")
            hit("核对这次回忆")
            see("借助提示 · 原词一致")
            hit("回本节")
            see("用单位边际贡献评价模式")
            hit("单价")
            see("看见空缺")
            node(hasContentDescription("返回")).performClick()
            until {
                vm.route.place == Place.SEMESTER &&
                    vm.route.id == "enterprise" &&
                    vm.route.opt == "6.2"
            }
            assertTrue(snapshot().projects.first().retrieval!!.hint)
        } finally {
            app.runOnIdle { vm.home() }
            latest.items
                .filter { it.id !in before && it.course == "章节摘录" }
                .forEach { made.add(it.id) }
            runBlocking { store.workbook { start } }
        }
    }

    @Test
    fun selectedOccurrenceWinsAndKeepsTheSurroundingChapter() {
        val start = latest.workbook
        Assume.assumeTrue("Keep existing course work", start == Workbook())
        val before = latest.items.map { it.id }
        try {
            app.runOnIdle { vm.go(Place.SEMESTER, "enterprise", "6.2") }
            val raw = "单一产品下，单位边际贡献＝单价－单位变动成本。期间结余＝销量×单位边际贡献－固定成本。单位贡献为正时，保本量＝期间固定成本÷单位边际贡献。"
            val word = "单位边际贡献"
            val offset = raw.indexOf(word, raw.indexOf('。'))
            node(hasText(raw)).performSemanticsAction(SemanticsActions.SetSelection) {
                it(offset, offset + word.length, false)
            }
            see("优先遮住刚才划出的词")
            hit(word)
            see("期间结余")
            app.onAllNodes(hasText(word, true)).assertCountEquals(0)
            val saved = snapshot().projects.single()
            assertEquals(1, saved.origin!!.segment)
            val clip = saved.origin!!.excerpt(snapshot())!!
            assertEquals(raw, clip.e.source)
            assertTrue(clip.before!!.contains("单一产品"))
            assertTrue(clip.after!!.contains("保本量"))
            assertEquals(word, saved.retrieval!!.answer(clip.text))
        } finally {
            app.runOnIdle { vm.home() }
            latest.items
                .filter { it.id !in before && it.course == "章节摘录" }
                .forEach { made.add(it.id) }
            runBlocking { store.workbook { start } }
        }
    }

    @Test
    fun segmentAndWholeTake() {
        val p = Project(ActivityKind.SKILL, goal = "练习停顿")
        val recordings = mutableSetOf<String>()
        try {
            runBlocking {
                store.beginProject(p)
                repeat(2) {
                    val draft = latest.projects.single().draft
                    store.attachTake(
                        p.id,
                        draft.id,
                        ByteArray(288000) { i -> if (i % 2 == 0) 0 else 32 },
                    )
                    val id = latest.projects.single().draft.ref!!.id
                    made.add(id)
                    recordings.add(latest.entry(id)!!.anchor.recording)
                    store.project(p.id) { q ->
                        q.copy(draft = q.draft.copy(condition = "自然速度", review = "自评")).record()
                    }
                }
            }
            app.runOnIdle { vm.go(Place.PROJECT, p.id) }
            hit("标记较早录音这段有噪声")
            see("当前片段含噪声标记，不可评")
            assertEquals(Clip(0,8000),snapshot().projects.single().rounds.first().noise.single())
            app.onAllNodes(hasText("估算较早录音的低音量间隔", true)).assertCountEquals(0)
            hit("慢练 0.75×")
            see("不计原速表现")
            app.onAllNodes(hasText("估算较晚录音的低音量间隔", true)).assertCountEquals(0)
            hit("只练这 8 秒")
            see("重录这一段")
            assertTrue(snapshot().projects.single().draft.condition.contains("慢练 0.75× · 片段 · 8 秒"))
            hit("回整段脱稿完成")
            see("脱稿录整段")
            assertEquals("自然速度", snapshot().projects.single().draft.condition)
            assertFalse(snapshot().projects.single().rehearsal!!.slow)
            val data =
                runBlocking(Dispatchers.IO) { store.db.audio(recordings.first(), Clip(1000, 9000)) }
            assertEquals(256000, data.size)
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking { recordings.forEach { store.deleteLecture(it) } }
        }
    }
}
