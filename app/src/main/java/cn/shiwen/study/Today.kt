package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun Today(vm: StudyModel, shelf: Shelf) {
    val current = shelf.continuePersonal()
    val ready = shelf.personalDue(vm.today)
    val hasNotes = current != null
    val lastLecture = shelf.lectures.firstOrNull { it.ended && it.duration > 0 }
    Column(
        Modifier.fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = Sides, end = Sides, top = 17.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Caption(dayTitle(vm.today))
                Head(if (hasNotes) "今天接着学" else "今天学什么？", 28)
            }
            IconTouch(Icons.Outlined.Search, "搜索笔记、疑问和录音", PaperWhite) { vm.go(Place.SEARCH) }
            Spacer(Modifier.width(7.dp))
            Box(
                Modifier.size(40.dp).clip(CircleShape).background(Bud).clickable {
                    vm.home(Place.ME)
                },
                contentAlignment = Alignment.Center,
            ) {
                if (shelf.profile.userName.isNotBlank())
                    Head(shelf.profile.userName.take(1), 19, color = Pine)
                else Image(painterResource(R.drawable.badge), "我的拾问", Modifier.size(40.dp))
            }
        }
        if (!hasNotes) Hero(vm)
        if (current != null) {
            val resume = current.draft != null && !current.waitingForCheck
            val go =
                when {
                    current.waitingForCheck -> "复核材料"
                    resume -> "继续作答"
                    else -> "继续学习"
                }
            val course = if (current.protected) "仅本机" else current.course
            val pinned = current.id == shelf.profile.pinned
            Panel(bg = Pine, pad = 20, gap = 13) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Icon(
                        if (pinned) Icons.Outlined.PushPin else Icons.Outlined.History,
                        null,
                        Modifier.size(18.dp),
                        Lime,
                    )
                    Body(
                        "继续上次  ·  " + (if (pinned) "已固定  ·  " else "") + course,
                        13,
                        Bud,
                        lines = 1,
                    )
                }
                Text(
                    if (current.protected) "继续你的保密记录" else current.question,
                    color = PaperWhite,
                    fontSize = 21.sp,
                    lineHeight = 30.sp,
                    fontFamily = Display,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Action(
                    go,
                    tint = Lime,
                    fg = Night,
                    icon = Icons.AutoMirrored.Outlined.ArrowForward,
                ) {
                    if (resume) vm.startTest(current) else vm.item(current.id)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (hasNotes)
                LightAction("用我的资料提问", Modifier.weight(1.35f), Icons.Outlined.Add) {
                    vm.go(Place.CAPTURE)
                }
            LightAction("录课堂", Modifier.weight(1f), Icons.Outlined.MicNone) { vm.go(Place.LIVE) }
            if (!hasNotes)
                LightAction("试用示例", Modifier.weight(1f), Icons.Outlined.AutoStories) {
                    vm.go(Place.SAMPLES)
                }
        }
        if (!hasNotes) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.History, null, Modifier.size(18.dp), Sub)
                Label("继续上次", 15)
                Caption("保存第一条疑问后，在这里继续。", Modifier.weight(1f))
            }
        }
        Separation()
        Section("今日复习", if (ready.isEmpty()) "全部复习" else "查看全部 · ${ready.size}") {
            vm.home(Place.REVIEW)
        }
        if (ready.isEmpty()) {
            Caption("今天没有到期任务。可以在答题后安排复习。")
        } else {
            Column {
                ready.take(2).forEachIndexed { i, e ->
                    if (i > 0) Separation()
                    val next =
                        when {
                            e.draft != null -> "继续作答"
                            e.attempts.lastOrNull()?.submitted?.help?.let { it != Aid.NONE } ==
                                true -> "上次用过帮助，这次自己试试"
                            e.attempts.isNotEmpty() && e.canVary -> "独立换题"
                            else -> "独立自测"
                        }
                    LineItem(
                        if (e.protected) "保密记录" else e.question,
                        e.kind.icon(),
                        (if (e.protected) "仅本机" else e.course) + "  ·  " + next,
                        e.kind.tones(),
                    ) {
                        vm.startTest(e)
                    }
                }
            }
        }
        if (lastLecture != null) {
            val marks = shelf.active.filter { it.anchor.recording == lastLecture.id }
            Separation()
            LineItem(
                lastLecture.title + " · ${marks.size} 处标记",
                Icons.Outlined.GraphicEq,
                "回听课堂  ·  " + stamp(lastLecture.duration),
                Sky to Ocean,
            ) {
                vm.go(Place.RECORDING, lastLecture.id)
            }
            marks.take(2).forEach { mark ->
                Link(
                    stamp(mark.anchor.markMs) +
                        "  " +
                        if (mark.protected) "保密记录" else mark.question.take(42),
                ) {
                    vm.item(mark.id)
                }
            }
        }
        if (hasNotes) {
            Separation()
            LineItem("试用示例", Icons.Outlined.AutoStories, "统计学、史料研读、编程与勘误", Sand to Ochre) {
                vm.go(Place.SAMPLES)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), Fine)
            Caption("保存在本机  ·  示例不计入个人成果", color = Fine)
        }
    }
}

@Composable
private fun Hero(vm: StudyModel) {
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0B503F), Color(0xFF15624D), Color(0xFF084436)),
                ),
            ),
    ) {
        val small = maxWidth < 320.dp || LocalDensity.current.fontScale > 1.2f
        if (!small)
            Image(
                painterResource(R.drawable.flight),
                null,
                Modifier.width(maxWidth * .405f)
                    .aspectRatio(1f)
                    .align(Alignment.CenterEnd)
                    .offset(x = 3.dp),
                contentScale = ContentScale.Fit,
            )
        Column(
            Modifier.fillMaxWidth(if (small) 1f else .67f)
                .padding(
                    start = 18.dp,
                    top = 22.dp,
                    end = if (small) 18.dp else 0.dp,
                    bottom = 20.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Head("哪一行没听懂？", if (small) 22 else 21, color = PaperWhite)
            Body("拍照、选相册或导入文件，\n圈出一行，课后接着问。", 13, Bud)
            Action(
                "用我的资料提问",
                tint = Lime,
                fg = Night,
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
            ) {
                vm.go(Place.CAPTURE)
            }
        }
    }
}

@Composable
fun EntryRow(e: Entry, vm: StudyModel, p: Profile) {
    if (!e.accessible) {
        Panel(pad = 12) {
            LineItem(
                if (e.blockedBy.isEmpty()) "已停用的原材料" else "引用已停用材料的记录",
                Icons.Outlined.Lock,
                formatTime(e.created) + " · " + e.kind.label,
            ) {
                vm.item(e.id)
            }
        }
        return
    }
    val tone = e.kind.tones()
    Panel(pad = 14, gap = 11, onClick = { vm.item(e.id) }) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Glyph(e.kind.icon(), tone.first, tone.second, 43)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Label(if (e.protected) "保密记录" else e.question, 16, lines = 2)
                Body(
                    (if (e.sample) "示例 · " else "") +
                        (if (e.protected) "仅本机" else e.course) +
                        "  /  " +
                        formatTime(e.touched, "M月d日 HH:mm") +
                        (if (e.protected) ""
                        else
                            when {
                                e.anchor.recording.isNotBlank() -> " · " + stamp(e.anchor.markMs)
                                e.anchor.image.isNotBlank() ->
                                    " · 第 ${e.anchor.page} 页" +
                                        if (e.anchor.box != null) " 已圈选" else ""
                                else -> ""
                            }),
                    13,
                    Sub,
                    lines = 1,
                )
            }
            if (e.id == p.pinned) Icon(Icons.Outlined.PushPin, "已固定", Modifier.size(18.dp), Pine)
            else if (e.starred) Icon(Icons.Outlined.Bookmark, "已收藏", Modifier.size(18.dp), Ochre)
            else Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), Fine)
        }
        if (!e.protected && e.anchor.fileLabel.isNotBlank()) Caption(e.anchor.fileLabel)
        if (e.due != null || e.attempts.isNotEmpty() || e.hidden) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Chip(if (e.hidden) "已存档" else Practice.level(e), Bud, Pine)
                if (e.due != null) Chip(dayName(e.due!!, vm.today) + "复习", Celery, Pine)
            }
        }
    }
}

@Composable
fun Samples(vm: StudyModel) {
    var scene by rememberSaveable { mutableStateOf(Lessons.scenes.first()) }
    FlowPage(vm, "学习实验室") {
        Head("从一个问题开始")
        Body("用两门课和一组迁移练习试试学习方法。示例可以随时重做，不会混进你的个人成果。", color = Sub)
        Panel {
            Chip("跨科练习", Sky, Ocean)
            Head("用你熟悉的事，理解循环", 18)
            Caption("任选一个场景。下一题会换一组陌生的数据。")
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState()),
            ) {
                Lessons.scenes.forEach { Choose(it, scene == it) { scene = it } }
            }
            Action("用这个例子试试", Modifier.fillMaxWidth()) { vm.openSample(Kind.ANALOGY, scene) }
        }
        Panel {
            LineItem("两个 120，该用哪个？", Kind.RATIO.icon(), "统计学基础 · 答对后要追问吗") {
                vm.openSample(Kind.RATIO)
            }
            Separation()
            LineItem("两篇报道，几份证据？", Kind.HISTORY.icon(), "史料研读 · 多种判断都可成立", Sand to Ochre) {
                vm.openSample(Kind.HISTORY)
            }
            Separation()
            LineItem(
                "同一份勘误，三种结果",
                Icons.AutoMirrored.Outlined.FactCheck,
                "体验旧讲义被更正之后",
                Lilac to Purple,
            ) {
                vm.go(Place.ERRATA)
            }
        }
        Caption("如果示例留有上次作答，会从原记录继续。想从头体验，可以先存档该条再重新打开示例。")
    }
}

@Composable
fun Library(vm: StudyModel, s: Shelf, route: Route) {
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(route.opt.ifEmpty { "全部" }) }
    var course by rememberSaveable { mutableStateOf("") }
    val entries =
        s.items.filter { entry ->
            if (filter == "已停用") return@filter !entry.accessible && query.isBlank()
            if (!entry.accessible) return@filter false
            (course.isBlank() || entry.course == course) &&
                when (filter) {
                    "已存档" -> entry.hidden
                    "收藏" -> entry.starred && !entry.hidden
                    "有图片" -> entry.anchor.image.isNotEmpty() && !entry.hidden
                    "录音" -> entry.anchor.recording.isNotBlank() && !entry.hidden
                    "个人" -> !entry.sample && !entry.hidden
                    "示例" -> entry.sample && !entry.hidden
                    else -> !entry.hidden
                } &&
                (query.isBlank() ||
                    (entry.question +
                            "\n" +
                            entry.course +
                            "\n" +
                            entry.note +
                            if (entry.accessible)
                                "\n" +
                                    entry.anchor.fileLabel +
                                    "\n" +
                                    entry.source +
                                    "\n" +
                                    Dialogue.history(entry, s.profile.enabled)
                                        .flatMap { listOf(it.question, it.reply) }
                                        .joinToString("\n") { it.text }
                            else "")
                        .contains(query.trim(), ignoreCase = true))
        }
    val courses = s.active.filterNot { it.protected }.map { it.course }.distinct()
    val recordings =
        (if (filter in listOf("全部", "录音") && course.isBlank()) s.lectures else emptyList()).filter {
            it.ended && it.title.contains(query.trim(), true)
        }
    Column(Modifier.fillMaxSize()) {
        if (route.place == Place.SEARCH) Header(vm, "搜索")
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 15.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            if (route.place != Place.SEARCH)
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Head("资料库", 28, Modifier.weight(1f))
                        Link("多源对读") { vm.go(Place.COMPARE) }
                        IconTouch(Icons.Outlined.CreateNewFolder, "导入学习资料", Bud, Pine) {
                            vm.go(Place.CAPTURE, opt = "file")
                        }
                    }
                }
            item {
                OutlinedTextField(
                    query,
                    { query = it.take(100) },
                    Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = Rounded,
                    leadingIcon = { Icon(Icons.Outlined.Search, null) },
                    placeholder = { Body("搜索疑问、课程、原文和录音", 14, Fine) },
                    trailingIcon = {
                        if (query.isNotEmpty())
                            IconTouch(Icons.Outlined.Close, "清除搜索") { query = "" }
                    },
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = PaperWhite,
                            unfocusedBorderColor = Mist,
                        ),
                )
            }
            item {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    listOf("全部", "个人", "收藏", "有图片", "录音", "示例", "已存档", "已停用").forEach { tab ->
                        Choose(tab, filter == tab) {
                            filter = tab
                            course = ""
                        }
                    }
                }
            }
            if (filter == "已停用") item { Caption("按创建时间找回条目。已停用的材料不参与搜索。") }
            if (courses.size > 1 && filter != "已存档" && filter != "已停用")
                item {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        (listOf("") + courses).forEach { c ->
                            Link(c.ifBlank { "所有课程" }, color = if (course == c) Pine else Fine) {
                                course = c
                            }
                        }
                    }
                }
            if (recordings.isNotEmpty()) item { Head("课堂录音", 18) }
            items(recordings, key = { "audio" + it.id }) { l ->
                Panel(pad = 10) {
                    LineItem(
                        l.title,
                        Icons.Outlined.GraphicEq,
                        stamp(l.duration) + " · " + formatTime(l.at),
                    ) {
                        vm.go(Place.RECORDING, l.id)
                    }
                }
            }
            if (entries.isNotEmpty()) item { Head("疑问与卡片  ·  ${entries.size}", 18) }
            items(entries, key = { it.id }) { EntryRow(it, vm, s.profile) }
            if (recordings.isEmpty() && entries.isEmpty())
                item {
                    Panel(bg = Bud, pad = 20) {
                        Head(if (query.isBlank()) "还没有这类资料" else "没有找到匹配内容", 20)
                        Body("可以先输入一段话，或者给纸质材料圈个位置。", 14, Sub)
                        Action("记下疑问", icon = Icons.Outlined.Add) { vm.go(Place.CAPTURE) }
                    }
                }
        }
    }
}

@Composable
fun Reviews(vm: StudyModel, s: Shelf) {
    val due = s.personalDue(vm.today)
    val mine = s.active.filterNot { it.sample }
    var onlyHelp by rememberSaveable { mutableStateOf(false) }
    val pending = mine.filter { it.waitingForCheck }
    val flagged = mine.filter { Dialogue.pending(it, s.profile.enabled) }
    val queue = mine.filterNot { it.waitingForCheck }
    val upcoming = queue.filter { (it.due ?: Long.MIN_VALUE) > vm.today }.sortedBy { it.due }
    val noPlans = queue.filter { it.due == null }
    val assisted = queue.filter {
        (it.attempts.lastOrNull()?.submitted?.help ?: Aid.NONE) != Aid.NONE
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Sides, end = Sides, top = 23.dp, bottom = 35.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { Head("复习", 28) }
        item {
            Panel(bg = Pine, pad = 20, gap = 12) {
                Caption("今天到期", color = Color(0xFFDEEEE6))
                Head("${due.size} 个问题", 28, color = PaperWhite)
                Body(
                    if (due.isEmpty()) "没有到期任务。你仍可以从资料库选择想复习的内容。" else "提交后再看旧答案。提前练习按实际日期记录。",
                    14,
                    PaperWhite,
                )
                Action(if (due.isEmpty()) "制作一张卡" else "开始今天的复习", tint = Lime, fg = Night) {
                    if (due.isEmpty()) vm.go(Place.CAPTURE, opt = "cloze")
                    else vm.startTest(due.first())
                }
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choose("全部计划", !onlyHelp) { onlyHelp = false }
                Choose("上次用过帮助 · ${assisted.size}", onlyHelp) { onlyHelp = true }
            }
        }
        if (onlyHelp && assisted.isEmpty()) item { Caption("还没有借助提示或讲解的答卷。") }
        if (!onlyHelp && pending.isNotEmpty()) {
            item { Section("待核实") }
            items(pending, key = { it.id }) { e ->
                LineItem(
                    if (e.protected) "保密记录" else e.question,
                    Icons.Outlined.FactCheck,
                    "先确认依据，再决定是否继续",
                    Sand to Ochre,
                ) {
                    vm.item(e.id)
                }
            }
        }
        if (!onlyHelp && flagged.isNotEmpty()) {
            item { Section("问答待核实") }
            items(flagged, key = { "answer:" + it.id }) { e ->
                LineItem(e.question, Icons.Outlined.FactCheck, "回答存疑，原有安排不变", Sand to Ochre) {
                    vm.go(Place.TALK, e.id)
                }
            }
        }
        val groups =
            if (onlyHelp) listOf("再独立试试" to assisted)
            else listOf("今天与此前" to due, "之后再练" to upcoming, "未设日期" to noPlans)
        for ((title, entries) in groups) {
            if (entries.isNotEmpty()) item { Head(title, 19) }
            items(entries, key = { it.id }) { e ->
                EntryRow(e, vm, s.profile)
                Spacer(Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Caption(
                        e.plans.joinToString("、") { it.origin.label }.ifEmpty { "按需自测" },
                        Modifier.weight(1f),
                    )
                    if (e.reviewSource) Link("复核") { vm.item(e.id) }
                    else if (e.accessible)
                        Link(if (e.draft != null) "继续" else "自测") { vm.startTest(e) }
                }
            }
        }
    }
}
