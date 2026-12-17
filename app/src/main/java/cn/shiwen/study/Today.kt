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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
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
    val current = shelf.resume(vm.today)
    val ready = shelf.review(vm.today)
    val mine = shelf.real
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Sides, end = Sides, top = 17.dp, bottom = 30.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Caption(dayTitle(vm.today))
                    Head("今天学什么？", 29)
                }
                IconTouch(Icons.Outlined.Search, "搜索笔记、疑问和录音", PaperWhite) { vm.go(Place.SEARCH) }
                Spacer(Modifier.width(7.dp))
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(Bud).clickable {
                        vm.home(Place.ME)
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    if (shelf.profile.userName.isNotBlank())
                        Head(shelf.profile.userName.take(1), 19, color = Pine)
                    else Image(painterResource(R.drawable.badge), "我的拾问", Modifier.size(42.dp))
                }
            }
        }
        item { Hero(vm, shelf, current) }
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                horizontalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Quick("录课堂", Icons.Outlined.MicNone, Bud, Pine) { vm.go(Place.LIVE) }
                Quick("拍照问", Icons.Outlined.CameraAlt, Sand, Ochre) {
                    vm.go(Place.CAPTURE, opt = "photo")
                }
                Quick("导资料", Icons.Outlined.FileOpen, Sky, Ocean) {
                    vm.go(Place.CAPTURE, opt = "file")
                }
                Quick("做卡片", Icons.Outlined.Style, Lilac, Purple) {
                    vm.go(Place.CAPTURE, opt = "cloze")
                }
            }
        }
        if (shelf.lectures.any { it.ended && it.duration > 0 }) {
            val talk = shelf.lectures.first { it.ended && it.duration > 0 }
            item {
                Panel(bg = Bud, pad = 10) {
                    LineItem(
                        "回听 · ${talk.title}",
                        Icons.Outlined.GraphicEq,
                        "${stamp(talk.duration)}  /  ${shelf.items.count{it.anchor.recording==talk.id}} 处标记",
                        PaperWhite to Pine,
                    ) {
                        vm.go(Place.RECORDING, talk.id)
                    }
                }
            }
        }
        if (shelf.active.isNotEmpty()) {
            item {
                Section(
                    if (ready.isEmpty()) "最近的疑问" else "今天到期 · ${ready.size}",
                    if (ready.isEmpty()) "全部资料" else "查看复习",
                ) {
                    vm.home(if (ready.isEmpty()) Place.LIBRARY else Place.REVIEW)
                }
            }
            items(ready.ifEmpty { shelf.active }.take(3), key = { it.id }) {
                EntryRow(it, vm, shelf.profile)
            }
        }
        item {
            Section(if (mine.isEmpty() && current == null) "再试一种学法" else "学习实验室", "全部示例") {
                vm.go(Place.SAMPLES)
            }
            Spacer(Modifier.height(7.dp))
            Panel(pad = 12, gap = 3) {
                LineItem("两篇报道，几份证据？", Icons.Outlined.HistoryEdu, "史料研读  ·  逐句找出处", Sand to Ochre) {
                    vm.openSample(Kind.HISTORY)
                }
                Separation()
                LineItem("从生活中学 Python", Icons.Outlined.Code, "跨科练习  ·  自选熟悉的例子", Sky to Ocean) {
                    vm.go(Place.SAMPLES, opt = "analogy")
                }
                Separation()
                LineItem(
                    "答案改了，我还要复习吗？",
                    Icons.AutoMirrored.Outlined.FactCheck,
                    "勘误演示  ·  对照三份学习记录",
                    Bud to Pine,
                ) {
                    vm.go(Place.ERRATA)
                }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(top = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Lock, null, Modifier.size(14.dp), Fine)
                Caption("资料保存在本机   ·   示例不计入个人成果", color = Fine)
            }
        }
    }
}

@Composable
private fun Hero(vm: StudyModel, shelf: Shelf, e: Entry?) {
    val pinned = e != null && shelf.profile.pinned == e.id
    val transfer = e?.draft != null || (e?.due ?: Long.MAX_VALUE) <= vm.today
    val label =
        when {
            e == null -> "统计学  ·  2 分钟体验"
            e.protected -> "保密记录  ·  仅本机"
            pinned -> "已固定  ·  " + e.course
            e.draft != null -> "上次做到这里"
            transfer -> "今日复测  ·  " + e.course
            e.attempts.isEmpty() -> "继续上次的疑问"
            else -> "最近学习  ·  " + e.course
        }
    val action =
        when {
            e == null -> "试做一题"
            e.draft != null -> "继续作答"
            transfer -> "开始复测"
            else -> "继续学习"
        }
    fun open() {
        if (e == null) vm.openSample(Kind.RATIO)
        else if (transfer && e.accessible && !e.reviewSource) vm.startTest(e) else vm.item(e.id)
    }
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0B503F), Color(0xFF11634A), Color(0xFF084436)),
                ),
            )
            .clickable { open() },
    ) {
        val width = maxWidth
        val small = width < 320.dp || LocalDensity.current.fontScale > 1.22f
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawCircle(Color.White.copy(alpha = .035f), w * .36f, Offset(w * .91f, h * .7f))
            drawCircle(Color.White.copy(alpha = .026f), w * .48f, Offset(w * .91f, h * .7f))
        }
        Image(
            painterResource(R.drawable.flight),
            null,
            Modifier.width(width * (if (small) .40f else .5f))
                .aspectRatio(1f)
                .align(Alignment.BottomEnd)
                .offset(x = 2.dp, y = (-4).dp),
            contentScale = ContentScale.Fit,
        )
        Column(
            Modifier.width(width * (if (small) .69f else .64f))
                .padding(start = 19.dp, top = 18.dp, bottom = 19.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    if (pinned) Icons.Outlined.PushPin else Icons.Outlined.AutoAwesome,
                    null,
                    Modifier.size(15.dp),
                    Lime,
                )
                Body(label, 12, Color(0xFFD8EEDD), lines = 1)
            }
            Text(
                if (e == null) "同样是 120，\n该用哪一个？"
                else if (e.protected) "继续你的\n保密记录"
                else if (transfer && e.draft == null) "这一次，\n自己试试看" else e.question,
                color = Color(0xFFFFFEED),
                fontSize = (if (small) 20 else 23).sp,
                lineHeight = (if (small) 29 else 32).sp,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontFamily = Display,
                fontWeight = FontWeight.Bold,
            )
            Surface(shape = RoundedCornerShape(29.dp), color = Lime) {
                Row(
                    Modifier.heightIn(min = 44.dp).padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Label(action, 15, Night)
                    Icon(
                        Icons.AutoMirrored.Outlined.ArrowForward,
                        null,
                        Modifier.size(18.dp),
                        Night,
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.Quick(s: String, ico: ImageVector, bg: Color, tint: Color, click: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(Mini).clickable(onClick = click).padding(vertical = 3.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier.fillMaxWidth(.92f)
                .height(55.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            Icon(ico, null, Modifier.size(27.dp), tint)
        }
        Label(s, 14)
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
                        formatTime(e.touched, "M月d日"),
                    13,
                    Sub,
                    lines = 1,
                )
            }
            if (e.id == p.pinned) Icon(Icons.Outlined.PushPin, "已固定", Modifier.size(18.dp), Pine)
            else if (e.starred) Icon(Icons.Outlined.Bookmark, "已收藏", Modifier.size(18.dp), Ochre)
            else Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), Fine)
        }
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
                                    entry.source +
                                    "\n" +
                                    entry.chat.joinToString("\n") { it.text }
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
    val due = s.review(vm.today)
    val upcoming = s.active.filter { (it.due ?: Long.MIN_VALUE) > vm.today }.sortedBy { it.due }
    val noPlans = s.active.filter { it.due == null }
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
        for ((title, entries) in listOf("今天与此前" to due, "之后再练" to upcoming, "未设日期" to noPlans)) {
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
