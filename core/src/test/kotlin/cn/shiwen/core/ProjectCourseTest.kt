package cn.shiwen.core

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class ProjectCourseTest {
    private val date = LocalDate.of(2026, 2, 20)
    private val fixture =
        "\uFEFF入账日期\t实际支付\t项目\t流水号\t收支\r\n2026/2/2\t7.05\t材料\tA\t付\r\n\r\n2026/2/2\t7.05\t材料\tA\t付\r\n2026/2/7\t1.10\t材料\tB\t退款\r\n2026/2/9\t2.25\t差旅\tC\t付\r\n2026/2/30\t4\t材料\tD\t付\r\n2026/3/1\t88\t材料\tE\t付"
    private val month = "r[\"month\"] == \"2026-02\""
    private val material = "r['category'] == '材料'"
    private val course = ProjectCourse.create(ProjectKind.Ledger, "会计零基础，每天一小时想学 Python", date)
    private val draft = ProjectSheet.parse(fixture)
    private val task =
        draft.task.copy(columns = draft.task.columns.copy(amount = "实际支付"), expression = month)

    @Test
    fun draftNeverRunsOrFollowsANewSheetAndExportIsScoped() {
        val scratch = SavedLedgerDraft(0, task.copy(expression = "r["), "", "未写完")
        val start = course.withSheet(draft).keepDraft(scratch)
        val later = start.move(1).keepDraft(SavedLedgerDraft(1, task, "8.20", "月度草稿"))
        assertTrue(later.sheet!!.runs.isEmpty())
        assertEquals(scratch, later.move(0).ledgerDraft)
        assertEquals("月度草稿", later.ledgerDraft?.note)
        val ran = later.move(0).run(task.copy(expression = material), "93.95")
        assertNull(ran.ledgerDraft)
        assertEquals("月度草稿", ran.move(1).ledgerDraft?.note)
        assertThrows(IllegalArgumentException::class.java) {
            ran.keepDraft(scratch).ledgerWork("无效草稿", date)
        }
        val done = ran.keepDraft(scratch.copy(task = ran.sheet!!.task)).ledgerWork("自写依据", date)
        assertNull(done.ledgerDraft)
        assertNull(done.withSheet(ProjectSheet.parse(ProjectLedger.sampleSheet)).ledgerDraft)
        val files = linkedMapOf<String, String>()
        java.util.zip.ZipInputStream(done.work.first().projectZip().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                files[entry.name] = zip.readBytes().decodeToString()
            }
        }
        assertEquals(listOf("学习记录.txt", "交卷原表.txt"), files.keys.toList())
        assertEquals(fixture, files["交卷原表.txt"])
        assertTrue(files.getValue("学习记录.txt").contains("自写依据"))
        assertFalse(files.getValue("学习记录.txt").contains("月度草稿"))
    }

    @Test
    fun tableHandlesQuotesAndPhysicalLines() {
        val grid =
            ProjectLedger.parse(
                "日期,金额,类别\n2024/2/29,\"1,234.45\",\"交通,\"\"出差\"\"\n本地\"\n2026/2/28,3.03,文具\n",
            )
        assertEquals(listOf(2, 4), grid.rows.map { it.line })
        assertEquals("交通,\"出差\"\n本地", grid.rows[0].data[2])
        assertEquals(123748L, ProjectLedger.report(grid, ProjectLedger.newTask(grid)).total)
        for (s in listOf("x,y,z\n1,\"2,3", "x,x,y\n1,2,3", "", "x,y,z\n1,\"2\"3,4")) assertThrows(
            IllegalArgumentException::class.java,
        ) {
            ProjectLedger.parse(s)
        }
    }

    @Test
    fun ownColumnsRequireMappingAndTraceBalances() {
        assertThrows(IllegalArgumentException::class.java) {
            ProjectLedger.report(draft.grid, draft.task)
        }
        val result = ProjectLedger.report(draft.grid, task)
        assertEquals(820L, result.total)
        assertEquals(listOf(2, 5, 6), result.proof.filter { it.selected }.map { it.source.line })
        assertEquals(listOf(595L, 225L), result.parts.map { it.cents })
        assertEquals(4, result.flagged)
        assertEquals("空行", result.proof[1].why)
        assertEquals("无效日期", result.proof[5].why)
        assertEquals(
            595L,
            ProjectLedger.report(draft.grid, task.copy(expression = "$month and $material")).total,
        )
        val before = ProjectLedger.report(draft.grid, task.copy(reimburse = false))
        assertEquals(1040L, before.total)
        assertTrue(ProjectLedger.contrast(before, result).contains("第 5 行"))
        assertEquals(1525L, ProjectLedger.report(draft.grid, task.copy(merge = false)).total)
        val missing =
            ProjectLedger.report(draft.grid, task.copy(expression = "$month and r['cents'] > 0"))
        assertTrue(missing.missing!!.contains("第 5 行漏算"))
    }

    @Test
    fun noAmbiguousDuplicateOrSilentCoercion() {
        val data =
            "日期,金额,科目,编号,方向\n2026/2/2,44,油,A,支出\n2026/2/3,40,油,A,付\n2026/2/5,-2,油,B,退款\n2026/2/6,5,油,C,未知"
        val g = ProjectLedger.parse(data)
        val r = ProjectLedger.report(g, ProjectLedger.newTask(g))
        assertEquals(-200L, r.total)
        assertEquals(1, r.chosen)
        assertTrue(r.proof.take(2).all { "整组待核" in it.why })
        for (v in listOf("1,0", "15.823", "1e3", "NaN", "=1+2", "12345678901")) assertNull(
            ProjectLedger.readMoney(v),
        )
        assertEquals("-0.07", ProjectLedger.money(-7))
    }

    @Test
    fun expressionParserNeverAcceptsGeneralPython() {
        for (code in
            listOf(
                "print(0)",
                "r['month'] == '2026-13'",
                "r['date'] == '2026-02-29'",
                "r['amount'] == 3",
                "r['cents'] == '10'",
                "$month or $material",
                "r['cents'] > 02",
                "r['date'] == ''",
            )) assertThrows(IllegalArgumentException::class.java) { ProjectLedger.predicates(code) }
        val run = ProjectLedger.report(draft.grid, task)
        val py = ProjectLedger.pythonLesson(run, task)
        assertTrue(py.contains("\"line\":5"))
        assertTrue(py.contains("if $month"))
        assertFalse(py.contains("实际支付"))
    }

    @Test
    fun ownMonthlyReportKeepsEvidenceAndReviewSeparate() {
        var c =
            course
                .withSheet(draft)
                .hint()
                .run(task.copy(expression = material), "93.95")
                .ledgerWork("按材料费筛选，三月也算。", date)
        assertTrue(c.work.first().help.contains("看过提示"))
        c = c.move(1).run(task.copy(merge = false), "15.25").run(task, "8.20")
        assertEquals(820L, c.sheet?.result?.total)
        assertEquals(1525L, c.sheet?.replay(1)?.result?.total)
        c = c.ledgerWork("退费要减去。", date)
        assertTrue(c.work.first().help.contains("未看提示"))
        val duplicate = c.move(2).withSheet(draft).run(task, "8.2")
        assertThrows(IllegalArgumentException::class.java) { duplicate.ledgerWork("同表", date) }
        val transfer =
            ProjectSheet.parse("用途,日期,金额\n材料,2026.2.1,4.05\n材料,2026.2.1,4.05\n差旅,2026.2.3,2.95")
        c =
            c.move(2)
                .withSheet(transfer)
                .run(transfer.task.copy(expression = month), "7")
                .ledgerWork("去掉完全重复的第三行。", date)
        assertTrue(c.work.first().evidence.contains("合计 7.00 元"))
        assertTrue(c.work.first().help.contains("自带材料 · 未看提示"))
        assertEquals(3, c.work.size)
        assertEquals(c, codec.decodeFromString<ProjectCourse>(codec.encodeToString(c)))
    }

    @Test
    fun renamedHeadersAndEmptyRowsAreNotNewAssignments() {
        val prior = course.withSheet(draft).move(2)
        val copy = ProjectSheet.parse(fixture.replace("实际支付", "金额"))
        assertThrows(IllegalArgumentException::class.java) {
            prior
                .withSheet(copy)
                .run(copy.task.copy(expression = month), "8.2")
                .ledgerWork("改标题", date)
        }
        val clean = ProjectSheet.parse("日期,金额,类别\n2026-02-05,1,材料\n\n2026-02-06,2,差旅")
        assertThrows(IllegalArgumentException::class.java) {
            prior
                .withSheet(clean)
                .run(clean.task.copy(expression = month), "3")
                .ledgerWork("空行", date)
        }
        assertTrue(ProjectSheet.parse(ProjectLedger.sampleSheet.replace("日期", "入账日")).sample)
        val alt = ProjectSheet.parse("\"分类,说明\";金额;日期;方向\n校刊;21;2026-02-07;付\n校刊;3;2026-02-07;退款")
        val t =
            alt.task.copy(columns = alt.task.columns.copy(category = "分类,说明"), expression = month)
        assertEquals(1800L, ProjectLedger.report(alt.grid, t).total)
        assertEquals("r[\"category\"] == \"校刊\"", ProjectLedger.hint(alt.grid, t, 0))
        assertThrows(IllegalArgumentException::class.java) {
            ProjectLedger.hint(draft.grid, draft.task, 0)
        }
        assertThrows(IllegalArgumentException::class.java) {
            ProjectLedger.hint(draft.grid, task.copy(target = "2026-12"), 2)
        }
        assertThrows(IllegalArgumentException::class.java) {
            course
                .withSheet(draft)
                .run(
                    task.copy(columns = task.columns.copy(flow = ""), expression = material),
                    "96.15",
                )
                .ledgerWork("缺方向", date)
        }
        assertThrows(IllegalArgumentException::class.java) {
            course
                .withSheet(draft)
                .run(task.copy(expression = "$material and $month"), "5.95")
                .ledgerWork("漏月", date)
        }
    }

    @Test
    fun eachComparisonBelongsToOneChangeOnThisLesson() {
        var v =
            course
                .withSheet(draft)
                .run(task.copy(expression = material), "93.95")
                .move(1)
                .run(task, "8.2")
        assertThrows(IllegalArgumentException::class.java) { v.ledgerWork("只有上节可对照", date) }
        val alt = task.copy(expression = "r['month']=='2026-02'")
        assertEquals("", ProjectLedger.oneChange(task, alt))
        assertEquals("", ProjectLedger.oneChange(task, task.copy(merge = false, reimburse = false)))
        assertEquals(
            "",
            ProjectLedger.oneChange(task, task.copy(target = "2026-04", merge = false)),
        )
        assertEquals("退款符号", ProjectLedger.oneChange(task, task.copy(reimburse = false)))
        v = v.run(alt, "8.2")
        assertThrows(IllegalArgumentException::class.java) { v.ledgerWork("只改引号", date) }
        val w =
            v.run(task.copy(reimburse = false), "10.4")
                .run(task, "8.2")
                .ledgerWork("退款按负值", date)
                .work
                .first()
        assertTrue(w.evidence.contains("只改了退款符号 · 差额 -2.20 元"))
        assertTrue(w.evidence.contains("计入原表第 2、5、6 行"))
    }

    @Test
    fun portraitNeedsDistinctImagesAndQualifiedComparison() {
        val a = ProjectFrame("first", List(576) { 40 }, 50, 33)
        val b = ProjectFrame("second", List(576) { if (it % 24 < 12) 80 else 20 }, 25, 33)
        val c = ProjectCourse.create(ProjectKind.Portrait, "每天四十分钟用手机学摄影", date)
        assertEquals(40, c.plan.minutes)
        assertEquals(60, course.plan.minutes)
        assertEquals(ProjectKind.Portrait, projectGoal("会计学生用手机学人像摄影"))
        assertEquals(ProjectKind.Ledger, projectGoal("跨专业学习 Python"))
        assertThrows(IllegalArgumentException::class.java) { a.compare(a, true) }
        assertTrue(a.compare(b, false).startsWith("不可比"))
        assertTrue(a.compare(b, true).contains("局部亮度 +40"))
        assertEquals(50, b.light().whole)
        val v = c.copy(a = a, b = b, reverse = true).move(2).photoWork("先环境再局部", date, true, "窗边")
        assertEquals("窗边 · B → A", v.work.first().name)
        assertTrue(v.work.first().evidence.contains("左起 25%"))
    }

    @Test
    fun schedulePreviewLeavesOldGoalUntouched() {
        val c = course.move(1, true)
        val preview = c.schedule(c.plan.copy(start = date.plusDays(7).toString()))
        assertEquals("跳过", preview[0])
        assertEquals("2026-02-27", preview[1])
        assertEquals("2026-02-28", preview[2])
        assertTrue(c.move(0).skipped.isEmpty())
        assertEquals("2026-02-20", c.plan.start)
        assertThrows(IllegalArgumentException::class.java) { c.schedule(c.plan.copy(minutes = 0)) }
    }
}
