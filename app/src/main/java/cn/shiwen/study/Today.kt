package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.outlined.FactCheck
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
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
    val context = LocalContext.current.applicationContext
    val archive = remember(vm) { VideoArchive(vm.store.db, context) }
    val lastVideo by
        produceState<VideoLecture?>(null, vm.route.nonce) {
            value =
                try {
                    archive
                        .list()
                        .filter { it.marks.isNotEmpty() && it.duration > 0 }
                        .maxByOrNull { it.created }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
        }
    val cards = remember(shelf, lastVideo, vm.today, vm.studio?.attachedModel) { vm.priorities(shelf, lastVideo) }
    val focus = cards.firstOrNull()?.path.orEmpty()
    val atVideo = focus.startsWith("video/") && lastVideo != null
    DisposableEffect(atVideo) {
        vm.videoOnToday = atVideo
        onDispose { vm.videoOnToday = false }
    }
    val first =
        cards.isEmpty() &&
            shelf.real.isEmpty() &&
            shelf.workbook.focus.skip.isBlank() &&
            shelf.workbook.visits.isEmpty() &&
            shelf.workbook.sheets.isEmpty()
    val current = shelf.continuePersonal()
    val ready = shelf.personalDue(vm.today)
    val hasNotes = !first
    val lastLecture = shelf.lectures.firstOrNull { it.ended && it.duration > 0 }
    Column(
        Modifier.fillMaxHeight().widthIn(max = 800.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(start = Sides, end = Sides, top = 17.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Caption(
                    dayTitle(vm.today),
                    Modifier.clickable { vm.go(Place.AGENDA) }.padding(vertical = 4.dp),
                )
                Head(if (hasNotes) "继续学习" else "开始学习", 27)
            }
            IconTouch(Icons.Outlined.Search, "搜索课程、笔记、疑问和录音", PaperWhite) { vm.go(Place.SEARCH) }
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
        val study = shelf.campus
        val due = vm.catalog.due(study, vm.today)
        val tasks = remember(shelf) { StudyTasks(shelf) }
        val candidate = tasks.current()
        val card = cards.firstOrNull()
        val showTask = candidate != null && (
            card == null || focus == "item/" + candidate.id ||
                card.priority < 96 && tasks.desk.page(candidate).at >= card.at
            )
        val showPending = card != null && (!showTask || focus != "item/" + candidate?.id)
        if (showTask || card == null) StudyFront(vm, tasks, candidate)
        @Composable
        fun Pending() {
            FocusHeading(vm, shelf, cards)
            if (atVideo) ReturnToVideo(vm, archive, lastVideo!!)
            if (focus == "solve") PendingSheet(vm, study)
            if (focus == "review") ReviewStrip(vm, study, due)
            if (focus.startsWith("learn/")) CourseHero(vm, study)
            if (focus.startsWith("project/")) ProjectLink(vm, shelf)
            if (
                current != null && cards.firstOrNull()?.action==null &&
                    focus in listOf("test/" + current.id, "guide/" + current.id, "item/" + current.id)
            ) {
                val resume = current.draft != null && !current.waitingForCheck
                val currentGuide = current.guidance.firstOrNull { it.current(current) }
                val guiding =
                    currentGuide != null &&
                        !currentGuide.done &&
                        currentGuide.tried.isNotBlank() &&
                        !current.waitingForCheck &&
                        current.draft?.copy(help = Aid.NONE).let { it == null || it == Work() } &&
                        current.draftVariant == 0
                val go =
                    when {
                        current.waitingForCheck -> "复核材料"
                        guiding -> "继续分步辅导"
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
                        if (guiding) vm.go(Place.GUIDE, current.id)
                        else if (resume) vm.startTest(current) else vm.item(current.id)
                    }
                }
            }
        }
        if (!showTask && showPending) Pending()
        // Keep the dialog mounted until the student closes it, even once submission changes priority.
        StepDue(vm, shelf, focus.startsWith("step/"))
        DeskShortcuts(vm)
        if (candidate != null) LocalStars(vm, tasks, candidate)
        RecentStudy(vm, tasks, if (showTask) candidate?.id else null)
        if (showTask && showPending) {
            Section("其他待办")
            Pending()
        }
        if (card == null) FocusHeading(vm, shelf, cards)
        LearningLibrary(vm, shelf, first)
        if (shelf.workbook.joins.any { it.active } || shelf.workbook.drafts.isNotEmpty())
            LineItem("我在学", Icons.Outlined.AutoStories,
                "已加入 " + shelf.workbook.joins.count { it.active } + " 门  ·  未交卷 " +
                    shelf.workbook.drafts.size + " 份") { vm.go(Place.COURSES, "joined") }
        if (!atVideo && lastVideo != null)
            LineItem("这节课标了 " + lastVideo!!.marks.size + " 处", Icons.Outlined.Videocam, "本机课堂录像") {
                vm.go(Place.LIVE, lastVideo!!.id, "video-review")
            }
        TermBanner(vm, shelf.term)
        PinnedTools(vm, shelf.profile)
        val review = ready.filterNot { focus.substringAfter('/') == it.id }

        if (review.isNotEmpty()) {
            Section("今日复习", "查看全部 · ${ready.size}") { vm.go(Place.REVIEW) }
            Column {
                review.take(2).forEachIndexed { i, e ->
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
        var expanded by rememberSaveable { mutableStateOf(false) }
        Link(if (expanded) "收起更多学习工具" else "更多学习工具") { expanded = !expanded }
        if (expanded) {
            InstantNote(vm, shelf.workbook)
            if (!focus.startsWith("learn/")) CourseHero(vm, study)
            StudyDoors(
                vm,
                shelf,
                showLast = focus.substringBefore("/") !in setOf("lab", "paper", "reading"),
            )
            LineItem("学习路线", Icons.Outlined.Route, "从目标出发，分步实践与调整时间", Celery to Pine) {
                vm.go(Place.PATHS)
            }
            LineItem("成长档案", Icons.Outlined.School, "按学期查看贡献、核对证明", Sky to Ocean) {
                vm.go(Place.PORTFOLIO)
            }
            LineItem("学习日程", Icons.Outlined.Event, "拆通知、调时间、专注计时", Celery to Pine) {
                vm.go(Place.AGENDA)
            }
            LineItem("网课与作品", Icons.Outlined.Movie, "转写、精听、插题和两次作品对照", Sky to Ocean) {
                vm.go(Place.FILMS)
            }
            if (!focus.startsWith("project/")) ProjectLink(vm, shelf)
            Panel(pad = 12, gap = 1) {
                LineItem("考前练习", Icons.AutoMirrored.Outlined.FactCheck, "按学科或考点准备") { vm.go(Place.COURSES, "exams") }
                LineItem("答卷与错题", Icons.AutoMirrored.Outlined.Assignment, "查看判定依据和个人错题") {
                    vm.go(Place.ANSWERS)
                }
                LineItem("试用示例", Icons.Outlined.AutoStories, "统计学、史料研读、编程与勘误", Sand to Ochre) {
                    vm.go(Place.SAMPLES)
                }
            }
            Link(if (study.tasksFirst) "切换为课程优先" else "切换为任务优先") {
                vm.job { campus { it.copy(tasksFirst = !it.tasksFirst) } }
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
        StartWithQuestion(vm)
        Caption("确认后，分步例题会存为自己的疑问。")
        Action("带自己的数据做实验", Modifier.fillMaxWidth()) { vm.go(Place.LABS) }
        Body("下面的跨科练习和演示可以随时重做，不计入个人成果。", color = Sub)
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
            if (route.place == Place.SEARCH && (entry.protected || entry.hidden))
                return@filter false
            if (filter == "已停用") return@filter !entry.accessible && query.isBlank()
            if (!entry.accessible) return@filter false
            (course.isBlank() || (!entry.protected && course in entry.courseNames)) &&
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
                            entry.courseNames.joinToString("\n") +
                            "\n" +
                            entry.note +
                            if (entry.accessible)
                                "\n" +
                                    entry.anchor.fileLabel +
                                    "\n" +
                                    entry.source +
                                    "\n" +
                                    Dialogue.history(entry, vm.tutorProfile(s.profile).enabled)
                                        .flatMap { listOf(it.question, it.reply) }
                                        .joinToString("\n") { it.text }
                            else "")
                        .contains(query.trim(), ignoreCase = true))
        }
    val courses = s.active.filterNot { it.protected || !it.accessible }.flatMap { it.courseNames }.distinct()
    val recordings =
        (if (filter in listOf("全部", "录音") && course.isBlank()) s.lectures else emptyList()).filter {
            it.ended && it.title.contains(query.trim(), true)
        }
    Column(Modifier.fillMaxSize()) {
        if (route.place == Place.SEARCH) Header(vm, "搜索")
        else if (vm.stack.size > 1) Header(vm, "我的资料")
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
            if (route.place != Place.SEARCH) item { ReadingNav(vm, true) }
            if (route.place != Place.SEARCH)
                item {
                    LineItem("找回原句", Icons.Outlined.Search, "跨资料找原句 · 问旧笔记") { vm.go(Place.RECALL) }
                }
            if (route.place != Place.SEARCH)
                item {
                    LineItem("长文书架", Icons.Outlined.AutoStories, "读论文、核对译文、跟随新版迁移批注") {
                        vm.go(Place.VOLUMES)
                    }
                }
            if (query.isNotBlank()) {
                val matches =
                    s.volumes.filter { b ->
                        !b.lock &&
                            (b.title.contains(query, true) ||
                                b.course.contains(query, true) ||
                                b.editions.any { e ->
                                    e.lines.any { it.t.contains(query, true) }
                                } ||
                                b.marks.any { it.note.contains(query, true) })
                    }
                items(matches.take(5)) { b ->
                    LineItem(
                        b.title,
                        Icons.Outlined.AutoStories,
                        "长文书架 · " + b.editions.size + " 版",
                    ) {
                        vm.go(Place.VOLUME, b.id)
                    }
                }
            }
            if (route.place == Place.SEARCH && query.isNotBlank()) {
                val matches = vm.catalog.search(query)
                val tools = vm.toolsFor(query)
                if (tools.isNotEmpty()) {
                    item { Section("相关工具", "全部工具") { vm.go(Place.TOOLS) } }
                    items(tools.take(5)) { t ->
                        LineItem(t.title, t.image(), t.description) { vm.go(t.routeFor()) }
                    }
                }
                val courseResults = vm.semesters.coursesMatching(s.workbook, query)
                if (courseResults.isNotEmpty()) {
                    item { Section("按章学习与考核") }
                    items(courseResults.take(7)) { h ->
                        LineItem(h.label, Icons.Outlined.Search, h.detail) {
                            when {
                                h.sheet.isNotBlank() -> vm.go(Place.MARKED, h.sheet)
                                h.exam -> vm.go(Place.ASSESS, h.course)
                                else -> vm.go(Place.SEMESTER, h.course, h.target)
                            }
                        }
                    }
                }
                item { Section("公共课程", "全部课程") { vm.home(Place.COURSES) } }
                if (vm.catalog.isScope(query)) item { Notice("目前无法确认本班考试范围，请核对教师通知。这里只提供通用讲解。") }
                items(matches.take(6)) { t ->
                    LineItem(t.title, Icons.Outlined.AutoStories, vm.catalog.owner(t.id).name) {
                        vm.lesson(t)
                    }
                }
                val readings = vm.handbook.matching(query).flatMap { it.second }
                if (readings.isNotEmpty()) {
                    item { Section("公共资料", "更多") { vm.go(Place.RESOURCES, opt = query.take(80)) } }
                    items(readings.take(3)) { c ->
                        LineItem(
                            c.topic,
                            Icons.Outlined.AutoStories,
                            "自编讲义 · " + vm.handbook.parent(c.id)!!.name,
                        ) {
                            vm.go(Place.READING, c.id)
                        }
                    }
                }
                item { Section("我的资料") }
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
    val flagged = mine.filter { Dialogue.pending(it, vm.tutorProfile(s.profile).enabled) }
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
        item { Header(vm, "复习计划") }
        val practice =
            s.workbook.follow().filter { !it.paused && it.due <= vm.today.date().toString() }
        item { Section("分章复习", "答卷与错题") { vm.go(Place.WORKBOOK) } }
        items(practice.take(8)) { row ->
            LineItem(row.sheet.name, Icons.Outlined.Refresh, row.r.lesson + " · " + row.reason) {
                vm.go(Place.TRIAL, row.sheet.course, row.r.lesson)
            }
        }
        item { PendingSheet(vm, s.campus) }
        item { ReviewStrip(vm, s.campus, vm.catalog.due(s.campus, vm.today), true) }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ProjectLink(vm, s, reviewOnly = true)
                PrivateCueQueue(vm, s)
            }
        }
        item {
            Panel(bg = Pine, pad = 20, gap = 12) {
                Caption("个人资料 · 今天到期", color = Color(0xFFDEEEE6))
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
                    Icons.AutoMirrored.Outlined.FactCheck,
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
                LineItem(
                    e.question,
                    Icons.AutoMirrored.Outlined.FactCheck,
                    "回答存疑，原有安排不变",
                    Sand to Ochre,
                ) {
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
