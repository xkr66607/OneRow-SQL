package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun Choices(labels: List<String>, selected: Int, pick: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        labels.forEachIndexed { i, text -> Choose(text, i == selected) { pick(i) } }
    }
}

@Composable
fun PaperPage(vm: StudyModel, s: Campus, b: Book, t: Topic?) {
    val saved = s.scopes[b.id]
    val ids = b.lessons.map { it.id }
    val middle = ids.take((ids.size + 1) / 2)
    var form by
        rememberSaveable(b.id, t?.id) {
            mutableStateOf(if (t == null) PaperForm.FINAL else PaperForm.CHAPTER)
        }
    var selected by
        rememberSaveable(b.id, t?.id) {
            mutableStateOf(
                if (t != null) listOf(t.id) else saved?.topics?.filter { it in ids } ?: ids,
            )
        }
    var source by
        rememberSaveable(b.id) { mutableStateOf(if (t != null) "" else saved?.source ?: "") }
    var alternate by rememberSaveable { mutableStateOf(false) }
    var minutes by rememberSaveable { mutableIntStateOf(if (t == null) 15 else 0) }
    var amount by rememberSaveable { mutableIntStateOf(0) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val test = form == PaperForm.MIDDLE || form == PaperForm.FINAL
    val pool = vm.catalog.paper(s, b, form, selected.toSet(), alternate)
    val wanted = if (amount > 0) amount else if (minutes == 0) 10 else maxOf(1, minutes * 2 / 3)
    val sheet = pool.take(wanted)
    val cover = sheet.groupingBy { it.substringBefore('-') }.eachCount()
    val title = b.name + " · " + form.label + (if (test) if (alternate) " B 卷" else " A 卷" else "")
    val time = listOf(0, 1, 5, 10, 15, 30, 45, 60, 90)
    val amounts = listOf(0, 1, 3, 5, 7, 10, 15, 20, 30, 60)
    FlowPage(
        vm,
        "考前练习",
        actions = { Link("答卷与错题") { vm.go(Place.ANSWERS) } },
        footer = {
            Foot {
                Column(Modifier.weight(1f)) {
                    Label("${sheet.size} 道题")
                    Caption("覆盖 ${cover.size} / ${selected.size} 节")
                }
                Action(
                    when {
                        s.session != null -> "继续未交练习"
                        minutes > 0 -> "开始计时练习"
                        else -> "开始练习"
                    },
                    enabled = sheet.isNotEmpty() || s.session != null,
                ) {
                    vm.beginSheet {
                        vm.catalog.open(
                            sheet,
                            if (form == PaperForm.WRONG) "wrong" else "exam",
                            title,
                            minutes,
                        )
                    }
                }
            }
        },
    ) {
        PendingSheet(vm, s)
        Choices(vm.catalog.books.map { it.name }, vm.catalog.books.indexOf(b)) { i ->
            if (vm.catalog.books[i] != b) vm.replace(Place.PAPER, vm.catalog.books[i].id)
        }
        Panel {
            PaperForm.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    pair.forEach { f ->
                        Choose(f.label, f == form, Modifier.weight(1f)) {
                            form = f
                            val mock = f == PaperForm.MIDDLE || f == PaperForm.FINAL
                            selected =
                                if (mock)
                                    saved?.topics?.filter { it in ids }
                                        ?: if (f == PaperForm.MIDDLE) middle else ids
                                else t?.let { listOf(it.id) } ?: ids
                            source = if (mock) saved?.source.orEmpty() else ""
                            minutes =
                                when (f) {
                                    PaperForm.MIDDLE -> 10
                                    PaperForm.FINAL -> 15
                                    else -> 0
                                }
                            amount = 0
                            alternate = false
                        }
                    }
                }
            }
            if (test)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Choose("A 卷", !alternate, Modifier.weight(1f)) { alternate = false }
                    Choose("B 卷", alternate, Modifier.weight(1f)) { alternate = true }
                }
            Label("可用时间", 15)
            Choices(time.map { if (it == 0) "不限时" else "$it 分钟" }, time.indexOf(minutes)) {
                minutes = time[it]
            }
            Label("目标题量", 15)
            Choices(amounts.map { if (it == 0) "自动" else "$it 题" }, amounts.indexOf(amount)) {
                amount = amounts[it]
            }
        }
        Panel(gap = 3) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Head("章节范围", 18, Modifier.weight(1f))
                Link("全选") {
                    selected = ids
                    source = ""
                }
                Link("清空选择") {
                    selected = emptyList()
                    source = ""
                }
            }
            b.lessons.forEach { x ->
                val included = x.id in selected
                Row(
                    Modifier.fillMaxWidth()
                        .clip(Mini)
                        .toggleable(included) { on ->
                            selected = if (on) selected + x.id else selected - x.id
                            source = ""
                        }
                        .heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Checkbox(included, null)
                    Body(b.number(x) + "　" + x.title, 14, Ink, Modifier.weight(1f))
                    Caption(if (!included) "已排除" else cover[x.id]?.let { "$it 题" } ?: "未覆盖")
                }
            }
            if (sheet.isEmpty())
                Caption(
                    when {
                        selected.isEmpty() -> "请至少选择一节。"
                        form == PaperForm.WRONG -> "当前范围没有待重练的错题。"
                        else -> "本卷所选范围暂无可用题。"
                    },
                )
            else if (sheet.size < wanted) Caption("当前范围只有 ${sheet.size} 题，不重复凑数。")
            if (cover.size < selected.size) Caption("勾选范围中仍有章节未入卷，可调整题量。")
            Link("记住老师划定的范围" + if (saved != null) " · 有本机记录" else "") { expanded = !expanded }
            if (expanded) {
                Field(source, { source = it }, "范围依据", "例　周三课堂口头通知", max = 120)
                LightAction("保存所选范围", enabled = selected.isNotEmpty()) {
                    val scope = ExamScope(selected, source)
                    vm.job {
                        campus { it.copy(scopes = it.scopes + (b.id to scope)) }
                        vm.notice("已记住这门课的练习范围")
                    }
                }
                if (saved != null)
                    Link("删除范围记录") {
                        vm.job { campus { it.copy(scopes = it.scopes - b.id) } }
                        selected = if (form == PaperForm.MIDDLE) middle else ids
                        source = ""
                    }
            }
        }
        Caption("${title} · 仅按已开放内容出题。自编模拟题待复核，无法确认本班考试范围。按约 1.5 分钟一题估算，实际以卷面为准。")
        if (minutes > 0) Notice("交卷前隐藏答案。离开后继续计时，到点按已保存的选项收卷。关闭应用后会在下次打开时结算。", tone = Sand)
    }
}

@Composable
private fun RemoveSheet(vm: StudyModel, id: String, close: () -> Unit) {
    Confirm("删除这份答卷？", "只移除这份答卷和它产生的复习依据。其他答卷与笔记保留。", "确认删除", true, close) {
        vm.job {
            campus { it.forget(id) }
            vm.replace(Place.ANSWERS)
        }
    }
}

@Composable
fun SolvePage(vm: StudyModel, s: Campus) {
    val x = s.session
    if (x == null) {
        FlowPage(vm, "独立练习") {
            Notice("当前没有未交练习。")
            Action("查看答卷") { vm.replace(Place.ANSWERS) }
        }
        return
    }
    var discarding by remember { mutableStateOf(false) }
    if (discarding) RemoveSheet(vm, x.id) { discarding = false }
    if (!vm.catalog.compatible(x)) {
        FlowPage(vm, "题目已换版") {
            Notice("旧答卷已保留，不会按新题答案判分。")
            Link("移除旧答卷") { discarding = true }
        }
        return
    }
    val feedback = LocalHapticFeedback.current
    var confirming by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var remain by remember { mutableLongStateOf(x.until - now()) }
    val exam = x.mode == "exam" || x.mode == "wrong"
    val single = x.ids.size == 1
    val i = x.index
    val q = checkNotNull(vm.catalog.question(x.ids[i]))
    var rationale by rememberSaveable(x.id, i) { mutableStateOf(x.reasons[i]) }
    val unsolved = x.answers.count { it < 0 }
    val active = !submitting && (x.until == 0L || remain > 0)
    val bucket = rememberCoroutineScope()
    fun edit(fn: (TestSheet) -> TestSheet) {
        if (!active) return
        vm.job { campus { it.revise(x.id, fn = fn) } }
    }
    fun send() {
        if (!active) return
        submitting = true
        confirming = false
        val id = x.id
        val page = vm.route.nonce
        val job = vm.job {
            var ok = false
            campus { old ->
                if (old.session?.id != id) old
                else vm.catalog.finish(old, id).also { ok = it.session == null }
            }
            if (ok && vm.route.nonce == page) {
                feedback.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                vm.replace(Place.SCORE, id)
            }
        }
        bucket.launch {
            job.join()
            submitting = false
        }
    }
    LaunchedEffect(x.until) {
        while (x.until > 0L && remain > 0L) {
            remain = x.until - now()
            delay(300)
        }
    }
    key(i) {
        FlowPage(
            vm,
            if (exam) "组卷练习" else if (x.mode == "recall") "隔日复测" else "独立练习",
            actions = {
                if (x.until > 0) Label(if (remain > 0L) stamp(remain + 999) else "正在收卷", 15, Pine)
            },
            footer = {
                Foot {
                    if (single)
                        LightAction(
                            "稍后继续",
                            Modifier.weight(1f),
                            enabled = !submitting && rationale == x.reasons[i],
                        ) { vm.home() }
                    if (!single)
                        LightAction("上一题", Modifier.weight(1f), enabled = i > 0 && active) {
                            edit { it.copy(index = i - 1) }
                        }
                    if (i < x.ids.lastIndex)
                        LightAction("下一题", Modifier.weight(1f), enabled = active) {
                            edit { it.copy(index = i + 1) }
                        }
                    Action(
                        if (submitting) "正在交卷" else if (exam) "提交试卷" else "提交答案",
                        Modifier.weight(1.2f),
                        enabled =
                            active && (!single || x.answers[0] >= 0) && rationale == x.reasons[i],
                    ) {
                        if (exam && !single) confirming = true else send()
                    }
                }
            },
        ) {
            Caption(x.title + "　${i+1} / ${x.ids.size}")
            Panel {
                Label(q.prompt, 19)
                q.options.forEachIndexed { n, option ->
                    val on = x.answers[i] == n
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(Mini)
                            .background(if (on) Bud else Milk)
                            .border(1.dp, if (on) Pine else Mist, Mini)
                            .semantics { selected = on }
                            .clickable(
                                enabled = active,
                                role = androidx.compose.ui.semantics.Role.RadioButton,
                            ) {
                                edit { old ->
                                    old.copy(
                                        answers =
                                            old.answers.mapIndexed { a, v -> if (a == i) n else v },
                                    )
                                }
                            }
                            .heightIn(min = 56.dp)
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Label("ABC"[n].toString(), 16, Pine)
                        Body(option, 16, Ink, Modifier.weight(1f))
                        if (on) Icon(Icons.Outlined.Check, null, tint = Pine)
                    }
                }
                q.basis
                    ?.takeIf { x.mode == "recall" && x.answers[i] >= 0 }
                    ?.let { basis ->
                        Caption("再核对一个关键条件 · 可跳过，只记录选择")
                        Label(basis.prompt, 16)
                        basis.options.forEachIndexed { k, label ->
                            val on = x.basis == k
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(Mini)
                                    .background(if (on) Bud else Milk)
                                    .border(1.dp, if (on) Pine else Mist, Mini)
                                    .semantics { selected = on }
                                    .clickable(
                                        enabled = active,
                                        role = androidx.compose.ui.semantics.Role.RadioButton,
                                    ) {
                                        edit { it.copy(basis = if (it.basis == k) -1 else k) }
                                    }
                                    .heightIn(min = 50.dp)
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Label((k + 1).toString(), 15, Pine)
                                Body(label, 15, Ink, Modifier.weight(1f))
                                if (on) Icon(Icons.Outlined.Check, null, tint = Pine)
                            }
                        }
                    }
                Field(
                    rationale,
                    { value ->
                        if (active) {
                            rationale = value
                            edit { old ->
                                old.copy(
                                    reasons =
                                        old.reasons.mapIndexed { a, v -> if (a == i) value else v },
                                )
                            }
                        }
                    },
                    "我的判断依据",
                    "选填，哪条条件最关键？",
                    2,
                    max = 800,
                )
                if (!exam && !x.hinted)
                    Link("给我一步提示") {
                        edit { old ->
                            old.copy(
                                hinted = true,
                                help = old.help.mapIndexed { k, value -> k == i || value },
                            )
                        }
                    }
                if (x.consulted) Caption("今天查过本节内容，将标记为有帮助。题内提示的使用另行记录。")
                if (x.hinted) Notice(q.hint, "已使用提示")
                if (exam) Caption("交卷前隐藏提示和解析。" + if (x.until > 0) "离开后继续计时。" else "")
                Caption(if (x.reasons[i] == rationale) "进度已存到本机" else "保存中…")
            }
            if (!single)
                Panel {
                    Label("答题卡 · 已答 ${x.ids.size-unsolved}/${x.ids.size}")
                    x.ids.indices.chunked(5).forEach { chunk ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            chunk.forEach { j ->
                                Box(
                                    Modifier.weight(1f)
                                        .heightIn(min = 46.dp)
                                        .clip(Mini)
                                        .background(if (x.answers[j] >= 0) Bud else Milk)
                                        .border(1.dp, if (i == j) Pine else Mist, Mini)
                                        .semantics {
                                            stateDescription = if (x.answers[j] < 0) "未答" else "已答"
                                            selected = i == j
                                        }
                                        .clickable { edit { it.copy(index = j) } },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Label((j + 1).toString(), 14)
                                }
                            }
                        }
                    }
                }
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                if (!single) Link("稍后继续") { vm.home() }
                Link("放弃本次作答", color = Red) { discarding = true }
            }
        }
    }
    if (confirming)
        Confirm(
            "现在交卷？",
            if (unsolved > 0) "还有 $unsolved 题未答，会单独列出。" else "全部题目已经作答。交卷后可以看解析。",
            "确认交卷",
            close = { confirming = false },
        ) {
            send()
        }
}

@Composable
private fun ObjectionDialog(vm: StudyModel, s: Campus, row: AnswerRow, close: () -> Unit) {
    val existing = s.flags.firstOrNull { it.question == row.question && it.edition == row.edition }
    var reason by remember { mutableStateOf(existing?.reason.orEmpty()) }
    AlertDialog(
        onDismissRequest = close,
        title = { Head("核实这道题", 19) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Body(row.prompt)
                Caption("本机保留原卷面，暂时停止此题的组卷、补练和判定。")
                Field(reason, { reason = it }, "待核实原因", lines = 3, max = 500)
                if (existing != null)
                    Link("核对完成，恢复判定") {
                        vm.job {
                            campus { it.flag(row.question, row.edition, "") }
                            close()
                        }
                    }
            }
        },
        dismissButton = { Link("取消", onClick = close) },
        confirmButton = {
            TextButton(
                enabled = reason.isNotBlank(),
                onClick = {
                    vm.job {
                        campus { it.flag(row.question, row.edition, reason) }
                        close()
                    }
                },
            ) {
                Label("保存待核实", 15, Pine)
            }
        },
    )
}

@Composable
fun ScorePage(vm: StudyModel, shelf: Shelf, id: String) {
    val s = shelf.campus
    val rows = s.records.filter { it.batch == id }
    val head = rows.firstOrNull()
    if (head == null) {
        FlowPage(vm, "答卷已移除") { Link("查看其他答卷") { vm.go(Place.ANSWERS) } }
        return
    }
    var deleting by remember { mutableStateOf(false) }
    var review by remember { mutableStateOf<AnswerRow?>(null) }
    var only by rememberSaveable { mutableStateOf(false) }
    val unit = vm.catalog.topic(head.topic)
    val correct = rows.count { it.correct }
    val blank = rows.count { it.chosen < 0 }
    val progress = unit != null && vm.catalog.independent(s, unit)?.id == head.id
    LaunchedEffect(head.batch) {
        vm.job { campus { it.consult(rows.map { r -> r.topic }.toSet()) } }
    }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "答卷回顾") {
            Link("错题本") { vm.go(Place.ANSWERS, opt = "wrong") }
            IconTouch(Icons.Outlined.DeleteOutline, "删除本卷") { deleting = true }
        }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(Sides, 13.dp),
            verticalArrangement = Arrangement.spacedBy(15.dp),
        ) {
            item {
                Panel(bg = Night) {
                    Caption("本次卷面 · " + formatTime(head.at), color = Bud)
                    Head(
                        if (rows.size > 1) "答对 $correct / ${rows.size}"
                        else if (progress) "隔日独立答对" else head.verdict,
                        23,
                        color = Lime,
                    )
                    Body(
                        if (rows.size > 1) "答错 ${rows.size-correct-blank} 题 · 未答 $blank 题"
                        else if (progress) "隔日换题，判断和依据都选对了。本次未查本节内容，也未点提示。"
                        else if (head.mode == "recall" && !vm.catalog.reasoned(head))
                            "判断和依据分开记录。把关键条件补清楚，再找一天换题试试。"
                        else "只代表本题表现，隔日再用另一道题验证。",
                        14,
                        PaperWhite,
                    )
                }
            }
            if (rows.any { !vm.catalog.reliable(s, it) })
                item { Notice("含待核实或旧版内容，保留原答卷，不用于后续判断。", tone = Sand) }
            if (rows.size > 1) item { Toggle("只看错题与未答", only) { only = it } }
            items(rows.filter { !only || !it.correct }, key = { it.id }) { r ->
                val t = vm.catalog.topic(r.topic)
                val previous =
                    s.records
                        .dropWhile { it.id != r.id }
                        .drop(1)
                        .firstOrNull { it.batch != id && it.topic == r.topic && it.chosen >= 0 }
                val flag =
                    s.flags.firstOrNull { it.question == r.question && it.edition == r.edition }
                Panel {
                    Chip(
                        "${r.number+1} · " + r.verdict,
                        if (r.correct) Bud else Sand,
                        if (r.correct) Pine else Ochre,
                    )
                    Label(r.prompt, 18)
                    Body("我的选择　" + r.selected.ifEmpty { "未作答" })
                    if (r.reason.isNotBlank()) Body("我的依据　" + r.reason, 14, Sub)
                    Notice(r.key, "当时的参考答案")
                    Body(r.why)
                    r.proof?.let { p ->
                        Label(
                            when {
                                p.selected.isBlank() -> "依据未答"
                                p.selected == p.key -> "依据选对"
                                else -> "依据需要核对"
                            },
                        )
                        Body(p.prompt, 15)
                        if (p.selected.isNotBlank()) Caption("我的选择　" + p.selected)
                        Body("参考依据　" + p.key, 15)
                        Body(p.why, 14, Sub)
                    }
                    if (r.consulted) Caption("复测前或途中查阅过本节")
                    if (r.hinted) Caption("点开了题内提示")
                    if (t != null && !r.correct && vm.catalog.reliable(s, r))
                        Notice(t.trap, "检查这一步", Sand)
                    if (previous != null) {
                        var open by rememberSaveable { mutableStateOf(false) }
                        Link("对比上一次 · " + formatTime(previous.at)) { open = !open }
                        if (open) {
                            Body(previous.prompt, 14)
                            Body(previous.selected + "　" + previous.reason, 14)
                            Caption(
                                previous.verdict +
                                    " · " +
                                    when {
                                        previous.day == r.day -> "同日"
                                        previous.question == r.question -> "同题重做"
                                        else -> "不同日期、不同题目"
                                    },
                            )
                        }
                    }
                    Caption("拾问自编 · " + r.question + " · " + r.edition + " · 待学科复核")
                    if (flag != null) Notice(flag.reason, "已暂停判定", Sand)
                    if (t != null) {
                        LightAction(if (vm.catalog.reliable(s, r)) "回到对应讲义" else "查看当前版讲义") {
                            vm.lesson(t, 1)
                        }
                        LightAction(if (s.session != null) "继续未交练习" else "换一道练习") { vm.practice(t) }
                    }
                    Link(if (flag == null) "这题有疑问" else "处理待核实") { review = r }
                }
            }
            if (unit != null && rows.size == 1)
                item {
                    ReviewPlan(vm, s, unit)
                    MethodActions(vm, shelf, topic = unit)
                    val b = vm.catalog.owner(unit.id)
                    val next = b.lessons.getOrNull(b.lessons.indexOf(unit) + 1)
                    if (next != null) Action("下一节 · " + next.title) { vm.lesson(next) }
                }
            item { LightAction("回到今日") { vm.home() } }
        }
    }
    if (deleting) RemoveSheet(vm, id) { deleting = false }
    review?.let { ObjectionDialog(vm, s, it) { review = null } }
}

@Composable
fun AnswersPage(vm: StudyModel, s: Campus, opt: String) {
    val wrong = vm.catalog.wrong(s)
    var tab by rememberSaveable { mutableIntStateOf(if (opt == "wrong") 1 else 0) }
    var review by remember { mutableStateOf<AnswerRow?>(null) }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "答卷与错题") { Link("去组卷") { vm.go(Place.PAPER, "linear") } }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(Sides, 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { PendingSheet(vm, s) }
            item {
                Choices(listOf("全部答卷", "错题 ${wrong.size}", "待核实 ${s.flags.size}"), tab) { tab = it }
            }
            when (tab) {
                0 -> {
                    if (s.records.isEmpty()) item { Notice("尚未完成课程练习。") }
                    items(
                        s.records.groupBy { it.batch }.values.toList(),
                        key = { it.first().batch },
                    ) { rows ->
                        val r = rows.first()
                        val t = vm.catalog.topic(r.topic)
                        LineItem(
                            if (rows.size > 1) "组卷练习 · ${rows.size} 题" else t?.title ?: "历史作答",
                            Icons.AutoMirrored.Outlined.Assignment,
                            formatTime(r.at) +
                                " · 答对 ${rows.count{it.correct}}/${rows.size}" +
                                if (rows.any { it.help }) " · 借助过帮助" else "",
                        ) {
                            vm.go(Place.SCORE, r.batch)
                        }
                    }
                }
                1 -> {
                    if (wrong.isEmpty()) item { Notice("目前没有待重练的错题。") }
                    items(wrong, key = { it.id }) { r ->
                        Panel {
                            Label(r.prompt)
                            Caption(formatTime(r.at))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Link("查看原卷") { vm.go(Place.SCORE, r.batch) }
                                Link("重做") {
                                    vm.beginSheet {
                                        vm.catalog.open(listOf(r.question), "wrong", "错题重练")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (s.flags.isEmpty()) item { Caption("没有待核实题目。") }
                    items(s.flags) { f ->
                        val row =
                            s.records.find { it.question == f.question && it.edition == f.edition }
                        if (row != null)
                            LineItem(row.prompt, Icons.Outlined.Flag, f.reason) { review = row }
                        else
                            Link("移除已删除答卷的标记 · " + f.question) {
                                vm.job { campus { it.flag(f.question, f.edition, "") } }
                            }
                    }
                }
            }
            item { Caption("隔日复测要求在另一天做不同的题。只能判断应用内查看过的帮助。") }
        }
    }
    review?.let { ObjectionDialog(vm, s, it) { review = null } }
}
