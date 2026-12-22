package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*

internal fun openSource(vm: StudyModel, l: OriginLink) {
    if (l.ref.kind == "研究段") {
        vm.go(Place.PROJECT, l.dest, "paper/导出")
        return
    }
    val screen =
        when (l.ref.kind) {
            "资料" -> Place.ITEM
            "实验" -> Place.LAB
            "答卷" -> if (l.ref.version.startsWith("course/")) Place.MARKED else Place.BOOKLET
            "项目" -> Place.PROJECT
            "练习对照" -> Place.FILM
            else -> Place.AGENDA
        }
    vm.go(screen, l.dest)
}

@Composable
fun Pathway(vm: StudyModel, s: Shelf, r: Route) {
    val refs = remember(s) {
        val titles = vm.semesters.associate { it.id to it.title }
        val courses = s.workbook.sheets.associate { it.id to (titles[it.course] ?: it.course) }
        Portfolio.sources(s).map { link ->
            val title = courses[link.ref.id]
            if (title != null && link.ref.kind == "答卷" && link.ref.version.startsWith("course/"))
                link.copy(
                    title = title + " · " + link.title.removePrefix("课程 · "),
                    info = title + " · " + link.info.substringAfter(" · "),
                )
            else link
        }
    }
    val x = s.growth.routes.find { it.id == r.id }
    key(r.nonce) {
        when (r.place) {
            Place.PORTFOLIO -> CollectionPage(vm, s, refs)
            Place.PRECLASS -> WarmupPage(vm, s, r.id)
            Place.NEW_PATH -> RouteSetup(vm, r.id)
            else ->
                when {
                    r.id == "works" -> ProjectCoursePage(vm, r.opt)
                    x != null -> JourneyPage(vm, s, x, refs, r.opt.toIntOrNull())
                    r.id.isNotBlank() ->
                        FailurePane("找不到这条路线", "记录可能已移除，作品单独保留。", "我的学习路线") {
                            vm.replace(Place.PATHS)
                        }
                    else ->
                        FlowPage(
                            vm,
                            "学习路线",
                            actions = { Link("成长档案") { vm.go(Place.PORTFOLIO) } },
                        ) {
                            LineItem("带着自己的材料开课", Icons.Outlined.School, "Python 费用月报 · 手机人像组照") {
                                vm.go(Place.PATHS, "works")
                            }
                            if (s.growth.routes.isEmpty())
                                Panel(bg = Night) {
                                    Icon(Icons.Outlined.Route, null, tint = Lime)
                                    Head("想学会什么？", 24, color = PaperWhite)
                                    Body("写下最终想交出的作品。把每一步落到一次练习，已有成果也可作为证明。", 16, PaperWhite)
                                    Action("从目标开始", tint = Lime, fg = Ink) { vm.go(Place.NEW_PATH) }
                                }
                            else {
                                Action("新路线", icon = Icons.Outlined.Add) { vm.go(Place.NEW_PATH) }
                                s.growth.routes.forEach { v ->
                                    val finished = s.growth.credit(v, refs)
                                    val next =
                                        v.steps
                                            .filterIndexed { i, w -> i !in finished && !w.waive }
                                            .firstOrNull()
                                    Column(
                                        Modifier.fillMaxWidth()
                                            .clickable { vm.go(Place.PATHS, v.id) }
                                            .padding(vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Caption(v.term + " · " + v.deadline + " 前")
                                        Head(v.goal, 20)
                                        LinearProgressIndicator(
                                            progress = { finished.size.toFloat() / v.steps.size },
                                            modifier = Modifier.fillMaxWidth(),
                                            color = Pine,
                                            trackColor = Mist,
                                        )
                                        Caption(
                                            finished.size.toString() +
                                                " / " +
                                                v.steps.size +
                                                " 步有证明 · " +
                                                if (next != null) "接着做 " + next.label
                                                else "可以检查作品了",
                                        )
                                    }
                                    HorizontalDivider(color = Mist)
                                }
                            }
                            Section("可直接选用")
                            vm.routes.patterns.take(4).forEach { p ->
                                LineItem(
                                    p.name,
                                    Icons.Outlined.Route,
                                    p.stages.size.toString() +
                                        " 步 · " +
                                        p.stages.sumOf { it.minutes } +
                                        " 分钟",
                                ) {
                                    vm.go(Place.NEW_PATH, p.id)
                                }
                            }
                            Caption("另可按十二门公共资料的章节安排复习，或自己写出任务与检查标准。")
                        }
                }
        }
    }
}

@Composable
private fun Dates(
    start: String,
    end: String,
    minutes: String,
    a: (String) -> Unit,
    b: (String) -> Unit,
    c: (String) -> Unit,
) {
    val ctx = LocalContext.current
    fun show(value: String, set: (String) -> Unit) {
        val d = if (Agenda.validDay(value)) LocalDate.parse(value) else LocalDate.now()
        DatePickerDialog(
                ctx,
                { _, y, m, v -> set(LocalDate.of(y, m + 1, v).toString()) },
                d.year,
                d.monthValue - 1,
                d.dayOfMonth,
            )
            .show()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Link("选开始日期") { show(start, a) }
            Field(start, a, "起始日期", max = 10)
        }
        Column(Modifier.weight(1f)) {
            Link("选截止日期") { show(end, b) }
            Field(end, b, "目标日期", max = 10)
        }
    }
    Field(minutes, c, "每天分钟", "1 到 300", max = 3)
}

@Composable
private fun RouteSetup(vm: StudyModel, key: String) {
    val shapes = vm.routes.patterns
    var selected by rememberSaveable { mutableStateOf(key) }
    val pattern = shapes.find { it.id == selected }
    var goal by rememberSaveable { mutableStateOf(pattern?.goal.orEmpty()) }
    var term by rememberSaveable { mutableStateOf(Portfolio.term()) }
    var base by rememberSaveable { mutableStateOf("") }
    var tools by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf("") }
    var start by rememberSaveable { mutableStateOf(LocalDate.now().toString()) }
    var end by rememberSaveable { mutableStateOf(LocalDate.now().plusDays(29).toString()) }
    var daily by rememberSaveable { mutableStateOf("40") }
    var menu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val current =
        remember(selected, goal, term, base, tools, start, end, daily, custom) {
            if (selected == "") null
            else
                runCatching {
                    vm.routes.create(
                        selected,
                        goal,
                        term,
                        base,
                        tools,
                        start,
                        end,
                        daily.toInt(),
                        custom,
                    )
                }
                    .getOrNull()
        }
    FlowPage(vm, "设计学习路线") {
        Head("从最后要交的作品倒推", 21)
        Field(goal, { goal = it }, "我想做到", "例如 一个月手机人像摄影", 2, 140)
        projectGoal(goal)?.let { kind ->
            Action("用这句话开课 · " + kind.title) { vm.go(Place.PATHS, "works", goal) }
        }
        LightAction("匹配可用路线", enabled = goal.isNotBlank()) {
            selected = vm.routes.suggest(goal).id
            menu = false
        }
        Caption("按关键词在本机匹配，可换课或自行编排。")
        LineItem(
            pattern?.name ?: if (selected == "mine") "用我自己的步骤" else "选择内容",
            Icons.Outlined.AltRoute,
            "起步路线",
        ) {
            menu = !menu
        }
        if (menu) {
            shapes.forEach { p ->
                Choose(p.name, selected == p.id) {
                    if (goal.isBlank() || goal == pattern?.goal) goal = p.goal
                    selected = p.id
                    menu = false
                }
            }
            Choose("用我自己的步骤", selected == "mine") {
                selected = "mine"
                menu = false
            }
        }
        if (selected == "mine")
            Field(custom, { custom = it }, "步骤清单", "每行 能力 | 实际任务 | 通过条件 | 分钟", 4, 8000)
        Field(term, { term = it }, "所属学期", max = 140)
        Field(base, { base = it }, "已有基础", "可选", max = 140)
        Field(tools, { tools = it }, "设备与限制", "可选", max = 140)
        Dates(start, end, daily, { start = it }, { end = it }, { daily = it })
        Caption("按每天可用时间排完成日期。基础、设备、预算作为本人备注，选材时请核对。")
        if (current != null)
            Panel(bg = Night) {
                Caption("路线预览　/　" + (pattern?.name ?: "自定目标"), color = Bud)
                Body(current.advice, 16, PaperWhite)
                current.steps.forEachIndexed { i, v ->
                    HorizontalDivider(color = Pine)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Label(
                            (i + 1).toString() + "　" + v.label,
                            16,
                            PaperWhite,
                            Modifier.weight(1f),
                        )
                        Caption(
                            v.minutes.toString() + " 分钟 · " + v.date.ifBlank { "排不下" },
                            color = Bud,
                        )
                    }
                }
                Action("建立这条路线", enabled = !busy, tint = Lime, fg = Ink) {
                    busy = true
                    vm.job {
                        try {
                            journal { it.put(current) }
                            vm.replace(Place.PATHS, current.id)
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        else if (selected != "") Caption("请检查目标、学期、日期、每天分钟和步骤格式。", color = Ochre)
    }
}

@Composable
private fun ReplanDialog(vm: StudyModel, x: LearningRoute, done: Set<Int>, close: () -> Unit) {
    var start by remember { mutableStateOf(LocalDate.now().toString()) }
    var end by remember { mutableStateOf(x.deadline) }
    var daily by remember { mutableStateOf(x.daily.toString()) }
    var steps by remember { mutableStateOf(x.steps) }
    var saving by remember { mutableStateOf(false) }
    val next =
        remember(x, steps, start, end, daily, done) {
            runCatching {
                check(x.steps.size == steps.size)
                val reviewed = x.steps.mapIndexed { i, v -> v.copy(waive = steps[i].waive) }
                x.copy(steps = reviewed).plan(done, start, end, daily.toInt(), record = false)
            }
                .getOrNull()
        }
    AlertDialog(
        onDismissRequest = { if (!saving) close() },
        title = { Head("重排剩余任务", 21) },
        text = {
            if (saving) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
            } else
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Body("已有 " + done.size + " 步附了证明，保留原日期和作品。勾选的步骤暂缓，可再次加入。")
                    Dates(start, end, daily, { start = it }, { end = it }, { daily = it })
                    steps.forEachIndexed { i, v ->
                        if (i !in done)
                            Toggle("暂缓 " + v.label, v.waive, v.minutes.toString() + " 分钟") { value
                                ->
                                steps = steps.mapIndexed { j, u ->
                                    if (j == i) u.copy(waive = value) else u
                                }
                            }
                    }
                    if (next != null) {
                        Label(
                            "剩余 " +
                                next.total +
                                " 分钟 · " +
                                if (next.shortage > 0) "差 " + next.shortage + " 分钟" else "时间足够",
                        )
                        if (next.shortage > 0) {
                            Caption(
                                "排不下　" + next.late.joinToString("、") { it.label },
                                color = Ochre,
                            )
                            Link("延至 " + next.extend) { end = next.extend }
                            if (next.raise <= 300)
                                Link("改为每天 " + next.raise + " 分钟") { daily = next.raise.toString() }
                        }
                    } else Caption("检查起止日期和每天分钟。")
                }
        },
        confirmButton = {
            TextButton(
                enabled = next != null && !saving,
                onClick = {
                    if (next != null && !saving) {
                        val reviewed = next.route
                        saving = true
                        vm.job {
                            try {
                                journal {
                                    it.adjust(x.id) { old ->
                                        check(old == x)
                                        old.copy(steps = reviewed.steps)
                                            .plan(
                                                done,
                                                reviewed.start,
                                                reviewed.deadline,
                                                reviewed.daily,
                                            )
                                            .route
                                    }
                                }
                                close()
                            } finally {
                                saving = false
                            }
                        }
                    }
                },
            ) {
                Text(if (saving) "正在保存…" else "确认新安排")
            }
        },
        dismissButton = {
            TextButton(enabled = !saving, onClick = { if (!saving) close() }) { Text("取消") }
        },
    )
}

@Composable
private fun JourneyPage(
    vm: StudyModel, s: Shelf, r: LearningRoute, refs: List<OriginLink>, selected: Int?,
) {
    val g = s.growth
    val done = g.credit(r, refs)
    var index by
        rememberSaveable(r.id) {
            mutableIntStateOf(
                selected?.takeIf { it in r.steps.indices }
                    ?: r.steps.indices.firstOrNull { it !in done && !r.steps[it].waive } ?: 0,
            )
        }
    val item = r.steps[index]
    val proof = g.works.find { it.id == item.proof }
    val check = proof?.inspect(refs) ?: ReviewState("缺少证明")
    var panel by remember { mutableStateOf("") }
    val list = rememberLazyListState()
    val unit = vm.handbook.chapters[item.unit]
    var short by remember { mutableStateOf(false) }
    var gap by rememberSaveable { mutableIntStateOf(8) }
    var mode by rememberSaveable { mutableStateOf("可书写") }
    fun update(block: (LearningStep) -> LearningStep) {
        val n = index
        vm.job { journal { it.adjust(r.id) { route -> route.step(n, block) } } }
    }
    val view = rememberScrollState()
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    fun jump(n: Int) {
        focus.clearFocus()
        index = n
        panel = ""
        scope.launch {
            view.scrollTo(0)
            list.scrollToItem(maxOf(0, n - 1))
        }
    }
    if (panel == "adjust") ReplanDialog(vm, r, done) { panel = "" }
    if (panel == "new")
        ProofDialog(vm, refs, null, item.label, r.term, { panel = "" }) { g, w ->
            g.adjust(r.id) { x -> x.step(index) { it.copy(proof = w.id, waive = false) } }
        }
    if (panel == "reuse") {
        var query by remember { mutableStateOf("") }
        val candidates =
            g.works.mapNotNull { a ->
                val status = a.inspect(refs)
                if (!status.ok || !a.matchesWork(status.link, query)) return@mapNotNull null
                Triple(a, status.link, proofGap(r, item, a, status.link))
            }.sortedBy { (work, link, gap) ->
                work.rankWork(item, link) + if (gap.isEmpty()) 0 else 4
            }
        AlertDialog(
            onDismissRequest = { panel = "" },
            title = { Head("旧成果能否覆盖这一步？", 20) },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item {
                        Body(item.check)
                        Field(query, { query = it }, "按学期、能力或标题查找")
                        Caption("也可输入课程或本人分工。相近能力优先，是否达到标准由你核对。")
                    }
                    if (candidates.isEmpty()) item { Caption("没有符合条件的可用作品。请检查关联资料或先补充记录。") }
                    items(candidates, key = { it.first.id }) { (work, link, gap) ->
                        val w = work.report
                        Label(w.title)
                        Caption(w.term + " · " + w.skill + " · " + w.help + " · " + participation(work, link))
                        Body(w.role)
                        if (link?.quiz != null) Caption(link.info)
                        if (gap.isNotEmpty()) Caption(gap, color = Ochre)
                        Link(if (gap.isEmpty()) "符合本步标准，关联此项" else "只记录练习，不抵扣本步") {
                            update { it.copy(proof = w.id, waive = false) }
                            panel = ""
                        }
                        HorizontalDivider(color = Mist)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { panel = "" }) { Text("关闭") } },
        )
    }
    if (panel == "remove")
        Confirm("移除整条路线？", "移除步骤、草稿、调整记录。已录入成长档案的作品保留。", "确认移除路线", true, { panel = "" }) {
            vm.job {
                journal { it.remove(r.id) }
                vm.back()
            }
        }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "沿路线学习") { Link("成长档案") { vm.go(Place.PORTFOLIO) } }
        Column(
            Modifier.weight(1f)
                .verticalScroll(view)
                .padding(horizontal = Sides)
                .padding(top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            Panel(bg = Night) {
                Caption(r.term + " · " + r.start + " 至 " + r.deadline, color = Bud)
                Head(r.goal, 20, color = PaperWhite)
                if (r.base != "" || r.tools != "")
                    Body(
                        listOf(r.base, r.tools).filter { it.isNotBlank() }.joinToString(" · "),
                        15,
                        PaperWhite,
                    )
                Label(done.size.toString() + " / " + r.steps.size + " 步有实践证明", 19, Lime)
            }
            Section("每天 " + r.daily + " 分钟", "重排时间") {
                focus.clearFocus()
                panel = "adjust"
            }
            androidx.compose.foundation.lazy.LazyRow(
                state = list,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(r.steps.size) { i ->
                    val w = r.steps[i]
                    val color = if (i == index) Pine else Sub
                    Column(
                        Modifier.widthIn(max = 208.dp)
                            .clip(Mini)
                            .background(if (i == index) Bud else Mist)
                            .clickable { jump(i) }
                            .padding(12.dp),
                    ) {
                        Label((i + 1).toString() + "　" + w.label, 15, color)
                        Caption(
                            when {
                                i in done -> "有证明"
                                w.proof != "" -> "待补证"
                                w.waive -> "暂缓"
                                w.date != "" -> w.date + " 前"
                                else -> "待重排"
                            },
                            color = color,
                        )
                    }
                }
            }
            key(index) {
                Caption(
                    "第 " +
                        (index + 1) +
                        " 步　/　" +
                        item.minutes +
                        " 分钟 · " +
                        item.date.ifBlank { "未安排" },
                )
                Head(item.label, 23)
                Body(item.task, 17)
                Notice("完成标准　" + item.check)
                if (unit != null)
                    Action(unit.topic, icon = Icons.Outlined.MenuBook) {
                        vm.go(Place.READING, unit.id)
                    }
                when (r.topic) {
                    "portrait" -> LightAction("对照两次作品") { vm.go(Place.FILMS) }
                    "analysis" -> LightAction("打开实验") { vm.go(Place.LABS) }
                    else -> LightAction("打开学习项目") { vm.go(Place.PROJECTS) }
                }
                Link("只有几分钟，做什么？") { short = !short }
                if (short) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        listOf(1, 3, 5, 8, 10, 20, 30, 45, 60).forEach { v ->
                            Choose("$v 分钟", v == gap) { gap = v }
                        }
                    }
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("可书写", "静音阅读", "只听").forEach { v ->
                            Choose(v, v == mode) { mode = v }
                        }
                    }
                    Body(
                        when {
                            mode == "只听" -> "回听自己的录课或网课标记，结束后说出一条仍需验证的条件。"
                            gap == 1 -> "合上资料，回想要解决的主要问题。"
                            gap <= 8 ->
                                unit?.questions?.firstOrNull()?.prompt ?: "指出一个会让本步失败的条件，再想想如何检验。"
                            mode == "静音阅读" -> unit?.example ?: item.check
                            gap >= item.minutes -> item.task
                            else -> "先记录输入和限制，留下一处待验证的细节。"
                        },
                    )
                    if (mode == "只听") Link("回听本机片段") { vm.go(Place.FILMS) }
                    Caption("临时练习可以留在本步笔记里，不自动算作完成。")
                }
                ProjectText(item.personal, "本步草稿与下一件事", lines = 3, max = 2000) { v ->
                    update { it.copy(personal = v) }
                }
                Section(proof?.report?.title ?: "实践证明")
                Caption(check.message)
                if (proof != null && check.ok) {
                    Body(proof.report.role + " · " + participation(proof, check.link))
                    val gapText = proofGap(r, item, proof, check.link)
                    if (gapText.isNotEmpty()) Caption(gapText, color = Ochre)
                } else Caption("缺少可用证明，暂不判断是否掌握。")
                check.link?.let { l -> Link("查看原始记录") { openSource(vm, l) } }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("留一份成果", Modifier.weight(1f)) { panel = "new" }
                    LightAction("用已有作品", Modifier.weight(1f)) { panel = "reuse" }
                }
                if (item.proof != "") Link("取消关联") { update { it.copy(proof = "") } }
                Row {
                    if (index > 0) Link("上一步", Modifier.weight(1f)) { jump(index - 1) }
                    if (index < r.steps.lastIndex) Link("下一步") { jump(index + 1) }
                }
            }
            Caption(r.advice + " 进度基于自述与关联状态，不代表独立掌握。")
            if (r.history.isNotEmpty()) {
                var log by remember { mutableStateOf(false) }
                Link("调整记录 · " + r.history.size) { log = !log }
                if (log)
                    r.history.forEach { h ->
                        Caption(
                            formatTime(h.at) +
                                " 调整前　" +
                                h.start +
                                " 至 " +
                                h.deadline +
                                " · 每天 " +
                                h.daily +
                                " 分钟",
                        )
                    }
            }
            Link("移除路线", color = Ochre) { panel = "remove" }
        }
    }
}

@Composable
private fun WarmupPage(vm: StudyModel, s: Shelf, id: String) {
    if (id.isEmpty()) {
        val upcoming = upcomingLessons(s.term.tasks)
        FlowPage(vm, "五分钟预习") {
            Head("哪一讲要预习？", 19)
            if (upcoming.isEmpty()) Caption("从课表或通知中记下上课安排，再选章节核对基础。")
            upcoming.forEachIndexed { i, t ->
                val title = (if (i == 0 && t.kind == "上课") "下一课 · " else "") + t.title
                LineItem(
                    title,
                    Icons.Outlined.Event,
                    t.course +
                        " · " +
                        t.describe() +
                        " · " +
                        t.lessonState(s.growth.previews).status,
                ) {
                    vm.go(Place.PRECLASS, t.id)
                }
            }
            LightAction("从课表或通知新建") { vm.go(Place.AGENDA, "notice") }
            Link("先读一章讲义") { vm.go(Place.RESOURCES) }
        }
        return
    }
    val t = s.term.tasks.find { it.id == id }
    if (t == null) {
        FailurePane("找不到安排", "原安排已移除。", "返回日程") { vm.replace(Place.AGENDA) }
        return
    }
    val lesson = t.lessonState(s.growth.previews)
    val earlier = lesson.earlier
    var unit by
        rememberSaveable(id, lesson.version) {
            mutableStateOf(
                lesson.latest?.unit
                    ?: if (lesson.changed) ""
                    else
                        vm.handbook.chapters.values
                            .find { t.title.contains(it.topic) }
                            ?.id
                            .orEmpty(),
            )
        }
    var replace by remember(id, lesson.version) { mutableStateOf("") }
    var choose by remember { mutableStateOf(false) }
    if (choose) {
        var q by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { choose = false },
            title = { Field(q, { q = it }, "搜索章节") },
            text = {
                LazyColumn {
                    vm.handbook.matching(q).forEach { (b, rows) ->
                        item { Section(b.name) }
                        items(rows, key = { it.id }) { u ->
                            Link(u.topic) {
                                unit = u.id
                                replace = ""
                                choose = false
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { choose = false }) { Text("取消") } },
        )
    }
    val review = vm.routes.preview(unit, s.booklets)
    FlowPage(vm, "五分钟预习") {
        Head(t.title, 22)
        Caption(t.course + " · " + t.describe() + " · 课前自评单独记录，不计作正式答卷。")
        if (!lesson.active) Notice("本次安排已结束或取消，预习不再提醒。")
        if (lesson.active) {
            if (lesson.changed) Notice("上课安排已变，旧预习不再提醒。请按新通知重选章节。")
            LightAction(vm.handbook.chapters[unit]?.topic ?: "选择对应章节") { choose = true }
        }
        val w = lesson.current.find { it.unit == unit }
        val stale =
            w == null && earlier.any { it.day == t.date && it.unit == unit } && replace != unit
        if (lesson.active && review != null && s.holdsChapter(review.first.id))
            Notice("待补章节有未交卷练习，请交卷后再看课前题与解析。")
        else if (lesson.active && stale) {
            Caption("今天同一章节已有调课前的尝试。再次作答会替换这一份记录。")
            LightAction("开始本次预习") { replace = unit }
        } else if (lesson.active && review != null)
            key(id, lesson.version, unit) {
                var reply by rememberSaveable { mutableStateOf(w?.reply.orEmpty()) }
                var show by rememberSaveable { mutableStateOf(w?.score in setOf("复习", "了解")) }
                fun keep(score: String) {
                    val p = Warmup(id, unit, t.date, t.title, reply, score)
                    vm.job { journal { it.put(p) } }
                }
                val (base, why) = review
                val q = vm.routes.warmupQuestion(base, s.booklets)
                Caption("先查一处基础 · " + why + " · 读两分钟，独立试答两分钟，再用一分钟核对")
                Head(base.topic, 20)
                Body(base.idea)
                Body(base.example)
                Label(q.prompt)
                Field(
                    reply,
                    {
                        reply = it
                        show = false
                        keep("")
                    },
                    "我的课前尝试",
                    lines = 2,
                    max = 800,
                )
                if (show) {
                    Notice("参考　" + q.answer + "。" + q.why)
                    Row {
                        Link("还要复习") { keep("复习") }
                        Link("已经了解") { keep("了解") }
                        Link("去补这章") { vm.go(Place.READING, base.id) }
                    }
                } else {
                    Action("核对课前题", enabled = reply.isNotBlank()) { show = true }
                    Link("跳过预习") { keep("跳过") }
                }
                Link("直接去本节讲义") { vm.go(Place.READING, unit) }
            }
        if (earlier.isNotEmpty()) Section("历次预习")
        earlier.take(50).forEach { q ->
            Body(
                (if (q in lesson.current) "" else "调课前 · ") +
                    q.day +
                    "　" +
                    (vm.handbook.chapters[q.unit]?.topic ?: q.title) +
                    " · " +
                    q.score.ifBlank { "草稿" } +
                    "　" +
                    q.reply,
            )
        }
    }
}
