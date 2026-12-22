package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

@Composable
internal fun LabCheckPanel(
    w: Experiment,
    index: Int,
    allowed: Boolean,
    focused: Boolean,
    focus: (Boolean) -> Unit,
    change: (Experiment) -> Unit,
) {
    val row = w.history.getOrNull(index) ?: return
    val c = row.check
    var error by remember(index) { mutableStateOf("") }
    fun write(value: LabCheck?) {
        error = ""
        change(
            w.copy(
                history =
                    w.history.mapIndexed { i, r -> if (i == index) r.copy(check = value) else r },
            ),
        )
    }
    fun trySave(block: () -> LabCheck) {
        try {
            write(block())
        } catch (t: Exception) {
            error = t.message ?: "无法保存这次作答。"
        }
    }
    if (!allowed) {
        if (c != null) Caption("原材料有变，暂停这次换题。原答仍留在本机。", color = Red)
        return
    }
    if (c == null && w.pendingLab() != -1) return
    if (c == null) {
        Panel(bg = Bud) {
            Label("把这轮留到明天")
            Caption("只换一个条件，先算再看结果。")
            LightAction("留一道明天练") { trySave { LabChecks.schedule(w, index, day()) } }
            if (error.isNotBlank()) Caption(error, color = Red)
        }
        return
    }
    if (!focused) {
        Panel(bg = Bud) {
            Label(
                if (c.submitted != null) "已交卷 · " + c.submitted?.date()
                else "第 " + (index + 1) + " 轮换题 · " + c.due.date(),
            )
            Caption(
                when {
                    c.submitted != null -> LabChecks.mark(w, index)?.label ?: "待复核"
                    c.opened != null -> "首次打开于 " + c.opened?.date()
                    day() < c.due -> "届时会在首页提醒。提前打开会留下记录。"
                    else -> "先独立作答，再核对原理。"
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LightAction(
                    when {
                        c.submitted != null -> "回看换题"
                        c.opened != null -> "继续换题"
                        day() < c.due -> "提前开题"
                        else -> "开始换题"
                    },
                ) {
                    val date = day()
                    if (date < (c.opened ?: c.created)) error = "请先检查设备日期。"
                    else {
                        if (c.opened == null) write(c.copy(opened = date))
                        focus(true)
                    }
                }
                if (c.opened == null) Link("取消留题") { write(null) }
            }
            if (error.isNotBlank()) Caption(error, color = Red)
        }
        return
    }
    val task = remember(row.input, row.summary, c.replacement, c.snapshot) { LabChecks.task(row) }
    val mark = if (c.submitted != null) LabChecks.mark(w, index) else null
    Panel {
        Label("只换一个条件 · 第 " + (index + 1) + " 轮")
        Link(if (c.submitted != null) "回到实验" else "先保存，回到实验") { focus(false) }
        Caption(
            "留题 " +
                c.created.date() +
                "　首次打开 " +
                c.opened?.date() +
                (c.submitted?.let { "　交卷 " + it.date() } ?: ""),
        )
        if (task == null || c.submitted != null && mark == null) {
            Caption("旧记录无法复算，暂停判定。原答仍保留。", color = Red)
            return@Panel
        }
        Panel(bg = Bud, pad = 12, gap = 6) {
            Label(task.changed)
            task.input.fields.take(4).forEachIndexed { i, v ->
                if (i != task.k) Body(task.input.mode.labels[i] + "　" + v, 15)
            }
        }
        when (task.input.mode) {
            ExperimentMode.CIRCUIT -> Caption("只预测理想 RC 的稳态输出，输入峰值 1 V。原录入波形不沿用。")
            ExperimentMode.MOTION -> Caption("从原点出发，向右为正，两段各自不折返。")
            ExperimentMode.MATRIX -> Caption("用列向量。分别算两种顺序的最终横坐标。")
            else -> Unit
        }
        if (mark != null) {
            Label(
                (if (mark.matches.first && mark.matches.second) "两项数值都对" else "再核对一遍") +
                    " · " +
                    mark.label,
            )
            fun line(name: String, actual: String, match: Boolean, v: Double) =
                name +
                    "　" +
                    actual +
                    "　" +
                    (if (match) "✓ 相符" else "需复核") +
                    " · 参考 " +
                    LabMath.number(v)
            Body(line(task.ask.first, c.first, mark.matches.first, task.result.metrics.first), 15)
            Body(
                line(task.ask.second, c.second, mark.matches.second, task.result.metrics.second),
                15,
            )
            Body("我的思路　" + c.why)
            Label("按新条件复算")
            task.result.steps.forEachIndexed { i, s -> Body((i + 1).toString() + "  " + s, 15) }
            if (task.result.caution.isNotBlank()) Caption(task.result.caution)
        } else {
            Caption("可以填分数或小数。数值允许 0.01% 相对误差或 0.000001 绝对误差。思路留给自己复看。")
            Field(c.first, { write(c.copy(first = it)) }, task.ask.first, max = 40)
            Field(c.second, { write(c.copy(second = it)) }, task.ask.second, max = 40)
            Field(c.why, { write(c.copy(why = it)) }, "这次怎么算的", lines = 2, max = 360)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false, true).forEach { helped ->
                    val name = if (helped) "我用过帮助" else "我没用帮助"
                    if (c.helped == helped)
                        Action(name, Modifier.weight(1f)) { write(c.copy(helped = helped)) }
                    else LightAction(name, Modifier.weight(1f)) { write(c.copy(helped = helped)) }
                }
            }
            Caption("按本机日期和本组记录核对。交卷后保留第一次答案。")
            if (error.isNotBlank()) Caption(error, color = Red)
            Action("交卷并复算", Modifier.fillMaxWidth()) {
                trySave { LabChecks.submit(w, index, day()) }
            }
        }
    }
}
