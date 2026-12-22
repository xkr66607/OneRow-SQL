package cn.shiwen.study

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.MenuBook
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
import androidx.core.net.toUri
import cn.shiwen.core.*
import kotlinx.coroutines.*

fun StudyModel.lesson(t: Topic, step: Int? = null, values: List<Double>? = null) = job {
    val page = route.nonce
    campus { s ->
        val updated =
            catalog.update(s, t) { it.copy(step = step ?: it.step, values = values ?: it.values) }
        if (catalog.journal(updated, t).step != 2) updated.consult(setOf(t.id)) else updated
    }
    if (route.nonce == page) go(Place.LESSON, t.id)
}

fun StudyModel.beginSheet(make: (Campus) -> TestSheet?) = job {
    val page = route.nonce
    campus { s ->
        if (s.session != null) s else make(s)?.let { s.attach(it) } ?: s
    }
    if (shelf.value.campus.session == null) notice("这一组题目正在待核实列表中。")
    else if (route.nonce == page) go(Place.SOLVE)
}

fun StudyModel.practice(t: Topic, transfer: Boolean = false) = beginSheet { s ->
    catalog.practice(s, t, transfer, today)
}

fun StudyModel.putStep(t: Topic, step: Int) = job {
    campus { s ->
        val next = catalog.update(s, t) { it.copy(step = step) }
        if (step == 2) next else next.consult(setOf(t.id))
    }
}

@Composable
fun CourseTimer(vm: StudyModel, test: TestSheet?) {
    LaunchedEffect(test?.id, test?.until) {
        if (test == null || test.until == 0L || !vm.catalog.compatible(test)) return@LaunchedEffect
        while (!test.expired()) delay((test.until - now()).coerceIn(60L, 750L))
        var saved = false
        vm.job {
                campus { s ->
                    if (s.session?.id != test.id) s
                    else vm.catalog.finish(s, test.id).also { saved = it.session == null }
                }
                if (saved) {
                    vm.notice("时间到，已按最后保存的选项交卷。")
                    if (vm.route.place == Place.SOLVE) vm.replace(Place.SCORE, test.id)
                }
            }
            .join()
    }
}

@Composable
fun PendingSheet(vm: StudyModel, s: Campus) {
    val x = s.session ?: return
    Panel(bg = Sand, pad = 13, onClick = { vm.go(Place.SOLVE) }) {
        Label("继续未交练习 · " + x.title, 16, Ochre)
        Caption(
            "已答 ${x.answers.count{it>=0}} / ${x.ids.size}" +
                if (x.until > 0) "　截止 " + formatTime(x.until) else "　自动存到本机",
        )
    }
}

@Composable
fun ReviewPlan(vm: StudyModel, s: Campus, t: Topic) {
    var show by rememberSaveable(t.id) { mutableStateOf(false) }
    val whenNext = s.reminders[t.id]
    val status =
        when {
            vm.catalog.owner(t.id).id in s.left -> "课程已退出"
            whenNext == Long.MAX_VALUE -> "已暂停"
            whenNext != null && whenNext > vm.today -> dayName(whenNext, vm.today) + "起"
            else -> "隔日建议"
        }
    Link("本节复测 · " + status) { show = !show }
    if (show) {
        fun set(at: Long?) {
            vm.job {
                campus { it.remind(t.id, at) }
                show = false
                vm.notice("已更新本节复测安排")
            }
        }
        Caption("仅在应用内提示，改动不会删掉旧答卷。退出课程后需先重新加入。")
        if (whenNext != Long.MAX_VALUE) {
            LightAction("推迟到后天") { set(vm.today + 2) }
            Link("暂停本节") { set(Long.MAX_VALUE) }
        }
        if (whenNext != null) Link("恢复隔日建议") { set(null) }
    }
}

@Composable
fun ReviewStrip(vm: StudyModel, s: Campus, due: List<Topic>, full: Boolean = false) {
    val misses = vm.catalog.wrong(s)
    Panel(pad = 13, gap = 6) {
        Section("课程复习", "答卷与错题") { vm.go(Place.ANSWERS) }
        due.take(if (full) 20 else 2).forEach { t ->
            LineItem("隔日复测 · " + t.title, Icons.Outlined.Refresh, "换一道题，先不看旧答案") {
                vm.practice(t, true)
            }
            ReviewPlan(vm, s, t)
        }
        if (due.isEmpty() && full)
            Caption(if (s.records.isEmpty()) "完成一道练习，下一天从这里换题复测。" else "今天没有到期的换题复测。")
        if (misses.isNotEmpty())
            Link("错题本 · ${misses.size} 题") { vm.go(Place.ANSWERS, opt = "wrong") }
        if (full) Link("考前练习") { vm.go(Place.PAPER, "linear") }
    }
}

@Composable
fun StartWithQuestion(vm: StudyModel) {
    val unit = vm.handbook.chapters["rcal7"]
    var preview by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    Box(
        Modifier.fillMaxWidth().clip(Rounded).background(Brush.linearGradient(listOf(Pine, Night))),
    ) {
        Image(
            androidx.compose.ui.res.painterResource(R.drawable.study_step),
            null,
            Modifier.align(Alignment.TopEnd).fillMaxWidth(.39f).padding(top = 10.dp, end = 5.dp),
        )
        Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Head("哪一步没听懂？", 23, color = PaperWhite)
            Body("圈出原句，先看一步提示。\n明天换道题，自己试一次。", 14, Bud)
            Row(
                horizontalArrangement = Arrangement.spacedBy(9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Action("拍照提问", tint = Lime, fg = Night, icon = Icons.Outlined.PhotoCamera) {
                    vm.go(Place.CAPTURE)
                }
                if (unit != null) Link("用例题试试", color = PaperWhite) { preview = true }
            }
        }
    }
    if (preview && unit != null) {
        val prompt = "为什么这个定积分是零，面积却不为零？"
        AlertDialog(
            onDismissRequest = { if (!busy) preview = false },
            containerColor = PaperWhite,
            title = { Head("用讲义试一次", 20) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Caption("高等数学 · ${unit.topic} · 自编讲义")
                    Body(unit.example)
                    Label(prompt, 17, Pine)
                    Caption("先写自己的想法，再看提示。只把这段原文和问题存到本机。你可以在下一步修改问题。")
                    Link("先看整章讲义") {
                        preview = false
                        vm.go(Place.READING, unit.id)
                    }
                }
            },
            confirmButton = {
                Action("从这一步开始", enabled = !busy) {
                    busy = true
                    val item =
                        Entry(
                            question = prompt,
                            source = unit.example,
                            course = "高等数学",
                            anchor =
                                Anchor(
                                    fileLabel = "拾问 · ${Handbook.edition} / ${unit.topic} / 例题推演",
                                ),
                        )
                    vm.job {
                        try {
                            val prior =
                                shelf.value.real.find {
                                    !it.protected &&
                                        !it.hidden &&
                                        !it.waitingForCheck &&
                                        it.source == item.source &&
                                        it.question == item.question &&
                                        it.course == item.course
                                }
                            if (prior == null) insert(item)
                            preview = false
                            vm.go(Place.GUIDE, prior?.id ?: item.id)
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            dismissButton = { Link("取消") { preview = false } },
        )
    }
}

@Composable
fun CourseHero(vm: StudyModel, s: Campus) {
    val books = vm.catalog.books
    val t =
        s.journals.firstNotNullOfOrNull { vm.catalog.topic(it.topic) }
            ?: (books.firstOrNull { it.id in s.joined } ?: books.first()).lessons.first()
    val b = vm.catalog.owner(t.id)
    val j = vm.catalog.journal(s, t)
    val active = j.updated != 0L
    val type = if (active) "上次的短课" else if (b.id in s.joined) "已加入" else "体验短课"
    Panel(bg = Celery, pad = 13, gap = 6) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Caption("$type · ${b.name} · ${t.minutes} 分钟")
                Label(t.title + if (t.id == "lin1") "？" else "", 16)
            }
            LightAction(if (active) "继续这节课" else "开始这一课") { vm.lesson(t) }
        }
    }
}

@Composable
fun HomeActions(vm: StudyModel, first: Boolean) {
    val icons =
        listOf(
            Icons.Outlined.AutoStories,
            if (first) Icons.Outlined.MicNone else Icons.Outlined.PhotoCamera,
            Icons.AutoMirrored.Outlined.Assignment,
        )
    val tones = listOf(Bud to Pine, Sand to Ochre, Lilac to Purple)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            listOf("找课程学", if (first) "录课堂" else "拍照提问", "考前练习").forEachIndexed { i, name ->
                Column(
                    Modifier.weight(1f)
                        .clip(Rounded)
                        .background(PaperWhite)
                        .border(1.dp, Mist, Rounded)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                            when (i) {
                                0 -> vm.home(Place.COURSES)
                                1 -> vm.go(if (first) Place.LIVE else Place.CAPTURE)
                                else -> vm.go(Place.COURSES, "exams")
                            }
                        }
                        .padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Glyph(icons[i], tones[i].first, tones[i].second, 42)
                    Label(name, 14)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            LightAction("全部工具", Modifier.weight(1f), Icons.Outlined.GridView) {
                vm.go(Place.TOOLS)
            }
            if (first)
                LightAction("导入讲义", Modifier.weight(1f), Icons.Outlined.NoteAdd) {
                    vm.go(Place.CAPTURE)
                }
            else
                LightAction("录课堂", Modifier.weight(1f), Icons.Outlined.MicNone) {
                    vm.go(Place.LIVE)
                }
        }
    }
}

@Composable
fun BooksPage(vm: StudyModel, shelf: Shelf) {
    val s = shelf.campus
    var mine by rememberSaveable { mutableStateOf(false) }
    var q by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(Sides, 15.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Head("公共课程", 27, Modifier.weight(1f))
                Link("我的资料") { vm.go(Place.LIBRARY) }
            }
        }
        item { PendingSheet(vm, s) }
        item { Field(q, { q = it }, "搜索公共课程", "如 导数、线程或方程组", max = 100) }
        if (q.isBlank()) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Choose("全部课程", !mine, Modifier.weight(1f)) { mine = false }
                    Choose("已加入 · ${s.joined.size}", mine, Modifier.weight(1f)) { mine = true }
                }
            }
            val list = vm.catalog.books.filter { !mine || it.id in s.joined }
            items(list, key = { it.id }) { b ->
                val done = b.lessons.count { vm.catalog.recent(s, it) != null }
                Panel(pad = 16, gap = 7, onClick = { vm.go(Place.BOOK, b.id) }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Head(b.name, 20, Modifier.weight(1f))
                        if (b.id in s.joined) Chip("已加入")
                        Icon(Icons.Outlined.ChevronRight, null, tint = Pine)
                    }
                    Body(b.intro, 14, Sub)
                    Caption("${b.lessons.size} 节 · ${b.size} 道题 · 已练 $done 节")
                }
            }
            if (list.isEmpty()) item { Notice("进入公共课程目录，点击加入我的课程。") }
        } else {
            if (vm.catalog.isScope(q)) item { Notice("目前无法确认本班考试范围，以下仅是通用课程。") }
            val result = vm.catalog.search(q)
            items(result, key = { it.id }) { t ->
                LineItem(
                    t.title,
                    Icons.AutoMirrored.Outlined.MenuBook,
                    vm.catalog.owner(t.id).name,
                ) {
                    vm.lesson(t)
                }
            }
            val readings = vm.handbook.matching(q).flatMap { it.second }
            if (readings.isNotEmpty()) {
                item {
                    Section("公共资料 · ${readings.size} 章", "更多") {
                        vm.go(Place.RESOURCES, opt = q.take(80))
                    }
                }
                items(readings.take(3), key = { "reading-" + it.id }) { c ->
                    LineItem(
                        c.topic,
                        Icons.AutoMirrored.Outlined.MenuBook,
                        "自编讲义 · " + vm.handbook.parent(c.id)!!.name,
                    ) {
                        vm.go(Place.READING, c.id)
                    }
                }
            } else if (result.isEmpty()) item { Caption("没有找到相关短课或讲义，可以换个关键词。") }
        }
        item { ProjectLink(vm, shelf) }
        item { Caption("拾问自编试学内容，待学科复核。公共课程与个人资料分开。") }
    }
}

@Composable
fun BookPage(vm: StudyModel, s: Campus, b: Book) {
    val member = b.id in s.joined
    val recent =
        s.journals
            .firstOrNull { j -> b.lessons.any { it.id == j.topic } }
            ?.topic
            ?.let(vm.catalog::topic)
    var leave by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val writer =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null)
                vm.job {
                    val quick = buildString {
                        appendLine("拾问 · " + b.name + "速查   " + b.edition + " · 待学科复核")
                        appendLine(b.scope)
                        b.lessons.forEach { t ->
                            appendLine()
                            appendLine(t.title)
                            appendLine(t.guide)
                            t.steps.forEach { appendLine(it) }
                            appendLine("易错点　" + t.trap)
                        }
                        b.sources.forEach { appendLine(it.title + "  " + it.url) }
                    }
                    withContext(Dispatchers.IO) {
                        checkNotNull(ctx.contentResolver.openOutputStream(uri))
                            .bufferedWriter()
                            .use { it.write(quick) }
                    }
                    vm.notice("速查表已保存")
                }
        }
    FlowPage(vm, b.name) {
        PendingSheet(vm, s)
        Panel {
            Label(b.intro, 17)
            Caption("${b.level} · ${b.lessons.size} 节 · ${b.minutes} 分钟 · ${b.size} 道题")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(if (recent == null) "从头学" else "继续学习", Modifier.weight(1f)) {
                    vm.lesson(recent ?: b.lessons.first())
                }
                LightAction("直接练一题", Modifier.weight(1f)) {
                    vm.practice(recent ?: b.lessons.first())
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LightAction("考前练习", Modifier.weight(1f)) { vm.go(Place.PAPER, b.id) }
                LightAction(if (member) "已加入 · 退出" else "加入我的课程", Modifier.weight(1.2f)) {
                    if (member) leave = true
                    else
                        vm.job {
                            campus { it.join(b.id, true) }
                            vm.notice("已加入我的课程")
                        }
                }
            }
        }
        Section("课程目录", "答卷与错题") { vm.go(Place.ANSWERS) }
        Panel(pad = 13, gap = 2) {
            b.lessons.forEach { t ->
                LineItem(
                    b.number(t) + "　" + t.title,
                    Icons.Outlined.AutoStories,
                    "${t.minutes} 分钟 · ${t.questions.size} 道题 · " + vm.catalog.evidence(s, t),
                ) {
                    vm.lesson(t)
                }
            }
        }
        CourseCarry(vm, b, s)
        Panel {
            Label("这门课包含什么")
            Body(b.scope, 14)
            Body("建议先会　" + b.pre, 14)
            Caption("拾问自编 · AI 辅助起草 · 待学科复核。试学题不代表学校考试要求。")
            Caption("${b.edition} · ${b.checked} 整理。以下仅为联网查阅入口。")
            b.sources.forEach { x ->
                Link(x.title) {
                    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, x.url.toUri())) }
                        .onFailure { vm.notice("请在浏览器中访问资料来源。") }
                }
            }
            LightAction("下载速查表") { writer.launch("拾问-" + b.name + "-速查.txt") }
        }
    }
    if (leave)
        Confirm("退出这门课？", "暂停这门课的隔日提醒。保留个人笔记、答卷和错题，之后可以重新加入。", "退出课程", close = { leave = false }) {
            vm.job { campus { it.join(b.id, false) } }
        }
}

@Composable
fun LessonPage(vm: StudyModel, shelf: Shelf, t: Topic) {
    val s = shelf.campus
    val b = vm.catalog.owner(t.id)
    val j = vm.catalog.journal(s, t)
    val last = vm.catalog.recent(s, t)
    var note by rememberSaveable(t.id) { mutableStateOf(j.note) }
    var showRubric by rememberSaveable { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    if (clearing)
        Confirm(
            "清除这节课的笔记和阅读位置？",
            "一并清除预测与实验参数。答卷、项目、复测安排和已导出的文件保留。本机跳过较早的接续文件中的这节笔记。",
            "确认清除",
            true,
            { clearing = false },
        ) {
            vm.job {
                campus { it.clearReading(t.id) }
                note = ""
                clearing = false
                vm.home()
                vm.notice("已清除本节笔记和阅读位置")
            }
        }
    FlowPage(vm, t.title, actions = { Link("目录") { vm.go(Place.BOOK, b.id) } }) {
        Caption("${b.name} · 第 ${b.number(t)} 节 · 约 ${t.minutes} 分钟")
        PendingSheet(vm, s)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf("先试一试", "分步讲义", "自己做").forEachIndexed { i, name ->
                Choose(name, j.step == i, Modifier.weight(1f)) { vm.putStep(t, i) }
            }
        }
        when (j.step) {
            0 -> {
                Label(t.objective)
                Body("先猜一猜　" + t.guide, 14, Sub)
                Workbench(vm, t, j)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("看分步讲义", Modifier.weight(1f)) { vm.putStep(t, 1) }
                    LightAction("直接练习", Modifier.weight(1f)) { vm.putStep(t, 2) }
                }
            }
            1 -> {
                Panel {
                    Head(t.guide, 18)
                    t.steps.forEachIndexed { i, x -> Body("0${i+1}　$x") }
                    Label("对照两个例子")
                    t.examples.forEachIndexed { i, x -> Notice(x, "例 ${i+1}") }
                    Notice(t.trap, "容易混淆的地方", Sand)
                    Caption("拾问自编 · ${b.edition} · 待学科复核")
                    Action("自己做一道") { vm.putStep(t, 2) }
                }
            }
            else -> {
                Panel {
                    Head(vm.catalog.evidence(s, t), 20)
                    Body("交卷后查看依据，隔日换一个情境。复测时会分别记录题内提示和查阅过的本节内容。")
                    if (last != null) ReviewPlan(vm, s, t)
                    if (last != null) Link("查看上次作答") { vm.go(Place.SCORE, last.batch) }
                    Action(
                        if (s.session != null) "继续答卷" else if (last == null) "开始独立练习" else "再做一题",
                    ) {
                        vm.practice(t)
                    }
                    LightAction("本节组卷") { vm.go(Place.PAPER, b.id, t.id) }
                }
            }
        }
        Panel {
            Label(if (t.id == "soc2") "写一段有依据的判断" else "这一节的笔记")
            Field(
                note,
                { n ->
                    note = n
                    vm.job { campus { old -> vm.catalog.update(old, t) { it.copy(note = n) } } }
                },
                "本节笔记",
                "先写预测，或记录一个疑问。",
                3,
                max = 1800,
            )
            Caption(
                if (j.note != note) "保存中，离开前请确认"
                else if (note.isNotBlank()) "笔记已存到本机" else "仅在这台设备保存",
            )
            if (t.id == "soc2") {
                Link(if (showRubric) "收起自查" else "按四个标准自查") { showRubric = !showRubric }
                if (showRubric)
                    Notice(
                        "比较口径、原数与单位、其他可能原因、还缺的对照各 1 分。只写政策有效缺少对照。例　两年末城镇常住人口相差 1,030 万人，自然增减和区划调整也可能影响总量，需补充可比地区的前后对照。自查不计入客观题。",
                    )
            }
            LightAction("带到个人资料库提问", enabled = note.length <= 600) {
                val e =
                    Entry(
                        course = b.name,
                        question = note.trim().ifEmpty { t.guide },
                        source = t.steps.joinToString("\n"),
                        anchor = Anchor(fileLabel = "拾问 · " + t.title + " · " + b.edition),
                        protected = true,
                    )
                vm.job {
                    insert(e)
                    vm.item(e.id)
                }
            }
            Caption("复制本课三段讲义和疑问。默认保密，不发送给模型。")
            MethodActions(vm, shelf, topic = t)
            if (j.updated > 0) Link("清除笔记和阅读位置", color = Red) { clearing = true }
        }
    }
}

@Composable
fun CourseMatch(vm: StudyModel, e: Entry, q: String = e.question) {
    val t = remember(q, e.version) { vm.catalog.match(q, e.source) } ?: return
    val b = vm.catalog.owner(t.id)
    Panel(bg = Bud, pad = 12, gap = 6) {
        Label("相关短课 · " + t.title, 16, Pine)
        Caption("本机匹配 · ${b.name} · ${b.edition} · 待学科复核")
        if (vm.catalog.isScope(q)) Body("目前无法确认本班考试范围。", 14)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            LightAction("动手试一试", Modifier.weight(1f)) { vm.lesson(t, 0) }
            LightAction("看分步讲义", Modifier.weight(1f)) { vm.lesson(t, 1) }
        }
    }
}

@Composable
fun CoursePage(vm: StudyModel, s: Shelf, r: Route) {
    val lesson = vm.catalog.topic(r.id)
    val b = vm.catalog.book(r.id)
    when {
        r.place == Place.BOOK && b != null -> BookPage(vm, s.campus, b)
        r.place == Place.LESSON && lesson != null -> LessonPage(vm, s, lesson)
        r.place == Place.PAPER && b != null -> PaperPage(vm, s.campus, b, vm.catalog.topic(r.opt))
        r.place == Place.SOLVE -> SolvePage(vm, s.campus)
        r.place == Place.SCORE -> ScorePage(vm, s, r.id)
        r.place == Place.ANSWERS -> AnswersPage(vm, s.campus, r.opt)
        else -> FailurePane("本课版本已更改", "保留原有记录。", "返回课程") { vm.home(Place.COURSES) }
    }
}
