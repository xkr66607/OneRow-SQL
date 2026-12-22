package cn.shiwen.study

import android.os.Build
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
class DegreeScopeFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val store
        get() = Store.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val rows
        get() = store.shelf.value.degrees

    private lateinit var vm: StudyModel
    private var fresh = false

    private fun until(fn: () -> Boolean) = app.waitUntil(15000, fn)

    private val school = "浮岚学院"
    private val required = "#2025 级地理信息\n限选,7.25,培养方案第9页"
    private val credits = "#跨专业申请底稿\nP0,地形基础,3,限选,已确认,成绩单第2页,G0\nP0,地形基础重修,3,限选,已确认,复核表第2页,G0"
    private val offered =
        listOf(
                "J01,地理测绘,2.25,限选,吕,周一08:00-09:40单[1-16;停3/7]+周日10:00-11:00[3],南院,-,外业,录取表第2页,已录取,测距,甲班 A210",
                "J01,地理测绘,2.25,限选,吕,周一08:00-09:40单[1-16;停3/7]+周日10:00-11:00[3],南院,-,外业,开课表第1页,可选,测距,乙班 B201",
                "WR,调研方法,2,限选,林,周一09:00-11:00[3],南院,-,汇报,开课表第3页,可选,调研,丙班 C300",
                "WR,调研方法,2,限选,林,周一09:00-11:00[5],南院,-,汇报,开课表第4页,可选,调研,丁班 D101",
                "Z1,遥感影像,1.5,限选,程,周日10:20-10:50[3],南院,-,测验,开课表第5页,可选,识图,戊班 A111",
                "RS,地图软件,3,限选,赵,周四11:00-12:00[6-9],南院,G0,机考,开课表第6页,可选,栅格,庚班 B312",
                "DS,田野调查,3,限选,宫,周六08:00-11:00[8],南院,-,实地,开课表第7页,可选,访谈,己班 A101",
            )
            .joinToString("\n")

    @Before
    fun prepare() {
        Assume.assumeTrue(
            "Synthetic emulator only",
            Build.PRODUCT.contains("sdk") || Build.MODEL.contains("sdk"),
        )
        until { store.ready.value }
        app.runOnIdle { vm = ViewModelProvider(app.activity)[StudyModel::class.java] }
        until { vm.contentReady }
        Assume.assumeTrue(
            "Preserve existing records",
            projectOwner(vm) == "device" && rows.isEmpty(),
        )
        fresh = true
    }

    @After
    fun clean() {
        if (!fresh) return
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        runBlocking {
            store.degree { all ->
                all.filterNot {
                    it.school == school && it.rules == required && it.offers == offered
                }
            }
        }
    }

    private fun node(m: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + m.description + " at " + vm.route.place, t)
        }
        return app.onAllNodes(m).onFirst()
    }

    private fun see(s: String) = node(hasText(s, substring = true))

    private fun hit(s: String) {
        val n = node(hasText(s) and hasClickAction())
        app.tapVisible(n, s)
    }

    // A newly opened editor can be remeasured once its window insets settle.
    // Scroll after that layout, then verify the target is actually visible.
    private fun reveal(item: SemanticsNodeInteraction): SemanticsNodeInteraction {
        app.waitForIdle()
        item.performScrollTo()
        app.waitForIdle()
        if (!item.isDisplayed()) {
            app.mainClock.advanceTimeByFrame()
            item.performScrollTo()
            app.waitForIdle()
        }
        until { item.isDisplayed() }
        return item.assertIsDisplayed().assertIsEnabled()
    }

    private fun field(label: String, v: String) {
        val n = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        n.performTextReplacement(v)
        app.waitForIdle()
    }

    @Test
    fun directoryMatchesOnlyAfterConfirmation() {
        app.runOnIdle { vm.go(Place.DEGREE) }
        hit("添加个人方案")
        field("学校", "北大")
        hit("查院校目录")
        see("共收录 3196 条")
        hit("核对 北京大学 4111010001")
        see("可能的简称")
        hit("收起目录")
        node(hasSetTextAction() and hasText("北大"))
        hit("查院校目录")
        hit("核对 北京大学 4111010001")
        node(hasContentDescription("我确认是同一学校，保留原名为别称")).performScrollTo().performClick()
        hit("确认使用这个校名")
        node(hasSetTextAction() and hasText("北京大学"))
        node(hasSetTextAction() and hasText("北大"))
        hit("查院校目录")
        see("共收录 3196 条")
        val search = app.onAllNodes(hasSetTextAction() and hasText("北京大学"))[1]
        search.performScrollTo().performTextReplacement("清华大学")
        hit("核对 清华大学 4111010003")
        see("换校会清空原别称")
        hit("确认使用这个校名")
        node(hasSetTextAction() and hasText("清华大学"))
        app.onNode(hasSetTextAction() and hasText("北大")).assertDoesNotExist()
        hit("查专业目录")
        field("搜索专业名或专业代码", "临床医学")
        see("核对 临床医学 1002")
        see("核对 临床医学 1051")
        hit("筛选层次 · 全部层次")
        hit("研究生 · 专业学位（硕博）")
        hit("核对 临床医学 1051")
        app.onNode(hasText("核对 临床医学 1002")).assertDoesNotExist()
        hit("收起目录")
        hit("查专业目录")
        field("搜索专业名或专业代码", "0651")
        see("原 0651 文物与博物馆 → 0651 博物馆")
        see("原 0651 文物与博物馆 → 1451 文物")
        hit("核对 文物 1451")
        see("不能据此互认学分")
        hit("收起目录")
        hit("查专业目录")
        field("搜索专业名或专业代码", "083201tk")
        hit("核对 未来机器人 140001TK")
        see("原代码 083201TK")
        hit("确认使用这个专业")
        node(hasSetTextAction() and hasText("未来机器人（140001TK · 普通本科）"))
        hit("取消")
        hit("放弃修改")
        see("添加个人方案")
        assertTrue(rows.isEmpty())
    }

    @Test
    fun secondPageRequiresFreshOriginalAndMatchingBytes() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        fun transcript(credit: Int): ByteArray {
            val doc = android.graphics.pdf.PdfDocument()
            val output = java.io.ByteArrayOutputStream()
            try {
                for (i in 1..2) {
                    val page =
                        doc.startPage(
                            android.graphics.pdf.PdfDocument.PageInfo.Builder(320, 470, i).create(),
                        )
                    page.canvas.drawText(
                        if (i == 1) "Cover sheet" else "P0 credits $credit",
                        20f,
                        35f,
                        android.graphics.Paint(),
                    )
                    doc.finishPage(page)
                }
                doc.writeTo(output)
            } finally {
                doc.close()
            }
            return output.toByteArray()
        }
        val original = transcript(3)
        val page = degreeOriginal(ctx, original, 2, null)
        assertEquals(2, page.page.number)
        assertEquals(2, page.page.total)
        page.page.bitmap.recycle()
        val saved = DegreeProof("earned", 2, 2, page.version)
        assertThrows(IllegalArgumentException::class.java) {
            degreeOriginal(ctx, original, 3, null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            degreeOriginal(ctx, transcript(2), 2, saved)
        }
        assertThrows(IllegalArgumentException::class.java) {
            degreeOriginal(ctx, original, 1, saved)
        }
        val same = degreeOriginal(ctx, original, 2, saved)
        assertEquals(saved.version, same.version)
        same.page.bitmap.recycle()
    }

    @Test
    fun sectionsMakeupAndRecognisedTransfer() {
        app.runOnIdle { vm.go(Place.DEGREE) }
        hit("添加个人方案")
        field("学校", school)
        field("入学届别", "2025")
        field("专业与方向", "地理信息")
        field("校区", "南院")
        field("目标学期", "2027 秋")
        field("培养要求数据", required)
        hit("已修成绩")
        field("已修成绩数据", credits)
        hit("学期开课")
        field("学期开课数据", offered)
        hit("保存个人方案")
        until { rows.size == 1 }
        see("限选 · 3 / 7.25")
        hit("核对要求第 2 行")
        see("限选,7.25,培养方案第9页")
        hit("核对成绩第 2 行")
        see("P0,地形基础,3,限选,已确认,成绩单第2页,G0")
        hit("打开成绩第 2 行 PDF 核对")
        see("选择本机 PDF 核对")
        node(hasSetTextAction() and hasText("2"))
        hit("关闭")
        assertTrue(rows.single().pdf.isEmpty())
        hit("选课推演")
        see("按本人录取记录占用 1 门")
        see("同课不同班 · 吕 甲班 A210")
        app.onNode(hasText("固定地理测绘 吕 甲班 A210")).assertDoesNotExist()
        hit("核对开课第 5 行")
        see("Z1,遥感影像,1.5")
        hit("固定调研方法 林 丙班 C300")
        until { rows.single().locked.size == 1 }
        see("时间冲突 · 地理测绘 吕 甲班 A210")
        hit("试排组合")
        see("新建议 0 门")
        hit("收起建议")
        val initial = rows.single()
        hit("另一届或方向")
        field("专业与方向", "空间设计")
        field("目标学期", "2028 春")
        field("培养要求数据", required)
        hit("转专业 · 带入待核成绩")
        see("转专业,成绩单第2页")
        hit("学期开课")
        field("学期开课数据", offered)
        hit("保存个人方案")
        until { rows.size == 2 && vm.route.id == rows.first().id }
        hit("学分核对")
        see("限选 · 0 / 7.25")
        see("只看待校方确认 2 条")
        hit("选课推演")
        see("先修待确认 G0")
        hit("固定调研方法 林 丙班 C300")
        until { rows.first().locked.size == 1 }
        hit("试排组合")
        see("新建议 1 门")
        hit("存为拟选组合")
        until { rows.first().locked.size == 2 }
        val transfer = rows.first()
        assertEquals(initial.carryGrades(), transfer.earned)
        assertEquals(
            listOf("WR", "DS"),
            transfer.audit().offers.filter { it.id in transfer.locked }.map { it.code },
        )
        hit("修正本方案")
        // Verify the selected page and the existing text before editing this populated field.
        val grades = node(hasText("已修成绩") and hasClickAction())
        see("修改学校与学期")
        app.tapVisible(grades, "已修成绩")
        grades.assertIsSelected()
        val prior = node(hasSetTextAction() and hasText(transfer.earned))
        reveal(prior)
            .performTextReplacement(
                transfer.earned.replace("转专业,成绩单第2页", "已确认,院系认定书4页,G0"),
            )
        app.waitForIdle()
        see("已确认,院系认定书4页,G0")
        hit("保存个人方案")
        until { rows.first().earned.contains("认定书4页") }
        hit("学分核对")
        see("限选 · 3 / 7.25")
        see("只看待校方确认 1 条")
        assertEquals(initial, rows.single { it.id == initial.id })
        assertEquals(transfer.locked, rows.first().locked)
        assertTrue("G0" in rows.first().audit().passed)
    }
}
