package cn.shiwen.study

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ProjectCourseFlows {
    @get:Rule val app = createAndroidComposeRule<MainActivity>()
    private val ctx
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private val store
        get() = Store.get(ctx)

    private val guest
        get() = ProjectArchive(store.db, "device")

    private lateinit var vm: StudyModel
    private var fresh = false

    private fun until(fn: () -> Boolean) = app.waitUntil(15000, fn)

    private fun book() = runBlocking { guest.read() }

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
            "Preserve any existing projects",
            projectOwner(vm) == "device" && book().entries.isEmpty(),
        )
        fresh = true
    }

    @After
    fun clean() {
        if (!fresh) return
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        val state = book()
        if (state.entries.isNotEmpty()) runBlocking { guest.update(state, emptyMap()) { true } }
        assertTrue(book().entries.isEmpty())
    }

    private fun node(match: SemanticsMatcher): SemanticsNodeInteraction {
        try {
            until { app.onAllNodes(match).fetchSemanticsNodes().isNotEmpty() }
        } catch (t: Throwable) {
            throw AssertionError("Not found: " + match.description + " at " + vm.route.place, t)
        }
        return app.onAllNodes(match).onFirst()
    }

    private fun open() {
        app.runOnIdle { vm.go(Place.PATHS, "works") }
        app.waitForIdle()
    }

    private fun see(s: String) = node(hasText(s, true))

    private fun hit(s: String) {
        val n = node(hasText(s) and hasClickAction())
        app.tapVisible(n, s)
    }

    private fun field(label: String, v: String) {
        val n = node(hasSetTextAction() and (hasText(label) or hasAnyDescendant(hasText(label))))
        if (!n.isDisplayed()) n.performScrollTo()
        n.assertIsDisplayed().performTextReplacement(v)
        app.waitForIdle()
    }

    private fun verifyLocalOnly(work: ProjectHandin) {
        val persisted = runBlocking { store.db.snapshot() }
        val blocked = listOfNotNull(work.note, work.source?.raw) + work.previews
        val archive = portableRows(persisted).rows
        val proofs = Portfolio.sources(persisted)
        val candidates =
            persisted.real.map { it.question } + proofs.map { it.toString() } + archive.values
        assertFalse(candidates.any { v -> blocked.any { it.isNotBlank() && v.contains(it) } })
        assertFalse(archive.keys.any { it.startsWith("private-projects/") })
        hit("另存含材料的作品包")
        see(if (work.source != null) "交卷原表全文（包含未计入的行）" else "交卷照片缩略图")
        hit("取消")
    }

    @Test
    fun privateSheetRunsReopensComparesAndDeletes() {
        open()
        field("一句话学习目标", "我是会计学生每天一小时学 Python")
        hit("现在开课 · Python 费用月报")
        field(
            "粘贴或修改表格",
            "项目,金额,日期,方向\n纸张,15.35,2024/2/29,支出\n纸张,2.30,2024/2/29,退款\n餐饮,8,2024/3/1,支出",
        )
        hit("读取表格")
        hit("改成整数分相加")
        see("得到 17.65 元")
        field("Python 筛选条件", "r['category'] == '纸张'")
        field("预测合计（元）", "13.05")
        hit("保存编程草稿")
        see("本节条件、预测和说明已保存在本机")
        assertTrue(book().entries.getValue(ProjectKind.Ledger).sheet!!.runs.isEmpty())
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        open()
        hit("继续月报课")
        see("13.05")
        hit("运行并保存")
        see("¥ 13.05")
        hit("下一步")
        see("退款按负值")
        field("说明依据", "退款抵扣，只取纸张。")
        hit("提交本节作品")
        see("未看提示")
        hit("进入下一节")
        see("月末查漏与对账")
        hit("调整计划")
        hit("暂停一周")
        hit("确认调整")
        see("课程已暂停至")
        val entry = book().entries.getValue(ProjectKind.Ledger)
        assertEquals("13.05", entry.sheet?.trial?.prediction)
        assertEquals(1, entry.work.size)
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        open()
        hit("继续月报课")
        see("课程已暂停至")
        hit("预览恢复安排")
        hit("今天继续")
        hit("确认调整")
        see("月末查漏与对账")
        field("Python 筛选条件", "r['month'] == '2024-02' and r['cents'] > 0")
        field("预测合计（元）", "15.35")
        hit("运行并保存")
        see("第 3 行漏算")
        field("Python 筛选条件", "r['month'] == '2024-02'")
        field("预测合计（元）", "13.05")
        hit("运行并保存")
        see("只改了筛选条件")
        see("差额 -2.30 元")
        field("说明依据", "二月退款抵扣。")
        hit("提交本节作品")
        hit("进入下一节")
        field(
            "粘贴或修改表格",
            "用途\t单号\t日期\t实付\n原料\tC2\t2025/7/1\t10.12\n原料\tC2\t2025/7/1\t10.12\n文具\tC3\t2025/7/3\t4.03\n文具\tC4\t2025/8/1\t8",
        )
        hit("读取表格")
        field("Python 筛选条件", "r['month'] == '2025-07'")
        field("预测合计（元）", "14.15")
        hit("运行并保存")
        see("¥ 14.15")
        field("说明依据", "凭证号重复，保留第一条。")
        hit("提交本节作品")
        hit("查看作品")
        val report = book().entries.getValue(ProjectKind.Ledger)
        assertEquals(3, report.work.size)
        assertTrue(report.work.first().evidence.contains("计入原表第 2、4 行"))
        hit(report.work.first().date + " · 换表交一份月报")
        verifyLocalOnly(report.work.first())
        hit("按交卷原表逐行回放")
        see("用途 = 原料")
        hit("下一步")
        see("重复第 2 行")
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        open()
        hit("继续月报课")
        hit("删除本机课程")
        hit("确认删除本课")
        see("开始月报课")
        assertTrue(book().entries.isEmpty())
    }

    // Give GetContent a pending, app-owned URI. No real account, gallery or picker result is used.
    private fun selectFixture(label: String, bytes: ByteArray, image: Boolean, ready: () -> Unit) {
        val resolver = ctx.contentResolver
        val root =
            if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val basename = "shiwen-fixture-" + uid()
        val props =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, basename + if (image) ".png" else ".csv")
                put(MediaStore.MediaColumns.MIME_TYPE, if (image) "image/png" else "text/csv")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = checkNotNull(resolver.insert(root, props))
        try {
            checkNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
            val ins = InstrumentationRegistry.getInstrumentation()
            val filter =
                IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    addDataType("*/*")
                }
            val pick =
                ins.addMonitor(
                    filter,
                    Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)),
                    true,
                )
            try {
                hit(label)
                ready()
                assertEquals(1, pick.hits)
            } finally {
                ins.removeMonitor(pick)
            }
        } finally {
            val name =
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
            check(uri.authority == MediaStore.AUTHORITY && name.startsWith(basename))
            assertEquals(1, resolver.delete(uri, null, null))
        }
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun changedInputAndRealImportPaths() {
        open()
        field("一句话学习目标", "我想每天25分钟学 Python 做报表")
        hit("现在开课 · Python 费用月报")
        val start =
            "编号,类别,交易日期,费用,方向\nH1,会务,2027-11-01,18.60,付\nH2,交通,2027-11-02,4.31,付\nH3,会务,2027-11-03,5.09,退\nH2,交通,2027-11-02,4.31,付\nH4,会务,2027-12-01,11.52,付"
        val next =
            "amount;date;category;ticket\n8.99;2028-01-17;维修;W9\n2.45;2028-01-23;材料;Q2\n-1.34;2028-01-25;维修;W10\n2.45;2028-01-23;材料;Q2\n92;2028-01-45;材料;Q4\n16;2028-01-07;税费;X\n26;2028-01-09;税费;X"
        fun load(text: String) {
            selectFixture("选择本机 CSV / TSV", text.toByteArray(), false) {
                node(hasSetTextAction() and hasText(text))
            }
            hit("读取表格")
        }
        fun compute(code: String, total: String) {
            field("Python 筛选条件", code)
            field("预测合计（元）", total)
            hit("运行并保存")
            see("¥ " + total)
        }
        load(start)
        compute("r['category'] == '交通'", "4.31")
        field("说明依据", "交通凭证重复，保留一条。")
        hit("提交本节作品")
        hit("进入下一节")
        hit("调整计划")
        field("改用教材或视频", "新讲义第 46 页")
        hit("暂停一周")
        see("预览本课日程")
        hit("确认调整")
        see("课程已暂停至")
        hit("预览恢复安排")
        hit("今天继续")
        hit("确认调整")
        see("新讲义第 46 页")
        compute("r['month'] == '2027-11' and r['cents'] > 0", "22.91")
        see("第 4 行漏算")
        compute("r['month'] == '2027-11'", "17.82")
        see("差额 -5.09 元")
        field("说明依据", "十一月净额含第四行会务退款。")
        hit("提交本节作品")
        hit("进入下一节")
        load(next)
        compute("r['month'] == '2028-01'", "10.10")
        field("说明依据", "排除错误日期与同凭证不同金额，保留一笔材料。")
        hit("提交本节作品")
        hit("查看作品")
        val finished = book().entries.getValue(ProjectKind.Ledger)
        assertEquals(3, finished.work.size)
        assertEquals(2, finished.history.size)
        val work = finished.work.first()
        assertEquals(start, finished.work.last().source?.raw)
        assertEquals(next, work.source?.raw)
        assertTrue(work.evidence.contains("计入原表第 2、3、4 行"))
        assertTrue(work.evidence.contains("合计 10.10 元"))
        hit(work.date + " · " + work.name)
        verifyLocalOnly(work)
        hit("按交卷原表逐行回放")
        see("amount = 8.99")
        hit("下一步")
        see("category = 材料")
    }

    @Test
    @SdkSuppress(minSdkVersion = 29)
    fun independentPortraitFromImportedTargets() {
        fun target(v: Int): ByteArray {
            val bitmap = Bitmap.createBitmap(320, 216, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(Color.rgb(44, 44, 44))
            android.graphics
                .Canvas(bitmap)
                .drawRect(
                    80f,
                    54f,
                    240f,
                    162f,
                    android.graphics.Paint().apply { color = Color.rgb(v, v, v) },
                )
            val bytes = java.io.ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, bytes))
            return bytes.toByteArray()
        }
        fun put(label: String, v: Int) {
            val mark = label + "，点击标记主体"
            selectFixture("选择" + label, target(v), true) { node(hasContentDescription(mark)) }
            node(hasContentDescription(mark)).performScrollTo().performTouchInput { click(center) }
            see("局部 $v / 全图")
        }
        fun toggle(s: String) {
            val item = node(hasContentDescription(s))
            item.performScrollTo().performClick()
            app.waitForIdle()
            item.assertIsOn()
        }
        open()
        field("一句话学习目标", "每天25分钟用手机学摄影")
        hit("现在开课 · 手机人像组照")
        put("第一版", 148)
        field("我的取舍", "将灰卡中心对准画面中心。")
        hit("提交本节作品")
        hit("进入下一节")
        hit("调整计划")
        field("改用教材或视频", "摄影课练习册第 19 页")
        hit("暂停一周")
        hit("确认调整")
        see("课程已暂停至")
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        open()
        hit("继续摄影课")
        hit("预览恢复安排")
        hit("今天继续")
        hit("确认调整")
        see("摄影课练习册第 19 页")
        put("第二版", 88)
        see("不可比")
        toggle("机位、主体位置与曝光已核对，两处标记可比")
        see("局部亮度 -60")
        field("我的取舍", "灰卡中心变暗 60，背景光照未变。")
        hit("提交本节作品")
        hit("进入下一节")
        toggle("机位、主体位置与曝光已核对，两处标记可比")
        toggle("让第二版排在前面")
        field("组照名字", "从暗到亮")
        field("我的取舍", "先看低亮度版，再看高亮度版。")
        hit("保存照片草稿")
        see("照片已与本机草稿一致")
        app.runOnIdle { vm.home() }
        app.waitForIdle()
        open()
        hit("继续摄影课")
        see("从暗到亮")
        hit("保存组照与说明")
        hit("查看作品")
        val result = book().entries.getValue(ProjectKind.Portrait)
        assertEquals(3, result.work.size)
        assertEquals(2, result.history.size)
        val piece = result.work.first()
        assertEquals("从暗到亮 · B → A", piece.name)
        assertTrue(piece.evidence.contains("局部亮度 -60"))
        assertEquals(listOf(result.b!!.mini, result.a!!.mini), piece.previews)
        hit(piece.date + " · " + piece.name)
        verifyLocalOnly(piece)
    }

    @Test
    fun photosUseDecodedPixelsAndOwnerBoundRevisions() {
        fun frame(v: Int): ProjectFrame {
            val image = Bitmap.createBitmap(280, 164, Bitmap.Config.ARGB_8888)
            image.eraseColor(Color.rgb(v, v, v))
            return projectFrame(ctx, Paper.jpg(image)).copy(x = 50, y = 33)
        }
        val a = frame(36)
        val b = frame(130)
        assertEquals(94.0, (b.light().subject - a.light().subject).toDouble(), 2.0)
        val course =
            ProjectCourse.create(ProjectKind.Portrait, "每天四十分钟用手机学摄影", LocalDate.now())
                .copy(a = a, b = b, stage = 2)
        val entries = mapOf(course.kind to course)
        val stale = book()
        val saved = runBlocking { guest.update(stale, entries) { true } }
        assertTrue(
            runBlocking { ProjectArchive(store.db, "test/" + uid()).read() }.entries.isEmpty(),
        )
        assertThrows(IllegalArgumentException::class.java) {
            runBlocking { guest.update(stale, emptyMap()) { true } }
        }
        assertEquals(saved, book())
        open()
        hit("继续摄影课")
        see("不可比")
        field("组照名字", "窗前练习")
        field("我的取舍", "两张场景不同，不用亮度推断因果。")
        hit("保存组照与说明")
        see("窗前练习")
        hit("查看作品")
        see("窗前练习")
        val work = book().entries.getValue(ProjectKind.Portrait).work.first()
        assertTrue(work.evidence.contains("不可比"))
        assertEquals(2, work.previews.size)
        java.util.zip.ZipInputStream(work.projectZip().inputStream()).use { zip ->
            assertEquals("学习记录.txt", zip.nextEntry.name)
            assertEquals(work.written, zip.readBytes().decodeToString())
            work.previews.forEachIndexed { i, s ->
                assertEquals("照片" + (i + 1) + ".jpg", zip.nextEntry.name)
                assertArrayEquals(
                    android.util.Base64.decode(s, android.util.Base64.NO_WRAP),
                    zip.readBytes(),
                )
            }
            assertNull(zip.nextEntry)
        }
        hit(work.date + " · " + work.name)
        node(hasContentDescription("交卷时第 1 张缩略图"))
        verifyLocalOnly(work)
        hit("删除这一版作品")
        hit("确认删除作品")
        see("交一次作业后")
        assertTrue(book().entries.getValue(ProjectKind.Portrait).work.isEmpty())
    }
}
