package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PracticeRecordFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private lateinit var vm: StudyModel
    private val original = "原速 · 同一句"
    private val subject =
        Project(
            ActivityKind.SKILL,
            goal = "本人练习 · 不公开私有内容 73193",
            topic = "精听跟读",
            draft = RoundNote(condition = original),
        )
    private val latest
        get() = store.shelf.value

    private val project
        get() = latest.projects.first { it.id == subject.id }

    private val stored
        get() = latest.growth.works.filter { it.ref?.id == subject.id }

    private val entries = mutableSetOf<String>()
    private val recordings = mutableSetOf<String>()
    private var started = false

    @Before
    fun setup() {
        Assume.assumeTrue(
            "Isolated emulator only",
            Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.contains("sdk") ||
                Build.PRODUCT.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(15000) { vm.contentReady }
        Assume.assumeTrue(
            "Use a test device without a live account",
            vm.store === store && vm.studio == null,
        )
        runBlocking { store.beginProject(subject) }
        started = true
    }

    @After
    fun cleanup() {
        if (!started) return
        app.runOnIdle { vm.home() }
        runBlocking {
            store.journal { g -> g.copy(works = g.works.filterNot { it.ref?.id == subject.id }) }
            if (latest.projects.any { it.id == subject.id }) store.removeProject(subject.id)
            for (id in entries) if (latest.entry(id) != null) store.delete(id)
            for (id in recordings) if (latest.recording(id) != null) store.deleteLecture(id)
        }
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(12000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(text: String) {
        val n = node(hasText(text) and hasClickAction())
        app.waitForIdle()
        if (!n.isDisplayed()) n.performScrollTo()
        app.waitForIdle()
        n.assertIsEnabled().assertIsDisplayed().performClick()
        app.waitForIdle()
    }

    private fun see(text: String) = node(hasText(text, substring = true))

    private fun open() {
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        app.runOnIdle { vm.go(Place.PROJECT, subject.id) }
        see("我的两版练习")
    }

    private fun attach(help: Boolean = false) {
        val index = project.rounds.size
        runBlocking {
            store.attachTake(
                project.id,
                project.draft.id,
                ByteArray(288000) { i -> if (i % 2 == 0) 0 else (index + 15).toByte() },
            )
            val id = checkNotNull(project.draft.ref).id
            entries.add(id)
            recordings.add(checkNotNull(latest.entry(id)).anchor.recording)
            store.project(subject.id) { q ->
                q.copy(draft = q.draft.copy(review = "不公开练习自评 83271", help = help)).record()
            }
        }
        app.waitForIdle()
    }

    private fun archive(update: Boolean, help: String) {
        val label = if (update) "确认更新同一份档案" else "确认记入个人档案"
        hit(if (update) "重新核对档案记录" else "记录这两版到档案")
        see("核对本人练习")
        node(hasText(label) and hasClickAction()).assertIsNotEnabled()
        hit(help)
        node(hasText(label) and hasClickAction()).assertIsNotEnabled()
        val toggle = hasContentDescription("两版都是我的录音，我有权保留这份练习摘要") and hasClickAction()
        node(toggle).performScrollTo().performClick()
        hit(label)
        app.waitUntil(12000) { stored.singleOrNull()?.ref?.version == project.updated.toString() }
        app.waitUntil(9000) { app.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        app.waitForIdle()
        see("这组练习已在档案中")
    }

    @Test
    fun localSlowReturnAndPersonalArchive() {
        attach()
        attach(true)
        open()
        hit("标记较晚录音这段有噪声")
        see("所选片段有干扰，不可评")
        archive(false, "有提示")
        val initial = stored.single()
        assertTrue(initial.report.review.contains("不可评"))
        hit("慢练 0.75×")
        try {
            app.waitUntil(4000) { project.rehearsal?.slow == true }
        } catch (e: Throwable) {
            val now = project.rehearsal
            throw AssertionError("slow selection not saved, stage="+now?.stage+",slow="+now?.slow+
                ",revised="+(initial.ref?.version != project.updated.toString()), e)
        }
        see("不计原速表现")
        node(hasText("慢练 0.75×") and hasClickAction()).assertIsSelected()
        hit("只练这 8 秒")
        see("重录这一段")
        assertEquals("慢练 0.75× · 片段 · 8 秒 · 停顿 · " + original, project.draft.condition)
        attach()
        see("含慢练或慢放")
        assertFalse(initial.inspect(Portfolio.sources(latest)).ok)
        hit("回整段脱稿完成")
        see("脱稿录整段")
        assertEquals(original, project.draft.condition)
        attach()
        open()
        see("第 1、4 版")
        see("实际速度由本人核实")
        assertEquals(4, project.rounds.size)
        archive(true, "独立完成")
        val one = stored.single()
        assertEquals(initial.id, one.id)
        assertEquals(1, project.rounds[1].noise.size)
        val refs = Portfolio.sources(latest)
        assertEquals("自评记录", participation(one, one.inspect(refs).link))
        val text = publicPortfolio(listOf(one), refs, mapOf(one.id to "对照两次练习"))
        assertTrue(text.contains("仅自评"))
        for (word in
            listOf("73193", "83271", subject.id, "原速 · 同一句") + entries + recordings) assertFalse(
            text.contains(word),
        )
        hit("查看成长档案")
        see("两版个人练习")
        runBlocking { store.edit(entries.first()) { it.copy(protected = true) } }
        app.waitForIdle()
        val restricted = Portfolio.sources(latest)
        assertFalse(one.inspect(restricted).ok)
        assertTrue(runCatching { publicPortfolio(listOf(one), restricted, emptyMap()) }.isFailure)
        assertTrue(runCatching { Portfolio.export(listOf(one), restricted) }.isFailure)
    }
}
