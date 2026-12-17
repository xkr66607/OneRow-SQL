package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun SelectPassage(p: Passage, on: Boolean, action: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .clip(Mini)
            .background(if (on) Bud else Milk)
            .semantics { selected = on }
            .clickable(onClick = action)
            .padding(13.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            if (on) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            null,
            Modifier.size(21.dp),
            Pine,
        )
        Body("${p.id}   ${p.text}", 14, if (on) Pine else Ink)
    }
}

@Composable
fun CitationPanel(vm: StudyModel, e: Entry, s: Shelf, linked: List<Entry>) {
    var confirm by remember { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    if (e.edits.isNotEmpty()) {
        val x = e.edits.last()
        Panel(bg = if (e.reviewSource) Sand else Bud) {
            Label(if (e.reviewSource) "需要你复核" else "原文更正记录")
            Caption("${x.segment} · ${formatTime(x.on)} · ${x.reason}")
            Body("“${x.old}”  →  “${x.replacement}”")
            if (e.reviewSource) {
                Body("暂不安排这条记录的复测。原答、收藏和手动计划都已保留。")
                if (e.answer.isNotBlank()) {
                    Label("仍保留你的原稿", 14)
                    Body(e.answer, 14)
                }
                LightAction("原稿仍成立，恢复使用", Modifier.fillMaxWidth()) { confirm = true }
                Link("修改参考答案") { vm.go(Place.REVISE, e.id) }
            }
            if (e.edits.size > 1) {
                Link(if (expanded) "收起更早记录" else "展开更早的更正") { expanded = !expanded }
                if (expanded)
                    e.edits.dropLast(1).asReversed().forEach { p ->
                        Caption("${formatTime(p.on)} · ${p.old} → ${p.replacement} · ${p.reason}")
                    }
            }
        }
    }
    if (confirm)
        Confirm(
            "确认原稿仍成立？",
            "将继续使用原有判断和复习安排。只确认当前条目，不替其他引用作决定。",
            "确认保留",
            close = { confirm = false },
        ) {
            vm.edit(e) { it.copy(reviewSource = false) }
        }
    if (e.links.isNotEmpty()) {
        Panel {
            Label(if (e.compare) "主张与依据" else "引用的原句")
            if (e.compare) {
                Body(e.answer)
                Evidence.describe(e.links).forEach { Caption(it) }
            }
            e.links.forEach { ref ->
                val origin = s.entry(ref.ownerId)
                Separation()
                if (e.compare)
                    Caption(
                        "${ref.nature.label}  ·  ${ref.relation.label}  ·  " +
                            ref.origin.ifBlank { "出处待核实" },
                    )
                Body(ref.quote, 14)
                if (origin != null && origin.accessible) {
                    Link("${origin.course} · ${ref.segment}  返回原页") {
                        vm.go(Place.SOURCE, origin.id)
                    }
                } else Caption("原件已移除，仅保留本人的摘录。")
            }
        }
    }
    if (linked.isNotEmpty())
        Panel {
            Label("引用这份材料的记录 · ${linked.size}")
            linked.forEach { x ->
                LineItem(
                    if (!x.accessible) "已停用记录" else if (x.protected) "保密记录" else x.question,
                    Icons.Outlined.Link,
                    if (!x.accessible) "关联材料已停用"
                    else if (x.protected) "仅本机" else if (x.reviewSource) "等待复核" else x.course,
                ) {
                    vm.item(x.id)
                }
            }
        }
}

@Composable
fun ComparePage(vm: StudyModel, s: Shelf) {
    val options = s.items.filter { Evidence.eligible(it) }
    var refs by remember { mutableStateOf(listOf<Reference>()) }
    var query by rememberSaveable { mutableStateOf("") }
    var conclusion by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf("") }
    var active by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val owner = options.firstOrNull { it.id == active }
    val count = refs.map { it.ownerId }.distinct().size
    fun change(index: Int, r: Reference) {
        refs = refs.toMutableList().apply { this[index] = r }
    }
    FlowPage(
        vm,
        "多源对读",
        footer = {
            Foot {
                Action(
                    "保存对读笔记",
                    Modifier.fillMaxWidth(),
                    enabled =
                        !saving &&
                            count >= 2 &&
                            query.isNotBlank() &&
                            conclusion.isNotBlank() &&
                            limit.isNotBlank(),
                ) {
                    saving = true
                    vm.job {
                        try {
                            val result = Evidence.compare(s, refs, query, conclusion, limit)
                            insert(result)
                            vm.replace(Place.ITEM, result.id)
                        } finally {
                            saving = false
                        }
                    }
                }
            }
        },
    ) {
        Head("几份材料，几个出处？")
        Body("至少选两份含文字的个人材料。点选支持或质疑你观点的原句，再追溯最初的记录人。", 14, Sub)
        Field(query, { query = it }, "你想验证的主张", "例如 新制度实施后，结果是否改变？", 2, max = 300)
        if (options.size < 2) {
            Notice("目前有 ${options.size} 份可用材料。请先输入一段原文，或识别纸页后保存。示例与嵌套引用不会列在这里。", tone = Sand)
            LightAction("添加材料", Modifier.fillMaxWidth()) { vm.go(Place.CAPTURE) }
        }
        Panel {
            Label("选择材料 · 已选 $count 份")
            options.forEach { row ->
                val selected = owner?.id == row.id
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Mini)
                        .clickable { active = if (selected) "" else row.id }
                        .padding(vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Label(row.question, 15, lines = 2)
                        Caption("${row.course}  ·  已引 ${refs.count{it.ownerId==row.id}} 句")
                    }
                    Icon(
                        if (selected) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                        null,
                        tint = Pine,
                    )
                }
                if (selected)
                    Tutor.lines(row).forEach { passage ->
                        val existing = refs.firstOrNull {
                            it.ownerId == row.id && it.segment == passage.id
                        }
                        SelectPassage(passage, existing != null) {
                            if (existing != null) refs = refs - existing
                            else if (refs.size < 12) refs = refs + Evidence.cite(row, passage)
                            else vm.notice("一次对读最多选择 12 句。")
                        }
                    }
            }
        }
        refs.forEachIndexed { index, r ->
            Panel {
                Caption("材料 ${index+1}    ·    ${s.entry(r.ownerId)?.course}    ·    ${r.segment}")
                Body(r.quote)
                Field(
                    r.origin,
                    { change(index, r.copy(origin = it)) },
                    "最初出处",
                    "同一份记录请使用相同名称",
                    max = 100,
                )
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Nature.entries.forEach { n ->
                        Choose(n.label, n == r.nature) { change(index, r.copy(nature = n)) }
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Relation.entries.forEach { d ->
                        Choose(d.label, d == r.relation) { change(index, r.copy(relation = d)) }
                    }
                }
            }
        }
        if (refs.isNotEmpty()) {
            Notice(Evidence.describe(refs).joinToString("\n"), "按你填写的出处归组")
            if (refs.any { s.entry(it.ownerId)?.protected == true })
                Notice("有保密材料，整条对读笔记仅可在本机使用。", tone = Sand)
        }
        Field(conclusion, { conclusion = it }, "你的结论", "解释引用的原句如何支持或质疑主张。", 3)
        Field(limit, { limit = it }, "局限与待核实之处", "哪一点还不能确认？需要什么记录？", 2)
    }
}

@Composable
fun CorrectSource(vm: StudyModel, s: Shelf, e: Entry) {
    val lines = remember(e.source) { Tutor.lines(e) }
    var code by rememberSaveable { mutableStateOf(lines.firstOrNull()?.id.orEmpty()) }
    var before by rememberSaveable { mutableStateOf("") }
    var after by rememberSaveable { mutableStateOf("") }
    var why by rememberSaveable { mutableStateOf("") }
    var confirm by remember { mutableStateOf<Impact?>(null) }
    val valid = before.isNotBlank() && after.isNotBlank() && why.isNotBlank()
    val preview =
        remember(s, code, before, after, why) {
            if (valid)
                runCatching {
                    SourceChanges.preview(
                        s,
                        e.id,
                        e.version,
                        code,
                        before.trim(),
                        after.trim(),
                        why.trim(),
                    )
                }
                    .getOrNull()
            else null
        }
    FlowPage(
        vm,
        "更正原文",
        footer = {
            Foot {
                Action("核对全部变化", Modifier.fillMaxWidth(), enabled = preview != null) {
                    confirm = preview
                }
            }
        },
    ) {
        Head("先查清这一处会影响谁")
        Body("仅在本人已经核实的情况下替换文字。保留原图或 PDF，各条引用按选中的具体句子核查。", 14, Sub)
        lines.forEach { p ->
            SelectPassage(p, p.id == code) {
                code = p.id
                before = ""
                after = ""
            }
        }
        Field(before, { before = it }, "原句中需要更正的词或数字", "应在上面选中的句子中只出现一次", max = 300)
        Field(after, { after = it }, "更正为", max = 300)
        Field(why, { why = it }, "谁在何时更正，有什么依据？", lines = 2, max = 500)
        if (valid && preview == null)
            Notice("需要唯一匹配选中句中原有的字词，并保持原句分段。请检查是否漏写数字、改了标点或新旧值相同。", tone = Sand)
        if (preview != null) {
            Notice(
                "${preview.fixed} 张精确匹配卡片将重新核对，${preview.waiting} 条记录将请作者复核，${preview.unaffected} 条其他引用不受影响。",
                "更正预览",
            )
            preview.changes.forEach { x ->
                Panel {
                    Label(x.question, 16)
                    if (x.reviewSource) Caption("保留原稿，等你确认后再用于复习。")
                    else {
                        Caption(x.revisions.last().message)
                        val old = s.entry(x.id)!!
                        x.attempts.forEach { a ->
                            Body(
                                "${a.submitted.response}    ${old.grade(a).result.label} → ${x.grade(a).result.label}",
                                14,
                            )
                        }
                    }
                }
            }
            if (preview.source.reviewSource) Caption("原材料对应的练习也将保留原稿，等待核实。")
        }
    }
    confirm?.let { impacted ->
        Confirm(
            "应用已核实的更正？",
            "“$before” 改为 “$after”。会更新 ${impacted.changes.size} 条明确关联的记录。另存的独立文字副本不变。",
            "确认更正",
            close = { confirm = null },
        ) {
            vm.job {
                correct(impacted.source.edits.last(), impacted)
                vm.back()
                vm.notice("原文已更正，旧版本变化可查")
            }
        }
    }
}
