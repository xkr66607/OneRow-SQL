package cn.shiwen.study

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import java.util.Locale
import kotlinx.coroutines.*

private fun todayDate() = LocalDate.now().toString()

private fun timeDigits(ms: Long): String {
    val s = (maxOf(ms, 0) + 999) / 1000
    return "%02d:%02d".format(Locale.ROOT, s / 60, s % 60)
}

private fun Entry.allowNotice() = !protected && !hidden && accessible && !sample && !reviewSource

private fun Entry.traceVersion() = "$version." + edits.size

private fun StudyModel.termChange(block: (Term) -> Term) = job { agenda(block) }

@Composable
fun TermBanner(vm: StudyModel, t: Term) {
    val current by
        produceState(now(), t.focus != null) {
            while (true) {
                delay(if (t.focus != null) 1000 else 60000)
                value = now()
            }
        }
    t.focus?.let { f ->
        LineItem(
            f.target,
            Icons.Outlined.HourglassBottom,
            (if (f.started > 0) "专注 · " else "已暂停 · ") + timeDigits(f.length - f.elapsed(current)),
            Celery to Pine,
        ) {
            vm.go(Place.AGENDA, "focus")
        }
    }
    t.alarms(current).firstOrNull()?.let { x ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).clickable { vm.go(Place.AGENDA, x.id) }.padding(10.dp)) {
                Caption("近期安排　" + x.describe())
                Label(x.title)
            }
            IconTouch(Icons.Outlined.NotificationsOff, "今天不再提醒日程") {
                vm.termChange { it.copy(hush = todayDate()) }
            }
        }
    }
}

@Composable
fun Diary(vm: StudyModel, s: Shelf, r: Route) {
    val t = s.term
    val item = t.tasks.firstOrNull { it.id == r.id }
    val title =
        when (r.id) {
            "focus" -> "专注一会儿"
            "notice" -> "核对通知"
            "" -> "学习日程"
            else -> "查看安排"
        }
    key(r.nonce) {
        FlowPage(vm, title) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                        "" to "日程",
                        "notice" to "拆通知",
                        "focus" to if (t.focus != null) "计时中" else "专注",
                    )
                    .forEach { (id, label) ->
                        Choose(label, r.id == id, Modifier.weight(1f)) {
                            if (r.id != id) {
                                if (
                                    id == "" &&
                                        vm.stack.dropLast(1).lastOrNull()?.place == Place.AGENDA
                                )
                                    vm.back()
                                else if (r.id == "") vm.go(Place.AGENDA, id)
                                else vm.replace(Place.AGENDA, id)
                            }
                        }
                    }
            }
            when (r.id) {
                "" -> Weekly(vm, s)
                "notice" -> SplitNotice(vm, s, r.opt)
                "focus" -> StudyClock(vm, t)
                else -> if (item != null) TaskView(vm, s, item) else Notice("安排已移除。")
            }
        }
    }
}

@Composable
private fun Weekly(vm: StudyModel, s: Shelf) {
    val t = s.term
    val ctx = LocalContext.current
    val current = todayDate()
    var start by rememberSaveable { mutableStateOf(current) }
    var date by rememberSaveable { mutableStateOf("") }
    var done by rememberSaveable { mutableStateOf(false) }
    var size by rememberSaveable { mutableIntStateOf(30) }
    var confirm by remember { mutableStateOf(false) }
    val doing = remember(t.tasks) { t.ordered() }
    val finished =
        remember(t.tasks) {
            t.tasks.filter { it.closed || it.done > 0L }.sortedByDescending { it.updated }
        }
    val base = if (done) finished else doing
    val export =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("text/calendar"),
        ) { uri ->
            if (uri != null)
                vm.job {
                    withContext(Dispatchers.IO) {
                        val data = Agenda.calendar(t)
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
                            it.write(data.encodeToByteArray())
                        }
                    }
                    vm.notice("已导出到所选位置")
                }
        }
    if (confirm)
        Confirm(
            "导出到个人日历？",
            "包含 " + doing.size + " 个待办的课程、标题、时间与地点。未加密，不含原文、分工和历史。导入日历后不会自动更新，重复导入可能重复。",
            "导出 ICS",
            false,
            { confirm = false },
        ) {
            confirm = false
            export.launch("拾问-待办.ics")
        }
    Panel(bg = Night, pad = 11, gap = 8) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTouch(Icons.Outlined.ChevronLeft, "前七天", Night, PaperWhite) {
                start = LocalDate.parse(start).minusDays(7).toString()
                date = ""
            }
            Label(
                start.substring(0, 4) + " 年 " + start.substring(5, 7) + " 月",
                16,
                PaperWhite,
                Modifier.weight(1f),
            )
            IconTouch(Icons.Outlined.ChevronRight, "后七天", Night, PaperWhite) {
                start = LocalDate.parse(start).plusDays(7).toString()
                date = ""
            }
            Link("今天", color = Lime) {
                start = current
                date = ""
            }
        }
        Column(Modifier.horizontalScroll(rememberScrollState())) {
            Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                for (i in 0L..6L) {
                    val d = LocalDate.parse(start).plusDays(i).toString()
                    val count = base.count { it.date == d }
                    val color = if (date == d) Ink else PaperWhite
                    Column(
                        Modifier.widthIn(min = 44.dp)
                            .clip(Mini)
                            .background(if (date == d) Lime else if (current == d) Pine else Night)
                            .clickable {
                                date = if (date == d) "" else d
                            }
                            .padding(horizontal = 4.dp, vertical = 9.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Caption(if (d == current) "今天" else Agenda.weekday(d), color = color)
                        Label(d.substring(8), 19, color)
                        Caption(
                            if (count > 0) "$count 项" else "·",
                            color = if (date == d) Pine else Bud,
                        )
                    }
                }
            }
        }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Choose("待办 " + doing.size, !done) { done = false }
        Choose("已结束 " + finished.size, done) { done = true }
        Link("加安排") { vm.go(Place.AGENDA, "notice") }
    }
    EffectivePanel(vm, s)
    if (date != "") Link(date + " · 查看全部日期") { date = "" }
    val rows = base.filter { date.isBlank() || it.date == date }
    if (rows.isEmpty())
        Panel(bg = Bud) {
            Head(if (date != "") "这天没有对应的安排" else if (done) "还没有结束的安排" else "下一个截止时间是什么？", 19)
            Body("把课程通知贴进来，拆出交稿、展示和重复阅读，自己核对后再加。")
            Action("粘贴通知") { vm.go(Place.AGENDA, "notice") }
        }
    rows.take(size).forEach { e ->
        val late = !done && e.due() < now()
        Row(
            Modifier.fillMaxWidth()
                .clickable { vm.go(Place.AGENDA, e.id) }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.widthIn(min = 57.dp)) {
                Caption(e.date.substring(5))
                Label(e.time.ifEmpty { "全天" }, 18, if (late) Ochre else Pine)
                Caption(Agenda.weekday(e.date))
            }
            Box(
                Modifier.size(10.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (late) Ochre else Pine, CircleShape),
            )
            Column(Modifier.weight(1f)) {
                Caption(e.course + " · " + e.kind + if (e.series != "") " · 周计划" else "")
                Label(e.title, 18)
                val receipt = e.receiptView()
                val tags =
                    listOfNotNull(
                        if (late) "时间已过" else null,
                        e.place.takeIf { it != "" },
                        if (e.closed) "已取消" else if (e.done != 0L) "已完成" else null,
                        if (t.tasks.any { it.id == e.prereq && it.done == 0L }) "前置未完成" else null,
                        if (t.conflicts(e.edit(), e.id).isNotEmpty()) "有重叠" else null,
                        if (receipt.notices.size > 1) receipt.notices.size.toString() + " 处依据"
                        else null,
                        if (receipt.note != null)
                            (if (receipt.outdated) "旧摘记待复核" else "摘记 · " + receipt.state)
                        else null,
                    )
                if (tags.isNotEmpty()) Caption(tags.joinToString(" · "))
            }
            Icon(Icons.Outlined.ChevronRight, null, tint = Sub)
        }
        HorizontalDivider(color = Mist)
    }
    if (rows.size > size) Link("再看 30 条") { size += 30 }
    if (doing.isNotEmpty()) LightAction("导出待办日历") { confirm = true }
    LightAction("选课与学分", icon = Icons.Outlined.School) { vm.go(Place.DEGREE) }
    Toggle("首页提醒", t.alarms, "显示未来 24 小时与逾期事项。本机时间，没有后台推送。每项可单独关闭。") { value ->
        vm.termChange { it.copy(alarms = value, hush = "") }
    }
    if (t.hush == current) Link("恢复今天的提醒") { vm.termChange { it.copy(hush = "") } }
}

@Composable
private fun EventFields(x: NoticeItem, tag: String = "", on: (NoticeItem) -> Unit) {
    val ctx = LocalContext.current
    Field(x.title, { on(x.copy(title = it)) }, "任务名称" + tag, max = 140)
    Row {
        Link("选择日期" + tag, Modifier.weight(1f)) {
            val d = if (Agenda.validDay(x.date)) LocalDate.parse(x.date) else LocalDate.now()
            DatePickerDialog(
                    ctx,
                    { _, y, m, v -> on(x.copy(date = LocalDate.of(y, m + 1, v).toString())) },
                    d.year,
                    d.monthValue - 1,
                    d.dayOfMonth,
                )
                .show()
        }
        Link("选择时刻" + tag, Modifier.weight(1f)) {
            val h = x.time.substringBefore(':').toIntOrNull() ?: 9
            val m = x.time.substringAfter(':', "").toIntOrNull() ?: 0
            TimePickerDialog(
                    ctx,
                    { _, a, b -> on(x.copy(time = "%02d:%02d".format(Locale.ROOT, a, b))) },
                    h.coerceIn(0, 23),
                    m.coerceIn(0, 59),
                    true,
                )
                .show()
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.weight(1.4f)) {
            Field(x.date, { on(x.copy(date = it)) }, "日期" + tag, "年-月-日", max = 10)
        }
        Box(Modifier.weight(1f)) {
            Field(x.time, { on(x.copy(time = it)) }, "时刻" + tag, "全天", max = 5)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.weight(1.4f)) {
            Field(x.place, { on(x.copy(place = it)) }, "地点" + tag, max = 140)
        }
        Box(Modifier.weight(1f)) {
            Field(x.minutes, { on(x.copy(minutes = it)) }, "预计分钟" + tag, max = 4)
        }
    }
    Field(x.person, { on(x.copy(person = it)) }, "分工或负责人" + tag, max = 140)
}

@Composable
private fun SplitNotice(vm: StudyModel, s: Shelf, audio: String) {
    val t = s.term
    val requested = audio.substringBefore('~')
    val index = audio.substringAfter('~', "").toIntOrNull()
    val first = s.entry(requested)?.takeIf { it.allowNotice() }
    var course by rememberSaveable { mutableStateOf(first?.course ?: t.course) }
    var body by rememberSaveable { mutableStateOf(t.draft) }
    var source by rememberSaveable { mutableStateOf(requested) }
    var show by remember { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var items by remember { mutableStateOf(listOf<NoticeItem>()) }
    var reviewed by remember { mutableStateOf(listOf<Todo>()) }
    var error by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val options = s.active.filter { it.allowNotice() }
    val chosen = options.find { it.id == source }
    val recording = s.lectures.find { it.id == chosen?.anchor?.recording }
    val fromAudio = audio.isNotBlank() && source == requested
    val line = index?.let { chosen?.anchor?.classroom?.quotes?.getOrNull(it) }
    var keep by remember { mutableStateOf(listOf<String>()) }
    var stamp by remember { mutableLongStateOf(-1L) }
    val changed = source.isNotEmpty() && items.isNotEmpty() && chosen?.touched != stamp
    val dayBase =
        recording?.let {
            java.time.Instant.ofEpochMilli(it.at)
                .atZone(java.time.ZoneId.systemDefault())
                .toLocalDate()
                .toString()
        } ?: todayDate()
    val data =
        if (fromAudio)
            line
                ?.text
                ?.takeIf { recording != null && chosen?.source?.contains(it) == true }
                .orEmpty()
        else if (chosen != null) chosen.source.ifBlank { chosen.question }
        else if (source.isEmpty()) body else ""
    val origin =
        when {
            chosen == null -> Basis()
            chosen.anchor.recording != "" ->
                Basis("录音", from = chosen.id, version = chosen.traceVersion())
            chosen.anchor.image != "" || chosen.anchor.document != "" ->
                Basis("截图", from = chosen.id, version = chosen.traceVersion())
            else -> Basis("其他", from = chosen.id, version = chosen.traceVersion())
        }
    fun store() {
        val input = body
        val name = course
        items = emptyList()
        error = ""
        vm.termChange { it.copy(course = name, draft = input) }
    }
    Head("一条通知，拆成几件事", 21)
    Field(
        course,
        {
            course = it
            store()
        },
        "所属课程或项目",
        "例如 田野调查",
        max = 100,
    )
    if (options.isNotEmpty() || source.isNotBlank()) {
        Link("从个人资料提取") { show = !show }
        if (show) {
            Field(query, { query = it }, "按课程或关键词筛选")
            options
                .filter { (it.question + it.course).contains(query, true) }
                .take(30)
                .forEach { e ->
                    Choose(e.course + " · " + e.question.take(36), e.id == source) {
                        source = e.id
                        items = emptyList()
                        show = false
                        if (course.isEmpty()) course = e.course
                    }
                }
        }
    }
    if (source.isEmpty()) {
        Field(
            body,
            {
                body = it
                store()
            },
            "通知原文",
            "周五18:00交报告、周一下午3点展示，地点 A309",
            lines = 4,
            max = 5000,
        )
    } else {
        if (fromAudio) Caption("只从这句已校对的录音提取。相对日期按录音当天 $dayBase 推算。")
        Notice(data.take(600).ifEmpty { "原件不可用，请换一份。" })
        Caption("仅关联原件。确认后任务名与时间独立保存，请勿复制需要保密的内容。")
        Link("改用文字") {
            source = ""
            items = emptyList()
        }
    }
    Caption("按逗号、顿号、换行分项。时间按设备时区。空时刻表示全天。每次不超过 24 项。")
    Action("拆开核对", enabled = !busy) {
        val preview = runCatching { t.suggest(data, course, dayBase) }.getOrNull()
        stamp = chosen?.touched ?: -1L
        keep =
            runCatching {
                    Agenda.proposals(data, dayBase).map { it.raw }.filter { Agenda.unchanged(it) }
                }
                .getOrDefault(emptyList())
        if (course.isBlank() || preview.isNullOrEmpty()) error = "先填课程和有效通知，每项最多 700 字，总计五千字。"
        else {
            reviewed = t.tasks
            items = preview
            error = ""
        }
    }
    if (changed) Caption("原件或授权已变化，重新选择并核对。")
    if (items.isNotEmpty()) keep.forEach { Caption("保持原安排 · $it") }
    if (items.isEmpty()) {
        if (error.isNotBlank()) Notice(error, tone = Sand)
        LightAction("从照片取字") { vm.go(Place.CAPTURE) }
        return
    }
    val scheduleChanged = t.tasks != reviewed
    val warnings = remember(items, t.tasks) { noticeOverlaps(t.tasks, items) }
    Section("逐项核对 · " + items.size)
    for ((i, r) in items.withIndex()) {
        val tag = " " + (i + 1)
        fun edit(v: NoticeItem) {
            val next = if (v.copy(checked = r.checked) == r) v else v.copy(checked = false)
            items = items.toMutableList().apply { set(i, next) }
            error = ""
        }
        Notice(r.raw, tone = if (r.checked) Bud else Sand)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Agenda.kinds.forEach { k ->
                Choose(k, r.kind == k) { edit(r.copy(kind = k, update = "")) }
            }
        }
        EventFields(r, tag) { edit(it) }
        if (r.reason.isNotBlank()) Caption(r.reason)
        val matching = t.choices(course, r)
        if (matching.isNotEmpty()) {
            Label("合入哪一项" + tag)
            Choose("另建任务，同名同时间则合并", r.update == "") { edit(r.copy(update = "")) }
            matching.take(20).forEach { x ->
                Choose(x.title + " · " + x.describe(), x.id == r.update) {
                    edit(r.copy(update = x.id, repeat = "1"))
                }
            }
        }
        val prev = matching.find { it.id == r.update }
        if (prev != null) Caption("原定 " + prev.describe() + if (prev.done > 0) " · 保留完成状态" else "")
        else {
            Field(r.repeat, { edit(r.copy(repeat = it)) }, "重复周数" + tag, "1 到 20 周", max = 2)
            if (i > 0) Toggle("依赖前一条勾选的任务", r.link) { edit(r.copy(link = it)) }
        }
        val overlap = warnings[i]
        if (overlap.isNotEmpty())
            Caption(
                "时间重叠 · " +
                    overlap.take(3).joinToString("、") +
                    (if (overlap.size > 3) " 等 " + overlap.size + " 处" else "") +
                    "。可改时间或仅勾选本次需要的安排。",
                color = Ochre,
            )
        Toggle("已核对第" + tag + " 项", r.checked, Agenda.weekday(r.date) + " " + r.time) {
            edit(r.copy(checked = it))
        }
        HorizontalDivider(color = Mist)
    }
    if (error.isNotEmpty()) Notice(error, tone = Sand)
    val count = items.count { it.checked }
    if (scheduleChanged) Notice("已有日程发生变化，请重新拆开核对。", tone = Sand)
    Action(
        "保存勾选的 $count 项",
        enabled = !busy && !changed && !scheduleChanged && count > 0 && data.isNotBlank(),
    ) {
        busy = true
        val checked = items
        val name = course
        vm.job {
            try {
                var saved: Accepted? = null
                agenda { term ->
                    check(t.tasks == term.tasks)
                    val active = shelf.value.entry(source)
                    if (source.isNotBlank())
                        check(active != null && active.allowNotice() && active.touched == stamp)
                    val plan = term.accept(name, checked, origin)
                    saved = plan
                    plan.term
                }
                val plan = checkNotNull(saved)
                vm.notice(plan.summary)
                if (count == checked.size) {
                    if (vm.stack.dropLast(1).lastOrNull()?.place == Place.AGENDA) vm.back()
                    else vm.replace(Place.AGENDA)
                } else {
                    reviewed = plan.term.tasks
                    items = checked.filterNot { it.checked }
                    body = plan.term.draft
                }
            } catch (_: IllegalArgumentException) {
                error = "核对日期、标题、时间、预计分钟和周数，检查是否重复更新。"
            } catch (_: IllegalStateException) {
                error = "安排已变化，请重新拆开核对。"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun TaskView(vm: StudyModel, s: Shelf, x: Todo) {
    val t = s.term
    var closing by remember { mutableStateOf("") }
    var move by remember { mutableStateOf<NoticeItem?>(null) }
    var whole by remember { mutableStateOf(false) }
    var next by rememberSaveable { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    val current by
        produceState(now()) {
            while (true) {
                delay(60000)
                value = now()
            }
        }
    val prev = t.tasks.find { it.id == x.prereq }
    val after = t.tasks.filter { it.prereq == x.id }
    val series =
        t.tasks.count {
            x.series != "" &&
                it.series == x.series &&
                it.date > x.date &&
                !it.closed &&
                it.done == 0L
        }
    val edit = move
    fun change(block: (Todo) -> Todo) = vm.termChange { old ->
        val actual = old.tasks.firstOrNull { it.id == x.id }
        if (actual == null) old else old.set(block(actual).copy(updated = now()))
    }
    Caption(
        x.course + " / " + x.kind + if (x.closed) " · 已取消" else if (x.done != 0L) " · 已完成" else "",
    )
    Head(x.title, 24)
    EffectivePanel(vm, s, x)
    Label(x.describe() + " · " + x.minutes + " 分钟", color = Pine)
    if (x.place != "") Body("地点　" + x.place)
    if (x.person != "") Body("分工　" + x.person)
    if (prev != null)
        Link(
            "前置　" +
                prev.title +
                if (prev.closed) " · 已取消" else if (prev.done == 0L) " · 待处理" else " · 已完成",
        ) {
            vm.replace(Place.AGENDA, prev.id)
        }
    after.forEach { n ->
        Link("后续　" + n.title + " · " + n.describe()) { vm.replace(Place.AGENDA, n.id) }
    }
    val overlap = t.conflicts(edit ?: x.edit(), x.id)
    if (overlap.isNotEmpty()) Notice("时间重叠　" + overlap.joinToString("、") { it.title }, tone = Sand)
    if (edit != null) {
        EventFields(edit) { move = it }
        if (series > 0)
            Toggle("连同后续 $series 周未完成安排", whole, "同系列的时间、地点、时长一起更新，已完成记录保留。") { whole = it }
        Caption("其他任务日期不变。")
        Action("确认改期", enabled = edit.valid()) {
            val batch = whole
            vm.job {
                agenda { it.reschedule(x.id, edit, batch) }
                move = null
            }
        }
        Link("放弃更改") { move = null }
        return
    }
    if (!x.closed) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(if (x.done > 0) "恢复待办" else "标记完成", Modifier.weight(1f)) {
                val done = x.done == 0L
                change { it.copy(done = if (done) now() else 0) }
            }
            LightAction("更改安排", Modifier.weight(1f)) {
                move = x.edit()
                whole = false
            }
        }
    }
    Row {
        if (!x.closed && x.done == 0L)
            Link("为此专注") {
                if (t.focus != null) vm.notice("先处理正在计时的专注。")
                else
                    vm.job {
                        agenda {
                            if (it.focus != null) it
                            else it.copy(focus = ClockRun(x.title, minOf(180, x.minutes) * 60000L))
                        }
                        vm.go(Place.AGENDA, "focus")
                    }
            }
        Link(if (x.closed) "恢复安排" else "取消安排") {
            if (x.closed) change { it.copy(closed = false) } else closing = "cancel"
        }
    }
    val lesson = x.lessonState(s.growth.previews)
    if (lesson.active || lesson.earlier.isNotEmpty())
        Link(lesson.status) { vm.go(Place.PRECLASS, x.id) }
    Section("拆成小步　" + x.parts.count { it.done } + " / " + x.parts.size)
    x.parts.forEachIndexed { i, p ->
        Toggle(p.name, p.done) { done ->
            change { row ->
                row.copy(
                    parts =
                        row.parts.mapIndexed { index, v ->
                            if (index == i) v.copy(done = done) else v
                        },
                )
            }
        }
    }
    if (x.parts.size < 60) {
        val inputFocus = LocalFocusManager.current
        EditorAndAction {
            Field(next, { next = it }, "下一小步", max = 140)
            LightAction("添加", enabled = !adding && next.isNotBlank()) {
                if (adding || next.isBlank()) return@LightAction
                inputFocus.clearFocus()
                adding = true
                val title = next.trim()
                vm.job {
                    try {
                        agenda { term ->
                            val old = term.tasks.first { it.id == x.id }
                            term.set(
                                old.copy(parts = old.parts + SmallStep(title), updated = now()),
                            )
                        }
                        if (next.trim() == title) next = ""
                    } finally {
                        adding = false
                    }
                }
            }
        }
    }
    Toggle("本项提醒", x.alert) { v -> change { it.copy(alert = v, quiet = 0) } }
    if (x.alert)
        Link(if (x.quiet > current) "恢复提醒" else "推迟提醒 1 小时") {
            change { it.copy(quiet = if (it.quiet > current) 0 else now() + 3600000) }
        }
    Caption("完成状态由本人记录。学校是否收到提交，请以提交平台回执为准。")
    val receipt = x.receiptView()
    if (x.kind == "交付" || receipt.note != null) {
        var showReceipt by remember(x.id) { mutableStateOf(false) }
        Section("学校回执摘记")
        Body(
            (if (x.done > 0) "本人已完成" else "本人尚未标记完成") +
                " · " +
                (receipt.note?.let { "本人摘记为“" + receipt.state + "” · " + formatTime(it.at) }
                    ?: "未记录学校回执"),
        )
        Caption("未连接学校系统。请自行到提交平台核对。只保存状态和摘记时间，随日程备份，更新会替换旧摘记。")
        if (receipt.outdated) Notice("安排已变更，此前摘记只对应旧安排，请重新核对。", tone = Sand)
        if (receipt.notices.size >= 40) Caption("已达到依据数量上限，原通知保留。")
        else if (!x.closed) Link("核对学校平台状态") { showReceipt = true }
        if (receipt.note != null) Link("清除摘记") { change { it.setReceipt("") } }
        if (showReceipt) {
            var note by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { showReceipt = false },
                title = { Head("本人看到的平台状态", 19) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        receiptStates.forEach { state ->
                            Choose(state, note == state) { note = state }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = note.isNotBlank(),
                        onClick = {
                            val value = note
                            change { it.setReceipt(value) }
                            showReceipt = false
                        },
                    ) {
                        Text("仅保存回执摘记")
                    }
                },
                dismissButton = { TextButton(onClick = { showReceipt = false }) { Text("取消") } },
            )
        }
    }
    Section("通知依据 · " + receipt.notices.size)
    receipt.notices.forEach { b ->
        Caption(b.type + " · " + formatTime(b.at))
        if (b.from.isBlank()) Body(b.body)
        else if (b.version == "class-video-v1" && b.from.startsWith("mark-"))
            ClassTaskOrigin(vm, b.from)
        else {
            val orig =
                s.entry(b.from)?.takeIf { it.allowNotice() && it.traceVersion() == b.version }
            if (orig != null) Link(orig.question) { vm.item(orig.id) }
            else Caption("原件已经更正、删除或受限，请重新核对。")
        }
    }
    if (x.history.isNotEmpty()) {
        Section("修改前的安排")
        x.history.forEach { h ->
            Caption(formatTime(h.at) + " 修订")
            Body(h.title + " · " + h.date + " " + h.time + " " + h.place)
        }
    }
    Link("彻底移除这条安排", color = Ochre) { closing = "remove" }
    if (closing != "") {
        val remove = closing == "remove"
        Confirm(
            if (remove) "移除后无法恢复" else "取消本项安排？",
            (if (remove) "这条日程及通知依据会被删除，个人资料和已导出文件保留。" else "记录仍可恢复。") +
                (if (after.isNotEmpty()) "关联到 " + after.joinToString("、") { it.title } + "，后续日期不变。"
                else "") +
                "不会通知他人。",
            if (remove) "确认移除" else "确认取消",
            remove,
            { closing = "" },
        ) {
            if (remove)
                vm.job {
                    agenda { it.remove(x.id) }
                    vm.back()
                }
            else change { it.copy(closed = true) }
            closing = ""
        }
    }
}

@Composable
private fun StudyClock(vm: StudyModel, t: Term) {
    var target by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf("25") }
    var counts by rememberSaveable { mutableStateOf(true) }
    var clear by remember { mutableStateOf(false) }
    val current by
        produceState(now()) {
            while (true) {
                delay(500)
                value = now()
            }
        }
    val f = t.focus
    if (f == null) {
        Head("这段时间，只做一件事", 22)
        Caption("计时不用摄像头和麦克风，查词、停顿都不影响学习判断。")
        Field(target, { target = it }, "这次要做什么", "复现例题里的第二步", max = 140)
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("8", "15", "25", "45").forEach { v -> Choose("$v 分钟", v == limit) { limit = v } }
        }
        Field(limit, { limit = it }, "自定分钟", "1 到 180 分钟", max = 3)
        Action("开始专注", enabled = target.isNotBlank() && (limit.toIntOrNull() ?: 0) in 1..180) {
            val start = ClockRun(target.trim(), limit.toLong() * 60000)
            counts = true
            vm.termChange { if (it.focus == null) it.copy(focus = start) else it }
        }
    } else {
        val finished = f.elapsed(current) >= f.length
        fun edit(block: (ClockRun) -> ClockRun) = vm.termChange { term ->
            val active = term.focus
            if (active?.id != f.id) term else term.copy(focus = block(active))
        }
        Panel(bg = Night, pad = 24, gap = 15) {
            Caption(
                (if (finished) "计时结束" else if (f.started == 0L) "暂停中" else "正在专注") +
                    " · " +
                    if (t.memory) "记录已开" else "本次临时",
                color = Bud,
            )
            Head(f.target, 20, color = PaperWhite)
            val remaining = timeDigits(f.length - f.elapsed(current))
            Head(
                remaining,
                if (LocalDensity.current.fontScale > 1.1f) 34 else 48,
                Modifier.clearAndSetSemantics { contentDescription = "专注剩余时间 $remaining" },
                color = Lime,
            )
            LinearProgressIndicator(
                progress = { f.elapsed(current).toFloat() / f.length },
                modifier = Modifier.fillMaxWidth().semantics { contentDescription = "本次专注进度" },
                color = Lime,
                trackColor = Pine,
            )
            if (!finished)
                Action(if (f.started > 0) "暂停专注" else "接着计时", tint = PaperWhite, fg = Ink) {
                    edit { if (f.started > 0) it.pause() else it.copy(started = now()) }
                }
        }
        key(f.id) {
            FocusAids(vm, f.started > 0L && !finished, finished, f.length - f.elapsed(current))
        }
        ProjectText(f.note, "实际完成了什么", "只听完一遍，推导还没复现…", 3, 700) { note ->
            edit { it.copy(note = note) }
        }
        Toggle("计入有效投入", counts, "查书、补测也可以。") { counts = it }
        Action(if (t.memory) "结束并记下" else "结束临时专注") {
            val valid = counts
            vm.job {
                agenda { if (it.focus?.id == f.id) it.finish(valid) else it }
                vm.notice(if (t.memory) "已记下本次投入，原任务由你确认。" else "临时计时已结束，未留下专注日志。")
            }
        }
        Link("紧急结束，不记录") { vm.termChange { it.copy(focus = null) } }
    }
    FocusReminder()
    Toggle("记住我的专注经历", t.memory, "计时中暂存目标、时长和输入，切后台继续计时。关闭后结束时清除本次内容。不会自动判为已掌握。") { enabled ->
        vm.termChange { it.copy(memory = enabled) }
    }
    Toggle("反复回看时提供学习建议", t.nag, "只看本次播放的重复次数，关闭不影响复习或成绩。") { enabled ->
        vm.termChange { it.copy(nag = enabled) }
    }
    if (t.sessions.isNotEmpty()) {
        val recent = t.sessions.filter { current - it.at in 0 until 7 * 86400000L }
        Section("近七天 · " + recent.size + " 次")
        Caption("有效投入 " + (recent.filter { it.onTrack }.sumOf { it.spent } / 60000) + " 分钟")
        t.sessions.take(15).forEach { x ->
            Label(x.target)
            Caption(formatTime(x.at) + " · " + timeDigits(x.spent))
            if (x.result.isNotBlank()) Body(x.result)
            Link(if (x.onTrack) "不计入有效投入" else "改为有效投入") {
                vm.termChange { term ->
                    term.copy(
                        sessions =
                            term.sessions.map {
                                if (it.id == x.id) it.copy(onTrack = !x.onTrack) else it
                            },
                    )
                }
            }
        }
        Link("清空专注经历") { clear = true }
        if (clear)
            Confirm(
                "删除本机的专注经历？",
                "将删除全部 " + t.sessions.size + " 条。正在计时的过程和任务不变。",
                "确认清空经历",
                true,
                { clear = false },
            ) {
                clear = false
                vm.termChange { it.copy(sessions = emptyList()) }
            }
    }
}
