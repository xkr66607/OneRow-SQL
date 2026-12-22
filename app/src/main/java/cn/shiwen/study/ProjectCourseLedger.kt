package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlinx.coroutines.*

internal class LedgerDraft(saved: SavedLedgerDraft? = null) {
    var adding by mutableStateOf(false)
    var raw by mutableStateOf("")
    var task by mutableStateOf(saved?.task)
    var prediction by mutableStateOf(saved?.prediction.orEmpty())
    var note by mutableStateOf(saved?.note.orEmpty())
    var issue by mutableStateOf("")
    var hand by mutableStateOf(false)

    fun edit(value: ProjectTask) {
        task = value
        issue = ""
    }
}

@Composable
internal fun ProjectLedgerDesk(ui: ProjectUi, c: ProjectCourse) {
    val s = c.sheet
    val d = ui.ledgerDraft
    if (s == null || d.adding) {
        AddCourseSheet(ui, c, s, d)
        return
    }
    val grid = remember(s.raw) { s.grid }
    val task = d.task ?: s.task
    val trial = s.trial
    val result = remember(s.raw, trial) { trial?.let { ProjectLedger.report(grid, it.task) } }
    val stale = trial?.stage != c.stage || d.prediction.isNotBlank() || task != trial.task
    val draft = SavedLedgerDraft(c.stage, task, d.prediction, d.note)
    val clean = draft == c.ledgerDraft
    fun keep() {
        ui.save(c.keepDraft(draft)) { d.issue = "" }
    }
    fun withNote(saved: ProjectCourse, t: ProjectTask) =
        if (d.note.isNotBlank()) saved.keepDraft(draft.copy(task = t, prediction = ""))
        else saved.keepDraft()

    Panel {
        Section("01　核对原表", "修改或换表") {
            d.raw = s.raw
            d.adding = true
        }
        Caption((if (s.sample) "内置练习表" else "自带材料") + " · " + grid.rows.size + " 条原始记录 · 行号沿用原文件")
        var raw by remember { mutableStateOf(false) }
        Link(if (raw) "收起原表" else "查看原始表格") { raw = !raw }
        if (raw)
            SelectionContainer {
                Body(
                    s.raw.take(4000) +
                        (if (s.raw.length > 4000) "\n仅预览前 4000 字。全部原行可在核算处逐条查看。" else ""),
                    14,
                )
            }
        var choice by remember { mutableIntStateOf(-1) }
        ProjectLedger.labels.forEachIndexed { i, label ->
            val v = task.columns.list[i]
            Link(label + "　" + v.ifBlank { "未选择" }) { choice = if (i == choice) -1 else i }
            if (choice == i)
                (listOf("") + grid.headers).forEach { h ->
                    Choose(h.ifEmpty { "未选择" }, h == v) {
                        d.edit(task.copy(columns = task.columns.set(i, h)))
                        choice = -1
                    }
                }
        }
        var explain by remember { mutableStateOf(false) }
        Link("处理规则与支持的格式") { explain = !explain }
        if (explain) {
            Caption(
                "日期可用 YYYY-MM-DD、YYYY/M/D 或 YYYY.M.D。金额单位元，保留到分。允许前置 ¥、负号和规范千位逗号。含逗号金额在 CSV 中要加双引号。",
            )
            Caption(
                "同凭证不同内容的整组待核。未选凭证号时，整行相同才算重复。方向可填支出、付、付款、消费、报销、退款、退、退费等。未选方向时，退款请写负数。坏行单列，不补零。",
            )
        }
        val peek = grid.rows.filter { it.data.any(String::isNotBlank) }.take(2)
        val values = peek.map {
            it.data.getOrNull(grid.headers.indexOf(task.columns.amount)).orEmpty()
        }
        if (
            c.stage == 0 && values.size == 2 && values.all { ProjectLedger.readMoney(it) != null }
        ) {
            var converted by remember(values) { mutableStateOf(false) }
            val cents = values.map { requireNotNull(ProjectLedger.readMoney(it)) }
            Panel(bg = Bud) {
                Label("这两格为什么加错了？")
                Caption("只取第 " + peek[0].line + "、" + peek[1].line + " 行金额。这里暂不筛选、去重或抵扣。")
                if (converted) {
                    Body(cents.joinToString(" + ") + " = " + cents.sum() + " 分", 15)
                    Body("按整数分相加，得到 " + ProjectLedger.money(cents.sum()) + " 元。", 15)
                } else {
                    Body(
                        values.joinToString(" + ") { "“" + it + "”" } +
                            " = “" +
                            values.joinToString("") +
                            "”",
                        15,
                    )
                    Caption("从 CSV 读到的两段文本会被拼接。")
                }
                Link(if (converted) "再试文本相加" else "改成整数分相加") { converted = !converted }
            }
        }
        Toggle("重复记录仅留第一条", task.merge) { d.edit(task.copy(merge = it)) }
        Toggle("退款按负值抵扣", task.reimburse) { d.edit(task.copy(reimburse = it)) }
        Caption("切换开关可做对照。整月交付要求两项都启用。")
    }
    fun replay(i: Int) {
        val prior = s.replay(i)
        ui.save(withNote(c.withSheet(prior), prior.task)) {
            d.edit(prior.task)
            d.prediction = ""
        }
    }
    Panel {
        Head("02　先预测，再运行", 19)
        if (c.stage >= 1) {
            Field(task.target, { d.edit(task.copy(target = it)) }, "核对月份", "YYYY-MM", max = 7)
            Caption("核对月份不代替筛选代码。用 month 或 date 选择目标月份的所有类别。")
        } else Body("用 category 选一个类别，算费用总额。", 15)
        Panel(bg = Night, pad = 12) {
            Body("sum(r[\"cents\"] for r in rows if ", 14, Lime)
            Field(
                task.expression,
                { d.edit(task.copy(expression = it)) },
                "Python 筛选条件",
                "True",
                2,
                350,
            )
            Body(")　# 结果单位为分", 14, Lime)
        }
        Caption(
            "本机只解释上面的表达式。可写 r[\"month\"]、r[\"category\"]、r[\"date\"] 或 r[\"cents\"]，用 ==、!=、<、>、<=、>= 比较，and 串联。留空按 True。无通用 Python 运行时。",
        )
        Link("按这张表给一条提示") {
            try {
                val expression = ProjectLedger.hint(grid, task, c.stage)
                ui.save(c.hint()) { d.edit(task.copy(expression = expression)) }
            } catch (e: IllegalArgumentException) {
                d.issue = e.message ?: "请先核对日期、金额和类别。"
                d.hand = false
            }
        }
        Field(
            d.prediction,
            {
                d.prediction = it
                d.issue = ""
            },
            "预测合计（元）",
            "试着先心算",
            max = 18,
        )
        if (d.issue.isNotBlank() && !d.hand) Body(d.issue, 15, Red)
        Action("运行并保存", icon = Icons.Outlined.PlayArrow, enabled = !ui.busy) {
            try {
                val next = c.run(task, d.prediction)
                ui.save(withNote(next, task)) {
                    d.prediction = ""
                    d.issue = ""
                    d.hand = false
                }
            } catch (e: IllegalArgumentException) {
                d.issue = e.message ?: "请检查条件。"
                d.hand = false
            }
        }
        LightAction("保存编程草稿", enabled = !clean && !ui.busy) { keep() }
        Caption(if (clean) "本节条件、预测和说明已保存在本机。" else "未运行也可先保存本节草稿。换表会清除这张表的草稿。")
        if (trial != null) Link("还原已运行条件") { replay(s.current) }
    }
    if (trial == null || result == null) return
    Panel {
        Head("03　核对每一步", 19)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.current > 0) Link("回退一次") { replay(s.current - 1) }
            if (s.current < s.runs.lastIndex) Link("下一次") { replay(s.current + 1) }
        }
        Caption("第 " + (s.current + 1) + " / " + s.runs.size + " 次 · 第 " + (trial.stage + 1) + " 节")
        if (stale)
            Body(
                if (trial.stage != c.stage) "以下来自另一节。请在本节重新预测并运行。" else "条件或预测已修改。以下仍是上次记录，请先重新运行。",
                15,
                Ochre,
            )
        SelectionContainer { Label(trial.task.expression.ifBlank { "True" }) }
        Caption(
            (if (trial.task.merge) "去重" else "保留重复") +
                " · " +
                (if (trial.task.reimburse) "退款记负" else "沿用原符号") +
                " · 预测 " +
                trial.prediction +
                " 元",
        )
        Head("¥ " + ProjectLedger.money(result.total), 29, color = Pine)
        val difference = result.total - requireNotNull(ProjectLedger.readMoney(trial.prediction))
        Body(
            "" +
                result.proof.size +
                " 条原始记录 → " +
                result.good +
                " 条可用 → " +
                result.chosen +
                " 条计入。" +
                (if (difference == 0L) "与预测相符。"
                else "与预测相差 " + ProjectLedger.money(difference) + " 元。"),
            15,
        )
        if (s.current > 0) {
            val diff =
                remember(s.raw, s.current, result) {
                    ProjectLedger.contrast(
                        ProjectLedger.report(grid, s.runs[s.current - 1].task),
                        result,
                    )
                }
            val earlier = s.runs[s.current - 1]
            val edit = ProjectLedger.oneChange(earlier.task, trial.task)
            Label(
                when {
                    earlier.stage != trial.stage -> "上次是另一节的结果"
                    edit.isEmpty() -> "没有形成单项对照"
                    else -> "只改了" + edit
                },
            )
            Body("对比第 " + s.current + " 次　" + diff, 15, Pine)
        }
        if (trial.stage > 0) result.missing?.let { Body(it, 15, Ochre) }
        key(s.current) { ProjectTrace(grid, result) }
        var group by remember { mutableStateOf(false) }
        Link("分类结果 · " + result.parts.size + " 组") { group = !group }
        if (group) {
            var at by remember(result) { mutableIntStateOf(0) }
            result.parts.drop(at).take(12).forEach { p ->
                Caption(
                    p.month +
                        " · " +
                        p.category +
                        " × " +
                        p.count +
                        "　" +
                        ProjectLedger.money(p.cents) +
                        " 元",
                )
            }
            if (at > 0) Link("上 12 组") { at -= 12 }
            if (at + 12 < result.parts.size) Link("下 12 组") { at += 12 }
        }
        Caption("导出清洗后的有效行、原行号和筛选代码。明文含本机资料，请勿公开。")
        ProjectExport(ui.vm, "另存复算脚本", "复算月报.py", "text/x-python") {
            ProjectLedger.pythonLesson(result, trial.task).encodeToByteArray()
        }
    }
    Panel {
        Head("04　交出你的口径", 19)
        if (c.stage == 1) Caption("本节要连续运行两次，保持月份和列对应不变，只改一项条件。最后恢复到整月净支出。")
        Field(d.note, { d.note = it }, "说明依据", "哪个月、怎样判断重复、哪行没有计入？", 3)
        LightAction("保存依据到草稿", enabled = !clean && !ui.busy) { keep() }
        if (d.hand && d.issue.isNotBlank()) Body(d.issue, 15, Red)
        Caption("提交后，交卷时的原表与计算条件随作品留在本机。另存文字记录不会附带原表。")
        Action("提交本节作品", enabled = !stale && !ui.busy) {
            try {
                val next = c.ledgerWork(d.note, ui.date)
                ui.save(next) {
                    d.note = ""
                    d.issue = ""
                    ui.submitted = true
                }
            } catch (e: IllegalArgumentException) {
                d.issue = e.message ?: "请核对作品。"
                d.hand = true
            }
        }
    }
}

@Composable
private fun AddCourseSheet(ui: ProjectUi, c: ProjectCourse, s: ProjectSheet?, d: LedgerDraft) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var candidate by remember { mutableStateOf<ProjectSheet?>(null) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null)
                scope.launch {
                    loading = true
                    try {
                        d.raw = withContext(Dispatchers.IO) { projectCsv(ctx, uri) }
                        d.issue = ""
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: IllegalArgumentException) {
                        d.issue = e.message ?: "请检查表格。"
                    } catch (_: Exception) {
                        d.issue = "请使用 UTF-8 文本表格。工作簿请先另存 CSV。"
                    } finally {
                        loading = false
                    }
                }
        }
    fun insert(v: ProjectSheet) {
        ui.save(c.withSheet(v)) { ui.ledgerDraft = LedgerDraft() }
    }
    Panel {
        Head(if (c.stage == 2) "换一张新表" else "从自己的表开始", 19)
        if (c.stage == 2) Body("请保留第一张表，第二张至少换一个列名，并含重复、退款或异常行。", 15)
        Body("先删掉姓名、卡号与联系方式。保留表头，用逗号、分号或制表符分隔。日期用年、月、日，金额最多两位小数。", 15)
        LightAction("选择本机 CSV / TSV", enabled = !loading) { launcher.launch("*/*") }
        Field(
            d.raw,
            {
                d.raw = it
                d.issue = ""
            },
            "粘贴或修改表格",
            "日期,类别,金额\n2026-05-01,交通,12",
            5,
            ProjectLedger.sheetLimit + 1,
        )
        Caption("UTF-8 · 最多 12 万字、1000 条、32 列。Excel 请先另存 CSV，不执行宏或公式。")
        if (d.issue.isNotBlank()) Body(d.issue, 15, Red)
        Action("读取表格", enabled = !ui.busy && !loading && d.raw.isNotBlank()) {
            try {
                val next = ProjectSheet.parse(d.raw)
                if (s == null) insert(next) else candidate = next
            } catch (e: IllegalArgumentException) {
                d.issue = e.message ?: "请检查表格。"
            }
        }
        Link("用练习表") {
            d.raw = if (c.stage == 2) ProjectLedger.secondSheet else ProjectLedger.sampleSheet
            d.issue = ""
        }
        if (s != null)
            Link("取消") {
                d.adding = false
                d.raw = ""
                d.issue = ""
            }
    }
    candidate?.let { v ->
        Confirm(
            "覆盖当前表的草稿？",
            "这一张表和它的逐步运行记录会被替换。已交作品及交卷时的原表保留。",
            "确认换表",
            close = { candidate = null },
        ) {
            insert(v)
        }
    }
}

@Composable
internal fun ProjectTrace(grid: ProjectTable, result: ProjectRun) {
    var index by remember(grid, result) { mutableIntStateOf(0) }
    val p = result.proof[index]
    Panel(bg = Bud, pad = 12) {
        Label("第 " + p.source.line + " 行 · " + p.why)
        Body(
            p.source.data
                .mapIndexed { i, v ->
                    (grid.headers.getOrNull(i) ?: "多余列") + " = " + v.ifEmpty { "空" }
                }
                .joinToString(" / ")
                .take(2500),
            14,
        )
        p.row?.let { Body(it.date + " · " + it.category + " · " + it.cents + " 分", 15) }
        Label("累计 " + ProjectLedger.money(p.total) + " 元")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightAction("上一步", Modifier.weight(1f), enabled = index > 0) { index-- }
            LightAction("下一步", Modifier.weight(1f), enabled = index < result.proof.lastIndex) {
                index++
            }
        }
        val changed = result.proof.indexOfFirst { it.flag }
        if (changed >= 0) Link("第一条待核记录") { index = changed }
        if (result.proof.size > 2)
            Slider(
                value = index.toFloat(),
                onValueChange = { index = it.toInt() },
                valueRange = 0f..result.proof.lastIndex.toFloat(),
            )
        Link("重放") { index = 0 }
    }
}
