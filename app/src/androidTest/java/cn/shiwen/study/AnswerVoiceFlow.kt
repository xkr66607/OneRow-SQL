package cn.shiwen.study

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AnswerVoiceFlow {
    @get:Rule val app = createComposeRule()

    @Test
    fun correctedVoiceIsAdoptedOnce() {
        Assume.assumeTrue(
            "Supply the speech fixture first",
            InstrumentationRegistry.getArguments().getString("voiceFixture") == "true",
        )
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val fd =
            instrumentation.uiAutomation.executeShellCommand(
                "cat /data/local/tmp/shiwen-voice-16k.pcm",
            )
        val pcm = ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.limited(1000000) }
        val text = LocalMedia.transcribe(instrumentation.targetContext, pcm)
        assertTrue(text.contains("图书馆"))
        val item = Entry(question = "平均每天多借几册？")
        var answer = Work(response = "按开放日计算")
        app.setContent {
            ReviewAnswerText(text, true, answer.response, {}) { adopted ->
                answer = answer.copy(response = adopted, dictated = true)
            }
        }
        app.onNode(hasSetTextAction()).performTextReplacement("每天多借4册")
        app.waitForIdle()
        assertEquals("按开放日计算", answer.response)
        app.onNodeWithText("把校对稿加到作答").performClick()
        app.waitForIdle()
        assertEquals("按开放日计算\n每天多借4册", answer.response)
        val saved = Practice.submit(item, answer, 0)
        val attempt = saved.attempts.single()
        assertEquals(Result.OPEN, attempt.original.result)
        assertTrue(attempt.submitted.dictated)
        assertFalse(codec.encodeToString(saved).contains(text))
        assertFalse(Practice.independent(saved, attempt))
    }
}
