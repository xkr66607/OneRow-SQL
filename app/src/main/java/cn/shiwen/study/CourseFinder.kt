package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun StudyPages(vm: StudyModel, shelf: Shelf, r: Route) {
    val w = shelf.workbook
    when (r.place) {
        Place.COURSES -> if (r.id == "shorts") BooksPage(vm, shelf) else CourseFinder(vm, w, r)
        Place.WORKBOOK -> WorkbookPage(vm, w, r.id)
        Place.MARKED -> MarkedPage(vm, w, r.id)
        else -> {
            val draft = w.drafts.find { it.id == r.id && r.place == Place.SITTING }
            if (r.place == Place.SITTING && draft == null) {
                if (w.sheets.any { it.id == r.id }) MarkedPage(vm, w, r.id)
                else FailurePane("没有找到草稿", "可以查看这门课已提交的答卷。", "我的答卷") { vm.replace(Place.WORKBOOK) }
                return
            }
            val info = vm.semesters.find { it.id == (draft?.course ?: r.id) }
            if (info == null) {
                FailurePane("此课程暂时无法打开", "旧笔记和答卷还在学习记录里。", "我的答卷") { vm.replace(Place.WORKBOOK) }
                return
            }
            val context = LocalContext.current.applicationContext
            var failed by remember(info) { mutableStateOf(false) }
            val c by
                produceState<Syllabus?>(null, info) {
                    try {
                        value =
                            withContext(Dispatchers.IO) {
                                context.assets.open("curriculum/" + info.id + ".json").use {
                                    info.read(it.readBytes())
                                }
                            }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    }
                }
            val course = c
            when {
                failed -> FailurePane("课程内容与目录不一致", "请更新安装包。笔记、草稿和历史答卷仍然保留。", "返回") { vm.back() }
                course == null ->
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        CircularProgressIndicator(color = Pine)
                    }
                draft != null -> SittingPage(vm, w, course, draft)
                r.place == Place.ASSESS -> AssessmentPage(vm, w, course)
                r.place == Place.TRIAL -> TrialPage(vm, w, course, r.opt)
                r.opt.isBlank() || r.opt.startsWith("@") ->
                    SemesterPage(vm, w, info, course, r.opt.removePrefix("@"))
                else -> SemesterLesson(vm, shelf, course, r.opt)
            }
        }
    }
}

@Composable
fun CourseChips(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

// Course covers use the same original marks as the web shelf.
@Composable
private fun Spine(c: CourseInfo, art: org.json.JSONObject?) {
    val (base, mark, icon) = remember(c.id, art) {
        Triple(
            Color(android.graphics.Color.parseColor(art?.optString("ink") ?: "#125746")),
            art?.optString("sign") ?: c.title.take(1),
            art?.let {
                androidx.compose.ui.graphics.vector.PathParser()
                    .parsePathString(it.getString("path"))
                    .toPath()
            },
        )
    }
    Box(
        Modifier.size(56.dp, 74.dp)
            .clip(RoundedCornerShape(3.dp, 7.dp, 7.dp, 3.dp))
            .background(base),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width
            val accent = Color(0xFFFFF1C9)
            drawLine(
                accent.copy(alpha = .32f),
                androidx.compose.ui.geometry.Offset(u * .11f, 0f),
                androidx.compose.ui.geometry.Offset(u * .11f, size.height),
                1.dp.toPx(),
            )
            val f = u * .82f / 114f
            if (icon != null) withTransform({
                translate(u * .14f, size.height - 85f * f)
                scale(f, f, androidx.compose.ui.geometry.Offset.Zero)
            }) {
                drawPath(icon, accent, style = androidx.compose.ui.graphics.drawscope.Stroke(
                    3.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        Head(mark, 20, Modifier.align(Alignment.TopStart).padding(start = 13.dp, top = 7.dp),
            Color(0xFFFFFEF5))
    }
}

@Composable
private fun CourseFinder(vm: StudyModel, w: Workbook, r: Route) {
    val assets = LocalContext.current.assets
    val marks = remember(assets) {
        runCatching {
            assets.open("subject-marks.json").bufferedReader().use { org.json.JSONObject(it.readText()) }
        }.getOrNull()
    }
    val catalog = vm.semesters
    var query by rememberSaveable { mutableStateOf("") }
    var area by rememberSaveable { mutableStateOf("全部") }
    var tab by rememberSaveable {
        mutableIntStateOf(if (r.id == "exams") 2 else if (r.id == "joined") 1 else 0)
    }
    val groups = remember(catalog) { catalog.map { it.group }.distinct() }
    val hits = remember(w, query) { catalog.coursesMatching(w, query) }
    val list = catalog.filter {
        (area == "全部" || area == it.group) && (tab != 1 || w.joinFor(it.id)?.active == true)
    }
    val state = rememberLazyListState()
    LaunchedEffect(area, tab, query) {
        if (area != "全部" || query.isNotBlank() || tab != 0) state.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Sides, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Head("找课", 26, Modifier.weight(1f))
            Link("短课") { vm.go(Place.COURSES, "shorts") }
            Link("学习记录") { vm.go(Place.WORKBOOK) }
        }
        Column(
            Modifier.padding(horizontal = Sides),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Field(query, { query = it }, "搜课程、教材、章节或笔记", "试试 高数幂级数、线代期末", max = 160)
            if (query.isBlank()) {
                CourseChips {
                    listOf("公共课程", "我在学", "考试与作业").forEachIndexed { i, title ->
                        Choose(title, tab == i) { tab = i }
                    }
                }
                CourseChips {
                    (listOf("全部") + groups).forEach { g -> Choose(g, area == g) { area = g } }
                }
            } else
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Caption("找到 " + hits.size + " 项", Modifier.weight(1f))
                    Link("清空") { query = "" }
                }
        }
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            state = state,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = Sides, end = Sides, top = 10.dp, bottom = 28.dp),
        ) {
            if (query.isNotBlank()) {
                if (vm.catalog.isScope(query)) item { key(query) { NoticeLookup(vm,w) } }
                if (hits.isEmpty())
                    item { Notice("试试课程简称、章节号或 ISBN，也可以在资料里查找自己的原文。", "没找到匹配的内容", Sand) }
                items(hits) { h ->
                    LineItem(h.label, Icons.Outlined.Search, h.detail) {
                        when {
                            h.sheet.isNotBlank() -> vm.go(Place.MARKED, h.sheet)
                            h.exam -> vm.go(Place.ASSESS, h.course)
                            else -> vm.go(Place.SEMESTER, h.course, h.target)
                        }
                    }
                }
            } else {
                item {
                    Caption(
                        when (tab) {
                            1 -> "只显示加入学习的课程。移出后仍保留笔记和答卷。"
                            2 -> "原创模拟卷与实践任务 · 已练题单列 · 先看范围再作答"
                            else -> "收录 " + catalog.size + " 门 · 原创讲义与练习 · 未经教师审定"
                        },
                    )
                }
                if (list.isEmpty()) item { Notice("在公共课程中打开一门课，选择「加入学习」。", "当前范围没有课程") }
                itemsIndexed(list, key = { _, c -> c.id }) { _, c ->
                    val read = w.readCount(c)
                    val at =
                        w.visits
                            .filter { it.course == c.id && it.version == c.version }
                            .maxByOrNull { it.at }
                    Panel(
                        pad = 14,
                        gap = 8,
                        onClick = { vm.go(if (tab == 2) Place.ASSESS else Place.SEMESTER, c.id) },
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Spine(c, marks?.optJSONObject(c.id))
                            Column(
                                Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Label(c.title, 17)
                                if (tab == 2) {
                                    Caption(
                                        c.exams.size.toString() + " 份考核 · " + c.examItems + " 题",
                                    )
                                    Body(c.exams.first().title, 13, Sub, lines = 2)
                                } else {
                                    Caption(
                                        c.chapters.size.toString() +
                                            " 章 · " +
                                            c.size +
                                            " 节 · " +
                                            c.training +
                                            " 道训练",
                                    )
                                    Body(
                                        c.editions.map { it.edition }.distinct().joinToString(" / ").take(85),
                                        13,
                                        Sub,
                                        lines = 2,
                                    )
                                }
                            }
                            Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), Pine)
                        }
                        if (tab != 2 && at != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Caption("读过 " + read + " / " + c.size + " 节", Modifier.weight(1f))
                                Link("接着读 " + at.lesson) { vm.go(Place.SEMESTER, c.id, at.lesson) }
                            }
                        }
                    }
                }
                item {
                    LineItem("互动短课与原有练习", Icons.Outlined.AutoStories, "短课记录单独保留") {
                        vm.go(Place.COURSES, "shorts")
                    }
                }
            }
        }
    }
}

fun StudyModel.launchCourse(
    course: Syllabus,
    items: List<CourseItem>,
    name: String,
    form: String,
    minutes: Int = 0,
    help: Boolean = false,
    replace: Boolean = false,
) {
    val before = route.nonce
    job {
        val x = course.beginCourse(items, name, form, minutes, help)
        var target = x.id
        workbook { w ->
            val draft =
                w.drafts
                    .filter {
                        it.course == x.course &&
                            it.version == x.version &&
                            sameClassForm(it.form, x.form) &&
                            it.items.map { a -> a.key } == x.items.map { a -> a.key }
                    }
                    .maxByOrNull { it.at }
            if (draft != null) {
                target = draft.id
                if (help) w.saveDraft(draft.copy(items = draft.items.map { it.helpedBy("repeat") }))
                else w
            } else w.saveDraft(x)
        }
        if (route.nonce == before) {
            if (replace) this@launchCourse.replace(Place.SITTING, target)
            else go(Place.SITTING, target)
        }
    }
}
