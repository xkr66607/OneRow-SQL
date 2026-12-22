package cn.shiwen.study

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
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

/** An isolated loopback Studio and two synthetic accounts. Only pending test files are opened. */
@RunWith(AndroidJUnit4::class)
class HandoverFlows {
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
                    "login" to "keep$test$i",
                    "alias" to if (i == 0) "溪谷" else "远山",
                    "device" to "测试机",
                    "enroll" to enroll,
                    "password" to uid(),
                )
        return StudioSession(StudioClient(origin, user.token), user)
    }

    private val ins = InstrumentationRegistry.getInstrumentation()
    private val original = "三楼西侧书架采用斜向照明。"
    private val title = "阅览座位采光"
    private val peer = "阴天和晴天各做一次记录"
    private val note = "上午数据不能说明午后视线"
    private val task = "核实照度计的位置"
    private val summary = "我指出了推断边界，并补做现场测量。"
    private val confirmation = "已核对不含私料，知道副本无法撤回"

    private fun toggle(label: String) {
        val control = find(hasContentDescription(label) and hasClickAction())
        runCatching { control.performScrollTo() }
        control.assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun active(index: Int) {
        app.runOnIdle {
            vm.home()
            vm.studio = null
        }
        app.waitForIdle()
        app.runOnIdle {
            vm.studio = accounts[index]
            vm.go(Place.STUDIO, room)
        }
        app.waitForIdle()
    }

    private suspend fun initial() {
        val host = accounts.first().client
        val guest = accounts.last()
        var current =
            host.call<StudioRoom>(
                "createRoom",
                "mode" to "room",
                "room" to room,
                "source" to "书架调研记录 v7",
                "title" to title,
                "days" to 1,
                "body" to original,
            )
        val invite = host.call<GuestPass>("invite", "room" to room, "access" to "edit")
        guest.client.call<InvitationView>(
            "request",
            "code" to invite.code,
            "invite" to invite.invite,
            "accept" to true,
        )
        current =
            host.call<StudioRoom>(
                "admit",
                "room" to room,
                "invite" to invite.invite,
                "access" to invite.access,
                "user" to guest.me.user,
            )
        suspend fun change(i: Int, action: String, vararg fields: Pair<String, Any>) {
            current =
                accounts[i]
                    .client
                    .call<StudioRoom>(action, "room" to room, "rev" to current.rev, *fields)
        }
        val n = uid()
        change(0, "post", "id" to n, "row" to 1, "kind" to "limit", "keep" to true, "text" to note)
        change(0, "merge", "id" to n)
        change(
            1,
            "post",
            "id" to uid(),
            "row" to 1,
            "kind" to "question",
            "keep" to false,
            "text" to peer,
        )
        val t = uid()
        change(0, "task", "id" to t, "text" to task)
        change(0, "claim", "id" to t)
        change(0, "finish", "id" to t)
        host.call<GuestPass>("invite", "room" to room, "access" to "read")
    }

    // Exercise the OS save callback with an isolated, pending item. The second run
    // removes the writer between opening the picker and receiving its result.
    private fun save(revoke: Boolean = false) {
        val resolver = ins.targetContext.contentResolver
        val name = "handover-" + uid()
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name + ".txt")
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
        val marker = "pending"
        var intercepted = 0
        val picker =
            object : Instrumentation.ActivityMonitor() {
                override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                    if (intent.action != Intent.ACTION_CREATE_DOCUMENT) return null
                    check(intent.type == "text/plain")
                    intercepted++
                    if (revoke)
                        runBlocking {
                            accounts[1]
                                .client
                                .call<StudioRoom>(
                                    "kick",
                                    "room" to room,
                                    "user" to accounts[0].me.user,
                                )
                        }
                    return Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri))
                }
            }
        try {
            checkNotNull(resolver.openOutputStream(uri)).use {
                it.write(marker.encodeToByteArray())
            }
            fun file() =
                checkNotNull(resolver.openInputStream(uri)).use { it.readBytes().decodeToString() }
            ins.addMonitor(picker)
            try {
                tap("复核并保存贡献")
                assertEquals(1, intercepted)
                if (revoke) {
                    see("无权访问")
                    assertEquals(marker, file())
                } else {
                    app.waitUntil(16000) { file().contains("个人留存") }
                    val saved = file()
                    assertTrue(saved.contains("认领任务 1 项，已完成 1 项"))
                    assertTrue(saved.contains("支持 0 · 局限 1 · 待核 0 · 跨科联系 0"))
                    assertTrue(saved.contains(summary))
                    for (privateText in
                        listOf(
                            title,
                            original,
                            note,
                            peer,
                            task,
                            "溪谷",
                            "远山",
                            "书架调研记录",
                            room,
                        )) assertFalse(saved.contains(privateText))
                }
            } finally {
                ins.removeMonitor(picker)
            }
        } finally {
            val stored =
                checkNotNull(
                        resolver.query(
                            uri,
                            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
                            null,
                            null,
                            null,
                        ),
                    )
                    .use {
                        check(it.moveToFirst())
                        it.getString(0)
                    }
            check(uri.authority == MediaStore.AUTHORITY && stored.startsWith(name))
            assertEquals(1, resolver.delete(uri, null, null))
        }
    }

    private fun setup() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Use handover_device.py on an isolated emulator",
            Build.VERSION.SDK_INT >= 29 &&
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
            for (i in 0..1) accounts +=
                session("http://127.0.0.1:$port", requireNotNull(args.getString("reviewJoin")), i)
        }
    }

    @Test
    fun reportOnlyShownExcerptAndProtectIdentity() {
        setup()
        try {
            runBlocking { initial() }
            active(0)
            tap("成员与邀请")
            tap("禁言")
            tap("确认禁言")
            see("解除禁言")
            app.onAllNodes(hasText("移交项目")).assertCountEquals(0)
            active(1)
            see("你在本组已被禁言")
            app.onAllNodes(hasText("提交批注")).assertCountEquals(0)
            active(0)
            tap("成员与邀请")
            tap("解除禁言")
            see("移交项目")
            active(1)
            see(note)
            tap("成员与邀请")
            tap("屏蔽批注")
            tap("确认屏蔽")
            see("取消屏蔽")
            tap("共同稿")
            app.onAllNodes(hasText(note, substring = true)).assertCountEquals(0)
            tap("成员与邀请")
            tap("取消屏蔽")
            see("屏蔽批注")
            tap("对读")
            see(note)
            tap("举报批注")
            tap("侵权")
            field("证据预览", "并不存在的拼接证据")
            find(hasText("确认提交举报") and hasClickAction()).assertIsNotEnabled()
            tap("取消")
            see(note)
            app.onAllNodes(hasText("举报与申诉", substring = true)).assertCountEquals(0)
            tap("举报批注")
            tap("侵权")
            field("证据预览", "上午数据")
            tap("确认提交举报")
            tap("举报与申诉 · 1")
            see("我提交的举报")
            see("暂停传播")
            app.onAllNodes(hasText(note, substring = true)).assertCountEquals(0)
            active(0)
            tap("举报与申诉 · 1")
            see("涉及我发布的内容")
            app.onAllNodes(hasText("我提交的举报", substring = true)).assertCountEquals(0)
            app.onAllNodes(hasText(note, substring = true)).assertCountEquals(0)
            see(peer)
            active(1)
            tap("举报原段")
            tap("泄密")
            field("证据预览", "三楼西侧")
            tap("确认提交举报")
            see("本段已暂停展示")
            app.onAllNodes(hasText(original, substring = true)).assertCountEquals(0)
            app.onAllNodes(hasText(peer, substring = true)).assertCountEquals(0)
            tap("举报与申诉 · 2")
            see("第 1 段原文")
        } finally {
            app.runOnIdle {
                vm.home()
                vm.studio = null
            }
            app.waitForIdle()
        }
    }

    @Test
    fun transferAndRevokeDuringSave() {
        setup()
        try {
            runBlocking { initial() }
            active(0)
            tap("成员与邀请")
            tap("移交项目")
            tap("发起移交")
            see("撤销移交")

            active(1)
            tap("成员与邀请")
            tap("确认接管")
            tap("接管房间")
            see("关闭并删除房间")
            val transferred = runBlocking {
                accounts.last().client.call<StudioRoom>("room", "room" to room)
            }
            assertTrue(transferred.owner && transferred.invites.isEmpty())
            tap("共同稿")
            tap("预览本人贡献")
            see("批注 1 条，已并入共同稿 0 条")
            see("认领任务 0 项，已完成 0 项")
            tap("取消预览")

            active(0)
            tap("成员与邀请")
            see("退出房间")
            app.onAllNodes(hasText("移交项目")).assertCountEquals(0)
            tap("共同稿")
            tap("预览本人贡献")
            see("批注 1 条，已并入共同稿 1 条")
            find(hasText("复核并保存贡献") and hasClickAction()).assertIsNotEnabled()
            toggle("附上本人原创说明")
            field("本人原创说明", original)
            see("请改写与房间材料")
            find(hasText("复核并保存贡献") and hasClickAction()).assertIsNotEnabled()
            field("本人原创说明", "和远山一起测量")
            see("请去掉成员称呼")
            field("本人原创说明", summary)
            toggle(confirmation)
            save()

            tap("预览本人贡献")
            see("认领任务 1 项，已完成 1 项")
            toggle(confirmation)
            save(revoke = true)
            app.onAllNodes(hasText("复核并保存贡献")).assertCountEquals(0)
            app.onAllNodes(hasText(original, substring = true)).assertCountEquals(0)
            tap("重新核对")
            see("无权访问")
            active(0)
            see("无权访问")
            app.onAllNodes(hasText("预览本人贡献")).assertCountEquals(0)
            active(1)
            tap("共同稿")
            see("已退出")
            see(note)
            app.onAllNodes(hasText(summary, substring = true)).assertCountEquals(0)
        } finally {
            app.runOnIdle {
                vm.home()
                vm.studio = null
            }
            app.waitForIdle()
        }
    }
}
