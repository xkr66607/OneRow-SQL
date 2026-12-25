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

/** These fixtures create and remove only entries created by this test, on an isolated emulator. */
@RunWith(AndroidJUnit4::class)
class WorkspaceStageTest {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val store get() = Store.get(context)
    private val shelf get() = store.shelf.value
    private lateinit var vm: StudyModel
    private val created = mutableSetOf<String>()
    private val tag = if (InstrumentationRegistry.getArguments().getString("workspaceEvidence") != null)
        "信号与系统" else "阶段验证·" + uid().take(7)
    private fun until(f: () -> Boolean) = app.waitUntil(15000, f)
    private fun node(m: SemanticsMatcher, index: Int = 0): SemanticsNodeInteraction {
        try { until { app.onAllNodes(m).fetchSemanticsNodes().size > index } }
        catch (ex: Throwable) { throw AssertionError("Missing: " + m.description, ex) }
        return app.onAllNodes(m)[index]
    }
    private fun see(text: String) = node(hasText(text, substring = true))
    private fun tap(text: String, index: Int = 0) {
        val target = node(hasText(text) and hasClickAction(), index)
        try { app.tapVisible(target, text) }
        catch (ex: Throwable) { throw AssertionError("Unable to tap " + text, ex) }
    }
    private fun write(label: String, text: String) {
        val field = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!field.isDisplayed()) field.performScrollTo()
        field.performTextReplacement(text)
        app.waitForIdle()
    }
    private fun readDb() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    // Opt-in, synthetic records only. Screenshots stay in this test installation's cache.
    private fun evidence(name: String) {
        val stage = InstrumentationRegistry.getArguments().getString("workspaceEvidence") ?: return
        require(Regex("[a-z0-9-]+").matches(stage))
        require(vm.studio == null && shelf.items.all { it.id in created })
        // Avoid capturing the snackbar over the next screen or a partially faded-in dialog.
        app.waitUntil(20000) {
            app.onAllNodes(hasText("关系已", substring = true)).fetchSemanticsNodes().isEmpty()
        }
        app.waitForIdle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(600, 8000)
        app.waitForIdle()
        val file = java.io.File(context.cacheDir, "workspace-" + stage + "-" + name + ".png")
        require(file.createNewFile())
        val capture = checkNotNull(automation.takeScreenshot())
        try {
            file.outputStream().use { check(capture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { capture.recycle() }
    }
    private fun create(title: String = "低通电路为什么会削弱高频信号？"): Entry {
        tap("新建任务")
        write("这次想完成什么？", title)
        write("原文或材料（可选）", "电阻与电容串联。输出接在电容两端。频率增加时，电容阻抗会降低。")
        write("所属课程（可选）", tag)
        tap("开始学习")
        until { vm.route.place == Place.STUDY_TASK && shelf.items.any { it.course == tag && it.question == title } }
        return shelf.items.first { it.course == tag && it.question == title }.also { created.add(it.id) }
    }

    @Before
    fun start() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        Assume.assumeTrue(context.packageName == "cn.shiwen.study.first")
        until { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue(vm.store === store)
        if (InstrumentationRegistry.getArguments().getString("workspaceEvidence") != null)
            require(shelf.items.isEmpty() && vm.studio == null)
        app.runOnIdle { vm.home() }
        see("新建任务")
    }

    @After
    fun clean() {
        if (!::vm.isInitialized || vm.store !== store || created.isEmpty()) return
        app.runOnIdle { vm.home() }
        runBlocking(Dispatchers.IO) {
            created.addAll(shelf.items.filter { it.course == tag }.map { it.id })
            shelf.projects.filter { it.origin?.id in created }.forEach { store.removeProject(it.id) }
            shelf.labs.filter { it.experiment?.parent?.id in created }.forEach { store.removeLab(it.id) }
            created.forEach { if (shelf.entry(it) != null) store.delete(it) }
        }
        assertFalse(readDb().desk.pages.any { it.id in created })
    }

    @Test fun independentDraftPerGoalAndSourcePersists() {
        val e = create()
        see("合上原文复现")
        write("我记得的内容", "先画出串联支路。")
        until { shelf.desk.page(e).draft("rebuild")?.first == "先画出串联支路。" }
        tap("查看原文")
        tap("切换原句")
        tap("S2")
        see("原文 S2")
        write("我记得的内容", "输出在电容上。")
        until { shelf.desk.page(e).draft("rebuild")?.first == "输出在电容上。" }
        tap("练技能")
        write("初试、条件和对照标准", "同样频率再测一次。")
        until { shelf.desk.page(e).draft("compare")?.first == "同样频率再测一次。" }
        tap("做研究")
        see("核对证据来源")
        tap("学知识")
        see("输出在电容上。")
        tap("星图")
        see("依据与进度")
        tap("继续这一步")
        see("输出在电容上。")
        val page = readDb().desk.page(e)
        assertEquals(3, page.drafts.size)
        assertEquals(1, page.segment)
        assertTrue(page.draft("rebuild")!!.help)
        assertEquals("先画出串联支路。", page.copy(segment = 0).draft("rebuild")!!.first)
        app.activityRule.scenario.recreate()
        until { vm.contentReady }
        see("输出在电容上。")
        tap("还有疑问")
        see("补一个前提")
        until { shelf.desk.page(e).rounds.size == 1 }
        assertTrue(readDb().desk.page(e).rounds.single().gap)
        assertTrue(readDb().entry(e.id)!!.attempts.isEmpty())
    }

    @Test fun adjustPauseAndRestoreSchedule() {
        evidence("home")
        val e = create()
        see("合上原文复现")
        evidence("task")
        tap("换个学法")
        see("采用建议")
        evidence("change")
        tap("3 分钟")
        tap("采用建议")
        see("约 3 分钟")
        write("我的解释", "先明确输入和输出。")
        until { shelf.desk.page(e).draft("explain") != null }
        tap("换个学法")
        tap("今天跳过")
        see("今天已跳过建议")
        tap("选择学法")
        tap("恢复今天的建议")
        see("先明确输入和输出。")
        tap("换个学法")
        tap("关闭本任务推荐")
        see("本任务已关闭推荐")
        tap("选择学法")
        tap("开启本任务推荐")
        see("先明确输入和输出。")
        assertFalse(readDb().desk.page(e).paused)
        assertTrue(readDb().entry(e.id)!!.attempts.isEmpty())
    }

    @Test fun originalSentenceThroughExperimentGuideAndProjects() {
        val e = create()
        tap("查看原文")
        tap("切换原句")
        tap("S2")
        see("原文 S2")
        write("我记得的内容", "草稿只留在任务里。")
        until { shelf.desk.page(e).draft("rebuild")?.first == "草稿只留在任务里。" }
        tap("用原句改条件")
        until { vm.route.place == Place.LAB }
        val lab = readDb().labs.first { it.id == vm.route.id }
        val ref = checkNotNull(lab.experiment?.parent)
        assertEquals(e.id, ref.id)
        assertEquals(1, ref.segment)
        assertTrue(ref.valid(shelf.entry(e.id)))
        tap("回到学习任务")
        see("草稿只留在任务里。")
        tap("继续原句实验")
        until { vm.route.id == lab.id }
        tap("回到学习任务")
        tap("分步辅导")
        until { vm.route.place == Place.GUIDE }
        assertEquals(ref.guide, vm.route.opt)
        tap("回到学习任务")
        tap("对照原句")
        until { vm.route.place == Place.PROJECT }
        val source = shelf.projects.first { it.id == vm.route.id }
        assertEquals(Pinpoint.from(e, 1), source.origin)
        assertEquals(listOf(source.origin), source.preview)
        tap("回到学习任务")
        tap("对比两次尝试")
        until { vm.route.place == Place.PROJECT }
        assertEquals(Pinpoint.from(e, 1), shelf.projects.first { it.id == vm.route.id }.origin)
        tap("回到学习任务")
        tap("问 AI 教师")
        until { vm.route.place == Place.TALK }
        assertEquals(1, vm.route.n)
        assertEquals("study", vm.route.opt)
        tap("本机分步辅导 · 不用配置")
        until { vm.route.place == Place.GUIDE }
        assertEquals(ref.guide, vm.route.opt)
        assertEquals(1, readDb().entry(e.id)!!.guidance.single { it.id == vm.route.opt }.segment)
        tap("回到学习任务")
        see("草稿只留在任务里。")
        assertTrue(readDb().entry(e.id)!!.chat.isEmpty())
    }

    @Test fun relationsAndWithdrawal() {
        val other = Entry(question = "电容的阻抗与频率有什么关系？", course = "大学物理")
        created.add(other.id)
        runBlocking(Dispatchers.IO) { store.startStudy(other, "study") }
        val e = create()
        tap("星图")
        tap("添加关系")
        write("筛选要关联的材料", other.question)
        val row = node(hasText(other.question) and hasClickAction() and !hasSetTextAction() and
            hasAnyAncestor(isDialog()))
        app.tapVisible(row, other.question)
        until { shelf.desk.edges.any { it.from == e.id && it.to == other.id && it.kind == "prior" } }
        assertTrue(readDb().desk.edges.any { it.from == e.id && it.to == other.id && it.kind == "prior" })
        tap("移除")
        until { shelf.desk.edges.none { it.from == e.id } }
        tap("撤销移除")
        until { shelf.desk.edges.any { it.from == e.id } }
        tap("继续这一步")
        tap("查看原文")
        tap("切换原句")
        tap("S2")
        see("原文 S2")
        write("我记得的内容", "对阻抗的理解还不完整。")
        until { shelf.desk.page(e).draft("rebuild")?.first == "对阻抗的理解还不完整。" }
        tap("还有疑问")
        write("我缺少的前提", "要弄清频率和容抗的关系。")
        until { shelf.desk.page(e).draft("prior")?.first == "要弄清频率和容抗的关系。" }
        app.runOnIdle { vm.home() }
        see("补一个前提")
        evidence("continue")
        tap("查看星图")
        see("先修 · 大学物理")
        evidence("stars")
        tap("继续这一步")
        see("要弄清频率和容抗的关系。")
        tap("去补先修")
        until { vm.route.id == other.id }
        see("回原任务")
        evidence("prior")
        write("我的解释", "频率提高时容抗反而变小。")
        until { shelf.desk.page(other).draft("explain")?.first == "频率提高时容抗反而变小。" }
        app.activityRule.scenario.recreate()
        see("频率提高时容抗反而变小。")
        tap("回原任务")
        until { vm.route.id == e.id }
        see("原文 S2")
        see("要弄清频率和容抗的关系。")
        assertEquals(1, readDb().desk.page(e).segment)
        tap("星图")
        runBlocking(Dispatchers.IO) { store.edit(other.id) { it.copy(protected = true) } }
        app.waitForIdle()
        assertTrue(StudyTasks(readDb()).neighbors(e.id).isEmpty())
        app.onAllNodes(hasText(other.question)).assertCountEquals(0)
        tap("继续这一步")
        see(e.question)
    }

    @Test fun fiveDoorsAndExistingToolsAreAccessible() {
        listOf("学习", "星图", "学习眼", "实验室", "我的").forEach { see(it) }
        val e = create()
        write("我记得的内容", "保留回来时的输入。")
        until { shelf.desk.page(e).draft("rebuild")?.first == "保留回来时的输入。" }
        for (label in listOf("学习眼", "实验室", "我的")) {
            app.runOnIdle { vm.home() }
            tap(label)
            tap("回到学习任务")
            see("保留回来时的输入。")
        }
        for ((title, place) in listOf("课程中心" to Place.COURSES, "资料库" to Place.LIBRARY, "复习计划" to Place.REVIEW)) {
            app.runOnIdle { vm.home() }
            tap(title)
            until { vm.route.place == place }
        }
    }
}
