package cn.shiwen.study

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

fun StudyModel.newProject(p: Project, before: Entry? = null, note: String = "") {
    if (creatingProject) return
    creatingProject = true
    val from = route.nonce
    job {
        try {
            if (before != null && before.note != note)
                edit(before.id) { entry ->
                    check(entry.version == before.version && entry.note == before.note)
                    entry.copy(note = note)
                }
            beginProject(p)
            if (route.nonce == from) go(Place.PROJECT, p.id)
        } finally {
            creatingProject = false
        }
    }
}

fun StudyModel.returnToProject(id: String) {
    val inquiry = store.shelf.value.projects.any { it.id == id && it.kind == ActivityKind.INQUIRY }
    val paired = route.place == Place.SOURCE && route.opt == "pair"
    val found = stack.indexOfLast { it.place == Place.PROJECT && it.id == id }
    if (found != -1) repeat(stack.size - 1 - found) { back() } else go(Place.PROJECT, id)
    if (inquiry) replace(Place.PROJECT, id, if (paired) "pair" else "resume")
    job { campus { it.copy(returning = "", focusPin = null) } }
}

fun StudyModel.openEvidence(owner: String, pin: Pinpoint, paired: Boolean = false) = job {
    val current = pin.lookup(shelf.value)
    if (current == null) {
        notice("原件已更改、受限或删除。")
        return@job
    }
    campus { it.copy(returning = owner, focusPin = pin) }
    edit(current.id) { it.inspectReference() }
    if (pin.lookup(shelf.value) != null) go(Place.SOURCE, current.id, if (paired) "pair" else "")
}

@Composable
fun BackToProject(vm: StudyModel, s: Shelf, r: Route) {
    val p = s.projects.find { it.id == s.campus.returning } ?: return
    if (
        r.place !in
            listOf(
                Place.TODAY,
                Place.LESSON,
                Place.BOOK,
                Place.SOLVE,
                Place.SCORE,
                Place.ITEM,
                Place.SOURCE,
                Place.ANSWERS,
            )
    )
        return
    val pin = s.campus.focusPin ?: p.origin
    val e = pin?.lookup(s)
    Column(Modifier.fillMaxWidth().background(Celery).padding(horizontal = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Link("回到" + p.kind.label, Modifier.weight(1f)) { vm.returnToProject(p.id) }
            if (e != null && r.place != Place.SOURCE)
                Link("回到原句") { vm.openEvidence(p.id, checkNotNull(pin)) }
            IconTouch(Icons.Outlined.Close, "收起返回提示") {
                vm.job { campus { it.copy(returning = "", focusPin = null) } }
            }
        }
        if (e == null && pin != null) Caption("原件已更改、删除或受限。")
    }
}

@Composable
fun MethodActions(
    vm: StudyModel,
    s: Shelf,
    e: Entry? = null,
    note: String = "",
    topic: Topic? = null,
) {
    var open by rememberSaveable { mutableStateOf(false) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    val allowed =
        e != null && e.accessible && !e.hidden && !e.protected && !e.sample && !e.reviewSource
    val rows = if (allowed) Tutor.lines(checkNotNull(e)) else emptyList()
    Link(if (e == null) "换个学法" else if (e.protected) "另建空白项目" else "用这份资料继续") { open = !open }
    if (!open) return
    if (allowed) {
        Caption("只关联原句位置。打开项目时会先保存当前笔记。")
        LineSelect(rows, segment) { segment = it }
    } else if (e != null) Caption("材料受限，可创建独立项目，不带入原文。")
    ActivityKind.entries.forEach { kind ->
        LightAction(kind.label) {
            val pin = if (allowed) Pinpoint.from(checkNotNull(e), segment) else null
            val raw = Project.create(kind, vm.packs, pin, topic?.id.orEmpty())
            val word = rows.getOrNull(segment)?.text?.let(KeywordReview::terms)?.firstOrNull()
            val next =
                when {
                    kind == ActivityKind.MEMORY && pin != null && word != null ->
                        KeywordReview.project(pin, raw.topic, listOf(word))
                    kind == ActivityKind.INQUIRY && pin != null && rows.isNotEmpty() ->
                        raw.copy(preview = listOf(pin), documents = listOf(pin.copy(segment = 0)))
                    else -> raw
                }
            vm.newProject(
                next,
                if (e?.accessible == true) e else null,
                note,
            )
            open = false
        }
    }
    s.projects
        .filter { if (e != null) it.includes(e.id) else it.topic == topic?.id }
        .take(5)
        .forEach { p ->
            Link("继续 · " + p.kind.label + " · " + formatTime(p.updated)) {
                vm.go(Place.PROJECT, p.id)
            }
        }
}

@Composable
fun LineSelect(
    lines: List<Passage>,
    segment: Int,
    selectWord: ((WordGap) -> Unit)? = null,
    pick: (Int) -> Unit,
) {
    if (lines.isEmpty()) return
    var list by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val selected = lines.getOrNull(segment)
    if (selected != null) {
        if (selectWord == null) Body("${selected.id}　${selected.text}", 14, Sub, lines = 4)
        else {
            var text by remember(selected) { mutableStateOf(TextFieldValue(selected.text)) }
            val word =
                KeywordReview.selectedWord(selected.text, text.selection.min, text.selection.max)
            Caption("${selected.id} · 长按原句划词，最多 120 个字符。")
            BasicTextField(
                value = text,
                onValueChange = { if (it.text == selected.text) text = it },
                readOnly = true,
                modifier =
                    Modifier.fillMaxWidth().background(PaperWhite, Mini).padding(11.dp).semantics {
                        contentDescription = "在原句里划词"
                    },
                textStyle = TextStyle(color = Ink, fontSize = 16.sp, lineHeight = 26.sp),
            )
            if (word != null) LightAction("遮住所选词") { selectWord(word) }
            else if (!text.selection.collapsed) Caption("请只选关键词，留一点上下文。")
        }
    }
    if (lines.size > 1) Link("选择原句") { list = true }
    if (list)
        AlertDialog(
            onDismissRequest = { list = false },
            title = { Label("选择原句") },
            text = {
                Column {
                    Field(query, { query = it }, "搜索这份材料", max = 90)
                    LazyColumn(Modifier.heightIn(max = 350.dp)) {
                        items(lines.withIndex().filter { it.value.text.contains(query, true) }) {
                            (i, l) ->
                            LineItem(l.id, Icons.Outlined.FormatQuote, l.text.take(150)) {
                                pick(i)
                                list = false
                            }
                        }
                    }
                }
            },
            confirmButton = { Link("取消") { list = false } },
        )
}

@Composable
fun ProjectLink(vm: StudyModel, s: Shelf, reviewOnly: Boolean = false) {
    val waiting =
        s.projects.mapNotNull { p ->
            val r = p.retrieval ?: return@mapNotNull null
            if (p.archived || p.origin?.lookup(s) == null) return@mapNotNull null
            val due = r.cues.getOrNull(r.dueIndex(vm.today))?.due ?: return@mapNotNull null
            p to due
        }
    val due =
        if (reviewOnly)
            waiting
                .minWithOrNull(
                    compareBy<Pair<Project, Long>> { it.second }.thenBy { it.first.updated },
                )
                ?.first
        else waiting.firstOrNull()?.first
    fun review(p: Project) {
        val original = vm.route
        vm.job {
            project(p.id) { current ->
                val r = current.retrieval
                if (r == null || current.archived || current.origin?.lookup(shelf.value) == null)
                    current
                else current.copy(retrieval = r.onOpen(review = true))
            }
            if (vm.route == original) vm.go(Place.PROJECT, p.id)
        }
    }
    if (reviewOnly) {
        if (due != null)
            LightAction("到期回忆 · 先独立试试" + if (waiting.size > 1) "　${waiting.size} 组" else "") {
                review(due)
            }
        return
    }
    val active = due ?: s.projects.firstOrNull { !it.archived }
    Panel(bg = Celery, pad = 12, gap = 1) {
        Section("学习项目", "全部") { vm.go(Place.PROJECTS) }
        if (active == null)
            LineItem("试试其他学法", Icons.Outlined.Route, "空间回忆、两次尝试、对照证据") { vm.go(Place.PROJECTS) }
        else
            LineItem(
                if (due != null) "到期回忆 · 先独立试试"
                else if (active.retrieval != null) "继续 · 主动回忆" else "继续 · " + active.kind.label,
                Icons.Outlined.Route,
                formatTime(active.updated) + " · 已存本机",
            ) {
                review(active)
            }
    }
}

@Composable
fun TrustPage(vm: StudyModel, s: Shelf) {
    var clear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "我的资料去了哪里？")
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(Sides, 13.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Panel {
                    Label("留在这台设备")
                    Body(
                        "已存 ${s.items.count{!it.sample}} 条个人资料、${s.projects.size} 个项目和 ${s.campus.records.size} 条课内答题记录。原件和个人学习记录在应用私有空间使用设备密钥保护。",
                    )
                    Caption("卸载、清空应用数据或设备密钥失效会导致记录不可读。公共短课、文字识别与普通话转写可在本机使用。")
                }
            }
            item {
                Panel {
                    Label("模型只能收到哪些内容")
                    Body("联网问答需要逐次确认问题、方式和所选原句。网关可能将文字转给模型服务商。停止请求无法收回已发出的数据。不会附上原照片、整段录音和全部历史。")
                    Caption("切换学法不会补传。设置保密后停止外发。删除原件不影响个人导出副本及外部服务留存，详情请向服务方核实。")
                    Link("管理服务与口令") { vm.go(Place.AI_SETTINGS) }
                    Link("隐私与导出") { vm.go(Place.PRIVACY) }
                }
            }
            item {
                Section("本机发送记录", if (s.receipts.isEmpty()) "" else "清除") { clear = true }
                Caption("从 Beta 3 起保留最近 200 次发送确认，不含原文和口令。")
            }
            if (s.receipts.isEmpty()) item { Caption("本机暂无记录。") }
            items(s.receipts, key = { it.id }) { row ->
                Panel {
                    Label(row.state)
                    Body(row.target, 14)
                    Caption(
                        formatTime(row.at) +
                            " · v" +
                            row.version +
                            " · " +
                            (Teaching.entries.find { it.code == row.mode }?.label ?: "问答") +
                            " · " +
                            row.segments.joinToString("、"),
                    )
                    if (s.entry(row.entry)?.accessible == true) Link("回到资料") { vm.item(row.entry) }
                }
            }
        }
    }
    if (clear)
        Confirm("清除发送记录？", "保留原文和模型答复，不影响服务商留存。", "清除", true, { clear = false }) {
            vm.job { clearReceipts() }
        }
}

@Composable
fun ProjectsPage(vm: StudyModel, s: Shelf, r: Route) {
    if (r.place == Place.PROJECTS) {
        var archive by rememberSaveable { mutableStateOf(false) }
        FlowPage(vm, "学习项目", actions = { Link("共读与接力") { vm.go(Place.STUDIO) } }) {
            Body("记录先存本机。开启学习库同步后，符合条件的文字项目可在其他安卓设备恢复。受限原句和录音项目留在本机。")
            val options =
                listOf(Icons.Outlined.Layers, Icons.Outlined.GraphicEq, Icons.Outlined.Compare)
            val notes = listOf("放进房间，沿路回忆，也能改用卡片。", "对齐两版作品和条件，只练一个难点。", "标明来源，保留反例和研究依据。")
            ActivityKind.entries.forEachIndexed { i, kind ->
                Panel(bg = listOf(Bud, Sand, Sky)[i], pad = 12) {
                    LineItem(kind.label, options[i], notes[i]) {
                        vm.newProject(Project.create(kind, vm.packs))
                    }
                }
            }
            Section(if (archive) "已结束" else "继续上次", if (archive) "回到进行中" else "查看已结束") {
                archive = !archive
            }
            s.projects
                .filter { it.archived == archive }
                .forEach { p ->
                    LineItem(
                        p.goal.ifEmpty { p.kind.label },
                        options[p.kind.ordinal],
                        p.kind.label + " · " + formatTime(p.updated),
                    ) {
                        vm.go(Place.PROJECT, p.id)
                    }
                }
        }
        return
    }
    val p = s.projects.firstOrNull { it.id == r.id }
    if (p == null) {
        FailurePane("项目已移除", "原始材料仍在资料库。", "返回项目") { vm.replace(Place.PROJECTS) }
        return
    }
    var confirm by remember { mutableStateOf(false) }
    val manage = projectWriter(vm, p)
    if (r.opt.startsWith("paper/")) {
        PaperPage(vm, s, p, r)
        return
    }
    if (confirm)
        Confirm("删除整个项目？", "会移除这份项目的草稿和尝试记录，不删除原资料。", "确认删除", true, { confirm = false }) {
            vm.job {
                removeProject(p.id)
                vm.replace(Place.PROJECTS)
            }
        }
    // Today, project lists and deep links can all open a review without touching the review queue.
    val overdue =
        remember(r.nonce, p.id) {
            p.retrieval?.takeIf { !p.archived && p.origin?.lookup(s) != null && it.onOpen() != it }
        }
    if (overdue != null && p.retrieval == overdue && !p.archived) {
        LaunchedEffect(r.nonce, p.id) {
            try {
                vm.store.project(p.id) { saved ->
                    if (saved.retrieval != overdue || saved.archived) saved
                    else saved.copy(retrieval = overdue.onOpen())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                vm.notice("未能恢复到期回忆，请重试。")
                if (vm.route == r) vm.back()
            }
        }
        Caption("正在准备到期回忆…")
        return
    }
    val lesson = CourseOrigin.parse(p.topic)
    val prior = vm.stack.getOrNull(vm.stack.lastIndex - 1)
    val fromLesson =
        lesson != null &&
            prior?.place == Place.SEMESTER &&
            prior.id == lesson.course &&
            prior.opt == lesson.lesson
    val fromOriginal =
        prior != null &&
            prior.place in listOf(Place.ITEM, Place.SOURCE) &&
            prior.id == p.origin?.id &&
            p.origin?.lookup(s) != null
    val active = p.retrieval
    val peek = !p.archived && active != null && !active.revealed && !active.hint
    fun backToSource(useStack: Boolean) {
        if (!useStack && lesson == null) return
        vm.job {
            if (peek)
                project(p.id) { saved ->
                    val r = saved.retrieval
                    if (
                        r == null ||
                            r.revealed ||
                            r.active != active.active ||
                            r.log.firstOrNull() != active.log.firstOrNull()
                    )
                        saved
                    else saved.copy(retrieval = r.copy(hint = true))
                }
            if (vm.route != r) return@job
            if (useStack || fromLesson) vm.back()
            else if (lesson != null) vm.replace(Place.SEMESTER, lesson.course, lesson.lesson)
        }
    }
    val returning = (fromLesson || fromOriginal) && peek
    if (returning) BackHandler { backToSource(true) }
    FlowPage(
        vm,
        p.kind.label,
        onBack = if (returning) ({ backToSource(true) }) else null,
        actions = {
            Link(if (p.archived) "继续" else "结束项目") { manage { it.copy(archived = !it.archived) } }
            IconTouch(Icons.Outlined.DeleteOutline, "删除项目") { confirm = true }
        },
    ) {
        if (p.archived) {
            Label(p.goal.ifEmpty { p.kind.label })
            Notice("项目已结束，继续后可查看和编辑。")
            Action("继续这个项目") { manage { it.copy(archived = false) } }
        } else {
            if (lesson != null) Link(if (peek) "回本节 · 记为帮助" else "回本节") { backToSource(false) }
            val resume = p.kind == ActivityKind.INQUIRY && r.opt == "resume"
            if (resume) OnReturn(vm, s, p, manage)
            if (r.opt == "pair")
                p.activeEvidence?.let { Label("回到材料 ${p.rounds.indexOf(it) + 1} · 对照阅读") }
            if (p.retrieval != null) {
                KeywordPanel(vm, s, p, manage)
                return@FlowPage
            }
            if (
                p.kind != ActivityKind.INQUIRY ||
                    p.rounds.isNotEmpty() && p.activeEvidence?.ref == null
            )
                p.origin?.let { pin -> PinCard(vm, s, p.id, pin) }
            if (p.kind != ActivityKind.INQUIRY)
                Panel {
                    val goal = listOf("这次想记什么", "这次只想改进什么", "想弄清的问题")[p.kind.ordinal]
                    ProjectText(p.goal, goal) { v -> manage { it.copy(goal = v) } }
                    Caption("已存本机 · 上次写入 " + formatTime(p.updated, "HH:mm:ss"))
                }
            if (p.kind == ActivityKind.INQUIRY)
                LightAction("研究与写作", icon = Icons.AutoMirrored.Outlined.Article) {
                    val original = vm.route
                    vm.job {
                        project(p.id) { current ->
                            if (current.manuscript != null) current
                            else
                                current.copy(
                                    manuscript = Manuscript(PaperDraft(current.goal.take(180))),
                                )
                        }
                        if (vm.route == original) vm.go(Place.PROJECT, p.id, "paper/对照")
                    }
                }
            if (p.kind == ActivityKind.MEMORY) MemoryPage(p, manage)
            else PracticeProject(vm, s, p, manage, resume)
            var open by rememberSaveable { mutableStateOf(false) }
            Panel {
                Label("暂时卡住了？")
                Caption("先补一节短课，保留当前原句、项目和草稿。")
                Link("补一下基础") { open = !open }
                if (open) {
                    val recommended = vm.catalog.topic(p.topic) ?: vm.catalog.match(p.goal)
                    vm.catalog.lessons
                        .sortedByDescending { it == recommended }
                        .forEach { t ->
                            Link(t.title) {
                                vm.job {
                                    campus {
                                        it.copy(
                                            returning = p.id,
                                            focusPin =
                                                if (p.kind == ActivityKind.INQUIRY)
                                                    p.activeEvidence?.ref ?: p.origin
                                                else p.origin,
                                        )
                                    }
                                    vm.lesson(t)
                                }
                            }
                        }
                }
            }
        }
    }
}

typealias ProjectWriter = ((Project) -> Project) -> Unit

fun projectWriter(vm: StudyModel, p: Project): ProjectWriter = { update ->
    vm.job { project(p.id, update) }
}

@Composable
fun ProjectText(
    value: String,
    label: String,
    hint: String = "",
    lines: Int = 1,
    max: Int = if (lines > 1) 1800 else 240,
    onText: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(value, editing) { if (editing == value) editing = null }
    Field(
        editing ?: value,
        {
            editing = it
            onText(it)
        },
        label,
        hint,
        lines,
        max = max,
    )
    if (editing != null && editing != value) Caption("尚未写入本机，请保留页面。")
}

@Composable
fun PinCard(vm: StudyModel, s: Shelf, owner: String, pin: Pinpoint) {
    val entry = pin.lookup(s)
    if (entry == null) {
        Notice("原件已更改、受限或删除。暂停展示引用，独立记录保留。", tone = Sand)
        return
    }
    val line = Tutor.lines(entry).getOrNull(pin.segment)
    Panel(bg = Bud, pad = 12, gap = 6) {
        Caption(
            "${entry.course} · 第 ${entry.version} 版 · " +
                when {
                    entry.anchor.recording.isNotBlank() -> stamp(entry.anchor.markMs)
                    entry.anchor.image.isNotBlank() -> "第 ${entry.anchor.page} 页"
                    else -> "个人资料"
                },
        )
        Body(line?.let { it.id + "　" + it.text } ?: entry.question, 14, Ink, lines = 6)
        Link("回到原资料") { vm.openEvidence(owner, pin) }
    }
}
