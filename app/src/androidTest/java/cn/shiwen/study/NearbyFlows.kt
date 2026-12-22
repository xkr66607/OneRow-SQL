package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An isolated loopback Studio and three temporary accounts. No model, device files or real members.
 */
@RunWith(AndroidJUnit4::class)
class NearbyFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: StudyModel
    private val accounts = mutableListOf<StudioSession>()
    private val room = uid()
    private val test = room.take(6)

    private fun find(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(16000) { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun see(s: String) = find(hasText(s, substring = true))

    private fun tap(text: String) {
        val n = find(hasText(text) and hasClickAction())
        runCatching { n.performScrollTo() }
        app.waitForIdle()
        if (!n.isDisplayed()) {
            app.mainClock.advanceTimeByFrame()
            runCatching { n.performScrollTo() }
            app.waitForIdle()
        }
        n.assertIsDisplayed().assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun field(label: String, value: String) {
        val m = hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label)))
        val n = find(m)
        if (!n.isDisplayed()) n.performScrollTo()
        n.performTextReplacement(value)
        app.waitForIdle()
    }

    private suspend fun session(origin: String, enroll: String, i: Int): StudioSession {
        val user =
            StudioClient(origin)
                .call<StudioUser>(
                    "register",
                    "login" to "share$test$i",
                    "alias" to if (i == 0) "歌者" else "听友",
                    "device" to "测试机",
                    "enroll" to enroll,
                    "password" to uid(),
                )
        return StudioSession(StudioClient(origin, user.token), user)
    }

    private val prompt = "小提琴同一个音轻拉、重拉时，响度和音高一定都变吗？"
    private val label = "声学入门"

    private fun active(index: Int) {
        app.runOnIdle {
            vm.home()
            vm.studio = null
        }
        app.waitForIdle()
        app.runOnIdle {
            vm.studio = accounts[index]
            vm.go(Place.STUDIO)
        }
        see("共读与限时题面")
    }

    private fun liveCode(tag: String): String {
        val n = find(hasTestTag(tag))
        return n.fetchSemanticsNode().config[SemanticsProperties.Text].single().text
    }

    private fun invite(): String {
        tap("生成当面邀请码")
        val code = liveCode("question-invite")
        assertTrue(code.matches(Regex("[A-F0-9]{4}( [A-F0-9]{4}){5}")))
        return code
    }

    private fun readCode(guest: Int, code: String) {
        active(guest)
        tap("输入共读邀请码")
        field("共读邀请码", code)
        tap("先看邀请范围")
        see("邀请你查看一道题")
        app.onAllNodes(hasText(prompt, substring = true)).assertCountEquals(0)
    }

    private fun hostView() {
        active(0)
        tap(label)
        tap("当面邀请一位同学")
    }

    private fun setup() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Use nearby_device.py on an isolated emulator",
            args.containsKey("reviewPort") &&
                args.containsKey("reviewJoin") &&
                (Build.MODEL.contains("sdk") || Build.PRODUCT.contains("sdk")),
        )
        val port = requireNotNull(args.getString("reviewPort")).toInt()
        require(port in 1024..65535)
        val store = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)
        app.waitUntil(18000) { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        app.waitUntil(18000) { vm.contentReady }
        Assume.assumeTrue("Preserve existing session", vm.studio == null)
        runBlocking {
            for (i in 0..2) accounts +=
                session("http://127.0.0.1:$port", requireNotNull(args.getString("reviewJoin")), i)
        }
    }

    @Test
    fun refuseConfirmTryAndWithdraw() {
        setup()
        try {
            active(0)
            tap("发起共读或分享")
            tap("只分享题面")
            see("未使用 NFC")
            field("公开课程简称", label)
            field("只发这道题", prompt + "\n答案：不能同时判断")
            see("发现答案")
            find(hasText("预览实际发送内容") and hasClickAction()).assertIsNotEnabled()
            field("只发这道题", prompt)
            tap("预览实际发送内容")
            see(prompt)
            find(hasText("创建限时题面") and hasClickAction()).assertIsNotEnabled()
            find(hasContentDescription("我有权分享") and hasClickAction())
                .performScrollTo()
                .assertIsEnabled()
                .performClick()
            tap("创建限时题面")
            tap("当面邀请一位同学")
            val first = invite()
            readCode(2, first)
            tap("拒收并作废此码")
            tap("确认拒收")
            see("此邀请码已作废")
            hostView()
            val second = invite()
            readCode(2, second)
            tap("申请接收这道题")
            see("单题核对码")
            tap("取消申请")
            app.waitUntil(15000) {
                app.onAllNodes(hasTestTag("question-check")).fetchSemanticsNodes().isEmpty()
            }
            hostView()
            val ticket = invite()
            readCode(1, ticket)
            tap("申请接收这道题")
            val pin = liveCode("question-check")
            assertTrue(pin.matches(Regex("[1-9][0-9]{5}")))
            app.onAllNodes(hasText(prompt, substring = true)).assertCountEquals(0)
            hostView()
            see("申请人")
            see(accounts[1].me.user.take(8))
            field("对方屏幕核对码", "000000")
            tap("核对无误，开放题面")
            tap("确认开放单题")
            see("当面核对码不一致")
            field("对方屏幕核对码", pin)
            tap("核对无误，开放题面")
            tap("确认开放单题")
            see("撤销对方访问")
            readCode(1, ticket)
            see("已有这道题的访问记录")
            tap("打开已收到的题")
            see(prompt)
            see("独立试一试")
            field("我的独立作答", "先核对弦长是否改变")
            tap("遮住初答再试")
            app.onAllNodes(hasText("先核对弦长是否改变", substring = true)).assertCountEquals(0)
            field("再答一次", "比较振动幅度与频率")
            tap("对照两次回答")
            see("先核对弦长是否改变")
            see("比较振动幅度与频率")
            val host = accounts[0].client
            val id = runBlocking { host.call<StudioList>("rooms") }.rooms.single().id
            val after = runBlocking { host.call<StudioRoom>("room", "room" to id) }
            assertEquals(listOf(prompt), after.lines)
            assertTrue(after.notes.isEmpty() && after.tasks.isEmpty())
            runBlocking {
                host.call<StudioRoom>("kick", "room" to id, "user" to accounts[1].me.user)
            }
            see("仅在联网且获准后展示房间")
            app.onAllNodes(hasText(prompt, substring = true)).assertCountEquals(0)
            app.onAllNodes(hasText("比较振动幅度与频率", substring = true)).assertCountEquals(0)
            active(0)
            tap("撤销这次分享")
            tap("确认撤销分享")
            see("还没有参与的共读")
        } finally {
            app.runOnIdle {
                vm.home()
                vm.studio = null
            }
            app.waitForIdle()
        }
    }
}
