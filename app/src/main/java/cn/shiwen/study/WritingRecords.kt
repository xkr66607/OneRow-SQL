package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
private fun MeasurementsChart(s: ReadingStats, unit: String) {
    val valid = s.rows.mapNotNull { it.value }
    val low = minOf(0.0, valid.minOrNull() ?: 0.0)
    val high = maxOf(0.0, valid.maxOrNull() ?: 0.0)
    val range = if (high > low) high - low else 1.0
    Panel(bg = Bud) {
        Label(s.rows.size.toString() + " 行 · " + unit.ifBlank { "单位待补" }, 15)
        Canvas(
            Modifier.fillMaxWidth().height(125.dp).semantics { contentDescription = s.summary },
        ) {
            fun y(v: Double) = 8f + ((high - v) / range * (size.height - 24)).toFloat()
            drawLine(Sub, Offset(8f, y(0.0)), Offset(size.width - 8, y(0.0)), 1.4f)
            val rad = if (s.rows.size > 65) 3f else 7f
            s.rows.forEachIndexed { i, r ->
                val x = 8 + (size.width - 16) * i / maxOf(1, s.rows.size - 1)
                val value = r.value
                if (value == null) {
                    val a = size.height - 7
                    drawLine(Ochre, Offset(x - 4, a - 4), Offset(x + 4, a + 4), 2.5f)
                    drawLine(Ochre, Offset(x - 4, a + 4), Offset(x + 4, a - 4), 2.5f)
                } else {
                    val color = if (r.excluded) Sub else if (r.unusual) Ochre else Pine
                    val top = Offset(x, y(value))
                    drawLine(color, Offset(x, y(0.0)), top, 2f)
                    drawCircle(color, rad, top)
                    if (r.excluded) drawCircle(Bud, rad * .67f, top)
                }
            }
        }
        Body("空心为手动排除，橙色为离群候选，× 表示无读数。", 14, Sub)
        Label("原始有效值 · " + s.before.display, 15)
        Label("筛选副本 · " + s.after.display, 15, Pine)
        Body(s.summary, 15)
    }
}

@Composable
fun RecordSheet(w: WritingDesk) {
    val m = w.m
    var chosen by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(false) }
    val entry = m.runs.find { it.id == chosen }
    val v = entry ?: m.recording
    fun change(fn: (DataRun) -> DataRun) = w.write { it.copy(recording = fn(it.recording)) }
    Section("实验记录", "继续录入") {
        chosen = ""
        open = false
    }
    if (m.runs.isNotEmpty()) {
        Link(if (open) "收起记录" else "已保留的实验 · " + m.runs.size) { open = !open }
        if (open)
            m.runs.forEachIndexed { i, x ->
                Link((i + 1).toString() + " · " + x.name + " · " + stamp(x.at)) {
                    chosen = x.id
                    open = false
                }
            }
    }
    key(v.id) {
        var at by rememberSaveable { mutableIntStateOf(0) }
        val s = remember(v.raw, v.omitted) { runCatching { v.inspect() }.getOrNull() }
        val block =
            v.links.map { w.p.sourceProblem(w.shelf, it) }.firstOrNull { it != "" } ?: v.issue()
        if (entry != null) {
            Label(v.name, 18)
            Body(v.condition)
            Notice(if (block.isNotBlank()) "引用已失效，原记录暂不用于输出。" else "已存档的记录只读。可以保留失败记录，再录一次。")
        } else {
            ProjectText(v.name, "测量名称", max = 180) { x -> change { it.copy(name = x) } }
            ProjectText(v.unit, "测量单位", "分钟", max = 30) { x -> change { it.copy(unit = x) } }
            ProjectText(v.condition, "测量条件", "采样时段和对象", max = 180) { x ->
                change { it.copy(condition = x) }
            }
            Body("从表格粘贴两列，不含表头。编号和读数用逗号或制表符分隔。使用脱敏数据，留空表示缺失。", 15, Sub)
            var issue by remember { mutableStateOf("") }
            var raw by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(v.raw, raw) { if (v.raw == raw) raw = null }
            var proposed by remember { mutableStateOf<String?>(null) }
            fun replace(x: String) {
                raw = x
                at = 0
                issue = ""
                change { it.copy(raw = x, omitted = emptyList(), why = "") }
            }
            Field(
                raw ?: v.raw,
                { s ->
                    when {
                        s.length > 16000 || s.lines().size > 1000 ->
                            issue = "原文未变。请按 1000 行、16000 字以内分批录入。"
                        v.omitted.isNotEmpty() -> proposed = s
                        else -> replace(s)
                    }
                },
                "原始数据",
                "A01,2.7\nA02,\nA03,0",
                lines = 5,
                max = 16001,
            )
            proposed?.let { x ->
                Confirm("行号会改变", "要更新原文并清空副本筛选标记？", "清空标记并更新", close = { proposed = null }) {
                    replace(x)
                }
            }
            if (issue != "") Body(issue, 14, Red)
        }
        if (s != null && s.rows.isNotEmpty()) {
            MeasurementsChart(s, v.unit)
            Body("至少四个有效值时用 1.5 倍四分位距标记离群候选。重复与离群仍计入均值，勾选后才从副本排除。", 14, Sub)
            val index = minOf(at, (s.rows.size - 1) / 15)
            s.rows.drop(index * 15).take(15).forEach { r ->
                val name = "第 " + (r.row + 1) + " 行"
                val flags =
                    listOf(r.issue, if (r.duplicate) "重号" else "", if (r.unusual) "离群" else "")
                        .filter { it.isNotBlank() }
                        .joinToString(" · ")
                if (entry == null && r.value != null)
                    Toggle("排除" + name, r.excluded, r.raw + "　" + flags) { omit ->
                        change {
                            it.copy(
                                omitted =
                                    if (omit) (it.omitted + r.row).distinct()
                                    else it.omitted - r.row,
                            )
                        }
                    }
                else
                    Body(
                        name + "　" + r.raw + "　" + flags + if (r.excluded) " · 已排除" else "",
                        15,
                        if (r.issue.isBlank()) Ink else Ochre,
                    )
                HorizontalDivider(color = Mist)
            }
            if (s.rows.size > 15)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (index > 0) Link("上一页") { at = index - 1 }
                    if ((index + 1) * 15 < s.rows.size) Link("下一页") { at = index + 1 }
                }
        }
        if (entry == null) {
            if ((s?.removed ?: 0) > 0)
                ProjectText(v.why, "排除原因", max = 180) { x -> change { it.copy(why = x) } }
            ProjectText(v.observed, "实际观察", lines = 2, max = 1200) { x ->
                change { it.copy(observed = x) }
            }
            ProjectText(v.failure, "失败原因", "读数全部无效时必填", lines = 2, max = 1200) { x ->
                change { it.copy(failure = x) }
            }
            ProjectText(v.next, "下次补测", lines = 2, max = 1200) { x -> change { it.copy(next = x) } }
            ClaimLinks(w, v.links, "这组数据依赖的材料") { op -> change { it.copy(links = op(it.links)) } }
            if (block.isNotEmpty()) Body(block, 14, Ochre)
            var busy by remember { mutableStateOf(false) }
            Action("保留这次实验", enabled = block.isEmpty() && !busy && m.runs.size < 60) {
                busy = true
                w.vm.job {
                    try {
                        project(w.p.id) { p ->
                            val b = checkNotNull(p.manuscript)
                            check(
                                b.recording.id == v.id &&
                                    b.recording.links.all {
                                        p.sourceProblem(shelf.value, it) == ""
                                    },
                            )
                            p.copy(manuscript = b.retainRun())
                        }
                        chosen = v.id
                        w.vm.notice("原始数据和排除理由已保存")
                    } finally {
                        busy = false
                    }
                }
            }
        } else {
            if (v.why.isNotBlank()) Body("排除原因　" + v.why)
            if (v.observed.isNotBlank()) Body("实际观察　" + v.observed)
            if (v.failure.isNotBlank()) Body("失败原因　" + v.failure)
            if (v.next.isNotBlank()) Body("下次补测　" + v.next)
            LightAction("回到录入页") { chosen = "" }
        }
    }
}

@Composable
fun IdeaSheet(w: WritingDesk) {
    val m = w.m
    val v = m.thought
    fun change(op: (IdeaRecord) -> IdeaRecord) = w.write { it.copy(thought = op(it.thought)) }
    Head("从疑问到课题", 20)
    Body(w.p.goal)
    Body("可先打开关联依据，对照笔记或论文。这里未联网查新。", 14, Sub)
    key(v.origin, v.at) { IdeaCapture(w) }
    val paths =
        listOf(
            "换个条件" to "只改变一个条件，原来的观察还会发生吗？",
            "追查反例" to "哪些与预期相反的记录解释不了？",
            "改变测量" to "换一个可直接观察的指标，两次结论还一致吗？",
        )
    var idea by remember { mutableStateOf<IdeaRecord?>(null) }
    fun propose(next: IdeaRecord) {
        if (v.angle.isNotBlank() || v.measure.isNotBlank()) idea = next else change { next }
    }
    idea?.let { x ->
        Confirm("替换编辑中的想法？", "已保存的判断和理由会保留。", "替换", close = { idea = null }) { change { x } }
    }
    DeskOptions(paths.map { it.first }, "") { name ->
        propose(
            v.copy(
                angle = name + " · " + w.p.goal.take(140),
                measure = paths.first { it.first == name }.second,
            ),
        )
    }
    key(v.origin) {
        ProjectText(v.angle, "候选方向", max = 180) { x -> change { it.copy(angle = x) } }
        ProjectText(v.author, "想法作者", max = 180) { x -> change { it.copy(author = x) } }
        ProjectText(v.common, "已有工作", lines = 2, max = 1200) { x -> change { it.copy(common = x) } }
        ProjectText(v.difference, "差异假设", lines = 2, max = 1200) { x ->
            change { it.copy(difference = x) }
        }
        ProjectText(v.counter, "可能的反例", lines = 2, max = 1200) { x ->
            change { it.copy(counter = x) }
        }
        ProjectText(v.measure, "最小验证", lines = 2, max = 1200) { x ->
            change { it.copy(measure = x) }
        }
        ProjectText(v.cost, "需要的资源", max = 180) { x -> change { it.copy(cost = x) } }
        ClaimLinks(w, v.links, "关联依据") { op -> change { it.copy(links = op(it.links)) } }
        DeskOptions(listOf("待验证", "选为课题", "暂时淘汰"), v.status) { x -> change { it.copy(status = x) } }
        ProjectText(v.reason, "保留或淘汰理由", max = 180) { x -> change { it.copy(reason = x) } }
    }
    val issue = v.links.map { w.p.sourceProblem(w.shelf, it) }.firstOrNull { it != "" } ?: v.issue()
    if (issue.isNotEmpty()) Body(issue, 14, Ochre)
    var busy by remember { mutableStateOf(false) }
    val move = v.status == "选为课题"
    Action(
        if (move) "保留并转入正文" else "记录这次判断",
        enabled =
            !busy && issue == "" && m.ideas.size < 100 && (!move || m.draft.paragraphs.size < 36),
    ) {
        busy = true
        val route = w.vm.route
        w.vm.job {
            try {
                var index = -1
                project(w.p.id) { p ->
                    val current = checkNotNull(p.manuscript)
                    check(
                        current.thought.origin == v.origin &&
                            current.thought.links.all { p.sourceProblem(shelf.value, it) == "" },
                    )
                    val next = current.retainIdea()
                    if (next.draft != current.draft) index = next.draft.paragraphs.lastIndex
                    p.copy(manuscript = next)
                }
                if (index >= 0 && w.vm.route == route) w.go("正文", index)
                w.vm.notice("已保留判断与理由")
            } finally {
                busy = false
            }
        }
    }
    if (m.ideas.isNotEmpty()) Section("历次判断")
    m.ideas.asReversed().forEach { x ->
        var show by rememberSaveable(x.at) { mutableStateOf(false) }
        Link(x.status + " · " + x.angle) { show = !show }
        if (show)
            Panel {
                Body(
                    x.author +
                        " · " +
                        stamp(x.at) +
                        " · 同一想法共 " +
                        m.ideas.count { it.origin == x.origin } +
                        " 版",
                    14,
                    Sub,
                )
                listOf(
                        "理由" to x.reason,
                        "已有工作" to x.common,
                        "差异假设" to x.difference,
                        "反例" to x.counter,
                        "验证" to x.measure,
                        "资源" to x.cost,
                    )
                    .forEach { (k, v) -> if (v.isNotBlank()) Body("$k　$v") }
                Body(
                    "关联 " +
                        x.links.size +
                        " 项，其中 " +
                        x.links.count { w.p.sourceProblem(w.shelf, it) != "" } +
                        " 项需核对。",
                    14,
                    Pine,
                )
                Link("在此基础上修订") { propose(x.copy(reason = "")) }
                IdeaInGroup(w, x)
            }
    }
}
