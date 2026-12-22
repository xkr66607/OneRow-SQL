package cn.shiwen.study

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.pm.PackageManager
import android.media.AudioManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** F18. All modes run inside the actual research tab. Only live mode can record. */
@RunWith(AndroidJUnit4::class)
class IdeaVoiceFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val instrumentation
        get() = InstrumentationRegistry.getInstrumentation()

    private val args
        get() = InstrumentationRegistry.getArguments()

    private val ctx
        get() = instrumentation.targetContext

    private val store
        get() = Store.get(ctx)

    private val audio
        get() = checkNotNull(ctx.getSystemService(AudioManager::class.java))

    private val permission
        get() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)

    private val initial = Manuscript(PaperDraft("测试 · 阅读室入口"))
    private val project =
        Project(ActivityKind.INQUIRY, goal = initial.draft.title, manuscript = initial)
    private val paper
        get() = checkNotNull(store.shelf.value.projects.single { it.id == project.id }.manuscript)

    private fun saved() =
        runBlocking(Dispatchers.IO) {
            checkNotNull(store.db.snapshot().projects.single { it.id == project.id }.manuscript)
        }

    private fun waitFor(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(24000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (failure: Throwable) {
            throw AssertionError("Missing " + m.description, failure)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun press(label: String) {
        val button = waitFor(hasText(label) and hasClickAction() and isEnabled())
        runCatching { button.performScrollTo() }
        button.assertIsDisplayed().assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun field(label: String) =
        waitFor(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))

    private fun edit(label: String, value: String) {
        field(label).performScrollTo().performTextReplacement(value)
        app.waitForIdle()
    }

    private fun draft() =
        field("待整理的想法").fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    // Do not rely solely on button labels. Check the isolated emulator's active recording list,
    // including while the activity is stopped and there is no foreground Compose hierarchy.
    private fun recording(expected: Boolean) {
        val end = SystemClock.elapsedRealtime() + 8000
        while (
            audio.activeRecordingConfigurations.isNotEmpty() != expected &&
                SystemClock.elapsedRealtime() < end
        ) SystemClock.sleep(80)
        assertEquals(
            "Microphone active",
            expected,
            audio.activeRecordingConfigurations.isNotEmpty(),
        )
    }

    private fun open() {
        press("口述或手输想法")
        assertEquals("", draft())
        waitFor(hasText("写入选中内容") and hasClickAction()).assertIsNotEnabled()
    }

    private fun live() {
        check(args.getString("silentMic") == "true") { "Use a silent virtual microphone" }
        assertEquals(PackageManager.PERMISSION_GRANTED, permission)
        fun start() {
            open()
            press("语音输入")
            waitFor(hasText("停止并识别") and hasClickAction()).assertIsEnabled()
            recording(true)
        }

        start()
        press("丢弃口述草稿")
        recording(false)

        start()
        press("版本")
        recording(false)
        press("想法")

        start()
        val activity = app.activityRule.scenario
        activity.moveToState(Lifecycle.State.CREATED)
        try {
            recording(false)
        } finally {
            activity.moveToState(Lifecycle.State.RESUMED)
        }

        start()
        SystemClock.sleep(1200)
        press("停止并识别")
        recording(false)
        waitFor(hasText("没听清，请换个安静的位置或输入文字。"))
        waitFor(hasText("语音输入") and hasClickAction()).assertIsEnabled()
        assertEquals("", draft())
        assertEquals(initial, saved())
    }

    private fun denied() {
        assertEquals(PackageManager.PERMISSION_DENIED, permission)
        open()
        val automation = instrumentation.uiAutomation
        val info = automation.serviceInfo
        val flags = info.flags
        val packages =
            listOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        try {
            info.flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
            automation.serviceInfo = info
            waitFor(hasText("语音输入") and hasClickAction()).performScrollTo().performClick()
            app.waitUntil(12000) {
                val window = automation.rootInActiveWindow ?: return@waitUntil false
                val name = window.packageName?.toString() ?: return@waitUntil false
                if (name !in packages) return@waitUntil false
                val deny = packages.firstNotNullOfOrNull { pkg ->
                    window
                        .findAccessibilityNodeInfosByViewId(pkg + ":id/permission_deny_button")
                        .firstOrNull { it.isVisibleToUser && it.isEnabled }
                }
                deny?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            waitFor(hasText("未录音，仍可手输或手写。"))
            assertEquals(PackageManager.PERMISSION_DENIED, permission)
            app.onAllNodes(hasText("停止并识别")).assertCountEquals(0)
            recording(false)
            assertEquals(initial, saved())
        } finally {
            info.flags = flags
            automation.serviceInfo = info
        }
    }

    private fun fixture() {
        check(args.getString("voiceFixture") == "true") { "Prepare the test-speech fixture first" }
        val fd =
            instrumentation.uiAutomation.executeShellCommand(
                "cat /data/local/tmp/shiwen-voice-16k.pcm",
            )
        val pcm = ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.limited(640000) }
        val transcript =
            try {
                LocalMedia.transcribe(ctx, pcm)
            } finally {
                pcm.fill(0)
            }
        assertTrue(transcript.contains("图书馆"))
        open()
        // The virtual mic is silent. Place the decoder output at the editable boundary.
        // This separately tests local decoding, not microphone-to-text accuracy.
        edit("待整理的想法", transcript)
        assertEquals(transcript, draft())
        assertEquals(initial, saved())
    }

    private fun confirm(mode: String) {
        val title = if (mode == "fixture") "我想做图书馆入口提示。" else "我想做自习室入口提示。"
        val difference = "新标志更容易被看见。"
        val counter = "反例是入口临时关闭。"
        val measure = "比较两周问路人次。"
        val ignored = "这句话只作临时备忘。"
        edit("待整理的想法", title + difference + counter + measure + ignored)
        val skip = app.onAllNodes(hasText("暂不采用") and hasClickAction())
        skip.assertCountEquals(5)
        skip[4].performScrollTo().assertIsEnabled().performClick()
        app.waitForIdle()
        assertEquals(initial, saved())
        press("写入选中内容")
        app.waitUntil(12000) { paper.thought.angle == title }
        val chosen = saved().thought
        assertEquals(title, chosen.angle)
        assertEquals(difference, chosen.difference)
        assertEquals(counter, chosen.counter)
        assertEquals(measure, chosen.measure)
        edit("想法作者", "演练作者")
        edit("保留或淘汰理由", "需按相同时段补测")
        press("选为课题")
        app.waitUntil(12000) { paper.thought.status == "选为课题" && paper.thought.issue().isBlank() }
        press("保留并转入正文")
        app.waitUntil(12000) { paper.ideas.size == 1 }
        val result = saved()
        assertEquals("演练作者", result.ideas.single().author)
        assertEquals("需按相同时段补测", result.ideas.single().reason)
        val paragraph = result.draft.paragraphs.last()
        assertEquals(title, paragraph.heading)
        assertEquals(difference, paragraph.text)
        assertEquals(counter, paragraph.reason)
        assertEquals(measure, paragraph.speak)
        assertFalse(result.toString().contains(ignored))
        assertFalse(result.toString().contains("今天"))
    }

    @Test
    fun recordingReviewAndCommit() {
        assumeTrue(
            "Isolated debug emulator only",
            ctx.packageName == "cn.shiwen.study.debug" &&
                Build.HARDWARE == "ranchu" &&
                Build.VERSION.SDK_INT == 35,
        )
        val mode = args.getString("ideaVoice") ?: "manual"
        lateinit var vm: StudyModel
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(15000) { store.ready.value && vm.contentReady }
        assumeTrue(
            "Use a guest session without active recordings",
            vm.studio == null && !LectureService.state.value.busy,
        )
        assumeTrue("Do not touch existing projects", store.shelf.value.projects.isEmpty())
        val before = permission
        try {
            if (mode == "live" || mode == "denied") recording(false)
            runBlocking(Dispatchers.IO) { store.beginProject(project) }
            app.runOnIdle { vm.go(Place.PROJECT, project.id, "paper/想法") }
            when (mode) {
                "live" -> live()
                "denied" -> denied()
                "fixture" -> fixture()
                "manual" -> {
                    open()
                    edit("待整理的想法", "只写草稿。")
                    press("丢弃口述草稿")
                    assertEquals(initial, saved())
                    open()
                }
                else -> error("Unknown ideaVoice mode")
            }
            confirm(mode)
            assertEquals(before, permission)
            if (mode == "live" || mode == "denied") recording(false)
        } finally {
            app.runOnIdle { vm.home() }
            app.waitForIdle()
            if (store.shelf.value.projects.any { it.id == project.id })
                runBlocking(Dispatchers.IO) { store.removeProject(project.id) }
        }
    }
}
