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
class SemesterFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ctx
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val store
        get() = Store.get(ctx)

    private val w
        get() = store.shelf.value.workbook

    private lateinit var vm: StudyModel
    private var prepared = false

    private fun until(fn: () -> Boolean) = app.waitUntil(15000, fn)

    private fun db() = runBlocking(Dispatchers.IO) { store.db.snapshot().workbook }

    @Before
    fun start() {
        Assume.assumeTrue(
            "Synthetic emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        until { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue("Keep existing workbook", w == Workbook())
        prepared = true
    }

    @After
    fun cleanup() {
        if (!prepared) return
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        runBlocking { store.workbook { Workbook() } }
        assertEquals(Workbook(), db())
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description + " at " + vm.route.place, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun see(s: String) = node(hasText(s, true))

    private fun hit(s: String, part: Boolean = false) {
        val n = node(hasText(s, part) and hasClickAction())
        runCatching { n.performScrollTo() }
        n.assertIsEnabled().assertIsDisplayed().performClick()
        app.waitForIdle()
    }

    private fun field(label: String, value: String) {
        val n = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        n.assertIsDisplayed().performTextReplacement(value)
        app.waitForIdle()
    }

    private fun go(place: Place, id: String = "", opt: String = "") {
        app.runOnIdle { vm.go(place, id, opt) }
        app.waitForIdle()
    }

    @Test
    fun publishedAmbiguityRetainsTheOriginalAndSavesRetrySeparately() {
        val answer =
            CourseResult(
                "t:12.3",
                2,
                "包含全部点，也包含 1。",
                false,
                "12.3",
                "no",
                "交卷前，为 Σₙ₌₁^∞ xⁿ/n 选择包含全部收敛点的区间。",
                1,
                "[−1,1]",
                "[−1,1)",
                "半径 1，左端条件收敛，右端发散。左边用方括号，右边用圆括号。",
                "右端是调和级数，需要去掉 1。",
            )
        val sheet =
            CourseSheet(
                at = now() - 86400000L,
                course = "calculus",
                version = "2026.12.21.1",
                lesson = "12.3",
                name = "幂级数 · 旧版练习",
                form = "one",
                results = listOf(answer),
            )
        val note =
            LessonMemo(
                course = sheet.course,
                version = sheet.version,
                lesson = sheet.lesson,
                body = "注意两个端点",
                star = true,
            )
        val manual =
            CourseDate(
                course = sheet.course,
                version = sheet.version,
                lesson = sheet.lesson,
                due = "2027-01-07",
                paused = true,
            )
        val old = Workbook(sheets = listOf(sheet), notes = listOf(note), dates = listOf(manual))
        runBlocking { store.workbook { old } }
        go(Place.WORKBOOK, sheet.course)
        see("错题 0")
        see("核实 1")
        hit("幂级数 · 旧版练习", true)
        see("旧题有歧义 · 暂不计分")
        see("包含全部点，也包含 1。")
        val initial = db()
        assertEquals(old, initial)
        assertTrue(initial.follow().single().paused)
        assertEquals(0, initial.grading(sheet).max)
        assertTrue(initial.courseProofs().isEmpty())
        hit("查看当时的反馈与参考")
        see("需要去掉 1")
        hit("收起当时的反馈与参考")
        hit("用修订题重答")
        until { vm.route.place == Place.SITTING }
        see("以下哪个区间恰好是")
        hit("[−1,1)")
        hit("提交并看依据")
        until { vm.route.place == Place.MARKED && w.sheets.size == 2 }
        see("选择正确")
        val after = db()
        assertEquals(sheet, after.sheets.last())
        assertEquals(listOf(note), after.notes)
        assertEquals(listOf(manual), after.dates)
        val newSheet = after.sheets.first()
        assertNotEquals(sheet.id, newSheet.id)
        assertNotEquals(answer.question, newSheet.results.single().question)
        assertEquals(1, after.grading(newSheet).score)
        assertEquals(1, after.courseProofs().single().quiz!!.correct)
        go(Place.MARKED, sheet.id)
        see("旧题有歧义 · 暂不计分")
        see("选择包含全部收敛点的区间")
    }

    @Test
    fun largeOriginalAnswersReopenRollbackAndDelete() {
        val answer = "甲乙丙丁".repeat(2450)
        val draft =
            CourseDraft(
                course = "writing",
                lesson = "1.1",
                name = "论文材料分项答题",
                version = "device-check",
                form = "综合",
                items =
                    (0 until 62).map {
                        ChosenItem("q:" + it, -1, answer + it)
                    },
            )
        val raw = codec.encodeToString(draft).encodeToByteArray().size
        assertTrue(raw > 1500000)
        val storeId = "content/wb-drafts/" + draft.id
        runBlocking { store.workbook { it.saveDraft(draft) } }
        assertEquals(draft, db().drafts.single())
        val short = draft.copy(items = draft.items.take(1))
        runBlocking(Dispatchers.IO) {
            assertTrue(
                runCatching {
                    store.db.transaction {
                        store.db.put(w.saveDraft(short), w)
                        error("Rollback an interrupted multi-part transaction")
                    }
                }
                    .isFailure,
            )
        }
        assertEquals(draft, db().drafts.single())
        runBlocking { store.workbook { it.saveDraft(short) } }
        assertEquals(short, db().drafts.single())
        assertTrue(runCatching { store.db.read(storeId) }.isFailure)
        runBlocking { store.workbook { it.saveDraft(draft) } }
        runBlocking { store.workbook { Workbook() } }
        assertTrue(db().drafts.isEmpty())
        assertTrue(runCatching { store.db.read(storeId) }.isFailure)
    }

    @Test
    fun changedReadingAndMisgradedOptionAreSeparate() {
        val info = vm.semesters.single { it.id == "calculus" }
        val c = ctx.assets.open("curriculum/calculus.json").use { info.read(it.readBytes()) }
        val t = c.bank().getValue("t:1.1").task
        val chosen = t.options!![t.correct!!]
        val item =
            CourseResult(
                "t:1.1",
                0,
                "开方需非负。",
                true,
                "1.1",
                "no",
                t.question,
                t.points,
                chosen,
                "x<3",
                "旧稿忽略零。",
                "旧稿误判。",
            )
        val s =
            CourseSheet(
                course = c.id,
                version = "test-previous",
                lesson = "1.1",
                name = "旧稿核对",
                form = "one",
                results = listOf(item),
            )
        val seen =
            CourseVisit(
                course = c.id,
                version = s.version,
                lesson = "1.2",
                opened = mapOf("concept" to "旧版释义", "trap" to c.lessons[1].trap),
            )
        val untouched = seen.copy(id = uid(), course = "physics")
        val prior = Workbook(sheets = listOf(s), visits = listOf(seen, untouched))
        assertEquals(2, c.changes(prior).size)
        assertTrue(c.changes(prior.marked(s, item, "hold")).none { it.restore })
        assertTrue(
            c.changes(
                    prior.copy(
                        sheets = listOf(s.copy(results = listOf(item.copy(question = "另一题")))),
                    ),
                )
                .none { it.restore },
        )
        runBlocking { store.workbook { prior } }
        go(Place.SEMESTER, c.id)
        hit("新版与你有关的变化", true)
        see("旧版释义")
        see("旧稿忽略零")
        hit("确认恢复计分")
        until { w.sheets.single().results.single().status == "yes" }
        val after = db()
        assertEquals(1, after.grading(after.sheets.single()).score)
        assertEquals(item.answer, after.sheets.single().results.single().answer)
        assertTrue(after.sheets.single().results.single().help)
        assertEquals("上次借助了帮助", after.follow().single().reason)
        assertTrue(runCatching { after.correct(c, s, item) }.isFailure)
        hit("撤销这次更正")
        until { w.sheets.single().results.single() == item }
        assertEquals(prior, db())
    }

    @Test
    fun everyAssetVerifiesAndEveryTaskResolves() {
        assertTrue(vm.semesters.any { it.id == "calculus" })
        for (info in vm.semesters) {
            val course =
                ctx.assets.open("curriculum/" + info.id + ".json").use { info.read(it.readBytes()) }
            assertEquals(info.size, course.lessons.size)
            assertEquals(info.training + info.examItems, course.bank().size)
            val lessons = course.lessons.map { it.id }.toSet()
            assertTrue(info.id, course.bank().values.all { it.lesson in lessons })
        }
    }

    @Test
    fun sectionWithAnElectivePartIsSearchableWithoutDroppingTheRest() {
        app.runOnIdle { vm.home(Place.COURSES) }
        field("搜课程、教材、章节或笔记", "高数一致连续性")
        see("选读 · 一致连续性")
        hit("闭区间上连续函数的性质")
        see("节内选读 · 一致连续性")
        until { w.visits.any { it.course == "calculus" && it.lesson == "1.10" } }
    }

    @Test
    fun fromSearchViaWrongEndpointToIndependentTransfer() {
        app.runOnIdle { vm.home(Place.COURSES) }
        field("搜课程、教材、章节或笔记", "高数幂级数")
        hit("幂级数")
        see("两个没有核对的端点")
        hit("例题推演")
        hit("收藏本节")
        until { w.notes.singleOrNull()?.star == true }
        field("写下条件或还没想明白的地方", "区间两端分开代入")
        until { w.notes.singleOrNull()?.body == "区间两端分开代入" }
        assertEquals(w.notes, db().notes)
        assertEquals("example", db().visits.first().section)
        hit("推演 · 第 1 步")
        val choices = listOf("R=1", "两端都收敛", "这 n 项的和至少为 1/2", "条件收敛", "[−1,1)", "[−1,1]，两端均绝对收敛")
        choices.forEachIndexed { i, label ->
            until { vm.route.place == Place.SITTING && w.drafts.isNotEmpty() }
            hit(label)
            if (i == 4) hit("给我一个提示")
            hit("提交并看依据")
            until { w.sheets.size == i + 1 && vm.route.place == Place.MARKED }
            val r = w.sheets.first().results.single()
            assertEquals("item " + i, if (i == 1) "no" else "yes", r.status)
            assertEquals(i == 4, r.help)
            if (i == 1) see("半径算对了，但端点还没核对")
            if (i == 4) hit("换个情境试试") else if (i < 4) hit("接着推演")
        }
        assertEquals(6, db().sheets.size)
        val independent = db().sheets.first()
        assertEquals("v:12.3", independent.results.single().key)
        assertEquals("s:12.3:1", db().follow().single().r.key)
        see("本题独立答对 · 同节还有 1 题待巩固")
        hit("参考有疑问或想撤销计分")
        hit("待核实")
        until { w.grading(w.sheets.first()).held == 1 }
        hit("撤销计分")
        until { w.ratings.firstOrNull()?.rating == "exclude" }
        assertEquals("s:12.3:1", db().follow().single().r.key)
        hit("恢复原判")
        until { w.grading(w.sheets.first()).held == 0 }
        assertEquals("s:12.3:1", db().follow().single().r.key)
        assertEquals(6, db().sheets.size)
        hit("本题独立答对 · 同节还有 1 题待巩固")
        hit("重做这题 · 推演 · 第 2 步")
        until {
            vm.route.place == Place.SITTING &&
                w.drafts.firstOrNull()?.items?.singleOrNull()?.key == "s:12.3:1"
        }
        hit("左收敛，右发散")
        hit("提交并看依据")
        until { vm.route.place == Place.MARKED && w.sheets.size == 7 }
        val saved = db()
        assertEquals("yes", saved.sheets.first().results.single().status)
        assertEquals(independent, saved.follow().single().sheet)
        assertTrue(saved.follow().single().pending.isEmpty())
    }

    @Test
    fun campusOutlineAndExistingWorkStayInTheirOwnClass() {
        go(Place.SEMESTER, "calculus", "1.8")
        hit("收藏本节")
        until { w.notes.singleOrNull()?.star == true }
        val note = "旧版第三讲宜检查左右极限"
        field("写下条件或还没想明白的地方", note)
        until { w.notes.singleOrNull()?.body == note }
        go(Place.SEMESTER, "calculus")
        hit("我的班级范围", true)
        field("教学班", "甲班")
        field("学期", "2026 秋")
        field("本校课程名", "工程基础甲")
        hit("学校、专业与教材")
        field("学校", "北校区")
        field("本班用书与版次", "同济八版 · 班内校订")
        field(
            "班级通知或教学大纲",
            "12 月 8 日\n第 3 讲：1.8、5.2、系内增补例题\n第 4 讲：5.2、12.3\n考试时间：2026年12月30日\n考试范围：1.8、5.2。",
        )
        field("依据与日期", "教师通知 12 月 18 日，校内练习样本")
        hit("从通知找课次")
        hit("采用以上课次")
        see("匹配 3 节 · 待核 1 项")
        hit("保存本班范围")
        until { w.joins.size == 1 }
        val first = db().joins.single()
        assertEquals("同济八版 · 班内校订", first.edition)
        see("本班已匹配 3 节")
        hit("下周考什么？核对本班通知")
        see("第 5 行　考试范围")
        field("对照我的复习笔记（选填节号）", "1.8、5.2、12.3")
        see("仅笔记多列，通知未列　12.3")
        hit("收起考试通知")
        go(Place.ASSESS, "calculus")
        hit("用练习组卷")
        see("只从本班匹配的 3 节中选题")
        see("无入卷记录 6 题")
        hit("开始作答 · 6 题")
        until { w.drafts.size == 1 && vm.route.place == Place.SITTING }
        val original = db().drafts.single()
        assertEquals("class:" + first.id, original.form)
        assertTrue(original.name.contains("甲班"))
        hit("保存退出")
        until { vm.route.place == Place.WORKBOOK }
        go(Place.SEMESTER, "calculus")
        hit(first.classTitle())
        hit("另存新学期")
        field("教学班", "乙班")
        field("学期", "2027 春")
        hit("学校、专业与教材")
        field("本班用书与版次", "校订第二版")
        field("班级通知或教学大纲", "第3讲：5.2")
        field("按课次对照", "重排：5.2")
        hit("保存本班范围")
        until { w.joins.size == 2 }
        val second = requireNotNull(db().joinFor("calculus"))
        assertNotEquals(first.id, second.id)
        assertEquals("校订第二版", second.edition)
        see("本班已匹配 1 节")
        hit("下周考什么？核对本班通知")
        see("目前无法确认下周考什么")
        app.onAllNodes(hasText("2026年12月30日", true)).assertCountEquals(0)
        go(Place.ASSESS, "calculus")
        hit("用练习组卷")
        see("只从本班匹配的 1 节中选题")
        see("无入卷记录 0 题")
        hit("开始作答 · 2 题")
        until { w.drafts.size == 2 && vm.route.place == Place.SITTING }
        val next = db().drafts.single { it.form == "class:" + second.id }
        assertTrue(next.items.all { it.key.endsWith(":5.2") })
        assertTrue(next.items.all { it.key in original.items.map { v -> v.key } })
        hit("保存退出")
        until { vm.route.place == Place.WORKBOOK }
        go(Place.SEMESTER, "calculus")
        hit(second.classTitle())
        hit("切换教学班 · 2")
        hit(first.classTitle())
        hit("保存本班范围")
        until { w.joinFor("calculus")?.id == first.id }
        assertEquals(2, db().drafts.size)
        assertEquals(note, db().notes.single().body)
        assertTrue(db().notes.single().star)
        go(Place.ASSESS, "calculus")
        hit("用练习组卷")
        hit("继续未交卷")
        until { vm.route.id == original.id }
    }

    @Test
    fun sameTermEnglishTracksPreserveSeventhUnitAndPriorExposure() {
        val info = vm.semesters.single { it.id == "english" }
        val bank =
            ctx.assets.open("curriculum/english.json").use { info.read(it.readBytes()).bank() }
        for ((track, units) in listOf("A" to (1..7).toList(), "B" to listOf(1, 2, 3, 4, 5, 7))) {
            go(Place.SEMESTER, "english")
            if (track == "A") hit("我的班级范围", true)
            else {
                hit(db().joins.single().classTitle())
                hit("另存新学期")
            }
            field("教学班", "$track 班")
            field("学期", "2026 秋")
            field("本校课程名", "大学英语综合英语")
            field("按课次对照", units.joinToString("\n") { "单元 $it：第${it}章" })
            field("依据与日期", "杉达第一学期 $track 班教学主线，个人换算")
            hit("保存本班范围")
            until { w.joins.size == if (track == "A") 1 else 2 }
            val count = units.size * 3
            see("本班已匹配 $count 节")
            val selected = requireNotNull(db().joinFor("english"))
            go(Place.ASSESS, "english")
            hit("用练习组卷")
            see("只从本班匹配的 $count 节中选题")
            hit("至多 40 题")
            if (track == "A") see("无入卷记录 40 题")
            hit("开始作答 · 40 题")
            until { vm.route.place == Place.SITTING && w.drafts.size == w.joins.size }
            val items = db().drafts.single { it.form == "class:" + selected.id }.items
            assertEquals(40, items.size)
            assertEquals(
                units.toSet(),
                items.map { bank.getValue(it.key).lesson.substringBefore(".").toInt() }.toSet(),
            )
            hit("保存退出")
            until { vm.route.place == Place.WORKBOOK }
        }
        val drafts = db().drafts
        val shared =
            drafts
                .first()
                .items
                .map { it.key }
                .toSet()
                .intersect(drafts.last().items.map { it.key }.toSet())
        assertTrue(shared.size >= 31)
    }

    @Test
    fun realTimedPaperRestoresPositionAndOriginalAnswer() {
        go(Place.ASSESS, "calculus")
        hit("下册期末 B 卷")
        hit("开始作答", true)
        until { w.drafts.size == 1 }
        val d = w.drafts.single()
        val input = node(hasSetTextAction())
        input.performScrollTo().performTextReplacement("先核对方向。")
        until { w.drafts.first().items.first().answer == "先核对方向。" }
        hit("下一题")
        hit("保存退出")
        until { vm.route.place == Place.WORKBOOK }
        assertEquals(1, db().drafts.first().index)
        hit("继续未交卷", true)
        hit("上一题")
        see("先核对方向。")
        assertTrue(w.drafts.size == 1)
        repeat(d.items.size - 1) { hit("下一题") }
        hit("交卷")
        hit("确认交卷")
        until { w.sheets.size == 1 }
        val sheet = db().sheets.single()
        assertEquals(d.id, sheet.id)
        assertEquals("先核对方向。", sheet.results.first().answer)
        assertEquals(100, sheet.results.sumOf { it.points })
        assertTrue(db().drafts.isEmpty())
    }

    @Test
    fun scopedLectureHelpAndHandoff() {
        fun openTrial(section: String): CourseDraft {
            go(Place.TRIAL, "calculus", section)
            hit("独立试一题")
            until { vm.route.place == Place.SITTING && w.drafts.any { it.id == vm.route.id } }
            val draft = w.drafts.single { it.id == vm.route.id }
            hit("保存退出")
            until { vm.route.place == Place.WORKBOOK }
            return draft
        }
        val transfer = openTrial("1.1")
        val training = openTrial("1.1")
        val control = openTrial("1.2")
        assertEquals("t:1.1", training.items.single().key)
        assertEquals("v:1.1", transfer.items.single().key)
        val untouched = db().drafts
        go(Place.SEMESTER, "calculus")
        assertEquals(untouched, db().drafts)
        go(Place.SEMESTER, "calculus", "1.1")
        hit("例题推演")
        until { w.visits.any { it.lesson == "1.1" && it.section == "example" } }
        assertEquals(untouched, db().drafts)
        go(Place.SITTING, training.id)
        see("作答期间读过本节")
        hit("这题没参考")
        until { w.drafts.find { it.id == training.id }?.items?.single()?.support?.use == "no" }
        hit("给我一个提示")
        see("已用帮助")
        hit("x≤3")
        hit("提交并看依据")
        until { vm.route.place == Place.MARKED && w.sheets.size == 1 }
        val helped = db().sheets.single().results.single()
        assertTrue(helped.help)
        assertEquals(listOf("hint"), helped.support?.sources)
        assertFalse(helped.independentByReport())
        assertEquals(untouched.filterNot { it.id == training.id }, db().drafts)
        go(Place.SITTING, transfer.id)
        see("作答期间读过本节")
        hit("这题没参考")
        hit("1−√y")
        hit("提交并看依据")
        until { vm.route.place == Place.MARKED && w.sheets.size == 2 }
        val other = db().sheets.single { it.id == transfer.id }.results.single()
        assertFalse(other.help)
        assertTrue(other.independentByReport())
        assertEquals("yes", other.status)
        go(Place.SITTING, control.id)
        see("给我一个提示")
        app.onAllNodesWithText("这题没参考").assertCountEquals(0)
        assertEquals(untouched.single { it.id == control.id }, db().drafts.single())
    }
}
