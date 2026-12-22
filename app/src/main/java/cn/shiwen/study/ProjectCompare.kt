package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
private fun ReferencePicker(
    vm: StudyModel,
    s: Shelf,
    p: Project,
    change: ((RoundNote) -> RoundNote) -> Unit,
) {
    var selecting by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val pin = p.draft.ref
    val source = pin?.lookup(s)
    if (pin != null) {
        PinCard(vm, s, p.id, pin)
        if (source != null) {
            val lines = Tutor.lines(source)
            if (lines.size > 1)
                LineSelect(lines, pin.segment) { index ->
                    change { it.copy(ref = pin.copy(segment = index)) }
                }
        }
        Link("解除关联") { change { it.copy(ref = null) } }
    } else {
        Link("关联已有资料（可选）") { selecting = true }
    }
    if (selecting) {
        val items =
            s.items.filter {
                it.accessible &&
                    !it.hidden &&
                    !it.protected &&
                    !it.sample &&
                    !it.reviewSource &&
                    (it.question + it.course).contains(query, true)
            }
        AlertDialog(
            onDismissRequest = { selecting = false },
            title = { Label("选择本机资料") },
            text = {
                Column {
                    Field(query, { query = it }, "搜索疑问或课程", max = 100)
                    Caption("不显示受限、保密和示例资料。只保存引用位置。")
                    if (items.isEmpty()) Caption("没有可用的记录，可以直接写本次观察。")
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(items, key = { it.id }) { e ->
                            LineItem(
                                e.question.take(42),
                                e.kind.icon(),
                                e.course + " · " + formatTime(e.created),
                            ) {
                                change { it.copy(ref = Pinpoint.from(e)) }
                                selecting = false
                            }
                        }
                    }
                }
            },
            confirmButton = { Link("取消") { selecting = false } },
        )
    }
}

@Composable
private fun RoundForm(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter) {
    val inquiry = p.kind == ActivityKind.INQUIRY
    val r = p.draft
    fun edit(change: (RoundNote) -> RoundNote) = update { it.copy(draft = change(it.draft)) }
    val index = p.rounds.indexOfFirst { it.id == r.id }
    var sending by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    key(r.id) {
        Panel {
            Head(
                if (!inquiry) "第 ${p.rounds.size+1} 次尝试"
                else if (index < 0) "添加一条依据" else "编辑材料 ${index+1}",
                19,
            )
            if (inquiry)
                ProjectText(p.goal, "想弄清的问题", "可以先留原句，等有了想法再写") { v ->
                    update { it.copy(goal = v) }
                }
            else {
                VoiceOrigin(vm, s, p)
                TakeRecorder(vm, p)
            }
            ReferencePicker(vm, s, p, ::edit)
            if (!inquiry)
                r.ref
                    ?.lookup(s)
                    ?.anchor
                    ?.recording
                    ?.let(s::recording)
                    ?.takeIf { it.ended && it.duration in 1L..120000L }
                    ?.let { l -> Player(vm, l, Clip(0, l.duration), "回听这次尝试") }
            if (inquiry) {
                ProjectText(r.family, "上游来源", "如转述同一封信，请填相同名称") { v ->
                    edit { it.copy(family = v) }
                }
                val kinds = listOf("原句", "全文", "仅摘要", "转述", "实测记录")
                Choices(kinds, kinds.indexOf(r.extent)) { i -> edit { it.copy(extent = kinds[i]) } }
                ProjectText(r.method, "对象与方法", "谁、在什么条件下、怎样得出") { v ->
                    edit { it.copy(method = v) }
                }
            } else {
                ProjectText(r.condition, "本次条件", "例　第 6 小节，每分钟 80 拍") { v ->
                    edit { it.copy(condition = v) }
                }
            }
            ProjectText(
                r.body,
                if (inquiry) "证据摘记" else "本次作品或观察",
                if (inquiry) "可用引用代替" else "写输入输出、实验读数或片段说明",
                3,
            ) { v ->
                edit { it.copy(body = v) }
            }
            ProjectText(r.review, if (inquiry) "这条材料能说明什么" else "本次自评", lines = 2) { v ->
                edit { it.copy(review = v) }
            }
            if (inquiry) {
                val stances = listOf("待判断", "支持", "反例", "补充", "存在分歧")
                Choices(stances, stances.indexOf(r.stance)) { i ->
                    edit { it.copy(stance = stances[i]) }
                }
                ProjectText(r.limit, "局限") { v -> edit { it.copy(limit = v) } }
            } else {
                Toggle("有噪声、遮挡或记录不完整", r.uncertain) { v -> edit { it.copy(uncertain = v) } }
                Toggle("看过示范或得到提示", r.help) { v -> edit { it.copy(help = v) } }
            }
            if (!inquiry && p.goal.isBlank()) Caption("先在上方写下要解决的问题。")
            Action(
                if (sending) "正在写入"
                else if (!inquiry) "保存这次尝试" else if (index >= 0) "保存依据修改" else "加入证据表",
                enabled = !sending && p.canAdd && (r.ref == null || r.ref?.lookup(s) != null),
            ) {
                if (!sending) {
                    sending = true
                    val job = vm.job {
                        project(p.id) { current ->
                            if (current.draft.id == r.id) current.record() else current
                        }
                        vm.notice(if (inquiry) "已保存依据" else "已保存这次尝试")
                    }
                    scope.launch {
                        job.join()
                        sending = false
                    }
                }
            }
        }
    }
}

@Composable
private fun Versions(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter) {
    val inquiry = p.kind == ActivityKind.INQUIRY
    var start by rememberSaveable(p.id) { mutableIntStateOf(if (inquiry) 0 else p.practicePair().first) }
    var end by rememberSaveable(p.id) {
        val j = if (inquiry) -1 else p.practicePair().second
        mutableIntStateOf(if (j == p.rounds.lastIndex) -1 else j)
    }
    var remove by remember { mutableStateOf<RoundNote?>(null) }
    var editing by remember { mutableStateOf<RoundNote?>(null) }
    val rows = p.rounds
    if (rows.size > 1) {
        val j = if (end in 1..rows.lastIndex) end else rows.lastIndex
        val i = start.coerceIn(0, j - 1)
        val a = rows[i]
        val b = rows[j]
        val broken = listOf(a, b).any { it.ref != null && it.ref?.lookup(s) == null }
        val titles =
            rows.indices.map {
                (if (inquiry) "材料 " else "第 ") + (it + 1) + (if (inquiry) "" else " 次")
            }
        if (!inquiry && !broken) SkillDrill(vm, s, p, a, b, update)
        Panel {
            Label(if (inquiry) "对照两条材料" else "把两次尝试放在一起")
            Choices(titles.take(j), i) { start = it }
            Choices(titles.drop(i + 1), j - i - 1) { end = it + i + 1 }
            if (broken) Notice("原件状态已变，暂停比较结论。", tone = Sand)
            else if (inquiry) Notice(Project.relation(a, b) + "。按你标注的上游来源对比，不判定哪种主张正确。")
            else {
                val diff = Project.compare(a, b)
                Notice(diff.message)
                if (diff.rows.isNotEmpty())
                    Caption("文字记录有 ${diff.rows.size} 行不同。只按行号对齐，不执行代码或识别音高。")
                diff.rows.take(10).forEach { (line, old, new) ->
                    Body("第 $line 行　" + old.ifBlank { "（空）" } + "　→　" + new.ifBlank { "（空）" }, 14)
                }
                ProjectText(p.next, "只改哪一处", "例　只练第 6 小节，再回到原速", 2) { v ->
                    update { it.copy(next = v) }
                }
                LightAction("按较早一次的条件重练") {
                    update { it.copy(draft = it.draft.copy(condition = a.condition)) }
                    vm.notice("已带入较早的条件，回到上方继续记录")
                }
                Link("把差异变成研究问题") {
                    vm.newProject(
                        Project(
                            ActivityKind.INQUIRY,
                            goal = "为什么两次尝试的结果不同？",
                            parent = p.id,
                            topic = p.topic,
                            pair = listOf(a.id, b.id),
                        ),
                    )
                }
            }
        }
    }
    if (inquiry && rows.isNotEmpty()) {
        val sourceNames = p.originMap(s).names
        fun family(row: RoundNote) = sourceNames[row.id] ?: row.family
        val grouped =
            rows
                .filter { family(it).isNotBlank() && (it.ref == null || it.ref?.lookup(s) != null) }
                .groupBy { Handbook.nfkc(family(it)).trim().lowercase() }
        Caption("${rows.size} 条依据 · ${grouped.size} 个已标出处。不同名称不能证明独立。")
        grouped.values.forEach { g ->
            Label(
                family(g.first()) + "　" + g.joinToString(" / ") { "材料 " + (rows.indexOf(it) + 1) },
                14,
                Pine,
            )
        }
    }
    val compared = if (inquiry) p.comparisonOf() else null
    val visible = rows.none { it.ref != null && it.ref?.lookup(s) == null }
    if (rows.isNotEmpty()) Section((if (inquiry) "证据表" else "作品版本") + " · " + rows.size)
    if (compared != null && visible && compared.thought.isNotBlank())
        Body("对照判断　" + compared.thought, 14, Sub)
    rows.forEachIndexed { i, r ->
        key(r.id) {
            Panel {
                val written =
                    compared != null && r.id in compared.ids && compared.thought.isNotBlank()
                val stance = if (written && r.stance == "待判断") "已写对照判断" else r.stance
                Label(if (inquiry) "材料 ${i+1} · " + stance else "第 ${i+1} 次 · " + r.condition)
                Caption(
                    formatTime(r.at) +
                        " · " +
                        if (inquiry) r.extent + " · " + r.family.ifBlank { "上游待查" }
                        else (if (r.help) "借助提示" else "独立尝试") + (if (r.uncertain) " · 有干扰" else ""),
                )
                r.ref?.let { PinCard(vm, s, p.id, it) }
                if (r.body.isNotBlank()) Body(r.body)
                if (inquiry) Caption("方法　" + r.method.ifBlank { "未记录" })
                if (!written || r.review.isNotBlank())
                    Body((if (inquiry) "单条判断　" else "自评　") + r.review.ifBlank { "待补充" }, 14, Sub)
                if (inquiry) Caption("局限　" + r.limit.ifBlank { "待查" })
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    if (inquiry)
                        Link("编辑材料 ${i+1}") {
                            if (p.draft.copy(id = "", at = 0) != RoundNote(id = "")) editing = r
                            else update { it.copy(draft = r) }
                        }
                    if (inquiry)
                        Link(if (p.activeEvidence?.id == r.id) "当前依据" else "定位此条") {
                            update { it.copy(focusId = r.id, preview = emptyList()) }
                        }
                    Link("移除", color = Red) { remove = r }
                }
            }
        }
    }
    editing?.let { row ->
        Confirm("替换当前编辑草稿？", "原来的依据仍保留。", "开始编辑", close = { editing = null }) {
            update { it.copy(draft = row) }
        }
    }
    remove?.let { row ->
        Confirm("移除这条记录？", "不会删除关联的原件。", "确认移除", true, { remove = null }) {
            start = 0
            end = -1
            update {
                it.copy(
                    rounds = it.rounds.filterNot { x -> x.id == row.id },
                    rehearsal = it.rehearsal?.takeUnless { r -> r.a == row.id || r.b == row.id },
                    preview = emptyList(),
                    comparisons = it.comparisons.filterNot { x -> row.id in x.ids },
                    draft = if (it.draft.id == row.id) RoundNote() else it.draft,
                )
            }
        }
    }
}

@Composable
private fun Findings(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter, resume: Boolean) {
    val ctx = LocalContext.current
    val withdrawn = p.rounds.any { it.ref != null && it.ref?.lookup(s) == null }
    var preview by remember(withdrawn) { mutableStateOf<String?>(null) }
    var checked by remember { mutableStateOf(false) }
    val writer =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            val approved = preview
            preview = null
            if (uri != null && approved != null && checked)
                vm.job {
                    withContext(Dispatchers.IO) {
                        check(uri.scheme == "content")
                        val latest = shelf.value
                        val saved = latest.projects.firstOrNull { it.id == p.id }
                        check(
                            saved == p &&
                                saved.outline() == approved &&
                                !saved.archived &&
                                saved.rounds.none {
                                    it.ref != null && it.ref?.lookup(latest) == null
                                },
                        )
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt"))
                            .bufferedWriter()
                            .use { it.write(approved) }
                    }
                    vm.notice("已导出本人核对的提纲。")
                }
        }
    var expanded by rememberSaveable { mutableStateOf(false) }
    Link(if (expanded) "收起验证记录" else "验证、反思与提纲") { expanded = !expanded }
    if (!resume && p.rounds.isNotEmpty())
        ProjectText(p.next, "尚未解决的问题", lines = 2) { v -> update { it.copy(next = v) } }
    if (expanded)
        Panel {
            Head("验证与反思", 19)
            ProjectText(p.insight, "我的解释", lines = 2) { v -> update { it.copy(insight = v) } }
            ProjectText(p.alternative, "其他可能的解释或反证", lines = 2) { v ->
                update { it.copy(alternative = v) }
            }
            key(p.checks.size) {
                ProjectText(p.question, "怎么验证", lines = 2) { v -> update { it.copy(question = v) } }
                ProjectText(p.test, "结果和修订理由", lines = 2) { v -> update { it.copy(test = v) } }
                val statuses = listOf("尚未验证", "得到支持", "假设被推翻", "暂时无法判断")
                Choices(statuses, statuses.indexOf(p.status)) { i ->
                    update { it.copy(status = statuses[i]) }
                }
                LightAction("保存验证记录", enabled = p.question.isNotBlank() && p.test.isNotBlank()) {
                    update { it.verify() }
                }
            }
            p.checks.forEach { c ->
                Caption(formatTime(c.at) + " · " + c.state)
                Body(c.action)
                Body(c.outcome, 14)
            }
            if (withdrawn) Body("有旧引用已暂停。可到研究与写作按段核对，移除失效引用后再导出。", 15, Ochre)
            LightAction(
                "预览研究提纲",
                enabled = !withdrawn && (p.goal.isNotBlank() || p.rounds.isNotEmpty()),
            ) {
                checked = false
                preview = p.outline()
            }
        }
    preview?.let { text ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Label("核对导出内容") },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Caption("文件为明文。只列材料索引和本人判断，逐行核对是否含有受限内容。")
                    Body(text)
                    Toggle("已核实内容、署名与使用权限", checked) { checked = it }
                }
            },
            confirmButton = {
                TextButton(enabled = checked, onClick = { writer.launch("拾问-研究提纲.txt") }) {
                    Text("保存提纲")
                }
            },
            dismissButton = { Link("取消") { preview = null } },
        )
    }
}

@Composable
fun PracticeProject(
    vm: StudyModel,
    s: Shelf,
    p: Project,
    update: ProjectWriter,
    resume: Boolean = false,
) {
    val parent = s.projects.firstOrNull { it.id == p.parent }
    if (parent != null)
        Panel {
            Label("这次探索从哪儿来")
            Body(parent.goal)
            p.relatedRows(parent).forEachIndexed { i, r ->
                if (r == null || r.ref != null && r.ref?.lookup(s) == null)
                    Notice("第 " + (i + 1) + " 条关联尝试或原件不可用，保留当前研究记录。", tone = Sand)
                else {
                    Caption(
                        "第 " +
                            (parent.rounds.indexOf(r) + 1) +
                            " 次 · " +
                            r.condition +
                            (if (r.uncertain) " · 有干扰" else "") +
                            (if (r.help) " · 借助提示" else ""),
                    )
                    Body(r.body, 14)
                    Body(r.review, 14, Sub)
                }
            }
            Caption("这里只查看原项目的本机记录，提纲不会带出这些作品。")
            Link("回到两次尝试") { vm.go(Place.PROJECT, parent.id) }
        }
    if (p.kind == ActivityKind.SKILL) Body("对齐同一小节、输入或速度，先写自己的观察。拒绝使用麦克风也能完成。", 14, Sub)
    if (p.kind == ActivityKind.INQUIRY) SourcesDesk(vm, s, p, update)
    var manual by rememberSaveable {
        mutableStateOf(p.draft.body.isNotBlank() || p.draft.family.isNotBlank())
    }
    if (p.kind == ActivityKind.INQUIRY) {
        Link(if (manual) "收起手记" else "补充研究信息") { manual = !manual }
    }
    if (manual || p.kind == ActivityKind.SKILL || p.draft.id in p.rounds.map { it.id })
        RoundForm(vm, s, p, update)
    Versions(vm, s, p, update)
    if (p.kind == ActivityKind.INQUIRY) Findings(vm, s, p, update, resume)
    else {
        if (p.rounds.size == 1) Caption("保留第一版，按相同条件再尝试一次。")
        s.projects
            .filter { it.parent == p.id }
            .forEach { derived ->
                Link("继续核对依据 · " + derived.goal) { vm.go(Place.PROJECT, derived.id) }
            }
    }
}
