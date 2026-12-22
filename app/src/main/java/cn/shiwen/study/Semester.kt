package cn.shiwen.study

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.unit.*
import androidx.core.net.toUri
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
internal fun ReferenceLink(vm: StudyModel, s: SyllabusSource) {
    val context = LocalContext.current
    Link(s.title) {
        runCatching {
            require(s.url.startsWith("https://"))
            context.startActivity(Intent(Intent.ACTION_VIEW, s.url.toUri()))
        }
            .onFailure { vm.notice("无法打开外部页面，请检查浏览器与网络。") }
    }
    Body(s.proof, 14)
    Caption(s.access.ifBlank { "链接待核实" } + " · " + s.rights)
}

@Composable
private fun PublishedSources(vm: StudyModel, c: Syllabus) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null)
                scope.launch {
                    val ok =
                        withContext(Dispatchers.IO) {
                            runCatching {
                                requireNotNull(context.contentResolver.openOutputStream(uri))
                                    .bufferedWriter()
                                    .use { out ->
                                        out.appendLine(
                                            c.title + " · " + c.version + " · 拾问自编 · 未经教师审定",
                                        )
                                        out.appendLine(c.scope)
                                        for (ch in c.chapters) {
                                            out.appendLine("\n" + ch.id + "  " + ch.title)
                                            out.appendLine(ch.summary)
                                            ch.lessons.forEach { l ->
                                                out.appendLine(
                                                    "\n" +
                                                        l.id +
                                                        "  " +
                                                        l.title +
                                                        if (l.elective) "（选学）"
                                                        else if (l.electivePart.isNotBlank())
                                                            "（选读 · " + l.electivePart + "）"
                                                        else "",
                                                )
                                                out.appendLine(l.concept)
                                                out.appendLine(l.conditions)
                                            }
                                        }
                                        c.sources.forEach { s ->
                                            out.appendLine(
                                                "\n" +
                                                    s.title +
                                                    " " +
                                                    s.url +
                                                    "\n" +
                                                    s.proof +
                                                    " · " +
                                                    s.rights +
                                                    " · " +
                                                    s.access.ifBlank { "链接待核实" },
                                            )
                                        }
                                    }
                            }
                                .isSuccess
                        }
                    vm.notice(if (ok) "已导出自编章节速查" else "未能写入，请换一个位置重试。")
                }
        }
    Panel {
        Label("版本与出处")
        Body(c.scope, 14)
        if (c.prerequisite.isNotBlank()) Body("先备知识  " + c.prerequisite, 14)
        if (c.objectives.isNotBlank()) Body("学习目标  " + c.objectives, 14)
        for (b in c.books) {
            Separation()
            Label(b.title + " · " + b.edition, 15)
            Body(b.authors + " / " + b.publisher, 14)
            if (b.isbn.isNotBlank()) Caption("ISBN " + b.isbn)
        }
        Caption("核对记录反映当次可取得的资料。题录只说明找到发布记录，第三方网页可能需要登录。点击链接才会前往原站。")
        for (s in c.sources) {
            Separation()
            ReferenceLink(vm, s)
        }
        LightAction("导出自编章节速查", Modifier.fillMaxWidth()) {
            save.launch("拾问-" + c.title + "-速查.txt")
        }
    }
}

@Composable
fun SemesterPage(vm: StudyModel, w: Workbook, info: CourseInfo, c: Syllabus, start: String) {
    val join = w.joinFor(c.id)
    val isMember = join?.active == true
    val viewed = w.visits.filter { it.course == c.id && it.version == c.version }
    val last = viewed.maxByOrNull { it.at }
    val list = remember(c) { c.lessons }
    val read = w.readCount(info)
    val tried =
        w.sheets
            .filter { it.course == c.id && it.version == c.version }
            .flatMap { it.results }
            .filter { it.status != "skip" }
            .map { it.lesson }
            .toSet()
    val bank = remember(c) { c.bank() }
    var edit by rememberSaveable { mutableStateOf(false) }
    var sources by rememberSaveable { mutableStateOf(false) }
    val plan = remember(c, join) { c.classPlan(join) }
    var internalOnly by rememberSaveable(join?.id, join?.at) { mutableStateOf(false) }
    var courseRows by rememberSaveable(join?.id, join?.at) { mutableStateOf(false) }
    val limited = internalOnly && plan.ready
    val available =
        if (limited)
            c.chapters
                .filter { it.id in plan.chapters }
                .map { ch -> ch.copy(lessons = ch.lessons.filter { it.id in plan.sections }) }
        else c.chapters
    var current by rememberSaveable {
        mutableStateOf(
            start.ifBlank {
                c.chapters.firstOrNull { ch -> ch.lessons.any { it.id == last?.lesson } }?.id
                    ?: c.chapters.first().id
            },
        )
    }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    LaunchedEffect(start) {
        if (start.isNotBlank()) {
            val index = available.indexOfFirst { it.id == start }
            if (index >= 0) state.scrollToItem(index + 1)
        }
    }
    if (edit) StudyScope(vm, info, w) { edit = false }
    Column(Modifier.fillMaxSize()) {
        Header(vm, c.title) { Link("答卷") { vm.go(Place.WORKBOOK, c.id) } }
        LazyColumn(
            state = state,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 4.dp, bottom = 36.dp),
        ) {
            item(key = "front") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Panel(bg = Night, gap = 10, pad = 19) {
                        Label(c.group + "   /   " + c.version, 13, Lime)
                        Head(c.title, 25, color = PaperWhite)
                        Body(
                            c.books.first().authors + " · " + c.books.first().edition,
                            14,
                            PaperWhite,
                        )
                        Body(
                            "通用目录 " +
                                c.chapters.size +
                                " 章 " +
                                info.size +
                                " 节  ·  其中 " +
                                info.elective +
                                " 节选学",
                            14,
                            PaperWhite,
                        )
                        LinearProgressIndicator(
                            progress = { read.toFloat() / info.size },
                            modifier = Modifier.fillMaxWidth(),
                            color = Lime,
                            trackColor = PaperWhite.copy(alpha = .24f),
                        )
                        Body(
                            "已读 " + read + " / " + info.size + " 节　练过 " + tried.size + " 节",
                            14,
                            PaperWhite,
                        )
                        Action(
                            if (last == null) "从第一节开始" else "接着读 " + last.lesson,
                            Modifier.fillMaxWidth(),
                            tint = Lime,
                            fg = Night,
                        ) {
                            vm.go(Place.SEMESTER, c.id, last?.lesson ?: list.first().id)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LightAction(if (isMember) "移出在学" else "加入学习", Modifier.weight(1f)) {
                            vm.job {
                                workbook { b ->
                                    val old =
                                        b.joinFor(c.id) ?: CourseJoin(course = c.id, active = false)
                                    b.copy(
                                        joins =
                                            b.joins.withNewest(
                                                old.copy(at = now(), active = !old.active),
                                            ),
                                    )
                                }
                            }
                        }
                        Action("考试与作业", Modifier.weight(1f)) { vm.go(Place.ASSESS, c.id) }
                    }
                    w.drafts
                        .filter {
                            it.course == c.id &&
                                (!it.form.startsWith("class:") || it.form == "class:" + join?.id)
                        }
                        .take(3)
                        .forEach { d ->
                            LineItem(
                                "继续未交卷 · " + d.name,
                                Icons.Outlined.EditNote,
                                "第 " + (d.index + 1) + " 题",
                            ) {
                                vm.go(Place.SITTING, d.id)
                            }
                        }
                    CourseUpdates(vm, w, c)
                    Panel(gap = 5, pad = 14) {
                        Caption("原创讲解与训练 · 未经教师审定")
                        Body(c.scope, 14)
                        Link(if (sources) "收起来源" else "教材版本、公开依据与使用范围") { sources = !sources }
                        Separation()
                        LineItem(
                            join?.classTitle() ?: "我的班级范围",
                            Icons.Outlined.School,
                            plan.label,
                        ) {
                            edit = true
                        }
                        if (join != null && join.active) ClassEvidence(vm, join, info)
                        if (join != null && plan.active) {
                            if (plan.ready) {
                                val viewedIds = viewed.map { it.lesson }.toSet()
                                Toggle(
                                    "只看我的范围",
                                    limited,
                                    "范围内已读 " +
                                        plan.sections.count { it in viewedIds } +
                                        " / " +
                                        plan.sections.size +
                                        " 节",
                                ) {
                                    internalOnly = it
                                    if (it && current !in plan.chapters)
                                        current = plan.chapters.first()
                                }
                                val links = plan.meetings.filter { it.sections.isNotEmpty() }
                                if (links.isNotEmpty())
                                    Link(
                                        if (courseRows) "收起课次" else "按课次打开 · " + links.size + " 次",
                                    ) {
                                        courseRows = !courseRows
                                    }
                                if (courseRows)
                                    links.forEach { m ->
                                        Label(m.name)
                                        m.sections.forEach { id ->
                                            Link(id + "  " + list.first { it.id == id }.title) {
                                                vm.go(Place.SEMESTER, c.id, id)
                                            }
                                        }
                                    }
                            }
                            if (join.edition.isNotBlank()) Caption("班级用书 · " + join.edition)
                            if (plan.missing.isNotEmpty())
                                Caption("未匹配 · " + plan.missing.take(8).joinToString("、"))
                            if (join.source.isNotBlank()) Caption(join.source)
                            if (join.notice.isNotBlank() && courseRows) Body(join.notice, 14)
                        }
                    }
                    if (sources) PublishedSources(vm, c)
                    Section("章节目录")
                    CourseChips {
                        available.forEachIndexed { i, ch ->
                            Choose("第 " + ch.id + " 章", current == ch.id) {
                                current = ch.id
                                scope.launch { state.scrollToItem(i + 1) }
                            }
                        }
                    }
                }
            }
            itemsIndexed(available, key = { _, ch -> "ch-" + ch.id }) { index, ch ->
                val expanded = current == ch.id
                val still = LocalComfort.current.still
                Panel(gap = 7, pad = 14) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clickable {
                                current = if (expanded) "" else ch.id
                                if (!expanded)
                                    scope.launch {
                                        if (still) state.scrollToItem(index + 1)
                                        else state.animateScrollToItem(index + 1)
                                    }
                            }
                            .padding(vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Caption(
                                (c.books.find { it.id == ch.book }?.title ?: "") +
                                    " · " +
                                    ch.lessons.size +
                                    " 节",
                            )
                            Label(ch.id + "   " + ch.title, 17)
                        }
                        Icon(
                            if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            if (expanded) "收起" else "展开",
                            tint = Pine,
                        )
                    }
                    if (expanded) {
                        Body(ch.summary, 14, Sub)
                        ch.lessons.forEach { l ->
                            Separation()
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { vm.go(Place.SEMESTER, c.id, l.id) }
                                    .padding(vertical = 13.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Label(l.id, 14, Pine)
                                Body(
                                    l.title +
                                        if (l.elective) " · 选学"
                                        else if (l.electivePart.isNotBlank()) " · 含选读" else "",
                                    15,
                                    modifier = Modifier.weight(1f),
                                )
                                Caption(
                                    when {
                                        l.id in tried -> "练过"
                                        viewed.any { it.lesson == l.id } -> "已读"
                                        else -> "阅读"
                                    },
                                    color = Pine,
                                )
                            }
                        }
                        if (
                            !limited ||
                                ch.lessons.size == c.chapters.first { it.id == ch.id }.lessons.size
                        )
                            LightAction("章末综合", Modifier.fillMaxWidth()) {
                                vm.launchCourse(
                                    c,
                                    listOf(bank.getValue("c:" + ch.id)) +
                                        ch.tasks.mapIndexed { i, _ ->
                                            bank.getValue("b:" + ch.id + ":" + i)
                                        },
                                    ch.title + " · 综合",
                                    "chapter",
                                )
                            }
                    }
                }
            }
        }
    }
}
