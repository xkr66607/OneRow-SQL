package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.*
import cn.shiwen.core.*

/** A task keeps the original entry as its owner. Changing a tool never clones its material. */
internal fun StudyModel.enterTask(e: Entry) {
    val before = route.nonce
    val s = store.shelf.value
    if (!s.desk.page(e).matches(e)) {
        go(Place.STUDY_TASK, e.id)
        return
    }
    job {
        study { tasks -> tasks.edit(e) { it } }
        if (route.nonce == before) {
            val index = stack.indexOfLast { it.place == Place.STUDY_TASK && it.id == e.id }
            if (index < 0) go(Place.STUDY_TASK, e.id)
            else repeat(stack.lastIndex - index) { back() }
        }
    }
}

internal fun StudyModel.openStudyGuide(e: Entry, guide: Guidance, attach: Boolean, assisted: String? = null) {
    val before = route.nonce
    job {
        if (assisted != null) study { tasks ->
            tasks.edit(e) { page ->
                val piece = page.draft(assisted) ?: page.blank(assisted)
                page.write(piece.copy(help = true, at = now()))
            }
        }
        if (attach) edit(e.id) { guide.attach(it) }
        if (route.nonce == before) {
            // Switching teachers replaces the question panel, just like dismissing the web dialog.
            if (route.place == Place.TALK && route.opt == "study") replace(Place.GUIDE, e.id, guide.id)
            else go(Place.GUIDE, e.id, guide.id)
        }
    }
}

internal fun StudyModel.advice(tasks: StudyTasks, e: Entry, p: StudyPage): StudyAdvice? {
    val linked = tasks.neighbors(e.id).any { (edge, _) -> edge.from == e.id && edge.kind == "prior" }
    return studyPolicy.plan(e, p, linked, today.date().toString())
}

@Composable
internal fun StudyReturn(vm: StudyModel, s: Shelf, r: Route) {
    if (s.desk.pages.isEmpty()) return
    val owner = when (r.place) {
        Place.ME, Place.LABS -> s.desk.pages.first().id
        Place.GUIDE, Place.TALK -> r.id
        Place.PROJECT -> s.projects.find { it.id == r.id }?.origin?.lookup(s)?.id
        Place.LAB -> s.labs.find { it.id == r.id }?.experiment?.parent?.id
        else -> null
    } ?: return
    val e = remember(s, owner) { StudyTasks(s).entry(owner) } ?: return
    if (s.desk.pages.none { it.matches(e) }) return
    // Native back respects any unsaved changes in an active tool.
    val direct = vm.stack.dropLast(1).lastOrNull()?.let { it.place == Place.STUDY_TASK && it.id == e.id } == true
    if (!direct && r.place !in listOf(Place.ME, Place.LABS)) return
    Row(Modifier.fillMaxWidth().background(Bud).padding(horizontal = Sides),
        verticalAlignment = Alignment.CenterVertically) {
        Link("回到学习任务") { vm.enterTask(e) }
        Spacer(Modifier.width(12.dp))
        Body(e.question, 13, Sub, Modifier.weight(1f), lines = 1)
    }
}

@Composable
internal fun StudyChoices(names: Map<String, String>, value: String, choose: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val large = androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
        if (large || maxWidth < (names.size * 78).dp) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                names.forEach { (k, s) -> Choose(s, value == k, Modifier.fillMaxWidth()) { choose(k) } }
            }
        } else Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            names.forEach { (k, s) -> Choose(s, value == k, Modifier.weight(1f)) { choose(k) } }
        }
    }
}

@Composable
internal fun CreateStudy(vm: StudyModel) {
    var goal by rememberSaveable { mutableStateOf("study") }
    var title by rememberSaveable { mutableStateOf("") }
    var source by rememberSaveable { mutableStateOf("") }
    var course by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var discard by remember { mutableStateOf(false) }
    fun leave() {
        if (title.isBlank() && source.isBlank() && course.isBlank()) vm.back()
        else discard = true
    }
    androidx.activity.compose.BackHandler { leave() }
    FlowPage(vm, "新建学习任务", onBack = { leave() }) {
        StudyChoices(studyTracks, goal) { goal = it }
        Field(title, { title = it }, "这次想完成什么？", when (goal) {
            "research" -> "例如，查证两份报道是否同源"
            "skill" -> "例如，练好一段英文演讲"
            else -> "例如，弄懂导数的几何意义"
        }, lines = 2, max = 240)
        Field(source, { source = it }, "原文或材料（可选）", "讲义、操作要求或待核实的说法", 4, 16000)
        Field(course, { course = it }, "所属课程（可选）", max = 48)
        Caption("目标和材料存入当前资料库。学法草稿、关系和反思仅保存在本设备，创建不会调用模型。")
        Action("开始学习", Modifier.fillMaxWidth(), enabled = title.isNotBlank() && !saving) {
            if (!saving) {
                val ref = Entry(question = title.trim(), source = source.trim(), course = course.trim().ifBlank { "我的学习" })
                val nonce = vm.route.nonce
                saving = true
                vm.job {
                    try {
                        startStudy(ref, goal)
                        if (vm.route.nonce == nonce) vm.replace(Place.STUDY_TASK, ref.id)
                    } finally { saving = false }
                }
            }
        }
    }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Head("放弃这次输入？", 20) },
        text = { Body("还没有创建任务，离开后输入的内容不会保留。") },
        confirmButton = { Link("放弃输入", color = Red) { vm.back() } },
        dismissButton = { Link("继续编辑") { discard = false } },
    )
}

@Composable
internal fun StudyOptions(vm: StudyModel, tasks: StudyTasks, e: Entry, p: StudyPage, dismiss: () -> Unit) {
    var goal by rememberSaveable { mutableStateOf(p.goal) }
    var budget by rememberSaveable { mutableIntStateOf(p.budget) }
    val day = vm.today.date().toString()
    val next = p.copy(goal = goal, budget = budget)
    val suggested = vm.advice(tasks, e, next.copy(chosen = "", skip = "", paused = false))
    fun choose(method: String = "", paused: Boolean = p.paused, skip: String = "") {
        vm.job {
            study { tasks -> tasks.edit(e) {
                it.copy(goal = goal, budget = budget, chosen = method, paused = paused, skip = skip)
            } }
            dismiss()
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        containerColor = PaperWhite,
        title = { Head("调整这一步", 22) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StudyChoices(studyTracks, goal) { goal = it }
                StudyChoices(mapOf("3" to "3 分钟", "10" to "10 分钟", "25" to "25 分钟"), budget.toString()) { budget = it.toInt() }
                if (suggested != null) Panel(bg = Bud, pad = 13) {
                    Caption("根据目标和记录在本机推荐")
                    Label(suggested.label + " · " + suggested.minutes + " 分钟")
                    Body(suggested.reason, 14)
                    Action("采用建议") { choose(paused = false) }
                }
                Label("也可以自己选")
                vm.studyPolicy.actions.forEach { action ->
                    val draft = next.draft(action.id)
                    LineItem(action.name, Icons.Outlined.Explore,
                        if (draft != null) "有草稿" else "约 " + minOf(action.minutes, budget) + " 分钟") { choose(action.id) }
                }
                if (!p.paused)
                    LightAction(if (p.skip == day) "恢复今天的建议" else "今天跳过") {
                        choose(skip = if (p.skip == day) "" else day)
                    }
                Link(if (p.paused) "开启本任务推荐" else "关闭本任务推荐") { choose(paused = !p.paused) }
                Caption("换法会保留原文和每一步的草稿。跳过不会改变学习评价。")
            }
        },
        confirmButton = { Link("返回", onClick = dismiss) },
    )
}
