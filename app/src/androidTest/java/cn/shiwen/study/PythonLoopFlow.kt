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
class PythonLoopFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)
    private val shelf get() = store.shelf.value
    private lateinit var vm: StudyModel
    private var ready = false
    private val question = "增加上界后为什么恰好读到北坡记录的 3？"

    private fun until(check: () -> Boolean) = app.waitUntil(12000, check)
    private fun snapshot() = runBlocking(Dispatchers.IO) { store.db.snapshot() }
    private fun notebook() = shelf.labs.singleOrNull()?.loop?.python

    @Before
    fun start() {
        Assume.assumeTrue(Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"))
        until { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue(shelf.labs.isEmpty() && shelf.items.none { it.question == question })
        ready = true
    }

    @After
    fun clean() {
        if (!ready) return
        app.runOnIdle { vm.home() }
        runBlocking {
            shelf.items.filter { it.question == question && it.protected }.forEach { store.delete(it.id) }
            shelf.labs.filter { it.loop?.python != null }.forEach { store.removeLab(it.id) }
        }
    }

    private fun find(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + matcher.description, t)
        }
        return app.onAllNodes(matcher).onFirst()
    }

    private fun tap(text: String) {
        app.tapVisible(find(hasText(text) and hasClickAction() and isEnabled()), text)
    }

    private fun see(text: String) {
        val n = find(hasText(text, substring = true))
        if (!n.isDisplayed()) n.performScrollTo()
        app.waitForIdle()
        n.assertIsDisplayed()
    }

    private fun type(label: String, text: String) {
        val n = find(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        n.assertIsDisplayed().performTextReplacement(text)
        app.waitForIdle()
    }

    @Test
    fun onlyDeleteTheSelectedExperimentAfterConfirmation() {
        tap("我的实验")
        tap("推演我的 Python")
        until { notebook() != null }
        val saved = snapshot().labs.single()
        tap("所有实验")
        val label = "删除实验 " + saved.name
        fun request() {
            val button = hasContentDescription(label) and hasClickAction()
            app.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(button)
            app.tapVisible(find(button), label)
            see("删除这组实验？")
        }
        request()
        tap("取消")
        assertEquals(saved.id, snapshot().labs.single().id)
        request()
        tap("删除实验")
        until { shelf.labs.isEmpty() }
        assertTrue(snapshot().labs.isEmpty())
    }

    @Test
    fun testACompetingExplanationAgainstTheActualBound() {
        tap("我的实验")
        tap("推演我的 Python")
        val code = PythonLoop.example.replace("daily", "visits")
        type("我的 Python 程序", code)
        tap("核对变量和范围")
        type("逐轮或最终预测", "34")
        tap("确认范围，保存并核对")
        see("终点从 3 改成 4")
        see("多读 visits[3] = 3")
        tap("改一个条件再预测")
        type("我的 Python 程序", code.replace("1, 3", "1, 4"))
        tap("核对变量和范围")
        type("逐轮或最终预测", "24 31 34")
        tap("确认范围，保存并核对")
        see("逐轮预测都相符")
        until { notebook()?.runs?.size == 2 }
        val answers = snapshot().labs.single().loop!!.python!!.runs
        assertEquals(listOf(31,34), answers.map { it.trace.result })
        assertEquals(listOf(34), answers.first().guesses)
    }

    @Test
    fun predictChangeReplayAndAskLocally() {
        tap("我的实验")
        tap("推演我的 Python")
        val code = PythonLoop.example.replace("daily", "rain")
        type("我的 Python 程序", code.replace("1, 3", "5, 8"))
        tap("核对变量和范围")
        see("第 2 轮下标 6 越界")
        assertTrue(snapshot().labs.single().loop!!.python!!.runs.isEmpty())
        type("我的 Python 程序", code)
        tap("核对变量和范围")
        see("不含终点 3")
        find(hasText("确认范围，保存并核对") and hasClickAction()).assertIsNotEnabled()
        type("逐轮或最终预测", "24,30")
        tap("确认范围，保存并核对")
        see("第 2 轮首次偏差")
        see("各轮结果 · 24 → 31")
        tap("下一轮")
        see("current 从 20 变为 24")
        tap("回到第一处偏差")
        see("current 从 24 变为 31")
        tap("退一轮")
        until { notebook()?.current?.cursor == 1 }
        type("断点轮次", "2")
        tap("跳到这一轮")
        see("输出 31")
        type("本次复盘", "要保留上一轮结果")
        tap("保存本次复盘")
        until { notebook()?.current?.note == "要保留上一轮结果" }
        tap("改一个条件再预测")
        type("我的 Python 程序", code.replace("1, 3", "1, 4"))
        tap("核对变量和范围")
        see("不含终点 4")
        type("逐轮或最终预测", "34")
        tap("确认范围，保存并核对")
        see("只核对最终值")
        see("第 3 轮开始不同")
        see("各轮结果 · 24 → 31 → 34")
        type("断点轮次", "3")
        tap("跳到这一轮")
        see("输出 34")
        val saved = snapshot().labs.single().loop!!.python!!
        assertEquals(2, saved.runs.size)
        assertEquals(3, saved.current!!.cursor)
        assertEquals(2, saved.previous!!.firstMiss!!.round)

        tap("所有实验")
        app.onAllNodes(hasScrollToIndexAction()).onFirst()
            .performScrollToNode(hasText("我的 Python 推演"))
        tap("我的 Python 推演")
        see("输出 34")
        tap("回放第 1 次")
        see("初始化 · current = 20")
        see("要保留上一轮结果")
        tap("回放第 2 次")
        see("第 2 次推演 · 第 0 / 3 轮")
        type("断点轮次", "3")
        tap("跳到这一轮")
        see("current 从 31 变为 34")
        tap("从这一轮追问")
        type("本轮问题", question)
        assertTrue(snapshot().items.none { it.question == question })
        tap("确认存为本机疑问")
        until { shelf.items.any { it.question == question } && vm.route.place == Place.GUIDE }
        val stored = snapshot()
        val card = stored.items.single { it.question == question }
        assertTrue(card.protected)
        assertTrue(card.source.contains("第 3 轮"))
        assertFalse(card.source.contains("rain = ["))
        val rows = portableRows(stored)
        assertTrue("n/" + card.id in rows.privateIds)
        assertTrue("a/labs/" + stored.labs.single().id in rows.privateIds)
        assertTrue(rows.rows.values.none { it.contains("rain = [") || it.contains(question) })
    }
}
