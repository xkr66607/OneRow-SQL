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
class PortfolioFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        app.waitForIdle()
        if (app.onAllNodes(m).fetchSemanticsNodes().isEmpty())
            runCatching {
                app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(m)
            }
        app.waitUntil(10000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        val n = app.onAllNodes(m).onFirst()
        runCatching { n.performScrollTo() }
        return n
    }

    private fun hit(s: String) {
        node(hasText(s) and hasClickAction()).assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun toggle(s: String) {
        node(hasContentDescription(s) and hasClickAction()).performClick()
        app.waitForIdle()
    }

    @Test
    fun publicPreviewAndConfirmedWithdrawal() {
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        Assume.assumeTrue(
            "Leave existing sessions alone",
            vm.studio == null && latest.growth.works.isEmpty(),
        )
        val row =
            CourseResult(
                "t:a",
                0,
                "内部答案",
                false,
                "lesson",
                "yes",
                "内部试题",
                1,
                "作答",
                "参考解答",
                "解释",
                "讲评",
            )
        val sheet =
            CourseSheet(
                course = "calculus",
                version = "v2",
                lesson = "lesson",
                name = "本机成绩",
                form = "quiz",
                results = listOf(row),
            )
        val link = Workbook(sheets = listOf(sheet)).courseProofs().single()
        val report =
            Statement(
                uid(),
                "整理数据",
                "2026 春季",
                "测试成绩",
                "只留自己看的角色",
                "导师评语",
                "独立完成",
                "小组署名",
                now(),
                now(),
            )
        val work = Artifact(report, ref = link.ref)
        val file = Portfolio.export(listOf(work), listOf(link))
        try {
            runBlocking {
                store.workbook { it.copy(sheets = listOf(sheet) + it.sheets) }
                store.journal { it.put(work) }
            }
            app.runOnIdle { vm.go(Place.PORTFOLIO) }
            node(hasText("高等数学 · lesson", substring = true)).assertExists()
            toggle("选入 测试成绩")
            hit("预览公开版")
            app.onAllNodes(hasText(report.role, substring = true)).assertCountEquals(0)
            node(hasText("导出公开版文字") and hasClickAction()).assertIsNotEnabled()
            hit("整理错题")
            val screenshotText =
                node(hasText("个人作品选录", substring = true))
                    .fetchSemanticsNode()
                    .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
                    .joinToString(" ") { it.text }
            assertTrue(screenshotText.contains("未用提示答对 1 / 1"))
            assertTrue(screenshotText.contains("整理错题"))
            for (s in
                listOf(
                    report.title,
                    report.role,
                    report.by,
                    report.review,
                    row.question,
                    row.answer,
                )) assertFalse(screenshotText.contains(s))
            toggle("已核对本人分工与公开范围")
            node(hasText("导出公开版文字") and hasClickAction()).assertIsEnabled()
            hit("关闭")
            hit("撤回展示")
            app.waitUntil(10000) { latest.growth.works.singleOrNull()?.revoked == true }
            hit("通知旧副本")
            val code = latest.growth.works.single().withdrawalCode()
            node(hasText(code)).assertExists()
            hit("关闭")
            app.runOnIdle { vm.home() }
            runBlocking {
                store.journal { g ->
                    file.merge(g.copy(works = g.works.filterNot { it.id == work.id })).next
                }
            }
            app.runOnIdle { vm.go(Place.PORTFOLIO) }
            hit("核对撤回")
            val label = hasText("原作者提供的撤回核对码")
            node(hasSetTextAction() and (label or hasAnyDescendant(label)))
                .performTextReplacement(code)
            node(hasText("核对并移除这份副本") and hasClickAction()).assertIsNotEnabled()
            toggle("我已向原作者核实")
            hit("核对并移除这份副本")
            app.waitUntil(10000) { work.id in latest.growth.removed }
            assertEquals(0, file.merge(latest.growth).added)
            assertTrue(latest.workbook.sheets.any { it.id == sheet.id })
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.journal { g ->
                    g.copy(
                        works = g.works.filterNot { it.id == work.id },
                        removed = g.removed - work.id,
                    )
                }
                store.workbook { w -> w.copy(sheets = w.sheets.filterNot { it.id == sheet.id }) }
            }
        }
    }
}
