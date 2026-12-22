package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.*

class WritingDesk(val vm: StudyModel, val shelf: Shelf, val p: Project, val m: Manuscript) {
    fun go(tab: String, at: Int = 0) = vm.replace(Place.PROJECT, p.id, "paper/" + tab, at)

    fun write(edit: (Manuscript) -> Manuscript) = vm.job {
        project(p.id) { saved ->
            check(!saved.archived)
            saved.copy(manuscript = edit(checkNotNull(saved.manuscript)))
        }
    }

    fun draft(edit: (PaperDraft) -> PaperDraft) = write { it.copy(draft = edit(it.draft)) }
}

@Composable
fun PaperPage(vm: StudyModel, s: Shelf, p: Project, r: Route) {
    val m = p.manuscript
    if (m == null || p.archived || p.kind != ActivityKind.INQUIRY) {
        FlowPage(vm, "研究与写作") { Notice("请先回到进行中的对读项目。") }
        return
    }
    val w = WritingDesk(vm, s, p, m)
    val tab = r.opt.substringAfter('/')
    val items = listOf("对照", "实测", "想法", "正文", "版本", "答辩", "导出")
    Column(Modifier.fillMaxSize()) {
        Header(vm, "研究与写作") {
            Link("原文") { vm.back() }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Sides),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items.chunked(4).forEach { group ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    group.forEach { item ->
                        Choose(item, item == tab, Modifier.weight(1f)) {
                            if (tab != item) w.go(item)
                        }
                    }
                }
            }
        }
        key(r.nonce) {
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Sides)
                    .padding(top = 16.dp, bottom = 34.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                when (tab) {
                    "对照" -> StudyMatrix(w)
                    "实测" -> RecordSheet(w)
                    "想法" -> IdeaSheet(w)
                    "正文" -> WritePart(w, r.n)
                    "版本" -> PaperHistory(w)
                    "答辩" -> Rehearse(w)
                    "导出" -> PaperExport(w)
                }
            }
        }
    }
}

@Composable
fun DeskOptions(choices: List<String>, current: String, set: (String) -> Unit) {
    choices.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { label ->
                Choose(label, label == current, Modifier.weight(1f)) { set(label) }
            }
        }
    }
}

@Composable
private fun StudyMatrix(w: WritingDesk) {
    val p = w.p
    val s = w.shelf
    var q by rememberSaveable { mutableStateOf("") }
    var form by rememberSaveable { mutableStateOf("") }
    var simulate by rememberSaveable { mutableStateOf("") }
    var n by rememberSaveable(q) { mutableIntStateOf(12) }
    val items =
        remember(p.rounds, s.items, q) {
            p.rounds.indices.filter { i ->
                val r = p.rounds[i]
                val c = r.meta()
                q.isBlank() ||
                    r.problem(s).isBlank() &&
                        listOf(r.family, r.method, c.title, c.author, c.year, c.conditions).any {
                            it.contains(q.trim(), true)
                        }
            }
        }
    Panel(bg = Night) {
        Body("研究问题　/　" + p.rounds.size + " 条依据", 14, Lime)
        Head(p.goal.ifBlank { "先回到项目写下问题" }, 20, color = PaperWhite)
    }
    PaperStatusPanel(w)
    if (p.rounds.isEmpty()) {
        Notice("回到对读项目，导入自己的文章，在原文上圈选证据。")
        return
    }
    Field(q, { q = it }, "查作者、年份、方法或条件", max = 100)
    Body("上游 / 可读范围　　　　样本", 14, Sub)
    items.take(n).forEach { i ->
        val r = p.rounds[i]
        val c = r.meta()
        val issue = r.problem(s)
        Column(
            Modifier.fillMaxWidth().clickable { form = r.id }.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("核对依据 " + (i + 1), 16, Pine)
                Spacer(Modifier.width(10.dp))
                if (issue.isEmpty()) Body("样本 " + c.sample.ifBlank { "未披露" }, 16, Ink)
            }
            if (issue.isEmpty()) {
                Head(r.family.ifBlank { "上游待查" }, 18)
                Body(c.scope + " · " + c.author.ifBlank { "作者待补" } + " " + c.year, 14, Sub)
                Body(c.conditions.ifBlank { r.method.ifBlank { "条件待说明" } }, 15)
            } else Body(issue, 14, Ochre)
        }
        HorizontalDivider(color = Mist)
    }
    if (n < items.size) Link("继续查看") { n += 12 }
    Body("点样本回查原句。转述可能来自同一次测量，表中不自动合计。", 14, Sub)
    Panel(bg = Sand) {
        Head("如果拿走一份来源", 18)
        Body("临时忽略同一上游和同一原件的引用。不会修改原文或评价。", 15)
        items.take(n).forEach { i -> Link("模拟拿走依据 " + (i + 1)) { simulate = p.rounds[i].id } }
        p.rounds
            .find { it.id == simulate }
            ?.let { r ->
                val effects = p.withdrawalPreview(s, r)
                if (effects.isEmpty()) Body("当前草稿没有直接引用这组材料。", 15)
                effects.forEach { x ->
                    Body("第 " + x.number + " 段 · " + x.note + if (x.missingData) "，统计图也需核对" else "")
                    Link("去第 " + x.number + " 段核对") { w.go("正文", x.number - 1) }
                }
                val old =
                    w.m.versions.mapIndexedNotNull { i, v ->
                        if (p.withdrawalPreview(s, r, v.draft).isEmpty()) null
                        else "第 " + (i + 1) + " 版"
                    }
                if (old.isNotEmpty()) Body("也曾引用于 " + old.joinToString("、"), 14, Sub)
            }
    }
    p.rounds.find { it.id == form }?.let { r -> key(r.id) { EditSource(w, r) { form = "" } } }
}

@Composable
private fun EditSource(w: WritingDesk, r: RoundNote, close: () -> Unit) {
    val vm = w.vm
    val p = w.p
    var m by remember { mutableStateOf(r.meta()) }
    var warn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val e = r.ref?.lookup(w.shelf)
    Dialog(onDismissRequest = close) {
        Panel(Modifier.verticalScroll(rememberScrollState())) {
            Head("核对依据 " + (p.rounds.indexOf(r) + 1), 19)
            if (r.ref != null && e == null) Notice("原文已变更或受限。请重新标句。")
            else {
                if (m.scope != "仅题录") r.copy(citation = m).quote(w.shelf)?.let { Body(it) }
                Field(m.title, { m = m.copy(title = it) }, "文献题名", e?.question.orEmpty(), max = 180)
                Field(m.author, { m = m.copy(author = it) }, "作者或机构", max = 180)
                Field(m.year, { m = m.copy(year = it) }, "发表年份", "未知留空", max = 12)
                Field(m.page, { m = m.copy(page = it) }, "页码或表号", max = 180)
                Field(m.sample, { m = m.copy(sample = it) }, "披露样本数", "未披露留空", max = 12)
                Body("可读范围", 15, Sub)
                DeskOptions(listOf("原文片段", "全文", "仅摘要", "仅题录", "本人实测"), m.scope) {
                    m = m.copy(scope = it)
                }
                Field(m.conditions, { m = m.copy(conditions = it) }, "观察条件", max = 180)
                if (m.issue().isNotBlank()) Body(m.issue(), 14, Red)
                Action("保存题录", enabled = m.issue() == "" && !busy) {
                    if (m == r.meta()) close()
                    else {
                        busy = true
                        val info = m
                        vm.job {
                            try {
                                project(p.id) { current ->
                                    check(current.rounds.find { it.id == r.id } == r)
                                    val fresh = r.copy(citation = info, edition = uid())
                                    current.copy(
                                        rounds =
                                            current.rounds.map { if (it.id == r.id) fresh else it },
                                        draft =
                                            if (current.draft.id == r.id)
                                                current.draft.copy(
                                                    citation = info,
                                                    edition = fresh.edition,
                                                )
                                            else current.draft,
                                    )
                                }
                                close()
                                vm.notice("已保存题录，引用过旧记录的段落需重核。" + vm.reviewDiscussions())
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
            LightAction("回到对读位置") {
                vm.job {
                    project(p.id) { it.copy(focusId = r.id) }
                    close()
                    vm.back()
                    vm.returnToProject(p.id)
                }
            }
            if (e != null) Link("撤回引用并归档原文", color = Red) { warn = true }
            Link("关闭") { close() }
        }
    }
    if (warn && e != null)
        Confirm(
            "撤回这份原文？",
            "归档原件并暂停所有项目中的旧引用。本人判断和已下载文件不变。恢复原件后也要重新选句。",
            "确认撤回",
            true,
            { warn = false },
        ) {
            vm.job {
                edit(e.id) { current ->
                    check(e == current)
                    current.copy(hidden = true)
                }
                close()
                vm.notice("已归档原文，请检查引用段落。" + vm.reviewDiscussions())
            }
        }
}

typealias LinkUpdate = ((List<SourceUse>) -> List<SourceUse>) -> Unit

@Composable
fun ClaimLinks(w: WritingDesk, list: List<SourceUse>, title: String = "本段证据", on: LinkUpdate) {
    val p = w.p
    var expanded by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableIntStateOf(12) }
    Section(title + " · " + list.size)
    if (p.rounds.isEmpty()) Body("回到原文圈句后，可在这里标明它支持哪项判断。", 15, Sub)
    p.rounds.take(limit).forEachIndexed { i, r ->
        val item = list.find { it.row == r.id }
        val problem = r.problem(w.shelf, item)
        val blocked = r.problem(w.shelf)
        val selected = expanded == r.id
        Link(
            "依据 " +
                (i + 1) +
                " · " +
                (item?.side ?: "不引用") +
                "　" +
                if (blocked.isNotBlank()) "核对来源" else r.family.take(30).ifBlank { "上游待查" },
        ) {
            expanded = if (selected) "" else r.id
        }
        if (problem.isNotBlank() && item != null) Body(problem, 14, Red)
        if (selected)
            Panel(bg = Bud) {
                if (blocked.isNotBlank()) Body(blocked)
                else {
                    Body(r.quote(w.shelf).orEmpty())
                    Body(r.meta().scope + " · " + r.limit.ifBlank { "局限待核" }, 14, Sub)
                    if (problem.isNotBlank() && item != null)
                        Link("确认新版依据") {
                            on { rows -> rows.map { if (it.row == r.id) r.link(it.side) else it } }
                        }
                }
                val options =
                    if (blocked.isNotBlank()) listOf("不引用")
                    else listOf("支持", "部分支持", "反例", "背景", "不引用")
                DeskOptions(options, item?.side ?: "不引用") { side ->
                    if (side == "不引用" || item != null || list.size < 40)
                        on { prior ->
                            val others = prior.filterNot { it.row == r.id }
                            if (side == "不引用") others else others + r.link(side)
                        }
                    else w.vm.notice("每项最多关联 40 条。")
                    expanded = ""
                }
            }
    }
    if (limit < p.rounds.size) Link("继续查看依据") { limit += 12 }
}
