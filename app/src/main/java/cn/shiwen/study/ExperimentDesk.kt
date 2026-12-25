package cn.shiwen.study

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlin.math.*

@Composable
fun ExperimentDoor(vm: StudyModel, e: Entry, g: Guidance, labs: List<LabNote>, attach: Boolean = false) {
    val ref =
        ExperimentRef(
            e.id,
            e.version,
            e.privacyEpoch,
            g.id,
            if (g.checked) g.segment else -1,
            e.protected,
        )
    val current = labs.find { it.experiment?.parent == ref }
    var creating by remember { mutableStateOf(false) }
    val label =
        if (e.protected) (if (current == null) "手填条件做本机实验" else "继续本机实验")
        else if (current != null) "继续原句实验" else "用原句改条件"
    LightAction(label, enabled = !creating) {
        if (current != null) vm.go(Place.LAB, current.id)
        else {
            val mode =
                if (e.protected) ExperimentMode.CURVE
                else
                    ref.candidate(if (attach) g.attach(e) else e)?.mode
                        ?: when {
                            Regex("位移|路程").containsMatchIn(g.question) -> ExperimentMode.MOTION
                            "矩阵" in g.question -> ExperimentMode.MATRIX
                            Regex("电阻|采样率|电路").containsMatchIn(g.question) -> ExperimentMode.CIRCUIT
                            else -> ExperimentMode.CURVE
                        }
            val route = vm.route.nonce
            val lab = LabNote(experiment = Experiment(input = LabInput(mode), parent = ref))
            creating = true
            vm.job {
                try {
                    openLab(lab, if (attach) g else null)
                    if (vm.route.nonce == route) vm.go(Place.LAB, lab.id)
                } finally {
                    creating = false
                }
            }
        }
    }
}

private data class SwitchExperiment(val value: LabInput, val origin: String)

@Composable
fun ExperimentDesk(vm: StudyModel, s: Shelf, item: LabNote, stored: Experiment) {
    var w by remember(item.id) { mutableStateOf(stored) }
    var failed by remember(item.id) { mutableStateOf(false) }
    var error by remember(item.id) { mutableStateOf("") }
    var position by
        remember(item.id) {
            mutableIntStateOf(w.pendingLab(vm.today).takeIf { it >= 0 } ?: w.history.lastIndex)
        }
    var revealed by remember(item.id) { mutableIntStateOf(1) }
    var replace by remember(item.id) { mutableStateOf<SwitchExperiment?>(null) }
    val row = w.history.getOrNull(position)
    val prev = w.history.getOrNull(position - 1)
    val mode = w.input.mode
    fun change(next: Experiment) {
        if (next == w || failed) return
        error = ""
        val old = w
        w = next
        vm.job {
            try {
                lab(item.id) { r ->
                    check(r.experiment == old)
                    r.copy(experiment = next)
                }
                check(shelf.value.labs.any { it.id == item.id })
            } catch (t: Exception) {
                failed = true
                throw t
            }
        }
    }
    fun switchTo(value: LabInput, origin: String) {
        if (
            w.input.fields.any { it.isNotBlank() } && w.input != row?.input ||
                w.prediction.isNotBlank()
        )
            replace = SwitchExperiment(value, origin)
        else change(w.copy(input = value, basis = origin, prediction = ""))
    }
    replace?.let { dest ->
        Confirm("替换本轮输入？", "尚未核对的输入和预测会被清除。已保存的各轮仍可回看。", "替换", false, { replace = null }) {
            replace = null
            change(w.copy(input = dest.value, basis = dest.origin, prediction = ""))
        }
    }
    if (failed) {
        Caption("另一处已有改动或写入失败。保留上一次已存内容，可将当前输入另存为一组。", color = Red)
        LightAction("另存这一组") { vm.newLab(LabNote(experiment = w)) }
    }
    val parent = w.parent
    val allowed = w.validSource(s)
    val ready =
        row?.check?.let { it.submitted == null && (it.opened != null || vm.today >= it.due) } ==
            true
    var focused by remember(item.id, position) { mutableStateOf(false) }
    if (focused && allowed && row?.check != null && !failed) {
        LabCheckPanel(w, position, true, true, { focused = it }, ::change)
        return
    }
    if (parent != null) {
        val e = s.entry(parent.id)
        val candidate = remember(e, parent) { parent.candidate(e) }
        Panel(bg = Bud) {
            if (e != null && allowed) {
                Label(
                    (if (parent.localOnly) "本机实验 · 手填条件"
                    else if (parent.segment >= 0) "来自第 " + (parent.segment + 1) + " 句"
                    else "来自前两句") + " · v" + parent.version,
                )
                Link("回到原题") {
                    if (
                        vm.stack.dropLast(1).lastOrNull()?.let {
                            it.place == Place.GUIDE && it.id == e.id
                        } == true
                    )
                        vm.replace(Place.GUIDE, e.id, parent.guide)
                    else vm.go(Place.GUIDE, e.id, parent.guide)
                }
                if (candidate != null) {
                    Body(
                        candidate.mode.title +
                            "　" +
                            candidate.fields.filter { it.isNotBlank() }.joinToString(" · "),
                    )
                    LightAction("核对后采用这些条件") { switchTo(candidate, "原句候选") }
                } else if (parent.localOnly) Caption("保密资料只留返回位置。请手动填写条件，实验输入不随分享、同步或备份带出。")
                else Caption("没有找到能可靠读取的式子或位移，请按原文核对后手填。")
            } else Caption("原句已变更或暂停。不再读取来源，保留你已确认的条件和个人复盘。")
            Caption("从原题进入的实验只存本机，不随同步或备份带出。")
        }
    }
    if (ready) LabCheckPanel(w, position, allowed && !failed, false, { focused = it }, ::change)
    Panel {
        ExperimentMode.entries.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                pair.forEach { m ->
                    Choose(m.title, mode == m, Modifier.weight(1f)) {
                        if (mode != m) switchTo(LabInput(m), "本人输入")
                    }
                }
            }
        }
        Body(mode.help, 14, Sub)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Link("试用示例") { switchTo(LabInput(mode, mode.samples), "示例") }
            Link("重置输入") { switchTo(LabInput(mode), "本人输入") }
        }
        key(mode) {
            mode.labels.forEachIndexed { i, name ->
                val current = w.input.fields[i]
                fun edit(v: String) {
                    val all = w.input.fields.toMutableList()
                    all[i] = v
                    change(w.copy(input = LabInput(mode, all), basis = "本人输入"))
                }
                var drag by remember(current) { mutableStateOf<Float?>(null) }
                Field(
                    drag?.let { LabMath.number(it.toDouble()) } ?: current,
                    { edit(it) },
                    name,
                    mode.samples[i].ifEmpty { "仅数字，用逗号、空格或换行分隔" },
                    lines = if (mode == ExperimentMode.MATRIX && i < 2 || i == 4) 2 else 1,
                    max = if (i == 4) 2300 else 140,
                )
                if (i in mode.axes) {
                    val (range, steps) =
                        when (mode) {
                            ExperimentMode.CIRCUIT ->
                                if (i == 2) (1f..1000f) to 998 else (.1f..10f) to 98
                            ExperimentMode.MOTION -> (-20f..20f) to 79
                            else -> (-10f..10f) to 79
                        }
                    val parsed = current.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f
                    Slider(
                        value = (drag ?: parsed).coerceIn(range),
                        onValueChange = { drag = it },
                        valueRange = range,
                        steps = steps,
                        modifier =
                            Modifier.fillMaxWidth().semantics {
                                contentDescription = "滑动调节" + name
                            },
                        onValueChangeFinished = {
                            drag?.let { edit(LabMath.number(round(it * 100.0) / 100.0)) }
                            drag = null
                        },
                    )
                }
            }
        }
        Field(w.prediction, { change(w.copy(prediction = it)) }, "预测这次的变化", mode.ask, 2, max = 280)
        Caption(w.basis + " · " + w.history.size + " / 24 轮")
        Action("计算并核对", enabled = !failed) {
            try {
                val result = w.execute()
                change(result)
                position = result.history.lastIndex
                revealed = 1
            } catch (t: IllegalArgumentException) {
                error = t.message ?: "请核对输入。"
            }
        }
        if (error.isNotEmpty()) Body(error, 14, Red)
    }
    if (row != null) {
        val result = remember(row) { row.replay() }
        Panel {
            Label("第 " + (position + 1) + " / " + w.history.size + " 轮 · " + row.input.mode.title)
            Caption(
                formatTime(row.at) +
                    " · " +
                    row.basis +
                    if (row.input != w.input) " · 上方输入与此轮不同" else "",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (position > 0)
                    Link("回看上一轮") {
                        position--
                        revealed = 1
                    }
                if (position < w.history.lastIndex)
                    Link("回看下一轮") {
                        position++
                        revealed = 1
                    }
            }
            Body("当时的预测　" + row.prediction)
            if (prev != null) {
                Caption("上轮　" + prev.input.fields.take(4).joinToString(" · "))
                Body(prev.summary, 15)
            }
            Panel(bg = Night, pad = 12) {
                Caption("本轮　" + row.input.fields.take(4).joinToString(" · "), color = Bud)
                Body(row.summary, 17, PaperWhite)
            }
            if (prev != null) Body(prev.input.diff(row.input), 14, Ochre)
            if (result != null) {
                ExperimentPlot(
                    result.lines,
                    if (row.input.mode == ExperimentMode.CIRCUIT) "时间（ms） / 电压（V）" else "输入对应的图形",
                    row.input.mode == ExperimentMode.MATRIX,
                )
                if (result.spectrum.isNotEmpty()) ExperimentPlot(result.spectrum, "单边频谱 · Hz / V")
                result.steps.take(revealed).forEachIndexed { i, line ->
                    Body((i + 1).toString() + "  " + line, 15)
                }
                if (result.caution.isNotBlank()) Caption(result.caution)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (revealed > 1) Link("退一步") { revealed-- }
                    if (revealed < result.steps.size) Link("看下一步") { revealed++ }
                    Link("复用这组输入") { switchTo(row.input, row.basis) }
                }
            } else Caption("当前规则不能复现旧值，保留原记录，重新试算后再引用。", color = Red)
            if (result != null && !ready)
                LabCheckPanel(w, position, allowed && !failed, false, { focused = it }, ::change)
            Field(w.why, { change(w.copy(why = it)) }, "这几轮的差异说明", "哪项假设改变了结论？", 2, max = 600)
            var ask by remember(row) { mutableStateOf(false) }
            var question by remember(row) { mutableStateOf("") }
            var waiting by remember(row) { mutableStateOf(false) }
            LightAction(if (ask) "收起追问" else "带着差异追问") { ask = !ask }
            if (ask) {
                val detail = w.summaryAt(position)
                Body(detail, 14, Sub)
                Field(question, { question = it }, "准备追问", "先把哪一处差别讲清楚？", max = 280)
                Caption("以上文字将另存为仅本机的疑问，可以进入分步辅导。不会自动发给模型。")
                Action(
                    "确认存为本机疑问",
                    enabled = question.isNotBlank() && !waiting && result != null && !failed,
                ) {
                    val target =
                        Entry(
                            question = question.trim(),
                            source = detail,
                            course = "我的实验",
                            protected = true,
                        )
                    val nonce = vm.route.nonce
                    waiting = true
                    vm.job {
                        try {
                            insert(target)
                            if (vm.route.nonce == nonce) vm.go(Place.GUIDE, target.id)
                        } finally {
                            waiting = false
                        }
                    }
                }
            }
        }
        Link("保留记录，另做一次") {
            vm.newLab(
                LabNote(experiment = w.copy(history = emptyList(), prediction = "", why = "")),
            )
        }
    }
}

@Composable
private fun ExperimentPlot(series: List<LabSeries>, label: String, square: Boolean = false) {
    val points = series.flatMap { it.dots }
    var left = minOf(0.0, points.minOf { it.first })
    var right = maxOf(0.0, points.maxOf { it.first })
    var bottom = minOf(0.0, points.minOf { it.second })
    var top = maxOf(0.0, points.maxOf { it.second })
    if (left == right) {
        left = -1.0
        right = 1.0
    }
    if (bottom == top) {
        bottom = -1.0
        top = 1.0
    }
    if (square) {
        val x = (left + right) / 2
        val y = (top + bottom) / 2
        val unit = max((right - left) / 304, (top - bottom) / 160)
        left = x - unit * 152
        right = x + unit * 152
        top = y + unit * 80
        bottom = y - unit * 80
    }
    val axis =
        "横轴 " +
            LabMath.number(left) +
            " 至 " +
            LabMath.number(right) +
            "　纵轴 " +
            LabMath.number(bottom) +
            " 至 " +
            LabMath.number(top)
    val colors = listOf(Pine, Ochre, Color(0xff5841b1))
    Label(label, 14)
    Canvas(
        Modifier.fillMaxWidth().aspectRatio(340f / 194f).semantics {
            contentDescription = label + "，" + axis
        },
    ) {
        val sx = size.width / 340f
        val sy = size.height / 194f
        fun x(v: Double) = (18 + 304 * (v - left) / (right - left)).toFloat() * sx
        fun y(v: Double) = (176 - 160 * (v - bottom) / (top - bottom)).toFloat() * sy
        fun point(p: LabPoint) = Offset(x(p.first), y(p.second))
        drawRect(Color(0xfff5f8f3))
        for (i in 0..8) {
            val a = (18 + 38 * i) * sx
            val b = (16 + 20 * i) * sy
            drawLine(Mist, Offset(a, 16 * sy), Offset(a, 176 * sy), sx)
            drawLine(Mist, Offset(18 * sx, b), Offset(322 * sx, b), sy)
        }
        if (series.first().label == "f(x)") {
            val l = series.last().dots.first()
            val r = series.last().dots.last()
            val a = min(l.first, r.first)
            val b = max(l.first, r.first)
            val shade = Path()
            shade.moveTo(x(a), y(0.0))
            val values =
                (series.first().dots.filter { it.first > a && it.first < b } + listOf(l, r))
                    .sortedBy { it.first }
            for (p in values) shade.lineTo(x(p.first), y(p.second))
            shade.lineTo(x(b), y(0.0))
            shade.close()
            drawPath(shade, Color(0x8092cfaf))
        }
        drawLine(Sub, Offset(x(0.0), 16 * sy), Offset(x(0.0), 176 * sy), sx)
        drawLine(Sub, Offset(18 * sx, y(0.0)), Offset(322 * sx, y(0.0)), sy)
        series.forEachIndexed { i, row ->
            val path = Path()
            row.dots.forEachIndexed { j, v ->
                val p = point(v)
                if (j == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            val dash =
                when (i) {
                    0 -> null
                    1 -> PathEffect.dashPathEffect(floatArrayOf(7 * sx, 4 * sx))
                    else -> PathEffect.dashPathEffect(floatArrayOf(2 * sx, 3 * sx))
                }
            drawPath(
                path,
                colors[i],
                style = Stroke(width = (if (i == 0) 2.7f else 2.1f) * sx, pathEffect = dash),
            )
            if (row.dots.size < 10)
                row.dots.forEachIndexed { j, v ->
                    drawCircle(colors[i], if (j == row.dots.lastIndex) 4 * sx else 2.8f, point(v))
                }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        series.forEachIndexed { i, r ->
            Caption(listOf("━ ", "┅ ", "┄ ")[i] + r.label, Modifier.weight(1f), color = colors[i])
        }
    }
    Caption(axis)
}
