package cn.shiwen.study

import android.os.Build
import android.util.Base64
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import kotlinx.coroutines.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@Suppress("FunctionName")
@RunWith(AndroidJUnit4::class)
class ResearchFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ctx
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val store
        get() = Store.get(ctx)

    private val latest
        get() = store.shelf.value

    private val args
        get() = InstrumentationRegistry.getArguments()

    private lateinit var vm: StudyModel
    private val inputs =
        listOf(
            Entry(question = "预约统计", source = "资料编号 R01，馆内简报显示二楼预约率同比增长。"),
            Entry(question = "校报转述", source = "同一简报显示二楼预约率增加。"),
            Entry(question = "采访原件", source = "采访编号 K53，周三排队十分钟。"),
        )
    private val links = inputs.mapIndexed { i, item ->
        RoundNote(
            ref = Pinpoint.from(item),
            family = if (i < 2) "馆内简报" else "独立采访",
            citation = Citation(author = "记录者", year = "2026", page = "表" + (i + 1)),
        )
    }
    private val main =
        ClaimNote(
            "预约变化",
            text = "两份报道同源。\n另有走访，不能推及全年。",
            speak = "只在答辩时讲 & <原样文本>",
            links = links.map { it.link("支持") },
        )
    private val own = ClaimNote("私下核对", text = "只留本人复核的独立段落。", links = listOf(links[0].link("支持")))
    private val frozen =
        Manuscript(
                PaperDraft(
                    "阅读室 A&B <材料>",
                    author = "学生甲",
                    audience = "书院",
                    paragraphs = listOf(main, own),
                ),
            )
            .publish("首次核对")
    private val project =
        Project(
            ActivityKind.INQUIRY,
            goal = frozen.draft.title,
            rounds = links,
            documents = inputs.map { Pinpoint.from(it) },
            manuscript = frozen,
        )

    private fun stage(step: String) {
        if (args.containsKey("reviewPort"))
            InstrumentationRegistry.getInstrumentation()
                .sendStatus(
                    2,
                    android.os.Bundle().apply {
                        putString("researchStep", step)
                    },
                )
    }

    private fun find(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            app.waitUntil(24000) { app.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Missing " + matcher.description, t)
        }
        return app.onAllNodes(matcher).onFirst()
    }

    private fun hit(text: String) {
        val item = find(hasText(text) and hasClickAction())
        runCatching { item.performScrollTo() }
        item.assertIsDisplayed().assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun toggle(text: String) {
        find(hasContentDescription(text) and hasClickAction())
            .performScrollTo()
            .assertIsEnabled()
            .performClick()
        app.waitForIdle()
    }

    private fun verifyIdea() {
        fun edit(label: String, value: String) {
            val input = hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label)))
            find(input).performScrollTo().performTextReplacement(value)
            app.waitForIdle()
        }
        hit("想法")
        hit("口述或手输想法")
        find(hasText("语音输入") and hasClickAction()).assertIsEnabled()
        edit("待整理的想法", "我想做入口提示。能缩短等候。反例是临时封闭。比较两个入口。")
        assertEquals("", latest.projects.single().manuscript!!.thought.angle)
        hit("写入选中内容")
        app.waitUntil(10000) { latest.projects.single().manuscript?.thought?.angle == "我想做入口提示。" }
        edit("想法作者", "测试作者")
        edit("保留或淘汰理由", "只做小组评议")
        hit("选为课题")
        app.waitUntil(10000) {
            latest.projects.single().manuscript?.thought?.let {
                it.status == "选为课题" && it.issue().isBlank()
            } == true
        }
        hit("保留并转入正文")
        find(hasText("能缩短等候。"))
        hit("想法")
        hit("选为课题 · 我想做入口提示。")
        hit("请小组评议这个课题")
        app.onAllNodes(hasText("预览选中内容")).assertCountEquals(0)
        toggle("分享候选方向")
        toggle("分享最小验证")
        hit("预览选中内容")
        find(hasText("候选方向　我想做入口提示。 / 最小验证　比较两个入口。"))
        hit("取消评议")
        hit("在此基础上修订")
        hit("暂时淘汰")
        edit("保留或淘汰理由", "缺少非高峰记录")
        hit("记录这次判断")
        find(hasText("暂时淘汰 · 我想做入口提示。"))
        app.onAllNodes(hasText("请小组评议这个课题")).assertCountEquals(0)
        assertEquals(2, latest.projects.single().manuscript!!.ideas.size)
    }

    private fun verifyDefense() {
        hit("答辩")
        val input = hasSetTextAction() and (hasText("我的回答") or hasAnyDescendant(hasText("我的回答")))
        val answer = "只讨论本周时段"
        find(input).performScrollTo().performTextReplacement(answer)
        app.waitUntil(10000) {
            latest.projects.single().manuscript?.resumeReply()?.reply == answer
        }
        hit("回看本段与依据")
        find(hasText("资料编号 R01", true))
        find(hasText("原件受限、变更或已撤回", true))
        app.onAllNodes(hasText("采访编号 K53", true)).assertCountEquals(0)
        hit("收起依据，继续作答")
        hit("跨专业同学")
        find(hasText("记录这一轮") and hasClickAction()).assertIsNotEnabled()
        hit("方法评委")
        find(hasText(answer))
        hit("版本")
        hit("答辩")
        find(hasText(answer))
        find(hasText("未答完 · 已回看依据"))
        hit("记录这一轮")
        app.waitUntil(10000) {
            latest.projects.single().manuscript?.practice?.singleOrNull()?.let {
                !it.pending && it.reply == answer && it.consulted == true
            } == true
        }
    }

    private fun copy(
        name: String,
        proof: PrintablePaper,
        ids: Set<String>? = null,
        expected: Boolean = true,
    ) {
        val cr = ctx.contentResolver
        val values =
            android.content.ContentValues().apply {
                put(
                    android.provider.MediaStore.Downloads.DISPLAY_NAME,
                    "research-" + uid() + ".pptx",
                )
                put(android.provider.MediaStore.Downloads.MIME_TYPE, PowerPointMime)
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(
                cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values),
            )
        try {
            val saved = runBlocking {
                savePaperFile(ctx, store, project, proof, false, uri, ids, editable = true)
            }
            assertEquals(expected, saved)
            if (saved) {
                val bytes = checkNotNull(cr.openInputStream(uri)).use { it.readBytes() }
                assertTrue(bytes.size > 4096 && bytes[0] == 80.toByte() && bytes[1] == 75.toByte())
                if (name == "remaining") {
                    val body =
                        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
                            buildString {
                                while (true) {
                                    val next = zip.nextEntry ?: break
                                    append(next.name)
                                    append(zip.readBytes().decodeToString())
                                }
                            }
                        }
                    assertTrue("私下核对" in body)
                    for (needle in
                        listOf(
                            "采访原件",
                            "K53",
                            "原样文本",
                            "两份报道同源",
                            "另有走访",
                            "独立采访",
                            inputs.last().id,
                        )) assertFalse(needle in body)
                }
                // Only the synthetic PPT leaves the isolated test emulator; no account material.
                if (args.containsKey("reviewPort")) {
                    stage("START " + name)
                    Base64.encodeToString(bytes, Base64.NO_WRAP).chunked(2048).forEach {
                        stage("BYTES " + it)
                    }
                    stage("END")
                }
            }
        } finally {
            cr.delete(uri, null, null)
        }
    }

    private fun publish() {
        val port = requireNotNull(args.getString("reviewPort")).toInt()
        require(port in 1024..65535)
        val origin = "http://127.0.0.1:$port"
        val user = runBlocking {
            StudioClient(origin)
                .call<StudioUser>(
                    "register",
                    "login" to "researchphone",
                    "alias" to "手机作者",
                    "device" to "安卓",
                    "enroll" to requireNotNull(args.getString("reviewJoin")),
                    "password" to uid(),
                )
        }
        assertTrue(user.discussionAvailable)
        val session = StudioSession(StudioClient(origin, user.token), user)
        app.runOnIdle { vm.studio = session }
        hit("邀请评议第 1 段")
        find(hasText("只发布这一段") and hasClickAction()).assertIsNotEnabled()
        toggle("我有权发布本段")
        hit("只发布这一段")
        find(hasText("仅限确认的这一段", true))
        hit("成员与邀请")
        val room = runBlocking { session.client.call<StudioList>("rooms") }.rooms.single()
        assertTrue(room.discussionOnly)
        val invite = runBlocking {
            session.client.call<GuestPass>("invite", "room" to room.id, "access" to "edit")
        }
        stage("INVITE " + invite.code)
        find(hasText("申请加入", true))
        hit("确认加入")
        hit("同意开放")
        find(hasText("移出成员"))
        hit("单段评议")
        find(hasText("采访发生在同一周吗", true))
        stage("COMMENT")
    }

    @Test
    fun approvedDeckAndSourceWithdrawal() {
        Assume.assumeTrue(
            "Use a clean API 29+ emulator",
            Build.VERSION.SDK_INT >= 29 &&
                (Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk")),
        )
        app.waitUntil(15000) { store.ready.value }
        Assume.assumeTrue(
            "Leave existing records alone",
            latest.projects.isEmpty() && latest.real.isEmpty(),
        )
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        Assume.assumeTrue("Leave existing sessions alone", vm.studio == null)
        try {
            runBlocking {
                inputs.forEach { store.insert(it) }
                store.beginProject(project)
            }
            val proof = project.printable(latest)
            val offer = checkNotNull(project.latestDiscussion(latest, main))
            assertEquals("两份报道同源。 另有走访，不能推及全年。", offer.body)
            app.runOnIdle { vm.go(Place.PROJECT, project.id, "paper/导出") }
            hit("预览可编辑 PPT")
            find(hasText("保存可编辑 PPT") and hasClickAction()).assertIsNotEnabled()
            toggle("我已核实内容、引用权限和署名")
            find(hasText("保存可编辑 PPT") and hasClickAction()).assertIsEnabled()
            hit("关闭预览")
            for (i in 1..2) {
                hit("记本人贡献")
                find(hasText("记入成长档案") and hasClickAction()).assertIsNotEnabled()
                hit("核对上游出处")
                hit(if (i == 1) "同伴协作" else "独立完成")
                toggle("确认为本人贡献")
                hit("记入成长档案")
                app.waitUntil(10000) {
                    latest.growth.works.count { it.ref?.id in listOf(main.id, own.id) } == i
                }
            }
            copy("android", proof)
            if (args.containsKey("reviewPort")) publish()
            val mode = args.getString("reviewLibrary")
            val fromLibrary = mode == "yes" || mode == "pause"
            if (fromLibrary) {
                // No manuscript or lobby callback. The global source watcher must detect it.
                app.runOnIdle { vm.home() }
                val key = inputs.last().id
                if (mode == "pause") {
                    runBlocking { store.restrict(key, true) }
                    assertEquals(SourceStatus.REVOKED, latest.entry(key)?.status)
                } else {
                    runBlocking { store.edit(key) { it.copy(protected = true, memo = "") } }
                    assertEquals(true, latest.entry(key)?.protected)
                }
            } else {
                app.runOnIdle { vm.go(Place.PROJECT, project.id, "paper/对照") }
                hit("核对依据 3")
                hit("撤回引用并归档原文")
                hit("确认撤回")
                app.waitUntil(16000) { latest.entry(inputs.last().id)?.hidden == true }
            }
            val owner = vm.studio
            if (owner != null) {
                app.waitUntil(16000) { reviewRecords(ctx, owner.me.user).all.isEmpty() }
                assertTrue(runBlocking { owner.client.call<StudioList>("rooms") }.rooms.isEmpty())
                stage("CLOSED")
            }
            if (fromLibrary) app.runOnIdle { vm.go(Place.PROJECT, project.id, "paper/导出") }
            else hit("导出")
            find(hasText("第 1 段及对应演示页须复核", true))
            find(hasText("预览可编辑 PPT") and hasClickAction()).assertIsNotEnabled()
            toggle("导出第 1 段")
            find(hasText("预览可编辑 PPT") and hasClickAction()).assertIsEnabled()
            assertTrue(offer.ref.offer(latest, latest = false) == null)
            assertTrue(runCatching { project.printable(latest) }.isFailure)
            val credits = latest.growth.works.filter { it.ref?.id in listOf(main.id, own.id) }
            val after = Portfolio.sources(latest)
            assertEquals(2, credits.size)
            assertTrue(runCatching { Portfolio.export(credits, after) }.isFailure)
            val available = credits.filter { it.inspect(after).ok }
            assertEquals(own.id, available.single().ref?.id)
            val file = Portfolio.export(available, after)
            for (secret in
                listOf("学生甲", "阅读室", "原样文本", "只留本人", "走访", "K53", project.id)) assertFalse(
                secret in file.json(),
            )
            copy("blocked", proof, expected = false)
            val ids = setOf(own.id)
            val limited = project.printable(latest, ids)
            assertEquals(2, limited.parts.single().number)
            assertEquals(1, limited.citations.size)
            for (needle in
                listOf("采访原件", "K53", "原样文本", "两份报道同源", "另有走访", "独立采访", inputs.last().id)) {
                val exports =
                    listOf(
                        limited.plain(),
                        limited.slides(),
                        file.text(true),
                        file.text(false),
                        file.json(),
                    )
                assertTrue(exports.none { needle in it })
            }
            copy("remaining", limited, ids)
            assertEquals(
                main.text,
                latest.projects.single().manuscript!!.draft.paragraphs.first().text,
            )
            verifyDefense()
            if (!args.containsKey("reviewPort")) verifyIdea()
        } finally {
            val user = vm.studio?.me?.user
            app.runOnIdle {
                vm.home()
                vm.studio = null
            }
            if (user != null) reviewRecords(ctx, user).edit().clear().apply()
            runBlocking {
                store.journal { g ->
                    g.copy(works = g.works.filterNot { it.ref?.id in listOf(main.id, own.id) })
                }
                if (latest.projects.any { it.id == project.id }) store.removeProject(project.id)
                inputs.filter { latest.entry(it.id) != null }.forEach { store.delete(it.id) }
            }
        }
    }
}
