package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EffectiveFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private fun db() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    private fun find(m: SemanticsMatcher): SemanticsNodeInteraction {
        app.waitForIdle()
        try {
            app.waitUntil(12000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (err: Throwable) {
            throw AssertionError("Missing " + m.description, err)
        }
        val item = app.onAllNodes(m).onFirst()
        runCatching { item.performScrollTo() }
        return item
    }

    private fun hit(name: String, part: Boolean = false) {
        find(hasText(name, substring = part) and hasClickAction()).assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun toggle(name: String) {
        find(hasContentDescription(name) and hasClickAction()).performClick()
        app.waitForIdle()
    }

    private fun see(name: String) {
        find(hasText(name, substring = true)).assertExists()
    }

    private fun day(label: String, d: LocalDate) {
        val match = hasText(label)
        find(hasSetTextAction() and (match or hasAnyDescendant(match)))
            .performTextReplacement(d.toString())
        app.waitForIdle()
    }

    @Test
    fun futureClassOnlyAndSourceLoss() {
        Assume.assumeTrue(
            "Emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        val vm = app.runOnIdle { ViewModelProvider(app.activity)[StudyModel::class.java] }
        Assume.assumeTrue(
            "Leave existing rules and sessions alone",
            vm.studio == null && latest.term.effective.isEmpty(),
        )
        val old = Entry(question = "F11 旧教学通知", source = "作业须交纸质副本。")
        val current = Entry(question = "F11 新教学通知", source = "作业须交电子副本。")
        val today = LocalDate.now()
        val start = today.plusMonths(1).withDayOfMonth(5)
        val course = "F11 甲校·三班"
        fun task(name: String, day: LocalDate, group: String = course, kind: String = "交付") =
            Todo(
                name,
                group,
                kind,
                day.toString(),
                "16:00",
                basis = listOf(Basis(body = "测试通知 " + name)),
            )
        val prior = task("F11 第一稿", start.minusDays(1))
        val second = task("F11 第二稿", start)
        val third = task("F11 第三稿", start.plusDays(5))
        val tasks =
            listOf(
                prior,
                second,
                third,
                task("F11 别班", start, course + "乙班"),
                task("F11 读书", start, kind = "阅读"),
            )
        val ids = tasks.map { it.id }.toSet()
        var ruleId: String? = null
        fun active() = latest.term.effective.single()
        try {
            runBlocking {
                store.insert(old)
                store.insert(current)
                store.agenda { it.copy(tasks = tasks + it.tasks) }
            }
            app.runOnIdle { vm.go(Place.AGENDA) }
            hit("规则变更")
            hit("登记新旧规则")
            hit("旧版来源")
            hit("资料 · F11 旧教学通知", true)
            hit("新版来源")
            hit("资料 · F11 新教学通知", true)
            day("旧版发布日期", today.minusDays(40))
            day("旧版生效日", today.minusDays(30))
            day("新版发布日期", today)
            day("新版生效日", start)
            hit("范围基准任务")
            hit("交付 · F11 第二稿", true)
            toggle("本范围全部适用")
            see("生效后仍未到期的相关安排 · 2 项")
            find(hasText("保存本机追踪") and hasClickAction()).assertIsNotEnabled()
            toggle("我已逐句核对发布者、日期和适用范围")
            hit("保存本机追踪")
            see("受影响的未来任务 · 2 项")
            ruleId = active().id
            val saved = db()
            assertEquals(active(), saved.term.effective.single())
            assertEquals(
                listOf(second.id, third.id),
                active().ruleState(saved.term, saved.ruleSources()).affected.map { it.task.id },
            )
            day("按日期查版本", start.minusDays(1))
            see("这天适用旧版")
            day("按日期查版本", start)
            see("这天适用新版")
            hit("本项沿用旧版")
            see("本项已选沿用旧版")
            hit("本项用新版")
            see("本项已选新版")
            assertEquals(2, db().term.effective.single().decisions.size)
            hit("更正日期与范围")
            day("新版生效日", start.plusDays(5))
            see("生效后仍未到期的相关安排 · 1 项")
            toggle("我已逐句核对发布者、日期和适用范围")
            hit("确认更正并重算")
            see("受影响的未来任务 · 1 项")
            assertEquals(
                third.id,
                active().ruleState(latest.term, latest.ruleSources()).affected.single().task.id,
            )
            hit("暂停来源")
            see("来源暂停")
            hit("已核对来源，恢复")
            see("受影响的未来任务 · 1 项")
            hit("退订本规则")
            see("已退订")
            assertTrue(active().ruleState(latest.term, latest.ruleSources()).pending.isEmpty())
            hit("重新订阅")
            see("受影响的未来任务 · 1 项")
            hit("关闭")
            app.runOnIdle { vm.go(Place.AGENDA, prior.id) }
            see("本项仍适用旧版")
            hit("查看适用版本")
            see("这天适用旧版")
            runBlocking { store.delete(current.id) }
            see("来源已更正、删除或受限")
            see("此版原件不可用")
            app.onAllNodes(hasText(current.question, substring = true)).assertCountEquals(0)
            app.onAllNodes(hasText(current.source, substring = true)).assertCountEquals(0)
            hit("删除追踪")
            hit("确认删除追踪")
            app.waitUntil(10000) { latest.term.effective.isEmpty() }
            assertNotNull(latest.entry(old.id))
            assertEquals(ids, db().term.tasks.filter { it.id in ids }.map { it.id }.toSet())
        } finally {
            app.runOnIdle { vm.home() }
            runBlocking {
                store.agenda { t ->
                    t.copy(
                        tasks = t.tasks.filterNot { it.id in ids },
                        effective = t.effective.filterNot { it.id == ruleId || it.anchor in ids },
                    )
                }
                for (e in listOf(old, current)) if (latest.entry(e.id) != null) store.delete(e.id)
            }
        }
    }
}
