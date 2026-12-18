package cn.shiwen.study

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

/** Synthetic / silent audio input on a dedicated virtual device only. */
@RunWith(AndroidJUnit4::class)
class LectureChecks {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()

    @Test
    fun recordPauseAndDeleteKeepsPrivateNote() {
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("silentMic") == "true")
        val ctx = app.activity
        val store = Store.get(ctx)
        app.waitUntil(10000) { store.ready.value }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val already =
            ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        if (!already)
            automation.grantRuntimePermission(ctx.packageName, Manifest.permission.RECORD_AUDIO)
        var item: Entry? = null
        var id = ""
        try {
            app.runOnIdle { id = LectureService.start(ctx, "测试 · 录课边界", false) }
            app.waitUntil(10000) { LectureService.state.value.elapsed >= 1600 }
            app.waitUntil(8000) { store.shelf.value.recording(id) != null }
            app.onNodeWithText("刚刚没听懂").assertIsDisplayed().assertIsEnabled().performClick()
            app.waitUntil(8000) { store.shelf.value.items.any { it.anchor.recording == id } }
            val created = store.shelf.value.items.single { it.anchor.recording == id }
            item = created
            val undo = app.onNodeWithText("撤销 " + stamp(created.anchor.markMs) + " 的标记")
            undo.performScrollTo().performClick()
            app.waitUntil(8000) { store.shelf.value.entry(created.id) == null }
            assertTrue(LectureService.state.value.busy)
            app.onNodeWithText("暂停").assertIsDisplayed().performClick()
            app.waitUntil(5000) { LectureService.state.value.paused }
            app.onNodeWithText("刚刚没听懂").assertIsNotEnabled()
            val cut = LectureService.state.value.elapsed
            val note =
                Entry(
                    question = "能否回听？",
                    note = "我自己的记录",
                    source = "测试转写",
                    anchor = Anchor(recording = id, markMs = 500),
                )
            item = note
            val mark = Entry(question = "误点", anchor = Anchor(recording = id, markMs = 200))
            runBlocking {
                store.insert(mark)
                store.undoMarker(mark)
                assertNull(store.shelf.value.entry(mark.id))
                store.insert(note)
                assertTrue(runCatching { store.undoMarker(note) }.isFailure)
                assertEquals(note, store.shelf.value.entry(note.id))
            }
            LectureService.resume()
            app.waitUntil(8000) { LectureService.state.value.elapsed > cut + 1300 }
            LectureService.finishRecording()
            app.waitUntil(8000) { !LectureService.state.value.busy }
            val talk = checkNotNull(store.shelf.value.recording(id))
            assertTrue(talk.ended)
            assertEquals(listOf(cut), talk.gaps)
            val clip = Cut.forEntry(note, talk)
            assertEquals(cut, clip.end)
            assertEquals(clip.length * 32, store.db.audio(id, clip).size.toLong())
            runBlocking { store.deleteLecture(id) }
            val updated = checkNotNull(store.shelf.value.entry(note.id))
            assertEquals(note.note, updated.note)
            assertTrue(updated.anchor.recording.isEmpty() && updated.source.isEmpty())
            assertTrue(runCatching { store.db.audio(id, clip) }.isFailure)
        } finally {
            LectureService.finishRecording()
            runBlocking {
                item?.let { store.delete(it.id) }
                if (store.shelf.value.recording(id)?.ended == true) store.deleteLecture(id)
            }
        }
    }
}
