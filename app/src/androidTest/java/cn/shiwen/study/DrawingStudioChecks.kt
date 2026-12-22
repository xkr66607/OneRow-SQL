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
class DrawingStudioChecks {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ctx
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val store
        get() = Store.get(ctx)

    private val w
        get() = store.shelf.value.workbook

    private val lessons = setOf("3.1", "4.3", "5.2")
    private lateinit var vm: StudyModel

    private fun ready(fn: () -> Boolean) = app.waitUntil(22000, fn)

    private fun readBook() = runBlocking(Dispatchers.IO) { store.db.snapshot().workbook }

    @Before
    fun start() {
        Assume.assumeTrue(
            "Synthetic emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        ready { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        ready { vm.contentReady }
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            ready { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            throw AssertionError("Missing " + m.description + " at " + vm.route.place, e)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(m: SemanticsMatcher) {
        val n = node(m and hasClickAction() and isEnabled())
        if (!n.isDisplayed()) runCatching { n.performScrollTo() }
        n.assertIsDisplayed().performClick()
    }

    private fun hit(label: String) = hit(hasText(label))

    private fun see(label: String) = node(hasText(label, substring = true))

    private fun open(id: String) {
        app.runOnIdle { vm.go(Place.SEMESTER, "drawing", id) }
        ready { vm.route.place == Place.SEMESTER && vm.route.id == "drawing" && vm.route.opt == id }
        hit("三视图实验台")
    }

    private fun option(letter: String) = hit(hasContentDescription("选项 $letter ", substring = true))

    private fun submit(number: Int, correct: Boolean = true, assisted: Boolean = false) {
        hit("核对这张投影图")
        ready { w.sheets.count { it.course == "drawing" && it.form == "projection" } == number }
        val result =
            w.sheets.first { it.course == "drawing" && it.form == "projection" }.results.single()
        assertEquals(if (correct) "yes" else "no", result.status)
        assertEquals(assisted, result.help)
        see(if (correct) "与模型投影一致" else "橙色格与模型不符")
    }

    @Test
    fun independentRayCheckForAllPracticeSheets() {
        val info = vm.semesters.single { it.id == "drawing" }
        val c = ctx.assets.open("curriculum/drawing.json").use { info.read(it.readBytes()) }
        val geometry =
            c.lessons.flatMap { l ->
                l.tasks.mapNotNull { q -> readBlockObject(q.question)?.let { it to q } }
            }
        assertEquals(9, geometry.size)
        assertEquals(9, geometry.map { it.first.code }.distinct().size)
        for ((model, task) in geometry) {
            assertTrue(model.name, model.valid(task))
            assertFalse(model.valid(task.copy(correct = ((task.correct ?: 0) + 1) % 4)))
            for (view in listOf("主视", "左视", "俯视")) {
                val grid = silhouette(view, model.project(view))
                grid.forEachIndexed { r, row ->
                    row.forEachIndexed { col, covered ->
                        var cast = false
                        for (y in 0..2) for (x in 0..3) for (z in 0 until model.heights[y][x]) {
                            if (
                                (view == "俯视" && x == col && y == r) ||
                                    (view == "主视" && x == col && z == 2 - r) ||
                                    (view == "左视" && y == col && z == 2 - r)
                            )
                                cast = true
                        }
                        assertEquals("${model.name} $view $r $col", cast, covered)
                    }
                }
            }
        }
        assertNull(readBlockObject("缺少模型"))
        val first = geometry[3].first
        val second = geometry[8].first
        assertEquals(first.project("主视"), second.project("主视"))
        assertEquals(first.project("左视"), second.project("左视"))
        assertNotEquals(first.project("俯视"), second.project("俯视"))
    }

    @Test
    fun drawRecoverTraceRetryAndReview() {
        Assume.assumeTrue(
            "Keep existing drawing work",
            w.visits.none { it.course == "drawing" } &&
                w.drafts.none { it.course == "drawing" } &&
                w.sheets.none { it.course == "drawing" },
        )
        try {
            open("3.1")
            see("从前排看台阶")
            hit("右转")
            val figure =
                node(
                    hasContentDescription("方块模型", substring = true) and
                        hasStateDescription("方位 2，低视角"),
                )
            assertNotNull(figure.fetchSemanticsNode())
            hit("左转")
            hit("抬高视角")
            node(
                hasContentDescription("方块模型", substring = true) and hasStateDescription("方位 1，高视角"),
            )
            hit("降低视角")
            node(hasText("核对这张投影图")).assertIsNotEnabled()
            hit("沿投射线看 · 记提示")
            see("沿线柱高 2、2、1")
            hit(hasContentDescription("下一条投射线"))
            see("沿线柱高 2、1、1")
            option("A")
            ready { w.drafts.any { it.form == "projection" && it.items.first().pick == 0 } }
            assertTrue(readBook().drafts.any { it.form == "projection" && it.items.single().help })
            hit("回到本节")
            see("有草稿")
            app.runOnIdle { vm.home() }
            app.waitForIdle()
            open("3.1")
            node(hasContentDescription("选项 A ", substring = true)).assertIsSelected()
            submit(1, correct = false, assisted = true)
            hit("查看这道题的答卷")
            ready { vm.route.place == Place.MARKED }
            hit("回讲义补这一步")
            ready { vm.route.place == Place.SEMESTER }
            hit("三视图实验台")
            hit(hasText("1 · 主视", substring = true))
            option("B")
            submit(2, assisted = true)
            hit("下一幅")
            option("D")
            submit(3)
            hit("下一幅")
            option("A")
            submit(4)
            hit("回到本节讲义")
            see("已作答 3 / 3")
            var total = 4
            for ((l, picks) in listOf("4.3" to "BAC", "5.2" to "CBD")) {
                open(l)
                for ((i, letter) in picks.withIndex()) {
                    option(letter.toString())
                    submit(++total)
                    hit(if (i == 2) "回到本节讲义" else "下一幅")
                }
                see("已作答 3 / 3")
            }
            val records = readBook()
            assertEquals(
                10,
                records.sheets.count { it.course == "drawing" && it.form == "projection" },
            )
            assertFalse(records.drafts.any { it.course == "drawing" })
        } finally {
            app.runOnIdle { vm.home() }
            app.waitForIdle()
            runBlocking {
                store.workbook { b ->
                    b.copy(
                        visits =
                            b.visits.filterNot { it.course == "drawing" && it.lesson in lessons },
                        sheets =
                            b.sheets.filterNot {
                                it.course == "drawing" &&
                                    it.form == "projection" &&
                                    it.lesson in lessons
                            },
                        drafts =
                            b.drafts.filterNot {
                                it.course == "drawing" &&
                                    it.form == "projection" &&
                                    it.lesson in lessons
                            },
                    )
                }
            }
            assertFalse(readBook().sheets.any { it.course == "drawing" && it.form == "projection" })
        }
    }
}
