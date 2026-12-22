package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.geometry.Offset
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
class PaperRelayFlow {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val prompt = "手写选区接力验收 · " + uid().take(6)
    private val quote = "幂级数求出收敛半径后还要单独查两个端点。"
    private val authorized = "我核对过选区，有权把这些文字加入普通学习库"
    private var oldProfile: Profile? = null
    private lateinit var vm: StudyModel

    private fun records() = store.shelf.value.items.filter { it.question == prompt }

    @Before
    fun setup() {
        Assume.assumeTrue(
            "Isolated emulator only",
            Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.contains("sdk") ||
                Build.PRODUCT.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(15000) { vm.contentReady }
        Assume.assumeTrue(
            "Use an offline device library",
            vm.store === store && vm.studio == null && records().isEmpty(),
        )
        oldProfile = store.shelf.value.profile
    }

    @After
    fun cleanup() {
        oldProfile?.let { profile ->
            runBlocking {
                records().forEach { store.delete(it.id) }
                store.settings { profile }
            }
        }
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(12000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(text: String, partial: Boolean = false) {
        val n = node(hasText(text, partial) and hasClickAction())
        runCatching { n.performScrollTo() }
        n.assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun field(name: String, text: String) {
        val n = node(hasSetTextAction() and (hasText(name) or hasAnyDescendant(hasText(name))))
        runCatching { n.performScrollTo() }
        n.performTextReplacement(text)
        app.waitForIdle()
    }

    private fun toggle(name: String) {
        node(hasContentDescription(name) and hasClickAction()).performScrollTo().performClick()
        app.waitForIdle()
    }

    private fun draw() {
        app.runOnIdle { vm.go(Place.CAPTURE) }
        hit("手写")
        node(hasContentDescription("手写区域")).performTouchInput {
            swipe(topLeft + Offset(45f, 60f), center, 450)
        }
        hit("用这页")
        hit("提问")
        node(hasContentDescription("材料原页")).performScrollTo().performTouchInput {
            swipe(center, center + Offset(160f, 100f), 450)
        }
        app.waitForIdle()
    }

    private fun transfer(check: Boolean = false) {
        hit("仅用圈内文字接力")
        node(hasContentDescription("纸面选区预览"))
        field("圈内原句", if (check) "错误的数字 3617" else quote)
        field("纸面页码", "14")
        field("接力课程", "高等数学")
        field("接力问题", prompt)
        hit("预览接力范围")
        node(hasText("确认保存接力") and hasClickAction()).assertIsNotEnabled()
        if (check) {
            toggle(authorized)
            hit("返回改字")
            field("圈内原句", quote)
            hit("预览接力范围")
            node(hasText("确认保存接力") and hasClickAction()).assertIsNotEnabled()
        }
        toggle(authorized)
        hit("确认保存接力")
        node(hasText("纸面接力 · 第 14 页"))
    }

    @Test
    fun consentCorrectionRepeatLookupAndWithdrawal() {
        draw()
        toggle("只在本机学习")
        app.onNodeWithText("仅用圈内文字接力").assertDoesNotExist()
        toggle("只在本机学习")
        hit("仅用圈内文字接力")
        hit("取消接力")
        assertTrue(records().isEmpty())
        transfer(true)
        val first = records().single()
        assertEquals(Anchor(fileLabel = "纸面接力 · 第 14 页"), first.anchor)
        assertEquals(quote, first.source)
        assertTrue(first.attempts.isEmpty() && first.plans.isEmpty() && first.artIds.isEmpty())
        assertFalse(codec.encodeToString(first).contains("3617"))
        hit("校对接力原句")
        field("修正圈内原句", quote + "还要代回。")
        hit("保存原句校对")
        app.waitUntil(9000) { records().single().version == 2 }
        hit("校对接力原句")
        field("修正圈内原句", quote)
        hit("保存原句校对")
        app.waitUntil(9000) { records().single().version == 3 }
        app.runOnIdle { vm.home() }
        draw()
        transfer()
        assertEquals(first.id, records().single().id)
        hit("对照本机课件")
        hit("候选 · ", true)
        hit("核对后加入笔记草稿")
        hit("核对后加入笔记草稿")
        hit("保存笔记")
        app.waitUntil(9000) { records().single().note.contains("已核对讲义") }
        val saved = records().single()
        assertEquals(1, saved.note.lines().size)
        assertTrue(saved.note.contains("无穷级数与收敛区间"))
        toggle("仅限本机")
        app.waitUntil(9000) { records().single().protected }
        app.waitForIdle()
        app.onNodeWithText("对照本机课件").assertDoesNotExist()
        app.onNodeWithText("校对接力原句").assertDoesNotExist()
        assertFalse(portableRows(store.shelf.value).rows.containsKey("n/" + first.id))
    }
}
