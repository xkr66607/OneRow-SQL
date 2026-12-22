package cn.shiwen.study

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import cn.shiwen.core.Result
import java.security.MessageDigest
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith

/** N08. Two separate launches on adjacent local calendar days. Never resets the app or clock. */
@RunWith(AndroidJUnit4::class)
class OfflineOvernightFlow {
    private val app = createAndroidComposeRule<MainActivity>()
    private val phase
        get() = InstrumentationRegistry.getArguments().getString("overnight")

    private val test
        get() = InstrumentationRegistry.getInstrumentation()

    private val ctx
        get() = test.targetContext

    private val store
        get() = Store.get(ctx)

    private val mark
        get() = ctx.getSharedPreferences("test-n08-overnight-v1", Context.MODE_PRIVATE)

    private lateinit var vm: StudyModel
    private val date
        get() = LocalDate.now().toEpochDay()

    // The standard suite must skip this check before opening the activity.
    @get:Rule
    val rules: RuleChain =
        RuleChain.outerRule(
                object : ExternalResource() {
                    override fun before() {
                        assumeTrue("Explicit overnight phase required", !phase.isNullOrBlank())
                        require(phase == "start" || phase == "review")
                        check(
                            ctx.packageName == "cn.shiwen.study.debug" &&
                                Build.HARDWARE == "ranchu" &&
                                Build.VERSION.SDK_INT == 35,
                        )
                        offline()
                    }
                },
            )
            .around(app)

    private data class Card(
        val topic: String,
        val source: String,
        val key: String,
        val hint: String,
    ) {
        val prompt
            get() = source.replace(key, "［　　　］")
    }

    private val plot = Card("环湖样方实习", "环湖样方复查时，将编号铜牌固定在样方的西北角。", "西北角", "看图例里左上方的定位点。")
    private val bell = Card("声景调查笔记", "校园声景调查用蓝色贴纸标记自行车铃声。", "蓝色", "回想图例里与晴空相同的颜色。")
    private val cards = listOf(plot, bell)

    private fun offline() {
        assertEquals(
            1,
            Settings.Global.getInt(ctx.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0),
        )
        for (p in
            listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) assertEquals(
            p,
            PackageManager.PERMISSION_DENIED,
            ctx.checkSelfPermission(p),
        )
        assertEquals(date, day())
    }

    private fun snapshot(): Shelf = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    private fun Shelf.read(c: Card) = items.single { it.course == c.topic }

    private fun node(m: SemanticsMatcher, list: Boolean = false): SemanticsNodeInteraction {
        app.waitForIdle()
        if (list && app.onAllNodes(m).fetchSemanticsNodes().isEmpty()) {
            app.waitUntil(10000) {
                app.onAllNodes(hasScrollToIndexAction()).fetchSemanticsNodes().isNotEmpty()
            }
            app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(m)
        }
        try {
            app.waitUntil(15000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (ex: Throwable) {
            throw AssertionError("Missing " + m.description, ex)
        }
        val n = app.onAllNodes(m).onFirst()
        runCatching { n.performScrollTo() }
        return n.assertIsDisplayed()
    }

    private fun see(label: String) {
        node(hasText(label, substring = true))
    }

    private fun tap(m: SemanticsMatcher, list: Boolean = false) {
        node(m, list).performClick()
        app.waitForIdle()
    }

    private fun hit(label: String, list: Boolean = false) =
        tap(hasText(label) and hasClickAction() and isEnabled(), list)

    private fun back() = tap(hasContentDescription("返回"))

    private fun fill(label: String, text: String) {
        node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
            .performTextReplacement(text)
        app.waitForIdle()
    }

    // Each entry below requests just one permission. Never press Allow or change runtime grants.
    private fun deny(button: String, notice: String) {
        val ui = test.uiAutomation
        val info = ui.serviceInfo
        val old = info.flags
        val pkgs =
            listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        try {
            info.flags = old or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            ui.serviceInfo = info
            node(hasText(button) and hasClickAction() and isEnabled()).performClick()
            app.waitUntil(15000) {
                val dialog = ui.rootInActiveWindow ?: return@waitUntil false
                val owner = dialog.packageName?.toString() ?: return@waitUntil false
                if (owner !in pkgs) return@waitUntil false
                pkgs
                    .firstNotNullOfOrNull { pkg ->
                        dialog
                            .findAccessibilityNodeInfosByViewId(pkg + ":id/permission_deny_button")
                            .firstOrNull { it.isVisibleToUser && it.isEnabled }
                    }
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            see(notice)
            offline()
        } finally {
            info.flags = old
            ui.serviceInfo = info
        }
    }

    private fun refuseBoth() {
        hit("录课堂")
        hit("录视频")
        tap(hasContentDescription("同时录音"))
        tap(hasContentDescription("课堂允许且相关人员已同意"))
        deny("预览取景", "相机没有授权，未申请麦克风")
        app.onAllNodes(hasText("开始录像")).assertCountEquals(0)
        back()
        hit("不录音，只记问题")
        deny("语音输入", "未录音，仍可手输或手写。")
        assertFalse(LectureService.state.value.busy)
        assertTrue(runBlocking(Dispatchers.IO) { VideoArchive(store.db, ctx).list().isEmpty() })
    }

    private fun create(c: Card) {
        hit("文字挖空")
        fill("课程或主题 · 选填", c.topic)
        fill("材料原文", c.source)
        fill("想遮住的原词", c.key)
        fill("给自己的一步提示 · 选填", c.hint)
        see(c.prompt)
        hit("保存并继续学习")
        hit("先自己试试")
        hidden(c)
    }

    private fun hidden(c: Card) {
        see("我的答案")
        see(c.prompt)
        see("无提示")
        app.onAllNodes(hasText(c.key, substring = true)).assertCountEquals(0)
        app.onAllNodes(hasText(c.hint, substring = true)).assertCountEquals(0)
    }

    private fun submit(text: String, grade: Result) {
        fill("我的答案", text)
        hit("提交作答")
        see(grade.label)
    }

    private fun verifySource(c: Card, fromResult: Boolean) {
        if (fromResult) hit("查看判断依据")
        hit(if (fromResult) "回到原文" else "查看原文")
        see("已保存原文")
        see(c.source)
        back()
    }

    private fun queue(n: Int) {
        node(hasText("$n 个问题"), list = true)
        assertEquals(n, snapshot().personalDue(date).size)
    }

    private fun begin(today: Long) {
        check(mark.all.isEmpty() && snapshot().items.isEmpty()) { "Use a clean, dedicated install" }
        refuseBoth()
        create(plot)
        submit("东南角", Result.BAD)
        verifySource(plot, true)
        hit("加入明天")
        see("手动安排")
        see("${(today+1).date()} · 明天")
        hit("回到复习")
        hit("今日")
        hit("拍照提问")
        create(bell)
        hit("提示一步")
        see(bell.hint)
        submit(bell.key, Result.OK)
        see("用过提示")
        see("${(today+1).date()} · 明天")
        hit("回到复习")
        queue(0)
        val initial = snapshot()
        verifyFirstDay(initial, today)
        assertEquals(today, date)
        offline()
        // A test-only fingerprint, without the materials or response text. No writes to Store.
        val ok =
            mark
                .edit()
                .putLong("when", System.currentTimeMillis())
                .putString("zone", ZoneId.systemDefault().id)
                .putString("fingerprint", digest(initial))
                .commit()
        assertTrue(ok)
    }

    private fun digest(s: Shelf): String {
        val content = codec.encodeToString(s.items.sortedBy { it.id }).encodeToByteArray()
        return Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(content),
            Base64.NO_WRAP,
        )
    }

    private fun verifyFirstDay(s: Shelf, first: Long) {
        assertEquals(2, s.items.size)
        assertEquals(2, s.items.map { it.id }.distinct().size)
        assertTrue(s.lectures.isEmpty())
        for (c in cards) {
            val e = s.read(c)
            assertTrue(
                e.kind == Kind.CLOZE && !e.sample && !e.protected && e.accessible && !e.hidden,
            )
            assertEquals(c.source, e.source)
            assertEquals(c.key, e.answer)
            assertEquals(c.hint, e.hint)
            assertEquals(c.prompt, e.question)
            assertEquals(first, day(e.created))
            assertNull(e.draft)
            val a = e.attempts.single()
            assertEquals(c.prompt, a.prompt)
            assertEquals(first, day(a.at))
            assertEquals(first, a.onDay)
            assertEquals(if (c == plot) "东南角" else c.key, a.submitted.response)
            assertEquals(if (c == plot) Aid.NONE else Aid.HINT, a.submitted.help)
            assertEquals(if (c == plot) Result.BAD else Result.OK, a.original.result)
            assertFalse(Practice.independent(e, a))
            val due = first + 1
            val automatic = if (c == plot) Origin.ERROR else Origin.RETEST
            assertEquals(Plan(automatic, a.id, due), e.dueFrom(automatic))
            if (c == plot)
                assertEquals(Plan(Origin.PERSONAL, "user", due), e.dueFrom(Origin.PERSONAL))
            assertEquals(if (c == plot) 2 else 1, e.plans.size)
        }
    }

    private fun review(today: Long) {
        val stamped = mark.getLong("when", -1L)
        check(stamped > 0 && mark.getString("zone", null) == ZoneId.systemDefault().id)
        check(today == day(stamped) + 1) { "Requires the next local calendar day" }
        val started =
            System.currentTimeMillis() -
                (SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime())
        check(started > stamped && day(started) == today) {
            "Cold start the test on the second day"
        }
        val before = snapshot()
        verifyFirstDay(before, today - 1)
        assertEquals(mark.getString("fingerprint", null), digest(before))
        hit("复习")
        queue(2)
        hit(plot.prompt, list = true)
        see("${today.date()} · 今天")
        hit("再次自测")
        hidden(plot)
        app.onAllNodes(hasText("东南角", substring = true)).assertCountEquals(0)
        // Leave a real draft so opening the source marks this answer as assisted.
        fill("我的答案", "西南角")
        hit("稍后继续")
        app.waitUntil(12000) { store.shelf.value.read(plot).draft?.response == "西南角" }
        verifySource(plot, false)
        app.waitUntil(12000) { store.shelf.value.read(plot).draft?.help == Aid.EXAMPLE }
        hit("继续作答")
        see("看过讲解")
        submit(plot.key, Result.OK)
        see("上次写成　东南角")
        see("本次作答　" + plot.key)
        see("已于 ${today.date()} 完成")
        see("${(today+1).date()} · 明天")
        hit("回到复习")
        queue(1)
        hit(bell.prompt, list = true)
        hit("再次自测")
        hidden(bell)
        submit(bell.key, Result.OK)
        verifySource(bell, true)
        see("${(today+3).date()} · ")
        hit("回到复习")
        queue(0)
        val after = snapshot()
        assertEquals(2, after.items.size)
        assertEquals(4, after.items.flatMap { it.attempts }.map { it.id }.distinct().size)
        for (c in cards) {
            val old = before.read(c)
            val e = after.read(c)
            assertEquals(old.id, e.id)
            assertEquals(old.source, e.source)
            assertEquals(old.question, e.question)
            assertEquals(old.answer, e.answer)
            assertEquals(2, e.attempts.size)
            assertEquals(old.attempts.single(), e.attempts.first())
            assertNull(e.draft)
            val a = e.attempts.last()
            assertEquals(today, day(a.at))
            assertEquals(today, a.onDay)
            assertEquals(c.prompt, a.prompt)
            assertEquals(c.key, a.submitted.response)
            assertEquals(Result.OK, a.original.result)
            assertEquals(if (c == plot) Aid.EXAMPLE else Aid.NONE, a.submitted.help)
            assertEquals(c == bell, Practice.independent(e, a))
            if (c == plot) {
                assertEquals("西南角", a.submitted.initialAnswer?.response)
                assertEquals(
                    Plan(Origin.PERSONAL, "user", today, today),
                    e.dueFrom(Origin.PERSONAL),
                )
            }
            assertEquals(if (c == plot) 2 else 1, e.plans.size)
            val next = today + if (c == plot) 1 else 3
            assertEquals(Plan(Origin.RETEST, a.id, next), e.dueFrom(Origin.RETEST))
            assertNull(e.dueFrom(Origin.ERROR))
            assertEquals(next, checkNotNull(e.due))
        }
    }

    @Test
    fun coldStartAndReview() {
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(30000) { store.ready.value && vm.contentReady }
        check(vm.studio == null && !LectureService.state.value.busy)
        val today = date
        assertEquals(today, vm.today)
        if (phase == "start") begin(today) else review(today)
        offline()
        assertEquals(today, date)
        assertEquals(today, vm.today)
        assertNull(vm.studio)
        Log.i(
            "OfflineOvernight",
            "phase=$phase day=${today.date()} zone=${ZoneId.systemDefault()} cards=2 answers=${snapshot().items.sumOf{it.attempts.size}}",
        )
    }
}
