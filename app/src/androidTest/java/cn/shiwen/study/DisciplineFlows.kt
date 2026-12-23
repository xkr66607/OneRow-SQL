package cn.shiwen.study

import android.os.Build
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
 * An isolated loopback Studio and four temporary accounts. No model, device files or real members.
 */
@RunWith(AndroidJUnit4::class)
class DisciplineFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private lateinit var vm: StudyModel
    private val accounts = mutableListOf<StudioSession>()
    private val room = uid()
    private val test = room.take(6)
    private val notes =
        listOf(
            "讲解员在同一展柜演示两次。",
            "后排同学看不到第一排的小字。",
            "第二场后排的答对率更高。",
            "换用吸音帘后，现场录音的回声较弱。",
        )
    private val people =
        listOf(
            listOf("教育学", "观察", "演示次数", "记录每轮演示的次数", "两轮不能使用不同题目"),
            listOf("艺术设计", "版式", "可读性", "记录展签字号", "不考虑屏幕放大"),
            listOf("数学", "汇总", "答对率", "比较后排独立答对人数", "排除缺席学生"),
            listOf("建筑学", "声学测量", "混响", "比较尾音时长", "场地改变应重测"),
        )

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
        app.tapVisible(find(hasText(text) and hasClickAction()), text)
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
                    "login" to "scope$test$i",
                    "alias" to "组员$i",
                    "device" to "测试机",
                    "enroll" to enroll,
                    "password" to uid(),
                )
        return StudioSession(StudioClient(origin, user.token), user)
    }

    private fun current() = runBlocking {
        accounts.first().client.call<StudioRoom>("room", "room" to room)
    }

    private fun change(i: Int, action: String, vararg fields: Pair<String, Any>): StudioRoom {
        val b = current()
        return runBlocking {
            accounts[i]
                .client
                .call<StudioRoom>(
                    action,
                    "room" to room,
                    "rev" to b.rev,
                    "topic" to b.workshop!!.topic,
                    *fields,
                )
        }
    }

    private suspend fun prepare(origin: String, join: String) {
        for (i in 0..3) accounts += session(origin, join, i)
        val host = accounts.first().client
        host.call<StudioRoom>(
            "createRoom",
            "mode" to "room",
            "room" to room,
            "source" to "讲解课记录 v2",
            "title" to "展厅观察",
            "days" to 1,
            "body" to "同样的展柜，先后演示两轮。\n记录前后排学生与场地干扰。",
        )
        for (i in 1..3) {
            val pass = host.call<GuestPass>("invite", "room" to room, "access" to "edit")
            val guest = accounts[i]
            guest.client.call<InvitationView>(
                "request",
                "code" to pass.code,
                "invite" to pass.invite,
                "accept" to true,
            )
            host.call<StudioRoom>(
                "admit",
                "room" to room,
                "invite" to pass.invite,
                "access" to pass.access,
                "user" to guest.me.user,
            )
        }
    }

    // Switch in-memory sessions on one isolated emulator. Each participant submits their own form.
    private fun open(i: Int) {
        app.runOnIdle {
            vm.home()
            vm.studio = null
        }
        app.waitForIdle()
        app.runOnIdle {
            vm.studio = accounts[i]
            vm.go(Place.STUDIO, room)
        }
        tap("跨科协作")
    }

    private fun consent(i: Int) {
        val labels = listOf("专业或学习方向", "我能做什么", "本领域的概念", "材料如何体现它", "何时不再适用")
        find(hasText("预览我的授权") and hasClickAction()).assertIsNotEnabled()
        tap("选择我的材料")
        tap("材料 1 · 第 " + (i % 2 + 1) + " 段 · " + notes[i])
        labels.zip(people[i]).forEach { (label, value) -> field(label, value) }
        tap("预览我的授权")
        see("本次授权给谁看")
        see(notes[i])
        tap("确认授权本轮使用")
        see("已授权本轮使用")
        see((i + 1).toString() + " 人授权")
    }

    @Test
    fun fourPersonalOffersAndLostPermission() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Use discipline_device.py and an isolated emulator",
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
        Assume.assumeTrue("Retain any existing session", vm.studio == null)
        try {
            runBlocking {
                prepare("http://127.0.0.1:$port", requireNotNull(args.getString("reviewJoin")))
            }
            for (i in 0..3) change(
                i,
                "post",
                "id" to uid(),
                "row" to i % 2 + 1,
                "kind" to "support",
                "keep" to false,
                "text" to notes[i],
            )
            open(0)
            field("共同问题", "怎样让展厅后排听懂讲解？")
            field("需要的能力", "观察、版式、汇总、访谈")
            tap("发布共同问题")
            for (i in 0..3) {
                if (i != 0) open(i)
                consent(i)
            }
            val initial = current().workshop!!
            assertEquals(4, initial.people.size)
            assertEquals(6, initial.options.size)
            assertTrue(initial.roles.last().users.isEmpty())
            open(0)
            tap("谁来做")
            see("缺 1 项能力")
            tap("找联系")
            see("选择两份材料 · 6 组")
            tap("查看依据 · 第 1 段")
            see(notes[0])
            tap("相互检验")
            field("两条依据怎样联系", "按演示轮次比较后排独立作答结果")
            find(hasText("保存这个方向") and hasClickAction()).assertIsNotEnabled()
            field("联系何时失效", "题型改变时暂停比较")
            tap("保存这个方向")
            see("1 个已存方向")
            tap("谁来做")
            tap("发布待认领分工")
            tap("确认发布分工")
            tap("认领观察")
            tap("释放观察")
            see("认领观察")
            val task = current().workshop!!.roles.first().task
            change(1, "claim", "id" to task)
            see("已认领 · 组员1")

            val old = current().workshop!!.people.single { it.user == accounts[3].me.user }
            val replacement = uid()
            change(
                3,
                "post",
                "id" to replacement,
                "row" to 2,
                "kind" to "limit",
                "keep" to false,
                "text" to "改测观众听感，不沿用先前的测量。",
            )
            change(
                3,
                "offerSkill",
                "note" to replacement,
                "major" to old.major,
                "skills" to "访谈",
                "concept" to "列席者感受",
                "meaning" to "散场后单独询问",
                "boundary" to "不提示答案",
                "accept" to true,
            )
            see("每项都有人自报会做")
            assertEquals(1, current().workshop!!.paths.size)
            tap("找联系")
            val before = current().workshop!!
            val referenced = before.people.single { it.user == accounts[2].me.user }
            assertTrue(before.paths.single().right == referenced.id)
            change(2, "withdrawSkill", "id" to referenced.id)
            see("3 人授权 · 0 个已存方向")
            see("选择两份材料 · 3 组")
            app.onAllNodes(hasText("答对率", substring = true)).assertCountEquals(0)
            tap("我的材料")
            tap("撤回并删除原批注")
            tap("确认撤回授权")
            see("2 人授权")
            assertFalse(current().notes.any { it.text == notes[0] })
            val original = current().workshop!!
            val revised = "只验证第一轮演示"
            tap("修改问题与要求")
            field("共同问题", revised)
            see(revised)
            tap("确认更换问题")
            see("重新定题？")
            tap("取消")
            see(revised)
            val cancelled = current().workshop!!
            assertEquals(original.topic, cancelled.topic)
            assertEquals(original.question, cancelled.question)
            assertEquals(original.people.map { it.id }.toSet(), cancelled.people.map { it.id }.toSet())

            tap("确认更换问题")
            see("重新定题？")
            tap("重设并清空方向")
            see("0 人授权")
            val end = current()
            assertEquals(revised, end.workshop!!.question)
            assertNotEquals(original.topic, end.workshop!!.topic)
            assertTrue(end.workshop!!.people.isEmpty())
            assertTrue(end.workshop!!.roles.all { it.task.isEmpty() })
            assertEquals(accounts[1].me.user, end.tasks.single { it.id == task }.user)
        } finally {
            app.runOnIdle {
                vm.home()
                vm.studio = null
            }
            app.waitForIdle()
        }
    }
}
