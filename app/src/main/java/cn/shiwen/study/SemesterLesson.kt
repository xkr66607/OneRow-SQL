package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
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

@Composable
fun SemesterLesson(vm: StudyModel, shelf: Shelf, c: Syllabus, id: String) {
    val lessons = remember(c) { c.lessons }
    val i = lessons.indexOfFirst { it.id == id }
    if (i < 0) {
        FailurePane("找不到原来的章节", "课程版本可能已变。请到目录中定位。", "返回目录") { vm.replace(Place.SEMESTER, c.id) }
        return
    }
    val l = lessons[i]
    val ch = c.chapters.first { unit -> unit.lessons.any { it.id == id } }
    val w = shelf.workbook
    val bank = remember(c) { c.bank() }
    fun related(course: String, version: String, lesson: String) =
        course == c.id && version == c.version && lesson == id
    val oldVisit =
        w.visits.filter { related(it.course, it.version, it.lesson) }.maxByOrNull { it.at }
    val memo = w.notes.filter { related(it.course, it.version, it.lesson) }.maxByOrNull { it.at }
    val memoId = rememberSaveable { memo?.id ?: uid() }
    var note by rememberSaveable { mutableStateOf(memo?.body.orEmpty()) }
    var star by rememberSaveable { mutableStateOf(memo?.star == true) }
    val name = c.title + " · " + l.id + " " + l.title
    val edition = c.books.find { it.id == ch.book }?.edition.orEmpty()
    val blocks =
        listOf(
            Triple("concept", "概念", l.concept),
            Triple("conditions", "成立条件", l.conditions),
            Triple("example", "例题推演", l.example),
            Triple("trap", "常见错解", l.trap),
        )
    var section by rememberSaveable { mutableStateOf(oldVisit?.section ?: "concept") }
    val block = blocks.find { it.first == section } ?: blocks.first()
    var text by
        remember(section, id, c.version, block.third) {
            mutableStateOf(TextFieldValue(courseNotation(c.id, block.third)))
        }
    val selected =
        if (text.selection.collapsed) ""
        else block.third.substring(text.selection.min, text.selection.max).trim().take(5000)
    val excerpt = selected.ifBlank { block.third }
    val origin = listOf(name, edition, c.version, block.second).joinToString(" / ")
    var question by rememberSaveable { mutableStateOf(l.question) }
    var asking by rememberSaveable { mutableStateOf(false) }
    var askingNow by remember { mutableStateOf(false) }
    val seen =
        w.sheets
            .filter { it.course == c.id && it.version == c.version }
            .flatMap { it.results }
            .filter { it.lesson == id }
            .map { it.key }
            .toSet()
    val steps = l.steps.mapIndexed { j, _ -> bank.getValue("s:" + id + ":" + j) }
    val next = steps.firstOrNull { it.key !in seen }
    val draft =
        w.drafts
            .filter {
                it.course == c.id &&
                    it.version == c.version &&
                    it.items.any { a -> bank[a.key]?.lesson == id }
            }
            .maxByOrNull { it.at }

    LaunchedEffect(section, id) {
        vm.job {
            workbook { b ->
                val old =
                    b.visits
                        .filter { related(it.course, it.version, it.lesson) }
                        .maxByOrNull { it.at }
                val row =
                    CourseVisit(
                        old?.id ?: uid(),
                        now(),
                        c.id,
                        c.version,
                        id,
                        section,
                        old?.opened.orEmpty() + (block.first to block.third),
                    )
                val drafts =
                    b.drafts.map { d ->
                        if (d.course != c.id || d.version != c.version) d
                        else
                            d.copy(
                                items =
                                    d.items.map {
                                        if (bank[it.key]?.lesson == id) it.copy(help = true) else it
                                    },
                            )
                    }
                b.copy(visits = b.visits.withNewest(row), drafts = drafts)
            }
        }
    }

    fun save(value: String, marked: Boolean) {
        note = value
        star = marked
        val row = LessonMemo(memoId, now(), c.id, c.version, id, value, marked)
        vm.job { workbook { b -> b.copy(notes = b.notes.withNewest(row)) } }
    }
    fun practice(item: CourseItem, form: String) {
        vm.launchCourse(c, listOf(item), l.title + " · " + item.name, form, help = item.key in seen)
    }
    FlowPage(
        vm,
        id + "  " + l.title,
        actions = {
            Link("目录") { vm.go(Place.SEMESTER, c.id, "@" + ch.id) }
        },
        footer = {
            Foot {
                if (draft != null)
                    Action("继续作答", Modifier.weight(1f)) { vm.go(Place.SITTING, draft.id) }
                else if (next != null)
                    Action(next.name, Modifier.weight(1f)) { practice(next, "step") }
                else
                    Action("随堂训练", Modifier.weight(1f)) {
                        practice(bank.getValue("t:" + id), "training")
                    }
                LightAction("换情境", Modifier.weight(.83f)) {
                    practice(bank.getValue("v:" + id), "transfer")
                }
            }
        },
    ) {
        Caption(c.title + "    /    " + ch.title + if (l.elective) "    ·    选学" else "")
        if (l.electivePart.isNotBlank()) Caption("节内选读 · " + l.electivePart)
        CourseLine(c.id, l.question, 22, asHeading = true)
        if (l.prereq.isNotEmpty()) {
            CourseChips {
                Caption("先修")
                l.prereq.forEach { p ->
                    val prior = lessons.find { it.id == p }
                    if (prior != null)
                        Link(p + " " + prior.title) { vm.go(Place.SEMESTER, c.id, p) }
                    else Caption(p)
                }
            }
        }
        if (draft != null) Caption("已记下回看讲义。对应题目会保留求助标记。", color = Ochre)
        CourseChips {
            blocks.forEach { part ->
                Choose(part.second, section == part.first) { section = part.first }
            }
        }
        Panel(bg = if (section == "trap") Sand else PaperWhite, pad = 18) {
            Label(block.second, 14, if (section == "trap") Ochre else Pine)
            BasicTextField(
                value = text,
                onValueChange = { if (it.text == block.third) text = it },
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = TextStyle(color = Ink, fontSize = 17.sp, lineHeight = 29.sp),
            )
            Caption(if (selected.isBlank()) "长按文字可只选一句提问或对读" else "已选 " + selected.length + " 字")
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LightAction(if (selected.isBlank()) "问这一段" else "问选中原句", Modifier.weight(1f)) {
                    asking = !asking
                }
                val following = blocks.getOrNull(blocks.indexOf(block) + 1)
                if (following != null)
                    Link(following.second + " →") {
                        asking = false
                        section = following.first
                    }
            }
            if (asking) {
                Body(excerpt, 14, Sub)
                Field(question, { question = it }, "哪里没想明白", lines = 2, max = 2000)
                Caption("先保存这一段到资料。本机辅导可离线用，调用云端前另行预览。")
                Action(
                    "从原句开始辅导",
                    Modifier.fillMaxWidth(),
                    enabled = !askingNow && question.isNotBlank(),
                ) {
                    val item =
                        Entry(
                            question = question.trim(),
                            source = excerpt,
                            course = c.title,
                            anchor = Anchor(fileLabel = origin.take(2000)),
                        )
                    val at = vm.route
                    askingNow = true
                    vm.job {
                        try {
                            val prior =
                                this.shelf.value.real.find {
                                    !it.protected &&
                                        !it.hidden &&
                                        !it.waitingForCheck &&
                                        it.course == c.title &&
                                        it.source == item.source &&
                                        it.question == item.question &&
                                        it.anchor.fileLabel == item.anchor.fileLabel
                                }
                            if (prior == null) insert(item)
                            if (vm.route == at) vm.go(Place.GUIDE, prior?.id ?: item.id)
                        } finally {
                            askingNow = false
                        }
                    }
                }
            }
            TextActions(
                vm,
                shelf,
                name,
                block.third,
                origin,
                "course:${c.id}~$id",
                text.selection.min,
                text.selection.max,
            )
        }
        if (steps.isNotEmpty()) {
            Section("跟着推演")
            steps.forEach { item ->
                LineItem(
                    item.name,
                    Icons.Outlined.Calculate,
                    (if (item.key in seen) "已尝试 · " else "") + item.task.question,
                ) {
                    practice(item, "step")
                }
            }
        }
        if (c.id == "drawing" && l.tasks.isNotEmpty()) DrawingStudio(vm, w, c, l)
        if (l.tasks.isNotEmpty()) {
            Section("专项练习")
            l.tasks.forEachIndexed { j, t ->
                val item = bank.getValue("l:" + id + ":" + j)
                LineItem("训练 " + (j + 1), Icons.Outlined.EditNote, t.question) {
                    practice(item, "other")
                }
            }
        }
        Panel(gap = 8) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("页边笔记", modifier = Modifier.weight(1f))
                Link(if (star) "已收藏" else "收藏本节") { save(note, !star) }
            }
            Field(note, { save(it, star) }, "写下条件或还没想明白的地方", lines = 3, max = 12000)
            Caption(
                if (memo?.body.orEmpty() == note && (memo?.star == true) == star) "记录保存在本机"
                else "等待保存",
            )
        }
        Caption(edition + " · " + c.version + " · 自编讲义，未经教师审定")
        var evidence by rememberSaveable(id) { mutableStateOf(false) }
        Link(if (evidence) "收起依据" else "本节依据") { evidence = !evidence }
        if (evidence) {
            val refs = l.sources.ifEmpty { c.books.filter { it.id == ch.book }.map { it.source } }
            if (l.sources.isEmpty()) Caption("依据本章指定版本的教学范围编写，未单列原书页码。")
            c.sources.filter { it.id in refs }.forEach { ReferenceLink(vm, it) }
        }
        ReportLesson(vm, w, c, id)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            if (i > 0)
                Link("← " + lessons[i - 1].id + " 上一节") {
                    vm.replace(Place.SEMESTER, c.id, lessons[i - 1].id)
                }
            if (i < lessons.lastIndex)
                Link("下一节 " + lessons[i + 1].id + " →") {
                    vm.replace(Place.SEMESTER, c.id, lessons[i + 1].id)
                }
        }
    }
}

@Composable
private fun ReportLesson(vm: StudyModel, w: Workbook, c: Syllabus, id: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    var issue by rememberSaveable { mutableStateOf("") }
    val total =
        w.issues.count {
            it.course == c.id && it.version == c.version && it.lesson == id && !it.closed
        }
    Link(if (total == 0) "记录这节的疑点" else "本节有 " + total + " 个待核实的疑点") { open = !open }
    if (open)
        Panel {
            Field(issue, { issue = it }, "哪一步有疑问", lines = 3, max = 12000)
            Caption("保留章节与版本。只存本机，未发送给他人。")
            Action("记入待核实", enabled = issue.isNotBlank()) {
                val row =
                    CourseIssue(
                        course = c.id,
                        version = c.version,
                        lesson = id,
                        note = issue.trim(),
                    )
                vm.job {
                    workbook { it.copy(issues = it.issues.withNewest(row)) }
                    issue = ""
                    open = false
                    vm.notice("已记入学习记录")
                }
            }
        }
}
