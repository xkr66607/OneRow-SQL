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
class SubstitutionFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)
    private val shelf get() = store.shelf.value
    private val title = "换元回查 · " + uid().take(8)
    private val warning = "换元后沿用了原上下限"
    private val frame = hasContentDescription("换元依据框 · 标记 1")

    private fun until(check: () -> Boolean) = app.waitUntil(12000, check)

    private fun find(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun tap(text: String) {
        app.tapVisible(find(hasText(text) and hasClickAction() and isEnabled()), text)
    }

    private fun see(text: String) {
        val n = find(hasText(text))
        if (!n.isDisplayed()) n.performScrollTo()
        app.waitForIdle()
        n.assertIsDisplayed()
    }

    private fun type(label: String, text: String) {
        val n = find(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        app.waitForIdle()
        n.assertIsDisplayed().performTextReplacement(text)
        app.waitForIdle()
    }

    private fun noHints() {
        app.waitForIdle()
        app.onAllNodes(hasText(warning)).assertCountEquals(0)
        app.onAllNodes(hasText("我会先换回 x")).assertCountEquals(0)
        app.onAllNodes(hasText("换元上下限怎么写")).assertCountEquals(0)
        app.onAllNodes(frame).assertCountEquals(0)
    }

    @Test
    fun confirmBothRowsReturnToXAndCorrectOnlyTheLimits() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        until { store.ready.value }
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue(vm.store === store && vm.studio == null && shelf.items.none { it.question == title })
        val first = "u=2x+1，x:0→2"
        val copied = "u:0→2"
        val fixed = "u:1→5"
        try {
            tap("拍照提问")
            tap("多页推导草稿")
            type("草稿名称", title)
            tap("打开空白纸")
            see("推导草稿")
            val id = shelf.items.single { it.question == title }.id
            fun book() = shelf.entry(id)!!.ink!!
            val board = find(hasContentDescription("连续书写画布"))
            board.performScrollTo()
            app.waitForIdle()
            board.performTouchInput {
                swipe(percentOffset(.1f, .06f), percentOffset(.38f, .15f), 180)
            }
            until { shelf.entry(id)?.ink?.strokes?.size == 1 }
            val original = book().strokes
            tap("第1行")
            tap("推导")
            type("这步算式", first + "\n" + copied)
            tap("拆成 2 行待核")
            until { book().steps.size == 2 }
            tap("确认这行文字")
            until { book().active!!.checked }
            tap("2 · 推导")
            tap("确认这行文字")
            until { book().steps.all { it.checked } }
            noHints()
            tap("边写边查")
            see(warning)
            find(frame).assertExists()
            app.toggleComparison("我会先换回 x", true, ::book)
            see("换回原变量再代入")
            see("恢复换元核对")
            app.toggleComparison("恢复换元核对", false, ::book)
            see(warning)
            val plan = "我打算换回原变量再代入"
            type("指着这里想问什么", plan)
            until { book().active?.ask == plan }
            see("换回原变量再代入")
            type("指着这里想问什么", "")
            until { book().active?.ask == "" }
            see(warning)
            tap("暂停")
            until { book().paused }
            noHints()
            tap("继续书写")
            see(warning)
            tap("独立训练")
            until { book().mode == "独立训练" }
            noHints()
            tap("交卷并试算")
            see(warning)
            find(frame).assertExists()
            app.onAllNodes(hasText("只改这一步")).assertCountEquals(0)
            tap("边写边查")
            tap("只改这一步")
            type("修正后这一行", fixed)
            tap("确认改字并复核")
            see("换元上下限相符")
            val saved = runBlocking(Dispatchers.IO) { store.db.snapshot().entry(id)!!.ink!! }
            assertEquals(original, saved.strokes)
            assertEquals(listOf(first, fixed), saved.steps.map { it.text })
            assertEquals(copied, saved.active!!.prior.single().text)
            assertEquals(copied, saved.active!!.submissions.single().text)
            assertEquals("", saved.active!!.ask)
            assertEquals("", saved.active!!.ignored)
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking { shelf.items.singleOrNull { it.question == title }?.let { store.delete(it.id) } }
        }
    }
}
