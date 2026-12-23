package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*

@Composable
private fun Revise(vm: StudyModel, w: Workbook, s: CourseSheet, r: CourseResult) {
    val m = w.markFor(s, r)
    var reason by rememberSaveable(s.id, r.key) { mutableStateOf(m?.reason.orEmpty()) }
    var options by rememberSaveable { mutableStateOf(m.frozen) }
    fun set(value: String) {
        vm.job {
            workbook { it.marked(s, r, value, if (value == "") "" else reason.trim()) }
            if (value == "") reason = ""
            options = value == "hold" || value == "exclude"
        }
    }
    if (r.status == "self" && !m.frozen) {
        Caption("开放题对照要点自评")
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("sure" to "符合要点", "partial" to "还不完整", "again" to "需要重做").forEach {
                (value, title) ->
                Choose(title, m?.rating == value) { set(if (m?.rating == value) "" else value) }
            }
        }
    }
    if (!m.frozen) Link(if (options) "取消核对" else "参考有疑问或想撤销计分") { options = !options }
    if (options) {
        Field(reason, { reason = it }, "原因（仅存个人记录）", lines = 2, max = 400)
        Caption("暂停或撤销后，本题不参与计分和复习安排。原答案和依据保留。")
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (m.frozen) Link("恢复原判") { set("") }
            LightAction("待核实") { set("hold") }
            LightAction("撤销计分") { set("exclude") }
        }
    }
}

@Composable
private fun ReviewWhen(vm: StudyModel, row: CourseFollow) {
    var open by rememberSaveable { mutableStateOf(false) }
    val s = row.sheet
    val r = row.r
    fun change(value: String, paused: Boolean) = vm.job {
        workbook { book ->
            val old =
                book.dates
                    .filter {
                        it.course == s.course && it.version == s.version && it.lesson == r.lesson
                    }
                    .maxByOrNull { it.at }
            book.copy(
                dates =
                    book.dates.withNewest(
                        CourseDate(
                            old?.id ?: uid(),
                            now(),
                            s.course,
                            s.version,
                            r.lesson,
                            value,
                            paused,
                        ),
                    ),
            )
        }
        open = false
    }
    val context = LocalContext.current
    Link((if (row.paused) "已暂停复习" else "下次 " + row.due) + " · " + row.reason) { open = !open }
    if (open) {
        if (row.pending.isNotEmpty()) {
            Caption("本节还有 " + row.pending.size + " 题待巩固")
            row.pending.forEach { t ->
                Link(
                    "查看原答 · " + t.r.question.take(52) + if (t.r.question.length > 52) "…" else "",
                ) {
                    vm.go(Place.MARKED, t.sheet.id)
                }
            }
        }
        Caption("这里调整整节的下次复习。重做后会按各题的记录重新安排。")
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Link("调整日期") {
                val old = runCatching { LocalDate.parse(row.due) }.getOrDefault(vm.today.date())
                android.app
                    .DatePickerDialog(
                        context,
                        { _, y, m, d ->
                            change(LocalDate.of(y, m + 1, d).toString(), false)
                        },
                        old.year,
                        old.monthValue - 1,
                        old.dayOfMonth,
                    )
                    .show()
            }
            Link(if (row.paused) "继续提醒" else "暂停这项复习") { change(row.due, !row.paused) }
            Link("恢复建议") { change("", false) }
        }
    }
}

@Composable
private fun NextTask(vm: StudyModel, w: Workbook, s: CourseSheet, r: CourseResult) {
    val info = vm.semesters.find { it.id == s.course }
    val advisory = s.advisory(r)
    if (info == null || info.version != s.version && info.version != advisory?.edition) {
        Caption("目录已有变化。原答卷按 " + s.version + " 保存，不自动套用新版答案。")
        return
    }
    val step = r.key.startsWith("s:")
    val same = w.sheets.filter { it.course == s.course && it.version == s.version }
    val seen = same.any { it.results.any { a -> a.key == "v:" + r.lesson } }
    val previous =
        same
            .filter { it.at < s.at && it.results.any { a -> a.lesson == r.lesson } }
            .maxByOrNull { it.at }
    var compare by rememberSaveable { mutableStateOf(false) }
    var pending by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    fun tryTask(again: Boolean = false) {
        if (pending) return
        pending = true
        val route = vm.route
        vm.job {
            try {
                val c =
                    withContext(Dispatchers.IO) {
                        context.assets.open("curriculum/" + info.id + ".json").use {
                            info.read(it.readBytes())
                        }
                    }
                val bank = c.bank()
                val task =
                    when {
                        again -> bank.getValue(r.key)
                        step ->
                            bank[
                                "s:" + r.lesson + ":" + (r.key.substringAfterLast(":").toInt() + 1)]
                                ?: bank.getValue("t:" + r.lesson)
                        else -> bank.getValue("v:" + r.lesson)
                    }
                val name = c.lessons.first { it.id == r.lesson }.title
                if (advisory != null) {
                    if (
                        vm.route == route &&
                            c.version == advisory.edition &&
                            task.lesson == r.lesson
                    )
                        vm.launchCourse(c, listOf(task), name + " · 修订题重答", "revision")
                    return@job
                }
                if (vm.route == route)
                    vm.launchCourse(
                        c,
                        listOf(task),
                        name + " · " + task.name,
                        if (again) "redo" else if (step) "step" else "transfer",
                        help = again,
                    )
            } finally {
                pending = false
            }
        }
    }
    if (advisory != null) {
        Action("用修订题重答", enabled = !pending) { tryTask(true) }
        Caption("另存一份答卷，保留原题、原答和日期。")
        return
    }
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (step && r.status == "no") LightAction("这一步再试", enabled = !pending) { tryTask(true) }
        if (step) Action("接着推演", enabled = !pending) { tryTask() }
        else if (!seen) Action("换个情境试试", enabled = !pending) { tryTask() }
        else LightAction("再练一组") { vm.go(Place.ASSESS, s.course) }
        Link(if (r.help || r.status == "no") "回讲义补这一步" else "回到 " + r.lesson) {
            vm.go(Place.SEMESTER, s.course, r.lesson)
        }
    }
    if (previous != null) {
        Link("对比上一次 · " + formatTime(previous.at)) { compare = !compare }
        if (compare) {
            previous.results
                .filter { it.lesson == r.lesson }
                .forEach { a ->
                    Body(a.question)
                    Body(
                        a.chosen +
                            " · " +
                            (previous.advisory(a)?.takeIf { it.exempt }?.title
                                ?: a.feedback(w.markFor(previous, a))),
                        14,
                        Sub,
                    )
                }
            Link("看当时的依据") { vm.go(Place.MARKED, previous.id) }
        }
    }
}

@Composable
fun MarkedPage(vm: StudyModel, w: Workbook, id: String) {
    val s = w.sheets.find { it.id == id }
    if (s == null) {
        FailurePane("找不到这次提交", "可以前往学习记录核对。", "本机答卷") { vm.replace(Place.WORKBOOK) }
        return
    }
    val review =
        remember(w, s) {
            w.follow()
                .filter { it.sheet.course == s.course && it.sheet.version == s.version }
                .associateBy { it.r.lesson }
        }
    val grade = w.grading(s)
    Column(Modifier.fillMaxSize()) {
        Header(vm, "核对依据") { Link("本课答卷") { vm.go(Place.WORKBOOK, s.course) } }
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 6.dp, bottom = 36.dp),
        ) {
            item {
                Panel(bg = Night) {
                    Body(formatTime(s.at) + "   /   " + s.version, 13, Lime)
                    Head(s.name, 22, color = PaperWhite)
                    if (grade.max > 0)
                        Label("客观题 " + grade.score + " / " + grade.max + " 分", 18, Lime)
                    if (grade.open > 0) Body("开放题另有 " + grade.open + " 分，按要点自评。", 15, PaperWhite)
                    Body("未作答 " + grade.skipped + " 题 · 暂不计入 " + grade.held + " 题", 14, PaperWhite)
                    Body("一次答对只记录本次表现。", 13, PaperWhite)
                }
            }
            itemsIndexed(s.results, key = { _, a -> a.key }) { i, r ->
                val m = w.markFor(s, r)
                val advisory = s.advisory(r)
                Panel {
                    Caption("第 " + (i + 1) + " 题 · " + r.points + " 分")
                    Label(
                        advisory?.takeIf { it.exempt }?.title ?: r.feedback(m),
                        16,
                        if (m.frozen || r.status == "no") Ochre else Pine,
                    )
                    r.evidenceNote().takeIf { it.isNotEmpty() }?.let { Caption(it) }
                    CourseLine(s.course, r.question, 18, asHeading = true)
                    Panel(bg = Milk, pad = 13) {
                        Caption("我的作答")
                        SelectionContainer {
                            if (r.pick >= 0) CourseLine(s.course, r.chosen.ifBlank { "未填" })
                            else Body(r.chosen.ifBlank { "未填" })
                        }
                        if (r.pick >= 0 && r.answer.isNotEmpty()) Body(r.answer, 14)
                    }
                    if (advisory != null) {
                        Label(if (advisory.exempt) "为什么不扣分？" else advisory.title, 15, Pine)
                        Body(advisory.detail)
                        var original by rememberSaveable { mutableStateOf(false) }
                        Link(if (original) "收起当时的反馈与参考" else "查看当时的反馈与参考") { original = !original }
                        if (original) {
                            Caption(r.feedback(m))
                            if (r.right.isNotEmpty()) CourseLine(s.course, "原参考 " + r.right)
                            if (r.why.isNotEmpty()) CourseLine(s.course, r.why)
                            CourseLine(s.course, r.explain)
                            r.rubric.forEach { CourseLine(s.course, "·  " + it, 14, Sub) }
                        }
                    } else {
                        if (r.why.isNotBlank() && r.why.trim() != r.explain.trim())
                            CourseLine(s.course, r.why, 15, if (r.status == "no") Ochre else Pine)
                        if (r.right.isNotEmpty())
                            CourseLine(s.course, "参考选项　" + r.right, 15, strong = true)
                        r.correction?.let { old ->
                            var details by remember { mutableStateOf(false) }
                            Link("已按 " + old.version + " 恢复计分 · 看原判") { details = !details }
                            if (details) {
                                Body("原判有误，原参考为 " + old.right)
                                Body(old.explain)
                                if (old.why.isNotBlank()) Caption(old.why)
                                Link("到课程目录核对或撤销") { vm.go(Place.SEMESTER, s.course) }
                            }
                        }
                        Separation()
                        Label("核对依据 · " + r.lesson, 15, Pine)
                        SelectionContainer { CourseLine(s.course, r.explain) }
                        r.rubric.forEach { CourseLine(s.course, "·  " + it, 14, Sub) }
                    }
                    if (advisory?.exempt != true) Revise(vm, w, s, r)
                    else if (!m?.reason.isNullOrEmpty()) Caption("当时的说明 · " + m?.reason.orEmpty())
                    val row = review[r.lesson]
                    if (row != null && row.sheet.id == s.id && row.r.key == r.key)
                        ReviewWhen(vm, row)
                    if (
                        row != null &&
                            row.pending.isNotEmpty() &&
                            !m.frozen &&
                            r.status == "yes" &&
                            !r.help &&
                            !r.uncertainEvidence()
                    ) {
                        val message = if (r.independentByReport()) "本题自报未参考讲义" else "本题独立答对"
                        Link(message + " · 同节还有 " + row.pending.size + " 题待巩固") {
                            vm.go(Place.TRIAL, s.course, r.lesson)
                        }
                    }
                    if (!m.frozen || advisory != null) NextTask(vm, w, s, r)
                }
            }
            item {
                LightAction("看本课学习记录", Modifier.fillMaxWidth()) { vm.go(Place.WORKBOOK, s.course) }
            }
        }
    }
}

@Composable
fun WorkbookPage(vm: StudyModel, w: Workbook, id: String) {
    var section by rememberSaveable { mutableIntStateOf(0) }
    fun relevant(key: String) = id.isBlank() || key == id
    val previous = w.sheets.filter { relevant(it.course) }.sortedByDescending { it.at }
    val pending = w.drafts.filter { relevant(it.course) }.sortedByDescending { it.at }
    val all = previous.flatMap { s -> s.results.map { r -> s to r } }
    val wrong = all.filter { (s, r) ->
        val mark = w.markFor(s, r)
        !mark.frozen && s.advisory(r)?.exempt != true && r.needsPractice(mark)
    }
    val held = all.filter { (s, r) -> w.markFor(s, r).frozen || s.advisory(r) != null }
    val due = remember(w, id) { w.follow().filter { relevant(it.sheet.course) } }
    val notes = w.notes.filter { relevant(it.course) && (it.body.isNotBlank() || it.star) }
    val issues = w.issues.filter { relevant(it.course) }
    val counts = listOf(previous.size, wrong.size, due.size, notes.size, held.size + issues.size)
    Column(Modifier.fillMaxSize()) {
        Header(vm, vm.semesters.find { it.id == id }?.title ?: "学习记录") {
            if (id.isNotBlank()) Link("全部课程") { vm.go(Place.WORKBOOK) }
        }
        Box(Modifier.padding(horizontal = Sides)) {
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("答卷", "错题", "复习", "批注", "核实").forEachIndexed { i, title ->
                    Choose(title + " " + counts[i], section == i) { section = i }
                }
            }
        }
        key(section) {
            LazyColumn(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(11.dp),
                contentPadding =
                    PaddingValues(start = Sides, end = Sides, top = 16.dp, bottom = 30.dp),
            ) {
                if (section == 0) {
                    items(pending, key = { it.id }) { d ->
                        LineItem(
                            "继续未交卷 · " + d.name,
                            Icons.Outlined.EditNote,
                            formatTime(d.at) + " · 第 " + (d.index + 1) + " 题",
                        ) {
                            vm.go(Place.SITTING, d.id)
                        }
                    }
                    items(previous, key = { it.id }) { s ->
                        val grade = w.grading(s)
                        LineItem(
                            s.name,
                            Icons.Outlined.FactCheck,
                            formatTime(s.at) +
                                " · " +
                                s.results.size +
                                " 题" +
                                (if (grade.max > 0) " · 客观题 " + grade.score + "/" + grade.max
                                else "") +
                                (if (grade.open > 0) " · 自评 " + grade.open + " 分" else "") +
                                (if (s.results.any { s.advisory(it) != null }) " · 有题目修订" else ""),
                        ) {
                            vm.go(Place.MARKED, s.id)
                        }
                    }
                }
                if (section == 1 || section == 4) {
                    items(if (section == 1) wrong else held) { (s, r) ->
                        val m = w.markFor(s, r)
                        LineItem(
                            r.question,
                            Icons.Outlined.Flag,
                            (s.advisory(r)?.title ?: r.feedback(m)) +
                                " · " +
                                s.name +
                                " " +
                                m?.reason.orEmpty(),
                        ) {
                            vm.go(Place.MARKED, s.id)
                        }
                    }
                }
                if (section == 2)
                    items(due) { row ->
                        Panel(pad = 13, gap = 4) {
                            LineItem(
                                row.sheet.name,
                                Icons.Outlined.History,
                                row.r.lesson +
                                    " · " +
                                    (if (row.paused) "暂停中" else row.due) +
                                    if (row.pending.isEmpty()) ""
                                    else " · 待巩固 " + row.pending.size + " 题",
                            ) {
                                vm.go(Place.TRIAL, row.sheet.course, row.r.lesson)
                            }
                            ReviewWhen(vm, row)
                        }
                    }
                if (section == 3)
                    items(notes) { m ->
                        LineItem(
                            (if (m.star) "★ " else "") + m.body.ifBlank { "收藏的章节" },
                            Icons.Outlined.BookmarkBorder,
                            m.lesson + " · " + m.version,
                        ) {
                            vm.go(Place.SEMESTER, m.course, m.lesson)
                        }
                    }
                if (section == 4)
                    items(issues, key = { it.id }) { m ->
                        Panel {
                            LineItem(
                                m.note,
                                Icons.Outlined.Flag,
                                m.lesson +
                                    " · " +
                                    m.version +
                                    (if (m.closed) " · 已解决" else " · 待核实"),
                            ) {
                                vm.go(Place.SEMESTER, m.course, m.lesson)
                            }
                            var withdrawing by remember(m.id) { mutableStateOf(false) }
                            if (withdrawing) {
                                Caption("从当前记录和后续导出移除，保留答卷与批注。已导出的副本无法收回。")
                                Link("确认撤回反馈") {
                                    vm.job {
                                        workbook { b ->
                                            b.copy(issues = b.issues.filterNot { it.id == m.id })
                                        }
                                    }
                                }
                                Link("取消撤回") { withdrawing = false }
                            } else Link("撤回反馈") { withdrawing = true }
                            Link(if (m.closed) "重新打开" else "标记已解决") {
                                vm.job {
                                    workbook { b ->
                                        b.copy(
                                            issues =
                                                b.issues.withNewest(
                                                    m.copy(at = now(), closed = !m.closed),
                                                ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                if (counts[section] == 0 && (section != 0 || pending.isEmpty()))
                    item {
                        Panel {
                            Caption(
                                listOf(
                                    "提交后会在这里保留原答与评分要点。",
                                    "答错或自评需要重做的题会出现在这里。",
                                    "提交训练后会根据帮助情况和作答安排复习。",
                                    "在讲义写下笔记或收藏一节，就能从这里回去。",
                                    "待核实的疑点与暂停计分的题目会留在这里。",
                                )[section],
                            )
                            Link("去选课") { vm.home(Place.COURSES) }
                        }
                    }
            }
        }
    }
}
