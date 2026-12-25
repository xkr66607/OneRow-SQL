package cn.shiwen.study

import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.Workbook
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

/** Build with -PfirstRunTest and opt in with -e firstLearning true on the offline emulator. */
@RunWith(AndroidJUnit4::class)
class FirstLearningFlow {
    private val app = createAndroidComposeRule<MainActivity>()
    private val input
        get() = InstrumentationRegistry.getInstrumentation()

    private val store
        get() = Store.get(input.targetContext)

    private val book
        get() = store.shelf.value.workbook

    private val taps = mutableListOf<String>()
    private var fields = 0

    // Skip before launching MainActivity on ordinary runs.
    @get:Rule
    val optIn = TestRule { test, description ->
        object : Statement() {
            override fun evaluate() {
                Assume.assumeTrue(
                    InstrumentationRegistry.getArguments().getString("firstLearning") == "true",
                )
                Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
                Assume.assumeTrue(input.targetContext.packageName == "cn.shiwen.study.first")
                Assume.assumeTrue(
                    (input.targetContext.applicationInfo.flags and
                        ApplicationInfo.FLAG_DEBUGGABLE) != 0,
                )
                app.apply(test, description).evaluate()
            }
        }
    }

    private fun until(ok: () -> Boolean) = app.waitUntil(15000, ok)

    // No semantic click, hidden scroll or off-screen fallback. The footer and body may
    // both offer the same step. Use only a target whose centre is actually visible.
    private fun visible(m: SemanticsMatcher): SemanticsNodeInteraction {
        val nodes = app.onAllNodes(m)
        until { nodes.fetchSemanticsNodes().isNotEmpty() }
        app.waitForIdle()
        for (i in nodes.fetchSemanticsNodes().indices) {
            val n = nodes[i]
            if (!n.isDisplayed()) continue
            val full = n.getUnclippedBoundsInRoot()
            val shown = n.getBoundsInRoot()
            val x = (full.left + full.right) / 2
            val y = (full.top + full.bottom) / 2
            if (x > shown.left && x < shown.right && y > shown.top && y < shown.bottom) return n
        }
        throw AssertionError("No visible centre for " + m.description)
    }

    private fun button(text: String) = visible(hasText(text) and hasClickAction() and isEnabled())

    private fun tap(label: String, node: SemanticsNodeInteraction = button(label)) {
        node.assertIsEnabled().performTouchInput {
            down(center)
            advanceEventTime(64)
            up()
        }
        taps.add(label)
    }

    private fun back() {
        input.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        app.waitForIdle()
    }

    @Test
    fun homeToPowerSeriesByTouch() {
        until { store.ready.value }
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue(
            "Use an empty guest workbook",
            vm.studio == null &&
                vm.store === store &&
                book == Workbook() &&
                store.shelf.value.items.all { it.sample },
        )
        assertEquals(Place.TODAY, vm.route.place)
        visible(hasText("今天，想学会什么？"))
        val start = button("直接找课")
        val lesson = hasText("我已经算出收敛半径 R=1，为什么作业还标出两个没有核对的端点？")
        val question = hasText("收敛半径是多少？", substring = true)
        val example = hasText("例题推演") and isSelected()
        val search = "搜课程、教材、章节或笔记"
        var visitId: String? = null
        var draftId: String? = null
        try {
            val begin = SystemClock.elapsedRealtime()
            tap("直接找课", start)
            val field =
                visible(
                    hasSetTextAction() and (hasText(search) or hasAnyDescendant(hasText(search))),
                )
            tap(search, field)
            field.assertIsFocused().performTextInput("高数幂级数")
            fields++
            tap("幂级数", visible(hasText("幂级数") and hasText("12.3", true) and hasClickAction()))
            visible(lesson)
            val firstMs = SystemClock.elapsedRealtime() - begin
            val firstTaps = taps.size
            val page = vm.route
            assertEquals(Place.SEMESTER, page.place)
            assertEquals("calculus", page.id)
            assertEquals("12.3", page.opt)
            until { book.visits.singleOrNull()?.lesson == "12.3" }
            visitId = book.visits.single().id
            tap("例题推演")
            visible(example)
            until { book.visits.single().section == "example" }
            tap("推演 · 第 1 步")
            val requestMs = SystemClock.elapsedRealtime() - begin
            until { vm.route.place == Place.SITTING }
            visible(question)
            val shownMs = SystemClock.elapsedRealtime() - begin
            val draft = book.drafts.single()
            draftId = draft.id
            assertEquals(Place.SITTING, vm.route.place)
            assertEquals(draft.id, vm.route.id)
            assertEquals("s:12.3:0", draft.items.single().key)
            assertFalse(draft.items.single().done)
            // Count the search focus tap and one text entry separately. No timed backtracks.
            Log.i(
                "FirstLearning",
                "section=12.3 firstQuestionMs=$firstMs firstActions=${firstTaps + fields} " +
                    "stepRequestMs=$requestMs stepShownMs=$shownMs actions=${taps.size + fields} taps=${taps.size} " +
                    "manualFields=$fields retries=${taps.size - taps.distinct().size} backtracks=0",
            )

            // Deliberate interruption checks are outside the timings above.
            back()
            visible(lesson)
            visible(example)
            assertEquals(page, vm.route)
            button("继续作答").performTouchInput {
                down(center)
                advanceEventTime(60)
                cancel()
            }
            app.waitForIdle()
            assertEquals(page, vm.route)
            val link = visible(hasText("12.1 ", true) and hasClickAction())
            val top = link.getUnclippedBoundsInRoot().top
            link.performTouchInput {
                down(center)
                moveTo(center.copy(y = 0f), 48L)
                moveTo(center.copy(y = -height.toFloat()), 64L)
                advanceEventTime(120)
                up()
            }
            app.waitForIdle()
            assertTrue(
                "Scroll must move the prerequisite link",
                link.getUnclippedBoundsInRoot().top < top,
            )
            assertEquals(page, vm.route)
            visible(example)
            tap("继续作答")
            until { vm.route.place == Place.SITTING }
            visible(question)
            assertEquals(draft.id, vm.route.id)
            assertEquals(draft.id, book.drafts.single().id)
            back()
            visible(example)
            back()
            visible(hasText("找课"))
            assertEquals(Place.COURSES, vm.route.place)
            Log.i("FirstLearning", "cancelledPress=ok interruptedTap=ok systemBack=ok sameDraft=ok")
        } finally {
            // Never reset the library. Remove only this empty-workbook run's untouched
            // draft and visit, including the case of an assertion just after navigation.
            runBlocking {
                store.workbook { w ->
                    val visit =
                        w.visits.singleOrNull()?.takeIf {
                            it.course == "calculus" &&
                                it.lesson == "12.3" &&
                                (visitId == null || it.id == visitId)
                        }
                    val draft =
                        w.drafts.singleOrNull()?.takeIf {
                            it.course == "calculus" &&
                                it.form == "step" &&
                                (draftId == null || it.id == draftId) &&
                                it.items.singleOrNull()?.let { row ->
                                    row.key == "s:12.3:0" && !row.done
                                } == true
                        }
                    w.copy(
                        visits = w.visits.filterNot { it.id == visit?.id },
                        drafts = w.drafts.filterNot { it.id == draft?.id },
                    )
                }
            }
        }
    }
}
