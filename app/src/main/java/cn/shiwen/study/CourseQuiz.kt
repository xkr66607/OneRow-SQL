package cn.shiwen.study

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun AssessmentPage(vm: StudyModel, w: Workbook, c: Syllabus) {
    val bank = remember(c) { c.bank() }
    var custom by rememberSaveable { mutableStateOf(false) }
    var test by rememberSaveable { mutableIntStateOf(0) }
    val row = w.joinFor(c.id)
    val plan = remember(c, row) { c.classPlan(row) }
    var scoped by rememberSaveable(row?.id, row?.at) { mutableStateOf(plan.active) }
    var range by
        rememberSaveable(row?.id, row?.at) {
            mutableStateOf(if (plan.active) plan.chapters else c.chapters.map { it.id })
        }
    val formId =
        if (custom && scoped && row != null) "class:" + row.id
        else if (custom) "custom" else "exam:" + test
    var count by rememberSaveable { mutableIntStateOf(12) }
    var unseen by rememberSaveable { mutableStateOf(false) }
    val exam = c.exams[test]
    val prior = remember(w, c) { QuestionHistory(w, c, bank) }
    val drafts = w.drafts.filter { it.course == c.id && it.version == c.version }
    val chosen =
        if (!custom) exam.tasks.mapIndexed { i, _ -> bank.getValue("e:" + test + ":" + i) }
        else
            c.chapters
                .filter { it.id in range }
                .map { ch ->
                    val lessons =
                        ch.lessons
                            .map { it.id }
                            .filter { !scoped || (plan.ready && it in plan.sections) }
                            .toSet()
                    val complete = lessons.size == ch.lessons.size
                    bank.values.filter {
                        it.lesson in lessons &&
                            (complete || (!it.key.startsWith("c:") && !it.key.startsWith("b:"))) &&
                            !it.key.startsWith("e:") &&
                            !it.key.startsWith("s:") &&
                            (!unseen || prior.fresh(it.key))
                    }
                }
                .flatMapIndexed { i, list ->
                    list.mapIndexed { j, q -> (j * c.chapters.size + i) to q }
                }
                .sortedBy { it.first }
                .take(count)
                .map { it.second }
    val covered =
        c.chapters.count { ch -> ch.lessons.any { l -> chosen.any { it.lesson == l.id } } }
    val newItems = chosen.count { prior.fresh(it.key) }
    val pending = chosen.count { prior.kind(it.key) == CourseExposure.UNKNOWN }
    val related = chosen.count { prior.kind(it.key) == CourseExposure.RELATED }
    val waiting =
        drafts
            .filter { d ->
                sameClassForm(d.form, formId) && d.items.map { it.key } == chosen.map { it.key }
            }
            .maxByOrNull { it.at }
    var minutes by
        rememberSaveable(custom, test) {
            mutableStateOf((if (custom) 0 else exam.minutes).toString())
        }
    val valid = minutes.toIntOrNull() in 0..1440
    FlowPage(
        vm,
        "考试与作业",
        actions = { Link("答卷") { vm.go(Place.WORKBOOK, c.id) } },
        footer = {
            Foot {
                Action(
                    if (waiting != null) "继续未交卷"
                    else if (chosen.isEmpty()) "没有符合条件的题" else "开始作答 · " + chosen.size + " 题",
                    Modifier.fillMaxWidth(),
                    enabled = chosen.isNotEmpty() && valid,
                ) {
                    if (waiting != null) vm.go(Place.SITTING, waiting.id)
                    else
                        vm.launchCourse(
                            c,
                            chosen,
                            if (custom && scoped && row != null)
                                (row.classTitle() + " · 班内练习").take(390)
                            else if (custom) "按章组卷" else exam.title,
                            formId,
                            minutes.toInt(),
                        )
                }
            }
        },
    ) {
        Head(c.title, 23)
        CourseChips {
            Choose("独立命题", !custom) { custom = false }
            Choose("用练习组卷", custom) { custom = true }
        }
        if (custom) {
            Body("取自课内训练和章末综合，按章轮换。已练和正在作答的题会另外标出。", 14, Sub)
            Toggle("排除原题和旧版同号待核题", unseen) { unseen = it }
            CourseChips {
                listOf(5, 12, 20, 40).forEach { n ->
                    Choose("至多 " + n + " 题", count == n) { count = n }
                }
            }
            if (scoped) {
                Body(
                    if (plan.ready) "只从本班匹配的 " + plan.sections.size + " 节中选题。未选完整章时跳过跨节综合题。"
                    else "本班范围未匹配或版本已变，请回课程核对。",
                    14,
                )
                Link("改从完整目录选题") {
                    scoped = false
                    range = c.chapters.map { it.id }
                }
            } else {
                if (plan.ready)
                    Link("按我的班级范围") {
                        scoped = true
                        range = plan.chapters
                    }
                Section("练习范围", if (range.isEmpty()) "全选" else "清空") {
                    range = if (range.isEmpty()) c.chapters.map { it.id } else emptyList()
                }
                Panel(pad = 14, gap = 3) {
                    c.chapters.forEach { ch ->
                        Toggle(ch.id + "  " + ch.title, ch.id in range) { on ->
                            range = if (on) range + ch.id else range - ch.id
                        }
                    }
                }
            }
        } else {
            Panel(pad = 12, gap = 2) {
                c.exams.forEachIndexed { i, form ->
                    Row(
                        Modifier.fillMaxWidth().clickable { test = i }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = test == i, onClick = { test = i })
                        Column(Modifier.weight(1f)) {
                            Label(form.title, 15)
                            Caption(
                                form.tasks.size.toString() +
                                    " 题  ·  " +
                                    form.tasks.sumOf { it.points } +
                                    " 分",
                            )
                        }
                    }
                }
            }
            Panel(bg = Celery) {
                Label("适用范围")
                Body(exam.scope)
                Label("复习提纲")
                Body(exam.review)
            }
            Caption("拾问原创，未经任课教师审定。没有取得授权的历年卷。")
        }
        Panel {
            Label(
                chosen.size.toString() +
                    " 题 · " +
                    covered +
                    " 章 · " +
                    chosen.sumOf { it.task.points } +
                    " 分",
            )
            Body("无入卷记录 $newItems 题　已入卷 ${chosen.size - newItems - pending} 题")
            Caption(
                "新题中同节练过 $related 题" +
                    (if (pending > 0) " · 旧稿同号待核 $pending 题" else "") +
                    "。本课含草稿，跨版按题面查重。只统计现有记录。",
            )
            Caption("开放题根据评分点自评，单独显示。客观题交卷后再显示参考与解析。")
            if (waiting == null) {
                Field(
                    minutes,
                    { minutes = it.filter { v -> v.isDigit() } },
                    "限时分钟（0 表示不限时）",
                    max = 4,
                )
                if (!valid) Caption("请填 0 至 1440 的整数", color = Red)
                else Caption("离开或切到后台暂停计时。到时提醒，由你决定是否交卷。")
            } else Caption("保留上次计时与作答，不会另开一份相同草稿。")
            Caption("作答期间读过同版同节讲义，可在对应题目说明是否参考。只影响复习建议，不扣分。")
        }
    }
}

@Composable
fun TrialPage(vm: StudyModel, w: Workbook, c: Syllabus, lesson: String) {
    val bank = remember(c) { c.bank() }
    val history =
        w.sheets
            .filter { it.course == c.id && it.version == c.version }
            .sortedByDescending { it.at }
            .flatMap { it.results }
            .filter { it.lesson == lesson }
            .map { it.key }
    val keys =
        (listOf("v:" + lesson, "t:" + lesson) +
                bank.values
                    .filter { it.lesson == lesson && it.key.take(2) in listOf("l:", "c:", "b:") }
                    .map { it.key })
            .filter { it in bank }
    val prior = remember(w, c) { QuestionHistory(w, c, bank) }
    val target =
        keys.firstOrNull { prior.fresh(it) }
            ?: keys.firstOrNull { it != history.firstOrNull() }
            ?: keys.firstOrNull()
    val l = c.lessons.firstOrNull { it.id == lesson }
    if (target == null || l == null) {
        FailurePane("本节已调整", "上次的答案仍在学习记录里。", "返回目录") { vm.replace(Place.SEMESTER, c.id) }
        return
    }
    val pending =
        remember(w, c, lesson) {
            w.follow()
                .filter { it.sheet.course == c.id && it.r.lesson == lesson }
                .flatMap { it.pending }
                .mapNotNull { target ->
                    bank[target.r.key]?.takeIf {
                        it.lesson == lesson && target.matchesRetry(c.version, it.task.question)
                    }
                }
                .distinctBy { it.key }
        }
    FlowPage(vm, "先独立再核对") {
        Head(l.title)
        if (pending.isNotEmpty()) {
            Label("本节还有 " + pending.size + " 题待巩固", 17, Pine)
            Caption("先试原题，交卷后再看上次的依据。每题单独记录。")
            pending.forEach { item ->
                CourseLine(c.id, item.task.question)
                LightAction("重做这题 · " + item.name, Modifier.fillMaxWidth()) {
                    vm.launchCourse(
                        c,
                        listOf(item),
                        l.title + " · " + item.name + "重答",
                        "review",
                        replace = true,
                    )
                }
            }
        }
        if (pending.none { it.key == target }) {
            Body(
                if (!prior.fresh(target)) "本节没有可确认的新题。原题或旧稿同号题按重做练习。"
                else "换个情境，用自己的话作答。提交之后再对照依据。",
            )
            Action(if (!prior.fresh(target)) "重做一次" else "独立试一题", Modifier.fillMaxWidth()) {
                vm.launchCourse(
                    c,
                    listOf(bank.getValue(target)),
                    l.title + " · 复习",
                    "review",
                    help = false,
                    replace = true,
                )
            }
        }
        Link("回到讲义") { vm.go(Place.SEMESTER, c.id, lesson) }
    }
}

@Composable
fun SittingPage(vm: StudyModel, w: Workbook, c: Syllabus, initial: CourseDraft) {
    val bank = remember(c) { c.bank() }
    if (
        c.version != initial.version ||
            initial.items.any {
                it.key !in bank ||
                    (it.pickedText.isNotEmpty() &&
                        it.pickedText != bank[it.key]?.task?.options?.getOrNull(it.pick))
            } ||
            initial.index !in initial.items.indices
    ) {
        FlowPage(vm, "保留的旧答卷") {
            Notice("原版 " + initial.version + " / 当前 " + c.version + "。没有用新版题目覆盖这份草稿。", tone = Sand)
            initial.items.forEach { a ->
                SelectionContainer {
                    Body(
                        a.key +
                            "  " +
                            (if (a.pick >= 0) a.pickedText.ifEmpty { "原题库选项 " + (a.pick + 1) }
                            else "") +
                            "  " +
                            a.answer,
                    )
                }
            }
        }
        return
    }
    var x by remember(initial.id) { mutableStateOf(initial) }
    val timed = x.minutes > 0
    var start by remember { mutableLongStateOf(if (timed) SystemClock.elapsedRealtime() else 0L) }
    var elapsed by remember { mutableIntStateOf(initial.spent) }
    var status by remember { mutableStateOf("进度已存本机") }
    var locked by remember { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    val paused = timed && start == 0L
    val multi = x.items.size > 1
    val a = x.items[x.index]
    val current = bank.getValue(a.key)
    val task = current.task
    val saved = initial.items[x.index]
    val readings = remember(w.visits, initial.id, initial.started) { w.courseReadings(initial) }
    val readAt = readings[current.lesson] ?: 0L
    val opinion = a.readingChoice(readAt)
    val related =
        x.items.count { entry ->
            val at = readings[bank[entry.key]?.lesson] ?: 0L
            entry.done && !entry.help && at != 0L && entry.readingChoice(at).isEmpty()
        }
    val done = x.items.count { it.done }
    val left = (x.minutes * 60 - elapsed / 1000).coerceAtLeast(0)
    val route = vm.route
    fun spent(): Int =
        (x.spent + if (start > 0) (SystemClock.elapsedRealtime() - start).coerceAtLeast(0) else 0L)
            .coerceAtMost(86_400_000L)
            .toInt()
    fun update(next: CourseDraft = x, freeze: Boolean = false, after: (() -> Unit)? = null) {
        if (locked) return
        val record = next.copy(spent = spent(), at = now())
        x = record
        elapsed = record.spent
        start = if (!timed || freeze) 0 else SystemClock.elapsedRealtime()
        status = "保存中…"
        vm.job {
            var saved = false
            try {
                workbook { w -> w.saveDraft(record) }
                saved = true
                if (after != null && vm.route == route) after()
            } finally {
                if (record === x) status = if (saved) "进度已存本机" else "还没存好，请重试"
            }
        }
    }
    fun answer(new: ChosenItem, after: (() -> Unit)? = null) {
        update(
            x.copy(items = x.items.mapIndexed { i, y -> if (i == x.index) new else y }),
            freeze = after != null,
            after = after,
        )
    }
    val owner = LocalLifecycleOwner.current
    val pause by rememberUpdatedState({ if (start > 0 && !locked) update(freeze = true) })
    DisposableEffect(owner, initial.id) {
        val watcher = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) pause()
        }
        owner.lifecycle.addObserver(watcher)
        onDispose {
            owner.lifecycle.removeObserver(watcher)
            pause()
        }
    }
    LaunchedEffect(timed, paused) {
        if (timed && !paused)
            while (isActive) {
                elapsed = spent()
                delay(900)
            }
    }
    fun leave() {
        update(freeze = true) { vm.replace(Place.WORKBOOK, c.id) }
    }
    BackHandler { if (!locked) update(freeze = true) { vm.back() } }
    fun submit() {
        if (locked) return
        val finished = x.copy(spent = spent())
        locked = true
        vm.job {
            try {
                workbook { it.handIn(c, finished) }
                if (vm.route == route) vm.replace(Place.MARKED, finished.id)
            } finally {
                locked = false
            }
        }
    }
    if (confirm)
        Confirm(
            "确认交卷？",
            "已答 " +
                done +
                " / " +
                x.items.size +
                " 题。未答 " +
                (x.items.size - done) +
                " 题，提交后原答保留。" +
                if (related > 0) "另有 ${related} 道已答题的查阅待确认。可回题说明，直接交卷也不扣分。" else "",
            "确认交卷",
            close = { confirm = false },
        ) {
            submit()
        }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Link("保存退出") { leave() }
            Caption(status, Modifier.weight(1f))
            if (timed)
                Link(
                    if (paused) "继续计时"
                    else if (left == 0) "时间到 · 可继续" else "%d:%02d  暂停".format(left / 60, left % 60),
                ) {
                    if (paused) start = SystemClock.elapsedRealtime() else update(freeze = true)
                }
        }
        if (paused) {
            Column(Modifier.padding(Sides), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Head("练习暂停，草稿仍在")
                Action("继续计时") { start = SystemClock.elapsedRealtime() }
            }
            return@Column
        }
        key(x.index) {
            Column(
                Modifier.weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Sides)
                    .padding(bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Caption(
                    c.title +
                        "  ·  " +
                        x.name +
                        if (a.key.startsWith("e:")) "" else " · " + current.lesson + " 节",
                )
                Label(
                    "第 " + (x.index + 1) + " / " + x.items.size + " 题  ·  " + task.points + " 分",
                    15,
                    Pine,
                )
                LinearProgressIndicator(
                    progress = { (x.index + 1f) / x.items.size },
                    modifier = Modifier.fillMaxWidth(),
                    color = Pine,
                    trackColor = Mist,
                )
                CourseLine(c.id, task.question, 21, asHeading = true)
                if (task.listen.isNotBlank()) {
                    SaySelection(true, task.listen)
                    if (saved.support?.sources?.contains("transcript") == true) Body(task.listen)
                    else Link("看原文 · 记为帮助") { answer(a.helpedBy("transcript")) }
                }
                if (task.speak) {
                    Caption("先开口表达一次，再记下你的原话，交卷后对照要点。")
                    if (a.answer.isNotBlank()) SaySelection(true, a.answer)
                }
                val options = task.options.orEmpty()
                displayOrder(x.id, a.key, options.size).forEachIndexed { pos, j ->
                    val option = options[j]
                    val chosen = a.pick == j
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(Mini)
                            .background(if (chosen) Bud else PaperWhite)
                            .border(1.dp, if (chosen) Pine else Mist, Mini)
                            .semantics { selected = chosen }
                            .clickable(enabled = !locked, role = Role.RadioButton) {
                                answer(
                                    a.copy(
                                        pick = if (chosen) -1 else j,
                                        pickedText = if (chosen) "" else option,
                                    ),
                                )
                            }
                            .padding(15.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Label(('A' + pos).toString(), 16, Pine)
                        CourseLine(c.id, option, 16, modifier = Modifier.weight(1f))
                        if (chosen) Icon(Icons.Outlined.Check, "已选", tint = Pine)
                    }
                }
                val reading: @Composable () -> Unit = {
                    if (readAt > 0 && !a.help) {
                        Body("作答期间读过本节，这题参考了吗？", 15)
                        CourseChips {
                            listOf("yes" to "参考了讲义", "no" to "这题没参考").forEach { (v, title) ->
                                Choose(title, opinion == v) {
                                    answer(a.declareReading(readAt, if (opinion == v) "" else v))
                                }
                            }
                        }
                        Caption(
                            if (opinion.isEmpty()) "可不选，保留为查阅待确认。不算独立答对，也不扣分。"
                            else "仅记在这道题。再次点选可撤回。",
                        )
                    }
                }
                if (task.options != null) reading()
                Field(
                    a.answer,
                    { answer(a.copy(answer = it)) },
                    if (task.options != null) "我的依据（可选）" else "我的回答",
                    if (task.options != null) "哪些条件让你这样选？" else "写下步骤、依据或作品说明",
                    lines = if (task.options != null) 2 else 5,
                    max = 8000,
                )
                if (task.options == null) reading()
                if (saved.help) Caption(saved.evidenceNote())
                if (!multi) {
                    if (saved.support?.sources?.contains("hint") == true)
                        Notice(
                            task.hint.ifBlank {
                                c.lessons.find { it.id == current.lesson }?.conditions.orEmpty()
                            },
                            "已用帮助",
                        )
                    else Link("给我一个提示") { answer(a.helpedBy("hint")) }
                    Link("回讲义 · 记为帮助") {
                        answer(a.helpedBy("lesson")) { vm.go(Place.SEMESTER, c.id, current.lesson) }
                    }
                } else {
                    Caption("已答 " + done + " 题，点击题号返回检查")
                    CourseChips {
                        x.items.forEachIndexed { i, ans ->
                            Choose((i + 1).toString() + if (ans.done) " ✓" else "", i == x.index) {
                                update(x.copy(index = i))
                            }
                        }
                    }
                }
            }
        }
        Foot {
            if (x.index > 0)
                LightAction("上一题", Modifier.weight(1f), enabled = !locked) {
                    update(x.copy(index = x.index - 1))
                }
            if (x.index < x.items.lastIndex)
                Action("下一题", Modifier.weight(1f), enabled = !locked) {
                    update(x.copy(index = x.index + 1))
                }
            else
                Action(if (multi) "交卷" else "提交并看依据", Modifier.weight(1f), enabled = !locked) {
                    if (multi || !a.done) confirm = true else submit()
                }
        }
    }
}
