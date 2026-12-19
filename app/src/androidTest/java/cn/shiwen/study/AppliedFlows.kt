package cn.shiwen.study

import android.os.Build
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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
class AppliedFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val latest
        get() = store.shelf.value

    private lateinit var vm: StudyModel
    private var prepared = false
    private var prior = Campus()
    private var priorIndex = ReaderIndex()
    private val created = mutableSetOf<String>()

    private fun until(fn: () -> Boolean) = app.waitUntil(12000, fn)

    private fun db() = runBlocking(Dispatchers.IO) { store.db.snapshot() }

    @Before
    fun start() {
        Assume.assumeTrue(
            "Use an isolated emulator",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        until { store.ready.value }
        app.waitForIdle()
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        val starting = latest.campus
        Assume.assumeTrue(
            "Do not replace existing campus data",
            latest.projects.isEmpty() && starting.copy(cleared = emptyMap()) == Campus(),
        )
        Assume.assumeTrue(
            "Use a blank practice account",
            latest.volumes.isEmpty() &&
                latest.degrees.isEmpty() &&
                latest.growth == Growth() &&
                latest.term == Term() &&
                latest.films.isEmpty() &&
                latest.notes.isEmpty() &&
                latest.labs.isEmpty() &&
                latest.booklets.isEmpty(),
        )
        priorIndex = latest.reader
        prior = starting
        prepared = true
        node(hasText("开始这一课"))
    }

    @After
    fun cleanup() {
        if (!prepared) return
        app.runOnIdle { vm.home() }
        runBlocking {
            latest.projects.forEach { p ->
                created.addAll(p.documents.map { it.id })
                store.removeProject(p.id)
            }
            latest.volumes.forEach { store.eraseBook(it.id) }
            store.degree { emptyList() }
            store.journal { Growth() }
            store.agenda { Term() }
            latest.films.forEach { store.removeMovie(it.id) }
            latest.real.filter { it.movie != null }.forEach { created.add(it.id) }
            latest.booklets.forEach { store.removeBooklet(it.id) }
            latest.labs.forEach { store.removeLab(it.id) }
            latest.notes.forEach { store.removeNote(it.unit) }
            store.index { priorIndex }
            created.forEach { store.delete(it) }
            store.campus { prior }
        }
        val cr = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        createdClips.forEach { cr.delete(it, null, null) }
        assertEquals(prior, db().campus)
        assertTrue(db().projects.isEmpty())
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun hit(s: String, partial: Boolean = false) {
        val n = node(hasText(s, partial) and hasClickAction())
        runCatching { n.performScrollTo() }
        app.waitForIdle()
        assertTrue("Button off screen: $s", n.isDisplayed())
        n.assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun see(s: String) = node(hasText(s, substring = true))

    private fun fill(index: Int, text: String) {
        val n = app.onAllNodes(hasSetTextAction())[index]
        n.performScrollTo().performTextReplacement(text)
        app.waitForIdle()
    }

    private fun field(label: String, text: String) {
        val n = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        n.performTextReplacement(text)
        app.waitForIdle()
    }

    // Unlike hit(), do not scroll to the button. A student should see it next to this input.
    private fun typeAndSubmit(label: String, value: String, action: String) {
        val field =
            node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        field.performScrollTo().performClick()
        fun imeUp() = app.runOnUiThread {
            val root = app.activity.window.decorView
            androidx.core.view.ViewCompat.getRootWindowInsets(root)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
        }
        val requireKeyboard =
            InstrumentationRegistry.getArguments().getString("imeFixture") == "true"
        if (requireKeyboard) until { imeUp() }
        field.performTextReplacement(value)
        val button = node(hasText(action) and hasClickAction() and isEnabled())
        until {
            field.isDisplayed() &&
                button.isDisplayed() &&
                button.getBoundsInRoot().let { it.bottom - it.top >= 42.dp }
        }
        app.waitForIdle()
        if (requireKeyboard) assertTrue("The soft keyboard closed before $action", imeUp())
        field.assertIsDisplayed()
        button.assertIsDisplayed().assertIsEnabled().performClick()
        app.waitForIdle()
    }

    private fun reach(label: String) {
        app.onAllNodes(hasScrollToIndexAction())
            .onFirst()
            .performScrollToNode(hasText(label, substring = true))
        app.waitForIdle()
    }

    @Test
    fun stepBackVerifyReplayAndTraceMyMistake() {
        hit("我的实验")
        hit("跑一段循环")
        field("每次跑步公里数", "3,5,6,1.5")
        hit("用这组数据另做一次")
        until { latest.labs.size == 2 }
        hit("下一步")
        typeAndSubmit("预测累计值", "5", "验证并前进")
        see("3 + 5 → 8")
        see("首次偏差在第 2 轮")
        hit("上一步")
        see("0 + 3 → 3")
        hit("拆开取值和累加")
        hit("下一步")
        see("total 仍为 3")
        see("km = 5")
        assertTrue(db().labs.first().loop!!.loaded)
        hit("下一步")
        see("3 + 5 → 8")
        hit("上一步")
        see("total 仍为 3")
        hit("切回整轮")
        field("预测累计值", "8")
        hit("验证并前进")
        see("回看后填 8")
        field("我算的每轮累计", "3,8,13,14.5")
        hit("找偏差")
        hit("第 3 轮开始不同", true)
        see("8 + 6 → 14")
        val id = latest.labs.first().id
        hit("所有实验")
        reach("第 3 轮")
        hit("第 3 轮 · 3,5", true)
        see("8 + 6 → 14")
        val w = checkNotNull(db().labs.single { it.id == id }.loop)
        assertEquals(3, w.index)
        assertEquals(listOf(false, true), w.guesses.map { it.seen })
        assertEquals(3, w.different())
    }

    @Test
    fun sameHeightBarsRequireCorrectMonthButNotRepeatedExplanations() {
        hit("我的实验")
        hit("比两个时段")
        hit("今年 2 月")
        field("我的答案", "10%")
        hit("提交作答")
        until { latest.labs.first().rate?.verdict == Verdict.PASS }
        hit("只有同比")
        field("调整去年同期", "110")
        hit("验证变化")
        until { latest.labs.first().rate?.show == true }
        assertEquals("110", db().labs.first().rate?.moved)
        hit("换一道题再试")
        until { latest.labs.size == 2 }
        val fresh = checkNotNull(db().labs.first().rate)
        assertTrue(fresh.transfer)
        assertTrue(fresh.data != Rate().data)
        field("我的答案", fresh.result)
        hit("提交作答")
        see("提交解释")
        hit(fresh.labels[if (fresh.target == Base.LAST) 1 else 0])
        hit("提交解释")
        until { latest.labs.first().rate?.verdict == Verdict.PASS }
    }

    @Test
    fun marginDraftConsultAndSubmitOnlyOneChapter() {
        hit("公共资料")
        reach("函数与定义域")
        hit("函数与定义域")
        hit("收藏这一章")
        reach("本章笔记")
        field("本章笔记", "定义域要取交集")
        hit("做这章的 3 道题")
        field("本题作答", "673")
        hit("下一题")
        field("本题作答", "中断保留")
        hit("稍后再做")
        val draft = db().booklets.single()
        assertEquals(1, draft.index)
        assertEquals("中断保留", draft.rows[1].reply)
        assertEquals("定义域要取交集", db().notes.single().text)
        assertTrue(db().notes.single().star)
        hit(draft.name)
        see("中断保留")
        hit("查这章讲义")
        hit("返回未交答卷")
        hit("下一题")
        hit("交卷看解析")
        hit("确认交卷")
        see("核对解析")
        val paper = db().booklets.single()
        assertTrue(paper.done)
        assertTrue(paper.rows.all { it.help })
        assertEquals(DeskMark.SKIP, paper.rows.last().result)
    }

    @Test
    fun compareMyReportsRestoreSecondOfThreeAndRespectWithdrawnSource() {
        hit("我的实验")
        hit("用原文对读")
        fill(0, "全校是否可自由进入实验园")
        hit("导入两篇原文")
        field("材料甲标题", "期刊甲")
        field("材料甲正文", "校办称只开放北门。志愿者说查验工牌。")
        field("材料乙标题", "社区报乙")
        field("材料乙正文", "据校办报道北门试点。未披露人数。")
        hit("放入对读区")
        hit("校办称只开放北门", true)
        hit("据校办报道北门试点", true)
        field("共同出处", "校办同一份公告")
        hit("标为同源并保存")
        until { latest.projects.single().rounds.size == 2 }
        hit("志愿者说查验工牌", true)
        node(hasContentDescription("单独采访")).performScrollTo().performClick()
        field("出处或受访者", "本人访谈甲")
        hit("单独列为证据")
        until { latest.projects.single().rounds.size == 3 }
        val p = db().projects.single()
        assertEquals("单独采访", p.rounds.last().extent)
        hit("证2　", true)
        see("回到材料 2")
        field("尚未解决的问题", "缺南门值班表")
        hit("补一下基础")
        hit("读懂公报中的百分点")
        hit("回到对照原句")
        see("回到材料 2").assertIsDisplayed()
        see("缺南门值班表").assertIsDisplayed()
        val saved = db().projects.single()
        assertEquals(p.rounds[1].id, saved.focusId)
        val pin = checkNotNull(p.rounds[1].ref)
        runBlocking { store.restrict(pin.id, true) }
        see("暂停展示引用")
        app.onAllNodes(hasText("据校办报道北门试点", true)).assertCountEquals(0)
        runBlocking { store.restrict(pin.id, false) }
        assertNull(pin.lookup(db()))
        see("暂停展示引用")
    }

    @Test
    fun privateErratumFromNewLectureKeepsStarAndOtherEntry() {
        val old =
            Entry(
                question = "会议在几号厅？",
                source = "十二月讲座通知：厅号待勘误。",
                kind = Kind.CLOZE,
                answer = "506",
            )
        val affected = Practice.submit(old, Work("509"), 0).plan(Origin.STAR, day() + 1)
        assertTrue(affected.plans.any { it.origin == Origin.ERROR })
        val other = Entry(question = "会议电话？", answer = "601")
        listOf(affected, other).forEach { entry ->
            created.add(entry.id)
            runBlocking { store.insert(entry) }
        }
        val previous = db().entry(other.id)
        app.runOnIdle { vm.item(affected.id) }
        hit("更正参考答案")
        fill(0, "509")
        fill(1, "新讲义第九页更正为 509 厅")
        see("将撤销　错题复习")
        hit("复核并确认更正")
        hit("确认更正")
        hit("查看原答和更正前后")
        see("已撤销　错题复习")
        see("保留　我的收藏")
        hit("对照原始作答", true)
        val fixed = checkNotNull(db().entry(old.id))
        assertEquals("509", fixed.answer)
        assertEquals(affected.attempts, fixed.attempts)
        assertEquals(previous, db().entry(other.id))
        assertTrue(fixed.plans.none { it.origin == Origin.ERROR })
    }

    @Test
    fun sharedExampleCanResumeAndCheckBothNumbersOffline() {
        Assume.assumeTrue(!latest.profile.enabled && latest.real.isEmpty())
        val initial = latest.real.map { it.id }.toSet()
        try {
            hit("用例题试试")
            see("分开负半轴和正半轴")
            hit("从这一步开始")
            see("S1 y=x")
            val trial = "我把两个三角形直接相加。"
            field("我试到哪一步", trial)
            hit("只给一步提示")
            see("给下方的那一块")
            until { latest.real.firstOrNull()?.guidance?.firstOrNull()?.step == 1 }
            app.runOnIdle { vm.home() }
            hit("继续分步辅导")
            see(trial)
            hit("换个情境试试")
            see("本机出题 · 未调用模型")
            hit("留到明天")
            see("已留到")
            val waiting = checkNotNull(StepChecks.next(db(), day() + 1)).second
            assertFalse(waiting.viaGateway)
            assertNull(StepChecks.next(db(), day()))
            val calc = requireNotNull(waiting.probe?.calculation)
            hit("现在试一道")
            see("机器人沿直线")
            app.onAllNodes(hasText("向左的一段取负", true)).assertCountEquals(0)
            hit("回到今日")
            hit("回到题目")
            field("位移（米）", (calc.a - calc.b).toString())
            field("路程（米）", (calc.a + calc.b).toString())
            field("这一次我会怎么做", "位移看方向，路程要相加。")
            hit("我用过帮助")
            hit("提交再看参考")
            see("位移（米） · 数值相符")
            see("路程（米） · 数值相符")
            see("本人报告用过帮助")
            see("当日已看题")
            hit("关闭")
            assertNull(StepChecks.next(db(), day() + 2))
        } finally {
            created.addAll(
                latest.real
                    .filter {
                        it.id !in initial &&
                            it.question == "为什么这个定积分是零，面积却不为零？" &&
                            it.source == vm.handbook.chapters["rcal7"]?.example
                    }
                    .map { it.id },
            )
        }
    }

    @Test
    fun onePrivateAttemptWithLocalGateway() {
        val args = InstrumentationRegistry.getArguments()
        val code = args.getString("stepCode").orEmpty()
        val port = args.getString("stepPort")?.toIntOrNull() ?: 0
        Assume.assumeTrue(
            "Use web/tests/step_device.py",
            code.matches(Regex("[0-9]{8}")) && port in 1024..65535,
        )
        val original = latest.profile
        Assume.assumeTrue(
            "Use a blank model profile",
            !original.enabled && original.token.isBlank(),
        )
        val entry =
            Entry(
                question = "为什么这个定积分是零，面积却不为零？",
                source = "y=x 在 [−1,1] 的定积分为 0。分开负半轴和正半轴，两块直角三角形面积各为 1/2，总面积 1。",
            )
        val work = "我把两个三角形的面积直接相加，得到 1。"
        created.add(entry.id)
        try {
            runBlocking { store.insert(entry) }
            app.runOnIdle { vm.item(entry.id) }
            hit("分步辅导")
            field("我试到哪一步", work)
            hit("让 AI 看这一步")
            node(hasContentDescription("允许按次使用模型") and hasClickAction()).performClick()
            field("你的拾问服务地址", "http://127.0.0.1:$port")
            field("拾问访问口令", code)
            hit("核对网关")
            see("网关模型 · ")
            hit("保存设置")
            until { latest.profile.enabled }
            hit("让 AI 看这一步")
            see(work)
            hit("预览发送范围")
            see("我的尝试 · $work")
            hit("取消")
            assertTrue(db().entry(entry.id)!!.chat.isEmpty())
            hit("预览发送范围")
            hit("发送一次")
            app.waitUntil(100000) { latest.entry(entry.id)?.chat?.lastOrNull()?.probe != null }
            see("还有一道新题")
            app.onAllNodes(hasText("机器人沿直线", true)).assertCountEquals(0)
            hit("留到明天")
            see("已留到")
            val before = checkNotNull(db().entry(entry.id))
            assertEquals(day() + 1, before.chat.last().probe?.due)
            val selected = Tutor.lines(entry).take(2)
            assertEquals(listOf("S1", "S2"), selected.map { it.id })
            val cited = before.chat.last().quotes
            assertTrue(cited.isNotEmpty())
            assertEquals(cited.size, cited.distinctBy { it.id }.size)
            assertTrue(cited.all { it in selected })
            if (args.getString("liveStep") != "true") assertEquals(selected, cited)
            val calc = requireNotNull(before.chat.last().probe?.calculation)
            assertEquals("motion", calc.kind)
            hit("现在试一道")
            see("机器人沿直线")
            app.onAllNodes(hasText("向左的一段取负", true)).assertCountEquals(0)
            app.runOnIdle { vm.home() }
            hit("回到题目")
            field("位移（米）", (calc.a - calc.b).toString())
            field("路程（米）", (calc.a + calc.b + 1).toString())
            field("这一次我会怎么做", "方向相反，位移要相减。")
            see("提交再看参考").assertIsNotEnabled()
            hit("我没用帮助")
            hit("提交再看参考")
            see("位移（米） · 数值相符")
            see("路程（米） · 再核对")
            see("向左的一段取负")
            hit("关闭")
            val done = checkNotNull(db().entry(entry.id))
            val p = checkNotNull(done.chat.last().probe)
            assertNotNull(p.submitted)
            assertFalse(p.usedHelp)
            assertEquals(before.attempts, done.attempts)
            assertNull(StepChecks.next(Shelf(listOf(done), profile = latest.profile), day() + 2))
        } finally {
            runBlocking { store.settings { original } }
        }
    }

    @Test
    fun noGatewayGuideOnMyOwnNewSourceChecksEvidenceAndTemporaryMode() {
        val original =
            Entry(question = "能证明讨论室导致出勤率提高吗？", source = "排课保持不变。出勤由51人升至59人。同期增加了晚班车。班次正在核对。")
        created.add(original.id)
        runBlocking { store.insert(original) }
        app.runOnIdle { vm.item(original.id) }
        hit("分步辅导")
        see("判断因果")
        see("只给一步提示").assertIsNotEnabled()
        field("我试到哪一步", "只比较了人数")
        hit("只给一步提示")
        see("实际观察到的变化")
        app.onAllNodes(hasText("冷饮销量", true)).assertCountEquals(0)
        hit("找原文依据")
        field("按原句或编号查找", "S2")
        hit("S2　出勤", true)
        hit("定位原句与上下文")
        see("同期增加了晚班车")
        app.onAllNodes(hasText("班次正在核对", true)).assertCountEquals(0)
        hit("再给一个线索")
        hit("举一个反例")
        see("冷饮销量")
        hit("检验等式", true)
        field("要检查的等式", "(x+1)^2=x^2+1")
        hit("代入试算")
        see("左边为 4，右边为 2")
        field("我的复述", "同期有其他影响因素")
        hit("帮我检查遗漏")
        see("已提到 同期")
        field("还要核实什么", "缺对照组的原始记录")
        hit("完成本轮复述")
        see("回原题再试")
        until { latest.entry(original.id)?.guidance?.singleOrNull()?.done == true }
        val saved = checkNotNull(db().entry(original.id))
        assertEquals(Aid.EXAMPLE, saved.draft?.help)
        assertEquals(1, saved.guidance.single().segment)
        app.runOnIdle { vm.back() }
        hit("继续分步辅导")
        see("缺对照组的原始记录")
        hit("新问题")
        hit("临时讨论")
        field("辅导问题", "我想换一个变量")
        see("先核对方向")
        see("梳理已知与缺口")
        hit("试试检查并发顺序")
        see("当前思路")
        field("辅导问题", "考试范围是什么")
        see("无法确认本班")
        field("我试到哪一步", "临时讨论无记录")
        app.runOnIdle { vm.back() }
        assertEquals(saved, db().entry(original.id))
        assertTrue(db().receipts.none { it.entry == original.id })
    }

    private val createdClips = mutableListOf<android.net.Uri>()

    private fun clipFixture(name: String): ByteArray {
        require(name in listOf("morning.mp4", "evening.mp4", "room.srt"))
        val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
        val raw = ui.executeShellCommand("cat /data/local/tmp/shiwen-clip-$name")
        return android.os.ParcelFileDescriptor.AutoCloseInputStream(raw)
            .use { it.readBytes() }
            .also { require(it.isNotEmpty()) }
    }

    private fun newClip(name: String): Footage {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val cr = ctx.contentResolver
        val values =
            android.content.ContentValues().apply {
                put(
                    android.provider.MediaStore.Video.Media.DISPLAY_NAME,
                    "sw-test-" + uid() + ".mp4",
                )
                put(android.provider.MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(android.provider.MediaStore.Video.Media.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(
                cr.insert(android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values),
            )
        createdClips.add(uri)
        checkNotNull(cr.openOutputStream(uri)).use { it.write(clipFixture(name)) }
        return runBlocking { LocalVideo.open(ctx, uri) }
    }

    @Test
    fun localScreeningRoom() {
        Assume.assumeTrue(
            Build.VERSION.SDK_INT >= 29 &&
                InstrumentationRegistry.getArguments().getString("clipFixture") == "true",
        )
        val one = newClip("morning.mp4")
        val two = newClip("evening.mp4")
        assertNotEquals(one.digest, two.digest)
        assertTrue(one.duration in 24000..29000)
        val body = clipFixture("room.srt").decodeToString()
        val transcript = Footage.parse(body, one.duration).first
        val example = SectionTime(7200, 10200)
        val long =
            List(4500) { i -> CaptionLine(SectionTime(i * 5L, i * 5L + 5), "手抄标注".repeat(60) + i) }
        runBlocking {
            store.addMovie(two.copy(cues = long))
            store.addMovie(one)
        }
        assertEquals(long, db().films.first { it.id == two.id }.cues)
        runBlocking { store.movie(two.id) { it.copy(cues = emptyList()) } }
        fun film() = latest.films.first { it.id == one.id }
        app.runOnIdle { vm.go(Place.FILM, one.id) }
        until { app.onAllNodes(hasText("本机转写") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        hit("本机转写")
        app.waitUntil(90000) { app.onAllNodes(hasText("使用新字幕")).fetchSemanticsNodes().isNotEmpty() }
        hit("使用新字幕")
        until { film().cues.isNotEmpty() }
        val result = film().cues
        val observed = result.joinToString(" | ") { "${it.range.start}-${it.range.end} ${it.text}" }
        android.util.Log.i("ShiwenTestFixture", observed.take(320))
        assertTrue(observed, result.size >= 2 && result.any { "图书馆" in it.text.replace(" ", "") })
        assertTrue(result.all { it.range.end <= 20000 })
        System.out.println("本机识别 " + result.size + " 段")
        runBlocking { store.movie(one.id) { it.copy(cues = transcript) } }
        see("图书馆共有几人")
        hit("校对")
        field("校对字幕", "第一章 图书馆来了多少人？")
        hit("保存校对")
        until { film().cues.first().checked }
        hit("推迟 0.5 秒")
        until { film().shift == 500L }
        hit("复位", true)
        until { film().shift == 0L }
        hit("章节清单")
        hit("例题")
        hit("只排能看完的完整段")
        field("给清单起名", "周末的例题")
        hit("存下清单")
        until {
            film().lists.singleOrNull()?.rows?.singleOrNull()?.span == SectionTime(7200, 12500)
        }
        hit("精听")
        hit("00:07 – 00:10")
        until { film().window == example }
        hit("标疑与插题")
        field("哪里没懂，或想再练什么", "范围有变化吗")
        field("插题（可选）", "一共多少人")
        field("本人参考原词", "八人")
        hit("存下片段")
        until { film().notes.singleOrNull()?.span == example }
        hit("回放并自测")
        see("先自己想一下")
        field("我记得的原词", "十人")
        hit("对照本人参考")
        see("和参考原词不同")
        hit("回听后再试")
        see("先自己想一下")
        field("我记得的原词", "八人")
        hit("对照本人参考")
        see("符合参考原词")
        hit("先停在这里")
        until { app.onAllNodes(hasText("先自己想一下")).fetchSemanticsNodes().isEmpty() }
        assertEquals(
            listOf(false, true),
            db().films.first { it.id == one.id }.notes.single().tries.map { it.right },
        )
        hit("存为疑问")
        until { latest.real.any { it.movie?.range == example } }
        created.add(latest.real.single { it.movie?.range == example }.id)
        hit("返回网课片段", true)
        until { film().position == 7200L }
        hit("对照作品")
        until { app.onAllNodes(hasText("并排重练") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        hit("并排重练")
        see("暂停两段")
        hit("暂停两段")
        field("要比较的动作或乐句", "复述的停顿")
        field("拍摄角度、节拍或条件", "两段教材录制")
        field("本人观察到的差别", "第一次漏了范围")
        field("下一次要怎么练", "说出前提再报人数")
        hit("保存这次对照")
        until { film().comparisons.singleOrNull()?.b?.start == 0L }
        app.runOnIdle { vm.home() }
        val restored = db().films.first { it.id == one.id }
        assertEquals("说出前提再报人数", restored.comparisons.single().next)
        assertTrue(restored.report().contains("第一次漏了范围"))
        assertTrue(restored.vtt().contains("图书馆来了多少人"))
        runBlocking { store.removeMovie(two.id) }
        assertTrue(db().films.single().comparisons.isEmpty())
    }

    private fun toggle(label: String) {
        val n = node(hasContentDescription(label) and hasClickAction())
        n.performScrollTo()
        app.waitForIdle()
        n.assertIsEnabled().performClick()
        app.waitForIdle()
    }

    @Test
    fun changesToOneDeadlineDoNotMoveOtherTasks() {
        hit("学习日程")
        hit("粘贴通知")
        field("所属课程或项目", "社区口述史")
        val body = "2031年4月10日19:30交报告、2031年4月14日下午3点展示，地点 A309"
        field("通知原文", body)
        until { latest.term.draft == body }
        assertEquals(body, db().term.draft)
        hit("拆开核对")
        toggle("已核对第 1 项")
        toggle("已核对第 2 项")
        hit("保存勾选的 2 项")
        until { latest.term.tasks.size == 2 }
        val (first, later) = db().term.ordered()
        assertEquals(first.id, later.prereq)
        assertEquals("15:00", later.time)
        hit("拆通知")
        field("通知原文", body)
        hit("拆开核对")
        toggle("已核对第 1 项")
        toggle("已核对第 2 项")
        hit("保存勾选的 2 项")
        see("待办 2")
        assertEquals(listOf(first, later), db().term.ordered())
        hit("拆通知")
        field("通知原文", "展示改到2031年4月15日9:30")
        hit("拆开核对")
        see("原定")
        toggle("已核对第 1 项")
        hit("保存勾选的 1 项")
        until { latest.term.ordered().last().date == "2031-04-15" }
        val (same, moved) = db().term.ordered()
        assertEquals(first, same)
        assertEquals(later.id, moved.id)
        assertEquals("09:30", moved.time)
        assertEquals(2, moved.basis.size)
        hit("展示")
        see("前置　交报告")
        typeAndSubmit("下一小步", "匿名化受访者编号", "添加")
        toggle("匿名化受访者编号")
        until { latest.term.ordered().last().parts.single().done }
        hit("更改安排")
        field("日期", "2031-04-10")
        field("时刻", "19:35")
        see("时间重叠")
        hit("放弃更改")
        hit("推迟提醒 1 小时")
        until { latest.term.ordered().last().quiet > 0 }
        hit("为此专注")
        hit("暂停专注")
        until { latest.term.focus?.started == 0L }
        field("实际完成了什么", "不应保留")
        hit("结束临时专注")
        until { latest.term.focus == null }
        assertTrue(db().term.sessions.isEmpty())
        toggle("记住我的专注经历")
        field("这次要做什么", "非预设目标")
        hit("开始专注")
        field("实际完成了什么", "已经核对两句")
        hit("结束并记下")
        see("已经核对两句")
        hit("不计入有效投入")
        until { latest.term.sessions.singleOrNull()?.onTrack == false }
        assertEquals("已经核对两句", db().term.sessions.single().result)
        hit("清空专注经历")
        hit("确认清空经历")
        until { latest.term.sessions.isEmpty() }
        assertEquals(2, db().term.ordered().size)
    }

    @Test
    fun myPortraitAndSecondTermRecalculateCredits() {
        val myFile = Entry(question = "角度记录只供本人", source = "同一灯光下改变拍摄角度。")
        created += myFile.id
        runBlocking { store.insert(myFile) }
        hit("学习路线")
        hit("从目标开始")
        field("我想做到", "一个月手机人像摄影")
        hit("匹配可用路线")
        see("手机人像摄影")
        field("所属学期", "2026 春季")
        hit("建立这条路线")
        see("完成标准")
        val a = latest.growth.routes.single().id
        field("本步草稿与下一件事", "再测一次侧光")
        until { latest.growth.routes.single().steps.first().personal == "再测一次侧光" }
        hit("留一份成果")
        field("成果名称", "三份侧光记录")
        field("我做了什么", "固定焦距和角度")
        field("署名", "仅本人查看")
        hit("关联本机记录")
        hit("资料 · 角度记录只供本人")
        hit("保存成果")
        see("本机有记录")
        hit("重排时间")
        field("目标日期", java.time.LocalDate.now().toString())
        field("每天分钟", "30")
        see("差 90 分钟")
        hit("改为每天 120 分钟")
        val history = latest.growth.routes.single().history.size
        hit("确认新安排")
        until {
            latest.growth.routes.single().daily == 120 &&
                app.onAllNodes(hasText("重排剩余任务")).fetchSemanticsNodes().isEmpty()
        }
        assertEquals(history + 1, db().growth.routes.single().history.size)
        node(hasText("每天 120 分钟")).assertExists()
        val original = node(hasText("查看原始记录") and hasClickAction())
        original.performScrollTo()
        app.waitForIdle()
        original.assertIsDisplayed().assertIsEnabled().performClick()
        see("角度记录只供本人")
        val state = db()
        val w = state.growth.works.single()
        assertEquals(myFile.id, w.ref!!.id)
        val goal = state.growth.routes.single()
        assertEquals("再测一次侧光", goal.steps.first().personal)
        assertEquals(setOf(0), state.growth.credit(goal, Portfolio.sources(state)))
        app.runOnIdle { vm.go(Place.NEW_PATH, "portrait") }
        field("所属学期", "2026 秋季")
        hit("建立这条路线")
        see("完成标准")
        hit("用已有作品")
        hit("符合本步标准，关联此项")
        until { latest.growth.routes.all { it.steps.first().proof == w.id } }
        hit("成长档案")
        toggle("选入 三份侧光记录")
        hit("预览所选 1 条")
        see("固定焦距和角度")
        app.onAllNodes(hasText("仅本人查看", true)).assertCountEquals(0)
        hit("关闭")
        hit("撤回展示")
        until { latest.growth.works.single().revoked }
        val final = db()
        assertEquals(2, final.growth.routes.size)
        assertTrue(
            final.growth.routes.all { final.growth.credit(it, Portfolio.sources(final)).isEmpty() },
        )
        app.runOnIdle { vm.go(Place.PATHS, a) }
        see("待补证")
        see("已撤回展示")
    }

    @Test
    fun degreeCases() {
        app.runOnIdle { vm.go(Place.AGENDA) }
        hit("选课与学分")
        hit("添加个人方案")
        field("学校", "明湖学院")
        field("校名别称", "明湖大学 北校")
        field("入学届别", "2026")
        field("专业与方向", "信息管理")
        field("校区", "本部")
        field("目标学期", "2027 春季")
        field("培养要求数据", "缺一列,2")
        see("要求第 1 行")
        field("培养要求数据", "必修,5.5,培养计划第3页\n专业限选,6,教学手册第5页")
        hit("已修成绩")
        field(
            "已修成绩数据",
            "M1\t微积分\t3\t必修\t已确认\t成绩单第1页\nM1\t重修微积分\t3\t必修\t已确认\t补充成绩第1页\nEC\t经济学\t2.5\t专业限选\t转专业\t待教务确认\nART\t艺术史\t1\t必修\t已确认\t页3\nART\t艺术史\t1\t专业限选\t已确认\t页4\nM2\t微积分互认\t3\t必修\t已确认\t院系说明\tM1",
        )
        hit("学期开课")
        field(
            "学期开课数据",
            "ST,统计学,3,专业限选,甲,周一08:00-09:40单,本部,M1,调研报告,开课表第1页,可选,抽样+编程实验\nST,统计学,3,专业限选,乙,周二08:00-09:40,本部,M1,机考,开课表第2页,可选,抽样\nPS,心理学,2,专业限选,丙,周一09:00-10:40单,本部,-,机考,开课表第3页,可选,量表\nWR,写作,2,专业限选,丁,周一09:00-10:40双,本部,-,论文,开课表第4页,可选,引用\nDA,数据设计,2,专业限选,戊,周三09:00-10:00,东校,EC,案例,开课表第5页,限专业,抽样",
        )
        hit("保存个人方案")
        until { latest.degrees.size == 1 }
        see("必修 · 3 / 5.5")
        see("列入计算 1 条")
        see("同一认定代码")
        hit("选课推演")
        hit("固定统计学 甲")
        until { latest.degrees.first().locked.size == 1 }
        see("时间冲突 · 统计学")
        see("先修待确认 EC")
        field("兴趣或目标", "写作")
        hit("重新排序")
        until { latest.degrees.first().focus == "写作" }
        hit("试排组合")
        see("新建议 1 门")
        hit("存为拟选组合")
        until { latest.degrees.first().locked.size == 2 }
        see("松开写作 丁")
        hit("另一届或方向")
        field("学校", "北岭学院")
        field("入学届别", "2027")
        field("目标学期", "2028 春季")
        hit("学期开课")
        field("学期开课数据", "ST,统计学,3,专业限选,乙,周二08:00-09:40,本部,M1,机考,开课表第2页,可选,抽样+访谈")
        hit("保存个人方案")
        until { latest.degrees.size == 2 }
        see("没有培养方案")
        hit("跨校对照")
        see("独有　访谈")
        see("独有　编程实验")
        val saved = db().degrees
        assertTrue(saved.first { it.cohort == "2027" }.earned.isEmpty())
        assertEquals(2, saved.first { it.cohort == "2026" }.locked.size)
        app.runOnIdle { vm.go(Place.DEGREE, saved.first { it.cohort == "2026" }.id) }
        hit("选课推演")
        see("松开写作 丁")
    }

    @Test
    fun pairedRates() {
        app.runOnIdle { vm.go(Place.LABS) }
        reach("双时段观察")
        hit("双时段观察")
        fun draft() = latest.labs.single().field!!
        hit("改地点、时段、单位和规则")
        field("甲地点", "食堂北侧")
        field("乙地点", "食堂东侧")
        hit("收起采集口径")
        node(hasContentDescription("加一次计数")).performScrollTo().performClick()
        toggle("本次漏计或口径不一致")
        field("需补测的原因", "刷卡机断电")
        hit("保留失败记录")
        see("需补测")
        node(hasText("记下本次观察") and hasClickAction()).assertIsNotEnabled()
        for ((i, p) in listOf(3 to 90, 27 to 180, 9 to 180, 15 to 90).withIndex()) {
            field("本次数量", p.first.toString())
            field("观察秒数", p.second.toString())
            field("观察时间与条件", "周二第" + (i + 1) + "组单向进门")
            if (i == 2) {
                until { draft().events == "9" && draft().condition.contains("第3组") }
                app.runOnIdle { vm.back() }
                reach("校园双时段观察")
                hit("校园双时段观察")
                assertEquals("9", db().labs.single().field!!.events)
            }
            hit("记下本次观察")
            until { draft().history.size == i + 2 }
        }
        assertTrue(app.onAllNodes(hasText("乙比甲更低", true)).fetchSemanticsNodes().isEmpty())
        hit("更高")
        hit("验证预测")
        see("分开看和合起来看，方向相反")
        see("与结果不同")
        see("6.667")
        see("5.5")
        hit("0%")
        field("我的解释与还需核实的条件", "固定平峰比例，还要检查饭点限流")
        hit("保存对照与解释")
        until { draft().snapshots.size == 1 }
        assertEquals(0, draft().snapshots.single().weight)
        hit("食堂北侧 · 平峰")
        toggle("本次漏计或口径不一致")
        field("需补测的原因", "暴雨导致漏计")
        hit("保留失败记录")
        until { draft().history.size == 6 }
        assertNull(draft().measure())
        hit("回看第 1 次", true)
        see("饭点限流")
        hit("关闭对照")
        val snapshot = db().labs.single()
        val txt = snapshot.field!!.output(0)
        assertTrue(listOf("食堂北侧", "食堂东侧", "6.667", "5.333", "刷卡机断电", "饭点限流").all { it in txt })
        assertFalse("暴雨" in txt)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val cr = ctx.contentResolver
        val meta =
            android.content.ContentValues().apply {
                put(
                    android.provider.MediaStore.Downloads.DISPLAY_NAME,
                    "sw-count-" + uid() + ".txt",
                )
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(
                    cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, meta),
                )
                .also { createdClips.add(it) }
        assertTrue(runBlocking { exportField(ctx, store, snapshot.id, 0, txt, uri) })
        assertEquals(
            txt,
            checkNotNull(cr.openInputStream(uri)).bufferedReader().use { it.readText() },
        )
        runBlocking { store.removeLab(snapshot.id) }
        assertFalse(runBlocking { exportField(ctx, store, snapshot.id, 0, txt, uri) })
    }

    @Test
    fun privateCardOnly() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val target = java.io.File(ctx.noBackupFilesDir, "private-cards-v1")
        require(
            target.canonicalFile.parentFile == ctx.noBackupFilesDir.canonicalFile &&
                target.name == "private-cards-v1",
        )
        val repo = PrivateDrawer(ctx)
        Assume.assumeTrue(
            "Never replace preexisting cards",
            ctx.packageName.endsWith(".debug") &&
                !target.exists() &&
                !runBlocking { repo.exists() },
        )
        val pw = uid()
        val marker = "北塔站点" + uid().take(8)
        val body = "稀有花粉" + uid().take(8)
        try {
            app.runOnIdle { vm.go(Place.LOCKER) }
            see("创建独立保密夹")
            fill(0, pw)
            fill(1, pw)
            toggle("我已单独保留原件")
            hit("创建并打开")
            hit("新建私密卡")
            field("问题或标题", marker)
            field("保密正文", body)
            see("已加密保存")
            hit("遮住原文自测")
            field("先凭记忆写下回答", "只供本次对照")
            assertTrue(app.onAllNodes(hasText(body, true)).fetchSemanticsNodes().isEmpty())
            hit("对照原文")
            see(body)
            val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
            app.runOnIdle { assertTrue(app.activity.window.attributes.flags and flag != 0) }
            app.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            app.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            see("保密夹已锁定")
            assertTrue(app.onAllNodes(hasText(marker, true)).fetchSemanticsNodes().isEmpty())
            val disk = target.readText()
            assertFalse(listOf(marker, pw, body, "只供本次对照").any { it in disk })
            assertTrue(Recall.find(db(), marker).isEmpty())
            fill(0, pw + "t")
            hit("解锁保密夹")
            see("口令不匹配")
            fill(0, pw)
            hit("解锁保密夹")
            hit(marker)
            see(body)
            hit("删除本张")
            hit("确认删除本张")
            see("私密卡片 · 0")
            see("已加密保存")
            hit("立即上锁")
            see("保密夹已锁定")
            assertTrue(runBlocking { repo.unlock(pw.toCharArray(), true) }.cards.list.isEmpty())
        } finally {
            app.runOnIdle { vm.home() }
            if (target.isFile) {
                // Only the disposable fixture just created with this test's random passphrase.
                runBlocking { repo.unlock(pw.toCharArray(), true) }
                check(
                    target.canonicalFile ==
                        java.io.File(ctx.noBackupFilesDir.canonicalFile, "private-cards-v1"),
                )
                check(target.delete())
            }
        }
    }

    @Test
    fun sourceDirectory() {
        val before = latest.profile.resourceIndex
        Assume.assumeTrue(before == ResourceIndex())
        try {
            app.runOnIdle { vm.go(Place.SOURCES) }
            field("跨库关键词", "回归入门")
            hit("可下载")
            hit("带练习")
            node(hasContentDescription("加书签 回归入门与残差")).performScrollTo().performClick()
            until { "rprob6" in latest.profile.resourceIndex.pins }
            hit("仅书签")
            hit("校内入口")
            field("资源名", "学院图书馆回归课")
            field("院校、班级或适用范围", "大二选修")
            field("官方入口", "https://uni.example.edu/library")
            hit("仅保存入口")
            until { db().profile.resourceIndex.links.size == 1 }
            see("学院图书馆回归课")
            hit("记录访问情况")
            hit("需登录")
            until { latest.profile.resourceIndex.flags.any { it.label == "需登录" } }
            hit("重置筛选")
            hit("仅书签")
            hit("读本章")
            see("下载讲义与解析 TXT")
            val ctx = InstrumentationRegistry.getInstrumentation().targetContext
            val cr = ctx.contentResolver
            val meta =
                android.content.ContentValues().apply {
                    put(
                        android.provider.MediaStore.Downloads.DISPLAY_NAME,
                        "sw-source-" + uid() + ".txt",
                    )
                    put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
            val uri =
                checkNotNull(
                        cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, meta),
                    )
                    .also { createdClips.add(it) }
            val unit = vm.handbook.chapters.getValue("rprob6")
            assertTrue(runBlocking { exportChapter(ctx, store, unit, uri) })
            assertEquals(
                unit.plainText(),
                checkNotNull(cr.openInputStream(uri)).bufferedReader().use { it.readText() },
            )
            hit("做这章的 3 道题")
            until { latest.holdsChapter("rprob6") }
            assertFalse(runBlocking { exportChapter(ctx, store, unit, uri) })
        } finally {
            runBlocking { store.settings { it.copy(resourceIndex = before) } }
        }
    }

    @Test
    fun recallAndWithdraw() {
        val first = Entry(question = "北区走访", source = "受访者姓名暂不公开。试点样本量为32人。名单待查。")
        val south =
            first.copy(id = uid(), question = "南区回访", source = first.source.replace("32", "37"))
        val third = first.copy(id = uid(), question = "学生复印件")
        val last = first.copy(id = uid(), question = "保密访谈", protected = true)
        runBlocking {
            listOf(first, south, third, last).forEach {
                store.insert(it)
                created += it.id
            }
        }
        app.runOnIdle { vm.go(Place.RECALL) }
        field("关键词", "样本量")
        hit("查找")
        see("同句共 2 处")
        hit("南区回访")
        see("定位原句")
        see("S2　试点样本量为37人。")
        hit("关闭")
        hit("同文核对")
        see("1 组相同正文")
        hit("问旧笔记")
        for ((i, e) in listOf(first, south).withIndex()) {
            if (i == 1) hit("管理授权")
            field("按课程或题名筛选", e.question)
            hit("选句授权")
            hit("S2　试点样本量", true)
            hit("仅授权选中 1 句")
            until { latest.entry(e.id)?.permit != null }
        }
        assertEquals(2, Recall.find(db(), "最近七天 样本量", true).size)
        field("问当时的记录", "最近七天 样本量")
        hit("查原句")
        see("数字有差异")
        hit("摘录")
        hit("摘录")
        hit("预览摘录 · 2 句")
        see("预览本人摘录")
        val fresh = db()
        val records = Recall.find(fresh, "样本量", true)
        val txt = Recall.digest(fresh, records)
        assertEquals(2, records.size)
        assertTrue(listOf("姓名", "名单", "保密", "复印").none { it in txt })
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val cr = ctx.contentResolver
        val meta =
            android.content.ContentValues().apply {
                put(
                    android.provider.MediaStore.Downloads.DISPLAY_NAME,
                    "sw-notes-" + uid() + ".txt",
                )
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "text/plain")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(
                    cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, meta),
                )
                .also { createdClips.add(it) }
        assertTrue(runBlocking { writeRecall(ctx, store, records, txt, uri) })
        fun result() = checkNotNull(cr.openInputStream(uri)).bufferedReader().use { it.readText() }
        assertEquals(txt, result())
        hit("关闭摘录")
        hit("管理授权")
        field("按课程或题名筛选", first.question)
        hit("撤回授权")
        until { latest.entry(first.id)?.permit == null }
        assertFalse(runBlocking { writeRecall(ctx, store, records, txt, uri) })
        assertEquals(txt, result())
        assertEquals(1, Recall.find(db(), "样本量", true).size)
        runBlocking { store.edit(south.id) { it.copy(source = "重新核对。") } }
        assertNull(db().entry(south.id)?.permit)
        assertTrue(Recall.find(db(), "样本量", true).isEmpty())
    }

    @Test
    fun studyWritingDesk() {
        val entries =
            listOf(
                Entry(question = "预约区周报", source = "本周观察了100名学生，找座时间减少。"),
                Entry(question = "学生会转述", source = "据周报，使用预约区的同学更快找到座位。"),
                Entry(question = "晚课后独立观察", source = "下课高峰的入口拥堵，未观察到变化。"),
            )
        val refs = entries.map { Pinpoint.from(it) }
        val a =
            Project(
                    ActivityKind.INQUIRY,
                    goal = "增加阅览室灯光能减少找座时间吗？",
                    documents = refs,
                    upstream = "图书馆周报 18",
                )
                .tag(refs[0])
                .tag(refs[1])
                .cite()
        val p = a.copy(upstream = "夜间记录").tag(refs[2]).cite()
        runBlocking {
            entries.forEach { e ->
                store.insert(e)
                created.add(e.id)
            }
            store.beginProject(p)
        }
        app.runOnIdle { vm.go(Place.PROJECT, p.id) }
        fun live() = latest.projects.first { it.id == p.id }
        fun m() = checkNotNull(live().manuscript)
        hit("研究与写作")
        hit("核对依据 1")
        field("作者或机构", "图书馆")
        field("发表年份", "2026")
        field("页码或表号", "表一")
        field("披露样本数", "100")
        field("观察条件", "预约区")
        hit("保存题录")
        see("样本 100")
        see("样本 未披露")
        hit("实测")
        field("测量名称", "北门计时")
        field("测量单位", "分钟")
        field("测量条件", "晚课后")
        field("原始数据", "S01,2\nS02,3\nS02,3\nS03,\nS04,4\nS05,98\nS06,故障\nS07,0")
        toggle("排除第 3 行")
        toggle("排除第 6 行")
        see("均值 2.25")
        field("排除原因", "重号与设备故障")
        field("失败原因", "秒表曾卡住")
        hit("保留这次实验")
        until { m().runs.size == 1 }
        assertEquals(
            2.25,
            db().projects.single().manuscript!!.runs.single().inspect().after.average,
        )
        hit("正文")
        field("本人署名", "林同学")
        field("目标听众", "课题组")
        field("本段正文", "这次记录证明了所有情况都有帮助。")
        hit("依据 1 · 不引用", true)
        hit("支持")
        hit("依据 2 · 不引用", true)
        hit("部分支持")
        hit("依据 3 · 不引用", true)
        hit("反例")
        hit("1 · 北门计时")
        see("有反例，先说明")
        field("条件差异与局限", "预约区与晚课下课时不同。")
        until { m().draft.paragraphs[0].reason.isNotBlank() }
        hit("想法")
        field("候选方向", "前台登记")
        field("想法作者", "林同学")
        hit("暂时淘汰")
        field("保留或淘汰理由", "增加了用时")
        hit("记录这次判断")
        see("暂时淘汰 · 前台登记")
        field("候选方向", "同一人流量再比较")
        field("差异假设", "入口的的指示牌缩短用时。")
        field("可能的反例", "指示过多")
        field("最小验证", "对照同一楼层")
        hit("选为课题")
        field("保留或淘汰理由", "能直接计时")
        hit("保留并转入正文")
        until { m().draft.paragraphs.size == 2 }
        see("入口的的指示牌")
        hit("版本")
        field("这次改动", "加入可验证的方案")
        hit("保留为第 1 版")
        until { m().versions.size == 1 }
        hit("正文")
        hit("保留原话")
        hit("切换段落")
        hit("编辑第 2 段", true)
        hit("接受替换")
        until { m().draft.paragraphs[1].text.startsWith("入口的指示") }
        hit("答辩")
        field("我的回答", "先核对采样条件。")
        toggle("下次再练")
        hit("记录这一轮")
        see("待重练")
        hit("对照")
        hit("模拟拿走依据 3")
        see("反例将不再可见")
        hit("导出")
        see("有同源引用")
        hit("预览报告")
        see("样本 未披露")
        node(hasText("保存报告") and hasClickAction()).assertIsNotEnabled()
        toggle("我已核实内容、引用权限和署名")
        node(hasText("保存报告") and hasClickAction()).assertIsEnabled()
        hit("关闭预览")
        val fresh = db()
        val report = fresh.projects.single()
        assertEquals(live(), report)
        val preview = report.printable(fresh)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val cr = ctx.contentResolver
        fun newFile(html: Boolean): android.net.Uri {
            val meta =
                android.content.ContentValues().apply {
                    put(
                        android.provider.MediaStore.Downloads.DISPLAY_NAME,
                        "sw-test-" + uid() + if (html) ".html" else ".txt",
                    )
                    put(
                        android.provider.MediaStore.Downloads.MIME_TYPE,
                        if (html) "text/html" else "text/plain",
                    )
                    put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
                }
            return checkNotNull(
                    cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, meta),
                )
                .also { createdClips.add(it) }
        }
        for (html in listOf(false, true)) {
            val u = newFile(html)
            assertTrue(runBlocking { savePaperFile(ctx, store, report, preview, html, u) })
            val result = checkNotNull(cr.openInputStream(u)).bufferedReader().use { it.readText() }
            assertEquals(if (html) preview.slides() else preview.plain(), result)
            assertTrue(
                "入口的指示牌" in result &&
                    "证明了" in result &&
                    "样本 未披露" in result &&
                    "样本 100" in result &&
                    "2.25" in result,
            )
            assertTrue("S04" !in result && "下课高峰的入口" !in result)
        }
        hit("版本")
        hit("从第 1 版恢复")
        hit("保留并恢复")
        until { m().versions.size == 3 }
        hit("对照")
        hit("核对依据 3")
        hit("撤回引用并归档原文")
        hit("确认撤回")
        until { latest.entry(entries[2].id)?.hidden == true }
        val affected = db()
        val revived = affected.projects.single()
        assertEquals(listOf(1), revived.paperReview(affected).blocked.map { it.number })
        assertEquals(3, revived.manuscript!!.versions.size)
        assertTrue(runCatching { revived.printable(affected) }.isFailure)
        assertFalse(
            runBlocking { savePaperFile(ctx, store, report, preview, false, newFile(false)) },
        )
        hit("导出")
        see("变更或已撤回")
        node(hasText("预览演示") and hasClickAction()).assertIsNotEnabled()
        hit("正文")
        hit("依据 3 · 反例", true)
        hit("不引用")
        until { m().draft.paragraphs.first().links.size == 2 }
        assertTrue(live().paperReview(latest).allow)
    }

    @Test
    fun readingDesk() {
        val old =
            "# 概览\n先记录起点。\u000cGradient descent changes the parameters，步长过大可能越过最低点。\n误差变化取决于方向。\n例 1 选取一个足够小的正步长。"
        val newText =
            "# 新第 1 章\nGradient descent changes the parameters.\n# 新第 2 章\n步长过大可能越过最低点。\n例 1 选取一个足够小的正步长。\u000c\u000c例 2 试试较大的步长。\n试验时一定要记录测量单位。\n试验时一定要记录测量单位。\n原始公式 □ 有一处模糊。"
        val long = old + "\n# 附录\n" + (0..11999).joinToString("\n") { "样本 $it 的重复权重尚需核实。" }
        val e = Edition.sections(long, PaperMeta("初稿", offset = -1))
        assertEquals(12006, e.lines.size)
        val b = Volume("步长与收敛", "数值分析", listOf(e))
        fun book() = latest.volumes.single()
        fun back() {
            app.runOnIdle { vm.back() }
            app.waitForIdle()
        }
        runBlocking { store.shelve(b) }
        app.runOnIdle { vm.home(Place.LIBRARY) }
        reach("长文书架")
        hit("长文书架")
        hit("步长与收敛")
        hit("下一句")
        until { book().current.i == 1 }
        hit("下一句")
        until { book().current.i == 2 }
        see("文件页 2 / 书页 1")
        node(hasText("翻译这句") and hasClickAction()).assertIsNotEnabled()
        field("我的疑问", "能否固定步长")
        field("句旁批注", "一维时先核对导数")
        field("对照译文", "梯度下降调整参数")
        until { book().original()?.translation == "梯度下降调整参数" }
        hit("梯度下降 · gradient descent")
        hit("先弄懂导数")
        hit("先弄懂函数")
        hit("收进本句术语表")
        see("从本句术语移除")
        val saved = db().volumes.single()
        assertEquals(3, saved.trail.size)
        assertEquals(listOf("function"), saved.original()?.terms)
        hit("返回导数")
        hit("返回梯度下降")
        hit("回到这句原文")
        see("能否固定步长")
        hit("目录与定位")
        field("搜索这一版的原文", "样本 11999")
        hit("样本 11999 的重复权重尚需核实。")
        until { book().current.i == 12005 }
        assertEquals("样本 11999 的重复权重尚需核实。", db().volumes.single().at().t)
        back()
        hit("步长与收敛")
        see("第 12006 句")
        hit("加入新版")
        field("版次或日期", "修订")
        field("长文正文", newText)
        hit("保存新版")
        hit("换版核对")
        hit("选择第 2 句")
        hit("选择第 4 句")
        hit("确认关联 · 2 句")
        until { book().marks.single().to.size == 2 }
        assertEquals(
            listOf(LineSpot(1, 1), LineSpot(1, 3)),
            db().volumes.single().marks.single().to,
        )
        hit("去第 4 句核对")
        see("关联的旧批注")
        assertNull(book().original())
        hit("资料体检")
        see("未读到文字的文件页 2")
        see("重复句 1")
        see("可疑字符 1")
        see("未找到整句相同的例题 · 1")
        back()
        hit("回旧版原句")
        see("一维时先核对导数")
        hit("换版核对")
        hit("撤销这版关联")
        until { book().marks.single().to.isEmpty() }
        back()
        hit("本书设置")
        toggle("允许朗读、导出与单句翻译")
        hit("允许本书")
        until { !book().lock }
        val output = db().volumes.single().output(vm.lexicon, false)
        assertTrue("一维时先核对导数" in output && "Gradient descent" !in output)
        toggle("允许朗读、导出与单句翻译")
        until { book().lock }
        val locked = db().volumes.single()
        assertTrue(runCatching { locked.output(vm.lexicon, true) }.isFailure)
        hit("移除整本书")
        hit("确认移除")
        until { latest.volumes.isEmpty() }
        assertTrue(db().volumes.isEmpty())
    }

    @Test
    fun textLayerPdfKeepsFilePages() {
        Assume.assumeTrue("Requires Android 15", Build.VERSION.SDK_INT >= 35)
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val cr = ctx.contentResolver
        val meta =
            android.content.ContentValues().apply {
                put(android.provider.MediaStore.Downloads.DISPLAY_NAME, "sw-test-" + uid() + ".pdf")
                put(android.provider.MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(android.provider.MediaStore.Downloads.IS_PENDING, 1)
            }
        val uri =
            checkNotNull(
                cr.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, meta),
            )
        createdClips.add(uri)
        val pdf = android.graphics.pdf.PdfDocument()
        try {
            val ink = android.graphics.Paint().apply { textSize = 16f }
            listOf("Chapter 1", "Water loss slows down.").forEachIndexed { at, line ->
                val page =
                    pdf.startPage(
                        android.graphics.pdf.PdfDocument.PageInfo.Builder(320, 470, at + 1)
                            .create(),
                    )
                page.canvas.drawText(line, 20f, 70f, ink)
                pdf.finishPage(page)
            }
            checkNotNull(cr.openOutputStream(uri)).use { pdf.writeTo(it) }
        } finally {
            pdf.close()
        }
        val doc = runBlocking { readBookFile(ctx, uri) { _, _ -> } }
        assertEquals("PDF 文字层", doc.second)
        val e = Edition.sections(doc.first, PaperMeta("校订本"))
        assertEquals(2, e.lines.first { it.t.contains("Water loss") }.p)
    }

    @Test
    fun connectedStudio() {
        val args = InstrumentationRegistry.getArguments()
        Assume.assumeTrue(
            "Run web/tests/paired_studio.py with a disposable service",
            args.containsKey("studioPort"),
        )
        val port = requireNotNull(args.getString("studioPort")).toInt()
        require(port in 1024..65535)
        fun arg(key: String) = requireNotNull(args.getString(key))
        val origin = "http://127.0.0.1:$port"
        fun progress(s: String) {
            InstrumentationRegistry.getInstrumentation()
                .sendStatus(2, android.os.Bundle().apply { putString("step4", s) })
        }
        fun awaitLine(label: String) {
            app.waitUntil(52000) {
                app.onAllNodes(hasText(label, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun login(owner: Boolean) {
            if (!owner) hit("注册")
            field("共读服务地址", origin)
            if (!owner) {
                field("服务注册口令", arg("studioPass"))
                field("组内称呼", "小树")
            }
            field("个人账号", if (owner) "sunrise21" else "river66")
            field("独立密码", arg("studioAuth"))
            field("本机名称", "安卓")
            toggle("我信任此服务")
            hit(if (owner) "登录服务" else "创建个人账号")
            until { vm.studio != null }
            awaitLine("私人接力")
        }
        app.runOnIdle { vm.go(Place.PROJECTS) }
        hit("共读与接力")
        login(false)
        progress("guest")
        hit("输入共读邀请码")
        field("共读邀请码", arg("studioCode"))
        hit("先看邀请范围")
        see("潮汐记录共读")
        app.onAllNodes(hasText("风向", true)).assertCountEquals(0)
        hit("核对无误，申请加入")
        progress("pending")
        awaitLine("潮汐记录共读")
        hit("潮汐记录共读", true)
        see("第一次记录风向偏南")
        hit("下一段")
        see("第二次测量没有仪器校对")
        hit("不能推出")
        field("我的批注", "量程不同不能判断潮位上升")
        toggle("同意署名并入")
        hit("提交批注")
        see("允许并入，尚未合并")
        hit("分工")
        see("复核传感器")
        hit("认领")
        hit("我已完成")
        see("已完成 · 小树")
        progress("posted")
        hit("对读")
        awaitLine("已并入 · 署名留存")
        hit("共同稿")
        see("单独提出 · 小树")
        hit("回到原文 §2")
        see("第二次测量没有仪器校对")
        val room = vm.route.id
        hit("成员与邀请")
        hit("退出房间")
        hit("确认")
        see("还没有参与的共读")
        app.runOnIdle { vm.go(Place.STUDIO, room) }
        see("无权访问")
        app.onAllNodes(hasText("风向", true)).assertCountEquals(0)
        hit("设备")
        hit("退出本机登录")
        until { vm.studio == null }
        progress("left")
        login(true)
        hit("私人接力")
        field("输入恢复码", HandoffLock.create())
        hit("解锁接力稿")
        see("无法解锁")
        field("输入恢复码", arg("studioRecovery"))
        hit("解锁接力稿")
        hit("船闸观测", true)
        see("水尺初读偏低")
        field("我的接力笔记", "复测上游标尺")
        see("本机草稿已加密保存")
        // Reopen the encrypted on-device draft through the same UI.
        hit("接力稿列表")
        hit("船闸观测 · 本机", true)
        see("复测上游标尺")
        progress("draft")
        val peer = requireNotNull(vm.studio)
        val verified = runBlocking { peer.open(arg("studioRecovery")) }
        val untilMs = System.currentTimeMillis() + 45000L
        while (System.currentTimeMillis() < untilMs) {
            if (runBlocking { peer.tips(verified).any { it.rev == 2 } }) break
            Thread.sleep(300)
        }
        hit("同步此稿")
        see("另一台设备也做了修改")
        hit("把两份笔记并列")
        hit("采用对方接着做")
        hit("按当前输入结束核对")
        hit("同步此稿")
        see("已同步第 3 版")
        progress("joined")
        hit("接力稿列表")
        see("待同步的本机草稿 · 0")
        hit("设备")
        hit("退出本机登录")
        until { vm.studio == null }
        assertTrue(db().real.none { it.question.contains("船闸观测") || it.source.contains("风向偏南") })
    }

    @Test
    fun inkDraft() {
        hit("拍照提问")
        hit("多页推导草稿")
        field("草稿名称", "二项式·个人草稿")
        hit("打开空白纸")
        see("推导草稿")
        val id = latest.items.single { it.question == "二项式·个人草稿" }.id
        created.add(id)
        fun book() = latest.entry(id)!!.ink!!
        fun draw() {
            val surface = node(hasContentDescription("连续书写画布"))
            surface.performScrollTo()
            app.waitForIdle()
            surface.performTouchInput {
                swipe(percentOffset(.1f, .06f), percentOffset(.38f, .15f), 180)
            }
            app.waitForIdle()
        }
        draw()
        until { book().strokes.size == 1 }
        hit("暂停")
        draw()
        assertEquals(1, book().strokes.size)
        hit("继续书写")
        toggle("保留后续书写过程")
        draw()
        until { book().tick == 1 }
        hit("撤销末笔")
        hit("回放此页新笔迹")
        see("全稿第 0 / 2")
        hit("返回当前稿")
        toggle("保留后续书写过程")
        until { book().tick == 0 }
        assertEquals(1, book().strokes.size)
        hit("独立训练")
        listOf("(x+1)^2", "x^2+1").forEachIndexed { i, v ->
            hit("第" + (i + 1) + "行")
            hit("推导")
            field("这步算式", v)
            hit("确认这行文字")
            until { book().active!!.checked }
        }
        app.onAllNodes(hasText("找到一处不相等", true)).assertCountEquals(0)
        hit("交卷并试算")
        see("找到一处不相等")
        see("代入 x = 1")
        hit("重新作答")
        toggle("看不清")
        hit("交卷并试算")
        see("先核对这一行")
        app.onAllNodes(hasText("代入 x = 1", true)).assertCountEquals(0)
        hit("边写边查")
        hit("识别或补拍局部")
        field("校正后文字", "x^2+2*x+1")
        hit("确认并替换这行")
        see("本次试算未见差异")
        hit("第1行")
        hit("回到标记 1 · 推导")
        hit("重绑")
        hit("第3行")
        hit("确认这行文字")
        hit("添一页草稿")
        hit("第1行")
        hit("现场观察")
        hit("桥梁")
        field("直接看见或听见的", "能见到三座桥墩")
        field("我的猜想", "可能是连续梁")
        hit("建筑史")
        field("直接看见或听见的", "刻有施工年份")
        until { book().active?.fact()?.fact == "刻有施工年份" }
        val saved = db().entry(id)!!
        assertTrue(saved.protected)
        assertEquals(2, saved.ink!!.total)
        assertEquals(2, saved.ink!!.active!!.notes.size)
        hit("原记录")
        hit("继续推导草稿", true)
        see("施工年份")
        hit("结构受力")
        see("可能是连续梁")
        hit("上一页草稿")
        assertEquals("(x+1)^2", book().active?.text)
        hit("另存并用本机提示")
        hit("另存")
        until { latest.items.any { it.source == "(x+1)^2" && it.id != id } }
        val duplicate = latest.items.first { it.source == "(x+1)^2" && it.id != id }
        created.add(duplicate.id)
        assertTrue(duplicate.protected)
        assertTrue(duplicate.anchor.image.isEmpty())
        until { vm.route.place == Place.GUIDE }
    }

    @Test
    fun recordedClassroom() {
        Assume.assumeTrue(
            InstrumentationRegistry.getArguments().getString("voiceFixture") == "true",
        )
        val fd =
            InstrumentationRegistry.getInstrumentation()
                .uiAutomation
                .executeShellCommand("cat /data/local/tmp/shiwen-voice-16k.pcm")
        val content =
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.limited(1000000) }
        val duration = content.size.toLong() / 32
        require(duration > 1000)
        val l =
            Lecture(
                title = "时间轴核验",
                duration = duration + 2000,
                gaps = listOf(duration),
                ended = true,
            )
        val m =
            Entry(
                course = l.title,
                question = "课后如何整理？",
                anchor =
                    Anchor(recording = l.id, markMs = duration, classroom = ClassMarker(part = 0)),
            )
        val n =
            Entry(
                course = l.title,
                question = "暂停后的记录",
                anchor =
                    Anchor(recording = l.id, markMs = duration, classroom = ClassMarker(part = 1)),
            )
        created.add(m.id)
        created.add(n.id)
        try {
            runBlocking(Dispatchers.IO) {
                store.lecture(l)
                val raw = content.copyOf(l.duration.toInt() * 32)
                for (i in raw.indices step 32000) store.db.part(
                    l.id,
                    i / 32000,
                    raw.copyOfRange(i, minOf(i + 32000, raw.size)),
                )
                store.insert(m)
                store.insert(n)
            }
            assertEquals(
                listOf(Clip(0, duration), Clip(duration, l.duration)),
                Cut.forLecture(db().items, l),
            )
            app.runOnIdle { vm.item(m.id) }
            hit("改说话人、标记和章节")
            hit("老师明确要求")
            field("说话人", "讲座老师")
            field("所属章节", "馆藏例题")
            hit("保存标记信息")
            see("讲座老师 · 馆藏例题")
            hit("调整标记回听范围")
            node(hasContentDescription("回听起点")).performSemanticsAction(
                SemanticsActions.SetProgress,
            ) {
                it(110f)
            }
            hit("保存范围")
            until { latest.entry(m.id)!!.anchor.classroom?.selection != null }
            assertEquals(110L, db().entry(m.id)!!.anchor.classroom!!.selection!!.start)
            hit("恢复默认选段")
            hit("本机转写这段")
            see("转写草稿 · 请校对")
            see("图书馆")
            field("转写草稿 · 请校对", "今天去图书馆查阅资料。")
            hit("确认并附到材料")
            until { latest.entry(m.id)!!.source == "今天去图书馆查阅资料。" }
            val saved = db().entry(m.id)!!
            assertEquals(duration, saved.anchor.classroom!!.quotes.single().clip.end)
            toggle("回听已核对的原文")
            see("正在播放")
            toggle("停止播放")
            hit("回顾此前五分钟")
            see("收起此前五分钟")
            hit("回到 " + stamp(duration))
            see("处暂停过")
            hit("馆藏例题")
            app.onAllNodes(hasText("暂停后的记录")).assertCountEquals(0)
            app.runOnIdle { vm.home() }
            runBlocking { store.deleteLecture(l.id) }
            val gone = db().entry(m.id)!!
            assertTrue(
                gone.source.isBlank() &&
                    gone.anchor.classroom == null &&
                    gone.anchor.recording.isEmpty(),
            )
        } finally {
            if (latest.recording(l.id) != null) runBlocking { store.deleteLecture(l.id) }
        }
    }

    @Test
    fun toolFinder() {
        Assume.assumeTrue(latest.profile.toolPins.isEmpty())
        try {
            hit("全部工具")
            assertTrue(vm.tools.size >= 24)
            assertEquals(
                vm.tools.size,
                vm.tools.map { it.routeFor().copy(nonce = "") }.distinct().size,
            )
            field("查找工具", "学分")
            see("选课与学分")
            toggle("固定到今日选课与学分")
            field("查找工具", "论文")
            toggle("固定到今日长文书架")
            field("查找工具", "转写")
            toggle("固定到今日录课堂")
            until { latest.profile.toolPins.size == 3 }
            field("查找工具", "手写")
            toggle("固定到今日推导草稿")
            assertEquals(listOf("degree", "volumes", "record"), db().profile.toolPins)
            hit("推导草稿")
            see("草稿名称")
            hit("取消")
            app.runOnIdle { vm.home() }
            hit("选课与学分")
            until { vm.route.place == Place.DEGREE }
            app.runOnIdle { vm.home() }
            toggle("搜索课程、笔记、疑问和录音")
            fill(0, "时间冲突")
            hit("选课与学分")
            until { vm.route.place == Place.DEGREE }
        } finally {
            runBlocking { store.settings { it.copy(toolPins = emptyList()) } }
        }
    }
}
