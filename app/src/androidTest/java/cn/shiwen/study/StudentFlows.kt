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
class StudentFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val store
        get() = Store.get(context)

    private val before = mutableSetOf<String>()
    private var prepared = false
    private var profile = Profile()

    @Before
    fun start() {
        Assume.assumeTrue(
            "Isolated emulator only",
            Build.FINGERPRINT.contains("generic") ||
                Build.MODEL.contains("sdk") ||
                Build.PRODUCT.contains("sdk"),
        )
        app.waitUntil(15000) { store.ready.value }
        profile = store.shelf.value.profile
        store.shelf.value.items.forEach { before.add(it.id) }
        Assume.assumeTrue(
            "Use a fresh emulator for the sample suite",
            store.shelf.value.items.none { it.sample && !it.hidden },
        )
        prepared = true
        app.waitForIdle()
    }

    @After
    fun cleanup() {
        if (prepared)
            runBlocking {
                store.shelf.value.items.filter { it.id !in before }.forEach { store.delete(it.id) }
                store.settings { profile }
            }
    }

    private fun node(matcher: SemanticsMatcher): SemanticsNodeInteraction {
        app.waitUntil(8000) { app.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty() }
        app.waitForIdle()
        return app.onAllNodes(matcher).onFirst()
    }

    private fun visible(text: String) = node(hasText(text, true))

    private fun hit(text: String) {
        val n = node(hasText(text) and hasClickAction())
        runCatching { n.performScrollTo() }
        app.waitForIdle()
        assertTrue("Expected visible action: $text", n.isDisplayed())
        n.performClick()
        app.waitForIdle()
    }

    private fun fill(i: Int, text: String) {
        val n = app.onAllNodes(hasSetTextAction())[i]
        runCatching { n.performScrollTo() }
        n.performTextReplacement(text)
        app.waitForIdle()
    }

    @Test
    fun transferIsReviewedThenTestedWithoutRevealingTheKey() {
        hit("学习眼")
        hit("文字挖空")
        visible("想遮住的原词")
        fill(0, "物理")
        fill(1, "低气压下水的沸点会降低。")
        fill(2, "气压")
        hit("保存并继续学习")
        hit("先自己试试")
        visible("我的答案")
        fill(0, "气压")
        hit("提交作答")
        visible("结果正确")
        hit("回到疑问")
        hit("准备一道换题")
        visible("新情境与问题")
        fill(0, "高山上的水也在一百度沸腾吗？")
        fill(1, "分清标准气压和低气压")
        fill(2, "山上气压低，提前沸腾。")
        node(hasContentDescription("我已复核题面和参考")).performScrollTo().performClick()
        hit("关联到这条疑问")
        hit("换题再试")
        visible("高山上的水")
        app.onAllNodes(hasText("提前沸腾", true)).assertCountEquals(0)
        fill(0, "不一定")
        hit("提交作答")
        visible("换题仅供自评")
        hit("查看判断依据")
        visible("提前沸腾")
        val a = store.shelf.value.items.first().attempts
        assertEquals(2, a.size)
        assertEquals(1, a.last().variant)
        assertEquals(Result.OPEN, a.last().latest.result)
        assertEquals(Aid.NONE, a.last().submitted.help)
    }

    @Test
    fun correctionUpdatesOnlyTheSelectedOccurrenceAndProtectsPlans() {
        val original = Entry(question = "哪组采用了这个基数", source = "本组120人。另组120人。")
        fun card(n: Int): Entry {
            val term = Tutor.lines(original)[n]
            val e =
                Entry(
                    question = "样本［　］人",
                    kind = Kind.CLOZE,
                    answer = "120",
                    source = term.text,
                    links = listOf(Evidence.cite(original, term)),
                )
            return Practice.submit(e, Work("132"), 0)
                .plan(Origin.STAR, day() + 2)
                .plan(Origin.PERSONAL, day() + 5)
        }
        val one = card(0)
        val other = card(1)
        val oldPin = Pinpoint.from(other)
        runBlocking {
            store.insert(original)
            store.insert(one)
            store.insert(other)
        }
        val preview =
            SourceChanges.preview(store.shelf.value, original.id, 1, "S1", "120", "132", "教师修订")
        val edit = preview.source.edits.last()
        runBlocking {
            store.correct(edit, preview)
            assertTrue(runCatching { store.correct(edit, preview) }.isFailure)
            store.restrict(original.id, true)
            assertTrue(store.shelf.value.items.none { it.accessible })
            assertTrue(Access.exportable(store.shelf.value).isEmpty())
            store.restrict(original.id, false)
        }
        val saved = runBlocking(kotlinx.coroutines.Dispatchers.IO) { store.db.snapshot() }
        // Pausing and restoring the parent must invalidate every previous grant.
        // Content, grades, notes and plans of the unrelated occurrence stay byte-for-byte equal.
        assertEquals(other.copy(privacyEpoch = other.privacyEpoch + 2), saved.entry(other.id))
        assertNull(oldPin.lookup(saved))
        val restored = saved.entry(other.id)!!
        assertEquals(restored, Pinpoint.from(restored).lookup(saved))
        val target = saved.entry(one.id)!!
        assertEquals("132", target.answer)
        assertEquals(Result.BAD, target.attempts.first().original.result)
        assertEquals(Result.OK, target.grade(target.attempts.first()).result)
        assertEquals(one.plans.filterNot { it.origin == Origin.ERROR }, target.plans)
        assertEquals(Corrections.starMessage, target.revisions.last().message)
    }

    private fun drawLine() {
        node(hasContentDescription("手写区域")).performTouchInput {
            swipe(topLeft + androidx.compose.ui.geometry.Offset(45f, 60f), center, 450)
        }
        hit("用这页")
    }

    @Test
    fun handwrittenWorkSurvivesDraftSubmissionAndDeletesWithItsOwner() {
        hit("学习眼")
        hit("文字挖空")
        visible("想遮住的原词")
        hit("提问")
        fill(0, "素描")
        fill(1, "演示如何画出透视线")
        hit("保存并继续学习")
        hit("先自己试试")
        hit("手写推导")
        drawLine()
        visible("随答卷保存的图")
        val x = store.shelf.value.items.first()
        val key = checkNotNull(x.draft).artwork
        assertTrue(key.startsWith("drawing-"))
        hit("稍后继续")
        hit("继续作答")
        visible("随答卷保存的图")
        hit("提交作答")
        visible("留下判断")
        val e = store.shelf.value.entry(x.id)!!
        assertEquals(key, e.attempts.single().submitted.artwork)
        assertEquals(Result.OPEN, e.attempts.single().original.result)
        assertTrue(Access.exportable(store.shelf.value).single { it.id == e.id }.artIds.isEmpty())
        assertTrue(store.db.read(key).isNotEmpty())
        runBlocking { store.delete(e.id) }
        assertTrue(runCatching { store.db.read(key) }.isFailure)
    }

    @Test
    fun multipleCoveredRegionsRemainHiddenUntilReveal() {
        hit("学习眼")
        hit("文字挖空")
        visible("想遮住的原词")
        hit("手写")
        drawLine()
        hit("不用拖动，框选一行")
        node(hasContentDescription("当前选中内容的放大预览"))
        node(hasContentDescription("增大左边")).performClick()
        visible("5.2%")
        hit("取消")
        val art = node(hasContentDescription("材料原页"))
        art.performScrollTo().performTouchInput {
            swipe(center, center + androidx.compose.ui.geometry.Offset(160f, 100f), 450)
        }
        hit("精调选区")
        node(hasContentDescription("增大右边")).performClick()
        hit("使用此选区")
        visible("1 处标记")
        hit("再框一处")
        node(hasContentDescription("材料原页与标记选区")).performScrollTo().performTouchInput {
            swipe(center, center - androidx.compose.ui.geometry.Offset(130f, 90f), 450)
        }
        visible("2 处标记")
        hit("图片遮挡")
        hit("保存并继续学习")
        hit("先自己试试")
        node(hasContentDescription("已遮挡选区的材料"))
        val item = store.shelf.value.items.first()
        assertEquals(1, item.anchor.masks.size)
        assertTrue(item.anchor.box!!.valid())
        hit("看讲解")
        hit("查看")
        node(hasContentDescription("材料原页与标记选区"))
        fill(0, "透视线")
        hit("提交作答")
        visible("看过讲解")
        assertEquals(Aid.EXAMPLE, store.shelf.value.items.first().attempts.single().submitted.help)
    }

    @Test
    fun clozeRewriteDoesNotCreditAnIndependentAnswer() {
        hit("学习眼")
        hit("文字挖空")
        visible("想遮住的原词")
        fill(0, "实验记录")
        fill(1, "发射功率是43 mW。接收端是另一台设备。")
        fill(2, "mW")
        hit("保存并继续学习")
        hit("先自己试试")
        app.onAllNodes(hasText("mW", true)).assertCountEquals(0)
        fill(0, "MW")
        hit("提交作答")
        visible("结果有误")
        val original = store.shelf.value.real.single { it.id !in before }
        assertEquals(1, original.attempts.size)
        hit("遮住原词再写一次")
        visible("当场订正")
        app.onAllNodes(hasText("MW", true)).assertCountEquals(0)
        app.onAllNodes(hasText("mW", true)).assertCountEquals(0)
        fill(0, "m W")
        hit("核对订正")
        visible("仍有差别")
        fill(0, "mW")
        hit("核对订正")
        visible("本次订正相符")
        assertEquals(original, store.shelf.value.entry(original.id))
        hit("回到疑问")
        hit("再次自测")
        visible("我的答案")
        app.onAllNodes(hasText("MW", true)).assertCountEquals(0)
        app.onAllNodes(hasText("mW", true)).assertCountEquals(0)
        fill(0, "mW")
        hit("提交作答")
        visible("结果正确")
        visible("对照上次错误")
        visible("上次写成　MW")
        visible("本次作答　mW")
        visible("原题复测")
        assertEquals(2, store.shelf.value.entry(original.id)!!.attempts.size)
    }

    @Test
    fun linkedClozeDoesNotRevealItsAnswerBeforeAttempt() {
        val parent = Entry(question = "样本分组", source = "本组120人。另组120人。")
        val line = Tutor.lines(parent).first()
        val child =
            Entry(
                kind = Kind.CLOZE,
                question = "本组［　］人。",
                answer = "120",
                source = line.text,
                links = listOf(Evidence.cite(parent, line)),
            )
        runBlocking {
            store.insert(parent)
            store.insert(child)
        }
        app.waitForIdle()
        hit("继续这一步")
        hit("原资料")
        visible("引用与更正内容已折叠")
        app.onAllNodes(hasText("120", true)).assertCountEquals(0)
        hit("先自己试试")
        visible("我的答案")
        app.onAllNodes(hasText("120", true)).assertCountEquals(0)
        fill(0, "132")
        hit("稍后继续")
        hit("展开引用与更正依据")
        visible("本组120人。")
        app.waitUntil(5000) { store.shelf.value.entry(child.id)?.draft?.help == Aid.EXAMPLE }
        hit("继续作答")
        visible("看过讲解")
        hit("提交作答")
        visible("结果有误")
        assertEquals(
            Aid.EXAMPLE,
            store.shelf.value.entry(child.id)!!.attempts.last().submitted.help,
        )
    }

    private fun ratio() {
        hit("更多学习工具")
        hit("试用示例")
        hit("两个 120，该用哪个？")
        hit("先自己试试")
        visible("增长率")
        fill(0, "10%")
    }

    @Test
    fun ambiguousAnswerCanBeSkippedWithoutAddedTasks() {
        ratio()
        hit("提交作答")
        visible("一次可选追问")
        hit("先跳过")
        visible("你跳过了追问")
        val x = store.shelf.value.items.first()
        assertEquals(Probe.SKIP, x.attempts.single().latest.probe)
        assertTrue(x.plans.isEmpty())
        hit("回到疑问")
        hit("换题再试")
        visible("460")
        app.onAllNodes(hasText("10%", true)).assertCountEquals(0)
        hit("提示一步")
        visible("用过提示")
        fill(0, "15%")
        fill(1, "分母来自今年4月")
        hit("提交作答")
        visible("结果正确")
        val again = store.shelf.value.items.first()
        assertEquals(2, again.attempts.size)
        assertEquals(Aid.HINT, again.attempts.last().submitted.help)
        assertEquals(day() + 1, again.due)
    }

    @Test
    fun explicitReasonGoesStraightThrough() {
        ratio()
        fill(1, "今年2月作分母，差值为12")
        hit("提交作答")
        visible("无需追加追问")
        app.onAllNodes(hasText("一次可选追问")).assertCountEquals(0)
        assertEquals("独立完成", Practice.level(store.shelf.value.items.first()))
        hit("动手改一个条件")
        hit("去年改为 100")
        visible("32%")
        visible("10%")
        assertEquals("10%", store.shelf.value.items.first().attempts.single().submitted.response)
    }

    @Test
    fun contradictoryReasonAndNumericCollision() {
        ratio()
        fill(1, "我用去年3月的120")
        hit("提交作答")
        visible("再看比较对象")
        assertEquals(Reason.WRONG, store.shelf.value.items.first().attempts.last().latest.reason)
    }

    @Test
    fun voluntarilyAnswerTheProbe() {
        ratio()
        hit("提交作答")
        visible("一次可选追问")
        app.onAllNodes(hasText("原版 v1")).assertCountEquals(0)
        hit("说说理由")
        fill(0, "不变，比较今年2月和3月")
        hit("提交解释")
        visible("解释与环比一致")
        assertEquals(Reason.CLEAR, store.shelf.value.items.first().attempts.first().latest.reason)
    }

    @Test
    fun historyDistinguishesReprintsAndInterview() {
        hit("更多学习工具")
        hit("试用示例")
        hit("两篇报道，几份证据？")
        hit("先自己试试")
        visible("虚构教学材料")
        listOf("甲1", "乙1", "乙2").forEach { c ->
            val n = node(hasContentDescription("选中 $c"))
            n.performScrollTo().performClick()
        }
        fill(0, "甲1和乙1转述同一封信，乙2是独立采访。")
        fill(1, "我认可有限开放。守门人提到接待了工友。")
        fill(2, "尚不确定是否向所有人开放。需要对外公告。")
        hit("提交作答")
        visible("逐项复看")
        hit("看两份不同立场的例答")
        visible("暂不接受")
        hit("会了")
        app.waitUntil(5000) {
            store.shelf.value.items.first().attempts.last().reflection == Reflection.GOOD
        }
        val result = store.shelf.value.items.first()
        assertEquals(Result.OPEN, result.attempts.first().original.result)
        assertEquals(3, result.attempts.first().submitted.lines.size)
        assertEquals("自评 · 会了", Practice.level(result))
    }

    @Test
    fun erratumWalksAllThreeAndNeedsAuthorConsent() {
        hit("更多学习工具")
        hit("试用示例")
        hit("同一份勘误，三种结果")
        hit("确认教师勘误，查看影响")
        visible("你收藏过这道题")
        visible("1 项计划 · 2 个原因")
        hit("查看乙的记录")
        visible("掌握状态不变")
        assertTrue(store.shelf.value.profile.demoReport.isEmpty())
        hit("以作者身份复核修改")
        hit("作者确认")
        visible("作者已确认修改")
        hit("查看丙的记录")
        visible("未收到本题提醒")
        hit("重置示例")
        hit("重置")
        visible("v1 待更正")
    }

    @Test
    fun offlineClozeCreationRetryAndCorrection() {
        hit("学习眼")
        hit("文字挖空")
        visible("想遮住的原词")
        fill(0, "离线课堂")
        fill(1, "潮汐主要与月球和太阳的引力有关。")
        fill(2, "月球")
        hit("保存并继续学习")
        hit("先自己试试")
        visible("我的答案")
        fill(0, "潮水")
        hit("提交作答")
        visible("结果有误")
        hit("回到疑问")
        hit("再次自测")
        visible("我的答案")
        fill(0, "月球")
        hit("提交作答")
        visible("结果正确")
        hit("加入明天")
        app.waitForIdle()
        app.waitUntil(5000) { store.shelf.value.items.first().due == day() + 1 }
        val q = store.shelf.value.items.first()
        assertEquals(2, q.attempts.size)
        assertFalse(q.question.contains("月球"))
        assertEquals(
            q,
            runBlocking(kotlinx.coroutines.Dispatchers.IO) { store.db.snapshot().entry(q.id) },
        )
    }

    @Test
    fun personalHandoutReturnsToSourceAndUsesASingleHelpRecord() {
        val phrase = "叶片蒸腾速率与空气湿度有关。"
        val shared =
            android.content.Intent(context, MainActivity::class.java).apply {
                action = android.content.Intent.ACTION_SEND
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_TEXT, phrase)
                addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
        app.runOnUiThread { app.activity.startActivity(shared) }
        visible(phrase)
        fill(0, "植物生理学")
        fill(1, "为什么湿度增大时蒸腾减慢？")
        hit("补充参考答案和提示（选填）")
        fill(3, "水蒸气扩散的浓度差减小。")
        fill(4, "比较叶片内外的水蒸气浓度。")
        hit("保存并继续学习")
        hit("查看原文")
        visible(phrase)
        node(hasContentDescription("返回")).performClick()
        hit("先自己试试")
        hit("提示一步")
        visible("比较叶片内外")
        fill(0, "扩散的浓度差减小")
        hit("提交作答")
        visible("留下判断")
        hit("回到疑问")
        hit("准备一道换题")
        fill(0, "温室除湿之后水分散失会更快吗？")
        fill(1, "环境湿度对扩散的影响")
        fill(2, "相同条件下湿度降低使浓度差增大。")
        node(hasContentDescription("我已复核题面和参考")).performScrollTo().performClick()
        hit("关联到这条疑问")
        hit("换题再试")
        visible("温室除湿")
        app.onAllNodes(hasText("浓度差增大", true)).assertCountEquals(0)
        fill(0, "会加快")
        hit("提交作答")
        visible("换题仅供自评")
        val e = store.shelf.value.items.first { it.course == "植物生理学" && it.id !in before }
        assertEquals(phrase, e.source)
        assertEquals(listOf(Aid.HINT, Aid.NONE), e.attempts.map { it.submitted.help })
        assertEquals(1, e.attempts.last().variant)
    }

    @Test
    fun disputedAnswerAndPermissionChangesBlockOldSuggestions() {
        val reply =
            Turn(
                "这句推断待核对",
                Role.COACH,
                attribution = "模型 · 测试数据",
                quotes = listOf(Passage("S1", "叶片材料小节")),
                next = "换个例子，湿度变高呢？",
                reference = "温度不变",
                mode = Teaching.TRANSFER.code,
            )
        val entry =
            Entry(
                    question = "气孔和水分散失有什么关系？",
                    source = "叶片材料小节",
                    chat = listOf(Turn("如何判断水分变化？", Role.STUDENT), reply),
                )
                .plan(Origin.PERSONAL, day() + 1)
        runBlocking {
            store.settings { it.copy(enabled = true) }
            store.insert(entry)
        }
        hit("继续这一步")
        hit("原资料")
        hit("问一问")
        visible("复核后设为换题")
        hit("这条回答存疑")
        fill(1, "检查温度条件")
        hit("加入待核实")
        visible("核对备注 · 检查温度条件")
        app.onAllNodes(hasText("复核后设为换题")).assertCountEquals(0)
        assertEquals(entry.plans, store.shelf.value.entry(entry.id)!!.plans)
        hit("结束核实")
        hit("复核后设为换题")
        visible("换个例子，湿度变高呢？")
        runBlocking { store.edit(entry.id) { it.copy(protected = true) } }
        visible("先核对当前材料")
        app.onAllNodes(hasText("换个例子，湿度变高呢？")).assertCountEquals(0)
        hit("回到疑问")
        app.onAllNodes(hasText("上次问答")).assertCountEquals(0)
        hit("问一问")
        visible("部分问答及引用已隐藏")
        app.onAllNodes(hasText("这句推断待核对")).assertCountEquals(0)
        app.onAllNodes(hasText("检查温度条件", true)).assertCountEquals(0)
        hit("获取本机引导")
        visible("本机学习引导")
        app.onAllNodes(hasText("如何判断水分变化？")).assertCountEquals(0)
        assertEquals(entry.plans, store.shelf.value.entry(entry.id)!!.plans)
    }

    @Test
    fun historyReviewAndCardRespectDisconnection() {
        val reply =
            Turn(
                "这条推论有待核查",
                Role.COACH,
                attribution = "网关规则换题",
                viaGateway = true,
                pendingReview = true,
                reviewNote = "核验基数",
                next = "问答卡正面来自模型",
                reference = "问答卡背面的参考",
                mode = Teaching.CARD.code,
            )
        val entry =
            Entry(
                    question = "怎么比较两个月的增幅？",
                    source = "按上个月的数值作分母。",
                    chat = listOf(Turn("为什么用上月？", Role.STUDENT), reply),
                )
                .plan(Origin.PERSONAL, day() + 1)
        runBlocking {
            store.settings { it.copy(enabled = true) }
            store.insert(entry)
        }
        hit("复习计划")
        visible("问答待核实")
        hit("回答存疑，原有安排不变")
        visible("核对备注 · 核验基数")
        app.onAllNodes(hasText("复核并制卡")).assertCountEquals(0)
        hit("结束核实")
        hit("复核并制卡")
        visible("问答卡背面的参考")
        runBlocking { store.settings { it.copy(enabled = false, token = "", gateway = "") } }
        visible("暂时不能采用")
        app.onAllNodes(hasText("问答卡正面来自模型")).assertCountEquals(0)
        app.onAllNodes(hasText("保存并加入明天")).assertCountEquals(0)
        hit("回到疑问")
        app.onAllNodes(hasText("上次问答")).assertCountEquals(0)
        assertEquals(entry.plans, store.shelf.value.entry(entry.id)!!.plans)
        assertEquals(1, store.shelf.value.items.count { it.id !in before })
    }

    @Test
    fun localTutorAndNoUnconsentedModel() {
        hit("更多学习工具")
        hit("试用示例")
        hit("两个 120，该用哪个？")
        hit("问一问")
        hit("对照原文")
        hit("获取本机引导")
        visible("本机原文检索")
        val e = store.shelf.value.items.first()
        assertTrue(e.chat.last().text.contains("S"))
        assertFalse(store.shelf.value.profile.enabled)
        assertEquals(Aid.EXAMPLE, e.draft?.help)
    }
}
