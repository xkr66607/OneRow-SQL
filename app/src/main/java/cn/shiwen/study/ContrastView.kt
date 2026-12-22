package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*

@Composable
fun ContrastView(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter, add: () -> Unit) {
    val pins = p.displayPins()
    if (pins.isEmpty()) return
    val lines = remember(pins, s.items) { pins.map { it.excerpt(s) } }
    val pair =
        remember(lines) {
            val a = lines.firstOrNull()
            val b = lines.getOrNull(1)
            if (a != null && b != null) PassageCompare.inspect(a.text, b.text) else null
        }
    val rows = pins.map { q -> p.rounds.find { it.ref == q } }
    val saved = rows.all { it != null }
    val current = p.comparisonOf(pins)
    val source = current?.source ?: "unknown"
    val origins = remember(p.rounds, p.comparisons, s.items) { p.originMap(s) }
    val disputed = rows.any { it?.id in origins.conflicts }
    val groups = rows.mapNotNull { origins.names[it?.id] }.filter { it.isNotBlank() }
    val linked = groups.size == 2 && groups.first() == groups.last()
    val stale = lines.any { it == null }
    val manual =
        rows.filterNotNull().any { it.family.isNotBlank() && !it.family.startsWith("学生确认同源 · ") }
    fun write(change: (Project, Shelf) -> Project) {
        vm.job {
            project(p.id) { now ->
                check(!now.archived && now.displayPins() == pins)
                change(now, shelf.value)
            }
        }
    }
    Label(if (pair != null) "把两句放在一起读" else "先留住这句话", 16)
    Caption("对照阅读 · " + if (saved) "已存依据" else "待确认，可在原文换句")
    if (saved && p.rounds.size > 2) {
        val available =
            remember(p.rounds, s.items) {
                p.rounds.withIndex().filter { it.value.ref?.lookup(s) != null }
            }
        if (available.size > 2) {
            var switching by remember { mutableStateOf(false) }
            Link(if (switching) "收起切换" else "切换已存依据 · ${available.size} 条") {
                switching = !switching
            }
            if (switching) {
                Caption("每组判断按原样保留，切换后只显示当前这组。")
                listOf("甲", "乙").forEachIndexed { i, side ->
                    val choices = available.filter { it.value.ref?.id != pins.getOrNull(1 - i)?.id }
                    val active = choices.indexOfFirst { it.value.id == rows.getOrNull(i)?.id }
                    Choices(choices.map { "换" + side + " · 材料 " + (it.index + 1) }, active) { j ->
                        val chosen = choices[j].value
                        write { old, shelf ->
                            val pin = checkNotNull(chosen.ref)
                            check(
                                pin.lookup(shelf) != null &&
                                    old.rounds.any { it.id == chosen.id && it.ref == pin },
                            )
                            val selected = pins.toMutableList()
                            if (i < selected.size) selected[i] = pin else selected.add(pin)
                            old.copy(
                                preview = selected,
                                focusId = chosen.id,
                                highlights = emptyList(),
                                upstream = "",
                                interview = false,
                            )
                        }
                    }
                }
            }
        }
    }
    lines.forEachIndexed { i, line ->
        val tag = if (i == 0) "甲" else "乙"
        val facts = if (i == 0) pair?.a else pair?.b
        Column(
            Modifier.fillMaxWidth()
                .background(if (i == 0) PaperWhite else Sky, Mini)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (line == null) Caption("旧版已更改、删除或受限，暂停展示原句。", color = Ochre)
            else {
                val e = line.e
                val place =
                    when {
                        e.anchor.recording.isNotBlank() -> " · " + stamp(e.anchor.markMs)
                        e.anchor.image.isNotBlank() -> " · 第 " + e.anchor.page + " 页"
                        else -> ""
                    }
                Caption(
                    tag +
                        "　" +
                        e.anchor.fileLabel.ifBlank { e.question } +
                        place +
                        " · v" +
                        line.pin.version +
                        " · S" +
                        (line.pin.segment + 1),
                )
                Text(
                    buildAnnotatedString {
                        append(line.text)
                        if (facts != null)
                            listOf(facts.measure, facts.source, facts.trend)
                                .filter { it.isNotEmpty() }
                                .forEach { token ->
                                    val at = line.text.indexOf(token)
                                    if (at >= 0)
                                        addStyle(
                                            SpanStyle(background = Color(0xfff5e19d)),
                                            at,
                                            at + token.length,
                                        )
                                }
                    },
                    fontSize = 17.sp,
                    lineHeight = 26.sp,
                    color = Ink,
                )
                var context by
                    rememberSaveable(line.pin.id, line.pin.segment) { mutableStateOf(false) }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Link("回原文 " + tag) {
                        vm.job {
                            val id = rows[i]?.id
                            if (id != null) project(p.id) { it.copy(focusId = id) }
                            vm.openEvidence(p.id, line.pin, paired = true)
                        }
                    }
                    if (line.before != null || line.after != null)
                        Link("上下文") { context = !context }
                }
                if (context) {
                    line.before?.let { Body("上句　" + it, 14, Sub) }
                    line.after?.let { Body("下句　" + it, 14, Sub) }
                }
            }
        }
    }
    if (stale) Notice("有原件不可用，暂停判断关联。更正只影响引用这份原件的段落。", tone = Sand)
    else if (pair != null) {
        Caption("本机规则 · 仅识别两句中的明确信息")
        Body(pair.finding)
        if (pair.source.isNotBlank())
            Body("两处都引用了「" + pair.source + "」，可能用了同一份数据。先核实版本和出处。", 14, Ochre)
        var more by rememberSaveable { mutableStateOf(false) }
        Link("对象、样本、时间和方法") { more = !more }
        if (more) {
            val a = pair.a
            val b = pair.b
            listOf(
                    Triple("原句", "甲", "乙"),
                    Triple("指标", a.measure, b.measure),
                    Triple("基期", a.basis, b.basis),
                    Triple("对象", a.group, b.group),
                    Triple("样本", a.sample, b.sample),
                    Triple("时间", a.period, b.period),
                    Triple("方法", a.method, b.method),
                )
                .forEach { (name, x, y) ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Caption(name, Modifier.weight(.65f))
                        Caption(x.ifBlank { "未识别" }, Modifier.weight(1f))
                        Caption(y.ifBlank { "未识别" }, Modifier.weight(1f))
                    }
                }
            Caption("原句未识别到的项目，请看上下文，在证据表补正。不能据此认定全文没有披露。")
        }
        if (!manual) {
            val choices = listOf("same", "different", "unknown")
            if (pair.source.isNotBlank()) Caption("是否来自同一份材料？")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("同一来源", "不同来源", "暂不确定").forEachIndexed { i, label ->
                    Choose(label, choices[i] == source, Modifier.weight(1f)) {
                        write { q, shelf -> q.confirmOrigin(shelf, choices[i]) }
                    }
                }
            }
            Caption(
                when {
                    disputed -> "多组来源标注互相矛盾，已暂停合并。请切换已存依据，核对后再改。"
                    linked && source == "unknown" -> "其他两两标注连接到同一来源，当前两句尚未单独核对。"
                    source == "same" -> "本人核对 · 同源转述，不能重复计作独立支持。"
                    source == "different" -> "本人标注来源不同，数据独立性仍需核对。"
                    else -> "上游待核实，不能当作两份独立证据。"
                },
            )
        } else Caption("以证据表中手动填写的上游来源为准。")
    } else Caption("可单独收藏，不用先写研究问题。再加一份原文，就能比较两句的统计口径和来源。")
    if (!stale && !saved) Action("加入对照") { write { q, shelf -> q.addEvidence(shelf, pins) } }
    if (!stale && pair == null && saved) LightAction("加第二份原文") { add() }
    if (saved) {
        if (!stale)
            key(pins) {
                ProjectText(current?.thought.orEmpty(), "我的判断", "写下这组材料能说明什么，也可以先留疑问。", 2, 2000) { v
                    ->
                    write { q, shelf -> q.updateComparison(shelf, pins) { it.copy(thought = v) } }
                }
            }
        else current?.thought?.takeIf { it.isNotBlank() }?.let { Body("我的判断　" + it, 14) }
        current?.note?.takeIf { it.isNotBlank() }?.let { Body("已存笔记　" + it, 14, Sub) }
        if (!stale) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                if (!current?.thought.isNullOrBlank())
                    Link("存到笔记") {
                        write { q, shelf ->
                            q.updateComparison(shelf, pins) { it.copy(note = it.thought.trim()) }
                        }
                    }
                if (p.manuscript?.draft?.paragraphs?.any { it.id == current?.reported } == true)
                    Link("查看报告") { vm.go(Place.PROJECT, p.id, "paper/正文") }
                else Link("加入报告") { write { q, shelf -> q.includeInReport(shelf) } }
            }
            Caption("加入报告只带本人判断和依据编号，默认标为背景。")
        }
    }
}
