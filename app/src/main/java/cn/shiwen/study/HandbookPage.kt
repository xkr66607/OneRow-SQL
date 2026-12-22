package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun StudyDoors(vm: StudyModel, s: Shelf, showLast:Boolean=true) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        listOf("公共资料" to Place.RESOURCES, "我的实验" to Place.LABS).forEachIndexed { i, item ->
            Row(
                Modifier.weight(1f)
                    .clip(Mini)
                    .clickable { vm.go(item.second) }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    if (i == 0) Icons.Outlined.AutoStories else Icons.Outlined.Science,
                    null,
                    tint = Pine,
                    modifier = Modifier.size(21.dp),
                )
                Column {
                    Label(item.first, 15)
                    Caption(if (i == 0) "讲义 · 公式 · 模拟卷" else "改参数 · 追踪错误")
                }
            }
        }
    }
    if(!showLast)return
    val open = s.booklets.firstOrNull { !it.done }
    val run = s.labs.firstOrNull()
    val last = s.notes.firstOrNull()
    val latest = maxOf(open?.updated ?: 0, run?.updated ?: 0, last?.at ?: 0)
    when {
        open != null && open.updated == latest ->
            LineItem(open.name, Icons.Outlined.Edit, "继续写第 ${open.index+1} 题") {
                vm.go(Place.BOOKLET, open.id)
            }
        run != null && run.updated == latest ->
            LineItem(run.name, Icons.Outlined.Science, "继续上次实验") { vm.go(Place.LAB, run.id) }
        last != null ->
            vm.handbook.chapters[last.unit]?.let { u ->
                LineItem(u.topic, Icons.Outlined.MenuBook, "返回上次的讲义") { vm.go(Place.READING, u.id) }
            }
    }
}

@Composable
fun ReadingNav(vm: StudyModel, personal: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Choose("公共资料", !personal) { if (personal) vm.go(Place.RESOURCES) }
        Choose("我的资料", personal) { if (!personal) vm.home(Place.LIBRARY) }
        Link("我的卷夹") { vm.go(Place.BOOKLETS) }
    }
}

@Composable
fun HandbookPage(vm: StudyModel, s: Shelf, r: Route) {
    when (r.place) {
        Place.READING -> {
            val u = vm.handbook.chapters[r.id]
            val b = vm.handbook.parent(r.id)
            if (u == null || b == null)
                FailurePane("专题不在本机", "请查看当前版本目录", "回公共资料") { vm.replace(Place.RESOURCES) }
            else ReadPage(vm, s, u, b)
        }
        Place.BOOKLETS -> BookletList(vm, s)
        Place.BOOKLET -> {
            val p = s.booklets.find { it.id == r.id }
            if (p != null) BookletPage(vm, p)
            else FailurePane("未找到答卷", "答卷可能已删除", "我的卷夹") { vm.replace(Place.BOOKLETS) }
        }
        else -> Browse(vm, s, r)
    }
}

@Composable
private fun Browse(vm: StudyModel, s: Shelf, r: Route) {
    var filter by
        rememberSaveable(
            r.nonce,
            stateSaver =
                androidx.compose.runtime.saveable.listSaver<ReaderIndex, String>(
                    save = { listOf(it.query, it.subject, it.category) },
                    restore = { ReaderIndex(it[0], it[1], it[2]) },
                ),
        ) {
            mutableStateOf(if (r.opt.isBlank()) s.reader else ReaderIndex(query = r.opt))
        }
    var expand by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberLazyListState()
    val scope = rememberCoroutineScope()
    fun apply(next: ReaderIndex) {
        filter = next
        vm.job { index { next.copy(last = it.last) } }
    }
    val all = remember(filter) { vm.handbook.matching(filter.query, filter.subject) }
    val matching =
        if (filter.category == "我的标注")
            all.mapNotNull { (b, list) ->
                val rows = list.filter { c ->
                    s.notes.any { it.unit == c.id && (it.star || it.text.isNotBlank()) }
                }
                if (rows.isEmpty()) null else b to rows
            }
        else all
    Column(Modifier.fillMaxSize()) {
        Header(vm, "资料库") { Link("互动短课") { vm.go(Place.COURSES, "shorts") } }
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f),
            state = scroll,
            contentPadding = PaddingValues(start = Sides, end = Sides, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                ReadingNav(vm)
                Link("跨库找资料 · 校内与外部入口") { vm.go(Place.SOURCES) }
                Field(
                    filter.query,
                    { v ->
                        apply(
                            filter.copy(
                                query = v,
                                category = Handbook.category(v, filter.category),
                            ),
                        )
                    },
                    "搜索公共资料",
                    "找讲义、公式和练习",
                    max = 80,
                )
                Section(
                    vm.handbook.subjects.find { it.id == filter.subject }?.name ?: "全部学科",
                    if (expand) "收起学科" else "展开 ${vm.handbook.subjects.size} 个学科",
                ) {
                    expand = !expand
                }
                if (expand) {
                    (listOf("" to "全部学科") + vm.handbook.subjects.map { it.id to it.name })
                        .chunked(2)
                        .forEach { pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxWidth().padding(bottom = 7.dp),
                            ) {
                                pair.forEach { (id, name) ->
                                    Choose(name, filter.subject == id, Modifier.weight(1f)) {
                                        apply(filter.copy(subject = id))
                                        expand = false
                                    }
                                }
                            }
                        }
                }
                Handbook.tabs.chunked(3).forEach { row ->
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        row.forEach { cat ->
                            Choose(cat, filter.category == cat, Modifier.weight(1f)) {
                                apply(filter.copy(category = cat))
                            }
                        }
                    }
                }
                Caption("自编短讲和模拟题 · 待教师复核。离线免费阅读。未含整本教材、真题和学校通知，模拟与章节练习共用题库。")
            }
            if (matching.isEmpty())
                item {
                    Notice(
                        if (filter.category == "我的标注") "收藏章节、写下页边笔记后可在此查看。"
                        else "未找到相关专题，可试试导数、实验或写作。",
                    )
                    Link("查看全部讲义") { apply(ReaderIndex()) }
                }
            matching.forEach { (b, chapters) ->
                item(key = "book-" + b.id) {
                    HorizontalDivider(thickness = 3.dp, color = Pine)
                    Spacer(Modifier.height(12.dp))
                    Caption("自编全文　·　${chapters.size} 章　${chapters.size*3} 题")
                    Head(b.name, 22)
                    BookSources(b)
                }
                if (filter.category in listOf("期中模拟", "期末模拟")) {
                    item(key = "exam-" + b.id + "-" + filter.category) {
                        ScopePicker(vm, b, chapters, filter.category)
                    }
                } else {
                    var start = 0
                    b.sections.forEach { strand ->
                        val offset = start
                        val list =
                            b.chapters.subList(offset, offset + strand.size).filter {
                                it in chapters
                            }
                        start += strand.size
                        if (list.isNotEmpty()) item { Caption(strand.title, color = Pine) }
                        items(list, key = { it.id }) { c ->
                            val note = s.notes.find { it.unit == c.id }
                            val body =
                                when (filter.category) {
                                    "公式与方法" -> c.rule
                                    "复习提纲" -> c.idea + "\n易错　" + c.trap
                                    "我的标注" -> note?.text.orEmpty()
                                    else -> ""
                                }
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { vm.go(Place.READING, c.id) }
                                    .padding(vertical = 11.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Label(
                                    (b.chapters.indexOf(c) + 1).toString().padStart(2, '0'),
                                    14,
                                    Pine,
                                )
                                Column(Modifier.weight(1f)) {
                                    Label(c.topic + (if (note?.star == true) " ★" else ""))
                                    if (body.isNotBlank()) Body(body, color = Sub)
                                }
                                Icon(Icons.Outlined.ChevronRight, null, tint = Sub)
                            }
                            HorizontalDivider(color = Mist)
                        }
                    }
                }
                val wrong = vm.handbook.wrong(s.booklets, b.id)
                if (wrong.isNotEmpty())
                    item {
                        Link("只练这门课的错题 · ${wrong.size}") {
                            vm.launchSheet(
                                vm.handbook.make(b, "薄弱点重练", b.chapters.map { it.id }, wrong),
                            )
                        }
                    }
            }
            item { Link("回到筛选") { scope.launch { scroll.scrollToItem(0) } } }
        }
    }
}

@Composable
private fun BookSources(b: Subject) {
    var show by rememberSaveable(b.id) { mutableStateOf(false) }
    val handler = LocalUriHandler.current
    var failed by remember { mutableStateOf(false) }
    Link(if (show) "收起原文入口" else "外部原文与覆盖范围 · ${b.ref.size} 条") { show = !show }
    if (show) {
        Body(b.range)
        Caption("2026-12-19 核对入口。未缓存第三方全文，站外登录与费用以来源为准。")
        b.ref.forEach { x ->
            Link(x.title + " · " + x.type + " · " + x.check) {
                failed = runCatching { handler.openUri(x.url) }.isFailure
            }
        }
        if (failed) Caption("无法打开链接，请检查网络或默认浏览器。", color = Ochre)
    }
}

private fun StudyModel.launchSheet(p: Booklet) {
    val previous = route.nonce
    job {
        val dest = startBooklet(p)
        if (previous == route.nonce) go(Place.BOOKLET, dest)
    }
}

@Composable
private fun ScopePicker(vm: StudyModel, b: Subject, chapters: List<ReviewChapter>, mode: String) {
    val ids = chapters.map { it.id }
    var picked by
        rememberSaveable(ids, mode) {
            mutableStateOf(if (mode == "期中模拟") ids.take((ids.size + 1) / 2) else ids)
        }
    Caption("选练习范围 · 按老师通知自己核对。")
    chapters.forEach { u ->
        Toggle(u.topic, u.id in picked) { checked ->
            picked = if (checked) (picked + u.id).distinct() else picked - u.id
        }
    }
    val list = picked.filter { it in ids }
    val count = if (list.isEmpty()) 0 else vm.handbook.make(b, mode, list).rows.size
    Caption("${list.size} 章 · $count 题 · 交卷后看解析")
    Action("开始${b.name}$mode", Modifier.fillMaxWidth(), enabled = count > 0) {
        vm.launchSheet(vm.handbook.make(b, mode, list))
    }
}

@Composable
private fun ReadPage(vm: StudyModel, s: Shelf, u: ReviewChapter, b: Subject) {
    val mark = s.notes.firstOrNull { it.unit == u.id } ?: PageNote(u.id)
    val pos = b.chapters.indexOf(u)
    val pending =
        s.booklets.firstOrNull {
            !it.done && it.rows.any { r -> r.question.id.substringBefore('-') == u.id }
        }
    var clearing by remember { mutableStateOf(false) }
    if (clearing)
        Confirm("清除本章记录？", "清除收藏、阅读位置和页边笔记，保留独立疑问与答卷。", "清除记录", true, { clearing = false }) {
            clearing = false
            vm.job {
                removeNote(u.id)
                vm.back()
            }
        }
    val initial = remember { mark.where }
    val state = rememberLazyListState()
    var draft by rememberSaveable { mutableStateOf("") }
    var creating by remember { mutableStateOf(false) }
    LaunchedEffect(u.id) {
        vm.job { page(u.id, true) { it } }
        if (initial > 0) state.scrollToItem(initial + 1)
    }
    Column(Modifier.fillMaxSize()) {
        Header(vm, b.name) {
            Link(if (mark.star) "取消本章收藏" else "收藏这一章") {
                vm.job { page(u.id) { it.copy(star = !it.star) } }
            }
        }
        LazyColumn(
            Modifier.weight(1f),
            state = state,
            contentPadding = PaddingValues(start = Sides, end = Sides, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Caption("第 ${pos+1} 章 · 自编讲义 ${Handbook.edition}")
                Head(u.topic)
                if (pending != null) {
                    Notice("查阅会标记本章相关题目。")
                    Link("返回未交答卷") {
                        if (vm.stack.dropLast(1).lastOrNull()?.id == pending.id) vm.back()
                        else vm.replace(Place.BOOKLET, pending.id)
                    }
                }
            }
            u.lines().forEachIndexed { i, line ->
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(if (mark.where == i) Color(0xfffff5d7) else PaperWhite)
                            .clickable { vm.job { page(u.id) { it.copy(where = i) } } }
                            .padding(14.dp),
                    ) {
                        Label(Handbook.guide[i], 14, Pine)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            line,
                            fontSize = 17.sp,
                            color = Ink,
                            lineHeight = 29.sp,
                            fontFamily = if (i == 1) FontFamily.Serif else FontFamily.Default,
                        )
                    }
                }
            }
            item {
                Action("做这章的 3 道题", Modifier.fillMaxWidth()) {
                    vm.launchSheet(vm.handbook.make(b, "章节练习", listOf(u.id)))
                }
                ChapterCopy(vm, s, u)
                if (u.id == "rprob5") Link("去做双时段观察") { vm.go(Place.LABS) }
                Section("页边笔记")
                ProjectText(mark.text, "本章笔记", "用自己的话解释一遍", 3, max = 4000) { v ->
                    vm.job { page(u.id) { it.copy(text = v) } }
                }
                Caption("点一段提问 · ${Handbook.guide[mark.where]}")
                Field(draft, { draft = it }, "围绕所选段落提问", max = 360)
                LightAction("转成我的疑问", enabled = !creating) {
                    val question = draft.ifBlank {
                        "怎样理解「${u.topic}」的${Handbook.guide[mark.where]}？"
                    }
                    val entry =
                        Entry(
                            question = question,
                            source = u.lines()[mark.where],
                            course = b.name,
                            anchor =
                                Anchor(
                                    fileLabel =
                                        "拾问 · ${Handbook.edition} / ${u.topic} / ${Handbook.guide[mark.where]}",
                                ),
                        )
                    creating = true
                    vm.job {
                        try {
                            val old =
                                shelf.value.real.find {
                                    it.question == question &&
                                        it.source == entry.source &&
                                        it.course == b.name &&
                                        !it.protected &&
                                        !it.hidden
                                }
                            if (old == null) insert(entry)
                            draft = ""
                            vm.item(old?.id ?: entry.id)
                        } finally {
                            creating = false
                        }
                    }
                }
                Caption("仅复制选中段落和问题，可接着制卡或请求讲解。")
                Link("清除本章记录") { clearing = true }
                BookSources(b)
            }
        }
        Foot {
            Link("章节目录") {
                if (vm.stack.dropLast(1).lastOrNull()?.place == Place.RESOURCES) vm.back()
                else vm.replace(Place.RESOURCES)
            }
            Spacer(Modifier.weight(1f))
            if (pos > 0) Link("上一章") { vm.replace(Place.READING, b.chapters[pos - 1].id) }
            if (pos < b.chapters.lastIndex)
                Link("下一章") { vm.replace(Place.READING, b.chapters[pos + 1].id) }
        }
    }
}

@Composable
private fun BookletList(vm: StudyModel, s: Shelf) {
    var remove by remember { mutableStateOf("") }
    val paperToRemove = remove
    if (paperToRemove.isNotBlank())
        Confirm("删除这份答卷？", "对应错题会从复习列表重新计算。", "删除答卷", true, { remove = "" }) {
            vm.job { removeBooklet(paperToRemove) }
        }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "我的卷夹")
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Sides, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Caption("未交卷可接着写。交卷后能对照解析导出本人答卷。")
                Link("回公共资料") { vm.go(Place.RESOURCES) }
            }
            items(s.booklets, key = { it.id }) { p ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f)
                            .clickable { vm.go(Place.BOOKLET, p.id) }
                            .padding(vertical = 14.dp),
                    ) {
                        Label(p.name)
                        Caption(
                            (if (p.done) "已交卷" else "未交卷") +
                                " · ${p.filled}/${p.rows.size} · " +
                                formatTime(p.updated),
                        )
                    }
                    IconTouch(Icons.Outlined.Delete, "删除答卷 " + p.name) { remove = p.id }
                }
                HorizontalDivider(color = Mist)
            }
        }
    }
}

@Composable
private fun BookletPage(vm: StudyModel, p: Booklet) {
    var prompt by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val export =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null && p.done)
                vm.job {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(p.summary().encodeToByteArray())
                        }
                    }
                    vm.notice("已导出本卷的作答和解析。")
                }
        }
    if (p.done) {
        Column(Modifier.fillMaxSize()) {
            Header(vm, "核对解析") { Link("导出核对版") { export.launch("拾问-本人答卷.txt") } }
            LazyColumn(
                contentPadding = PaddingValues(horizontal = Sides, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    Head(p.name, 21)
                    val stats = p.rows.groupingBy { it.result }.eachCount()
                    Body(stats.entries.joinToString(" · ") { "${it.key.label} ${it.value}" })
                    Caption("${p.edition} · 纯数值核对结果。简答与推导请按解析自查。")
                }
                items(p.rows.size) { i ->
                    val r = p.rows[i]
                    val q = r.question
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        HorizontalDivider(color = Pine, thickness = 2.dp)
                        Caption("${i+1} · ${r.result.label} · " + if (r.help) "借助讲义" else "未从卷中求助")
                        Label(q.prompt)
                        Body(
                            "我的作答　" + r.reply.ifBlank { "未填" },
                            modifier =
                                Modifier.fillMaxWidth().background(PaperWhite).padding(10.dp),
                        )
                        Label("参考　" + q.answer, color = Pine)
                        Body(q.why)
                        if (
                            r.reply.isNotBlank() &&
                                (Handbook.number(q.answer) == null ||
                                    Handbook.number(r.reply) == null)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Choose("自评已理解", r.self == "pass") {
                                    vm.job {
                                        booklet(p.id) { it.edit(i) { a -> a.copy(self = "pass") } }
                                    }
                                }
                                Choose("再练一次", r.self == "retry") {
                                    vm.job {
                                        booklet(p.id) { it.edit(i) { a -> a.copy(self = "retry") } }
                                    }
                                }
                            }
                        }
                        if (p.edition == Handbook.edition)
                            Link("返回本章依据") { vm.go(Place.READING, q.id.substringBefore('-')) }
                    }
                }
            }
        }
        return
    }
    val i = p.index
    val row = p.current
    fun turn(n: Int) {
        vm.job { booklet(p.id) { if (it.done) it else it.copy(index = n) } }
    }
    fun submit() {
        prompt = false
        vm.job { booklet(p.id) { it.finish() } }
    }
    if (prompt)
        Confirm(
            "还有 ${p.rows.size-p.filled} 题未填",
            "空白会保留，交卷后不能修改原答。",
            "确认交卷",
            false,
            { prompt = false },
        ) {
            submit()
        }
    FlowPage(
        vm,
        "答卷",
        actions = { Link("稍后再做") { vm.replace(Place.BOOKLETS) } },
        footer = {
            Foot {
                LightAction("上一题", Modifier.weight(1f), enabled = i > 0) { turn(i - 1) }
                if (i < p.rows.lastIndex) Action("下一题", Modifier.weight(1f)) { turn(i + 1) }
                else
                    Action("交卷看解析", Modifier.weight(1f), enabled = p.filled > 0) {
                        if (p.filled < p.rows.size) prompt = true else submit()
                    }
            }
        },
    ) {
        key(i) {
            Caption("${p.name} · ${i+1} / ${p.rows.size}")
            Head(row.question.prompt, 21)
            Chip(if (row.help) "已借助讲义" else "先自己试一遍")
            ProjectText(row.reply, "本题作答", "按所问单位填数字，简答写出依据。", 4, max = 1600) { text ->
                vm.job {
                    booklet(p.id) { if (it.done) it else it.edit(i) { x -> x.copy(reply = text) } }
                }
            }
            Link("查这章讲义") {
                vm.job {
                    booklet(p.id) { it.consult(row.question.id.substringBefore('-')) }
                    vm.go(Place.READING, row.question.id.substringBefore('-'))
                }
            }
        }
        Section("答题进度")
        p.rows.indices.chunked(5).forEach { group ->
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                group.forEach { n ->
                    Choose(
                        (n + 1).toString() + if (p.rows[n].reply.isBlank()) "" else " ✓",
                        i == n,
                    ) {
                        turn(n)
                    }
                }
            }
        }
        Caption("已填 ${p.filled} / ${p.rows.size}，卷中查讲义会标记对应章节的题目。")
        if (i < p.rows.lastIndex)
            LightAction("提前交卷", enabled = p.filled > 0) {
                if (p.filled < p.rows.size) prompt = true else submit()
            }
    }
}
