package cn.shiwen.study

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

@RunWith(AndroidJUnit4::class)
class AnswerAttachmentFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val before = mutableSetOf<String>()
    private var oldProfile: Profile? = null

    @Before
    fun setup() {
        Assume.assumeTrue(
            "Isolated emulator only",
            Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.contains("sdk") ||
                Build.PRODUCT.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        val old = store.shelf.value
        before.addAll(old.items.map { it.id })
        oldProfile = old.profile
        app.waitForIdle()
    }

    @After
    fun cleanup() {
        oldProfile?.let { profile ->
            runBlocking {
                store.shelf.value.items.filter { it.id !in before }.forEach { store.delete(it.id) }
                store.settings { profile }
            }
        }
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        app.waitUntil(12000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        app.waitForIdle()
        return app.onAllNodes(m).onFirst()
    }

    private fun see(text: String) = node(hasText(text, substring = true))

    private fun hit(text: String) {
        val n = node(hasText(text) and hasClickAction())
        app.tapVisible(n,text)
    }

    private fun fill(i: Int, text: String) {
        val n = app.onAllNodes(hasSetTextAction())[i]
        runCatching { n.performScrollTo() }
        n.performTextReplacement(text)
        app.waitForIdle()
    }

    @Test
    fun initialBeforeHintReasonObjectionAndPhotoRemoval() {
        hit("拍照提问")
        hit("文字挖空")
        see("想遮住的原词")
        fill(0, "图书馆统计")
        fill(1, "上周借出100册，本周借出120册。")
        fill(2, "120")
        hit("保存并继续学习")
        hit("先自己试试")
        see("我的答案")
        fill(0, "111")
        fill(1, "先照抄竖线")
        hit("口述作答")
        see("只录本人的作答")
        hit("返回作答")
        hit("手写推导")
        node(hasContentDescription("手写区域")).assertIsDisplayed().performTouchInput {
            swipe(topLeft + androidx.compose.ui.geometry.Offset(45f, 60f), center, 450)
        }
        hit("用这页")
        see("随答卷保存的图")
        val item = store.shelf.value.items.single { it.id !in before }
        val image = checkNotNull(item.draft).artwork
        assertTrue(image.startsWith("drawing-"))
        hit("提示一步")
        fill(0, "102")
        fill(1, "个位与十位看错")
        hit("稍后继续")
        hit("继续作答")
        see("随答卷保存的图")
        hit("提交作答")
        see("结果有误")
        hit("查看判断依据")
        see("首次求助前")
        see("先照抄竖线")
        fun entry() = checkNotNull(store.shelf.value.entry(item.id))
        val record = entry().attempts.single()
        assertEquals(Aid.HINT, record.submitted.help)
        assertEquals("111", record.submitted.initialAnswer?.response)
        assertEquals("102", record.submitted.response)
        assertFalse(Practice.independent(entry(), record))
        val plans = entry().plans
        hit("移除本次附图")
        hit("移除附图")
        see("此记录未含原附图")
        assertTrue(entry().artIds.isEmpty())
        assertTrue(runCatching { store.db.read(image) }.isFailure)
        assertEquals(plans, entry().plans)
        hit("漏掉条件")
        hit("保存这次反思")
        see("我想再看")
        hit("反馈有误？写下你的判断")
        val objection =
            node(hasSetTextAction() and (hasText("我的说明") or hasAnyDescendant(hasText("我的说明"))))
        runCatching { objection.performScrollTo() }
        objection.performTextReplacement("请核对数字写法")
        hit("标为待核实")
        see("等待核实")
        val final = entry().attempts.single()
        assertEquals("漏掉条件", final.mistake)
        assertEquals("请核对数字写法", final.objection)
        assertEquals("111", final.submitted.initialAnswer?.response)
        assertTrue(entry().waitingForCheck)
    }
}
