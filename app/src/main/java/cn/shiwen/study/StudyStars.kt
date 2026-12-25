package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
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

private fun StudyEdge.describe(owner: String) = when {
    owner == from -> studyRelations.getValue(kind)
    kind == "prior" -> "后续学习"
    kind == "citation" -> "被引用"
    kind == "example" -> "应用来源"
    else -> "对照"
}

@Composable
private fun StudyRoot(e: Entry, open: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Mini).background(Pine)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = open)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.StarBorder, null, Modifier.size(23.dp), Lime)
        Label(e.question, 17, PaperWhite, Modifier.weight(1f), lines = 3)
    }
}

@Composable
private fun StarBranch(vm: StudyModel, e: Entry, edge: StudyEdge, other: Entry, remove: (() -> Unit)? = null) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(30.dp).height(60.dp)) {
            Spacer(Modifier.align(Alignment.Center).fillMaxHeight().width(1.dp).background(Pine.copy(alpha = .5f)))
            Spacer(Modifier.align(Alignment.CenterEnd).height(1.dp).width(15.dp).background(Pine.copy(alpha = .5f)))
            Spacer(Modifier.align(Alignment.Center).size(7.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Pine))
        }
        Column(
            Modifier.weight(1f).clip(Mini).clickable(role = androidx.compose.ui.semantics.Role.Button) {
                vm.go(Place.STARS, other.id)
            }.padding(horizontal = 10.dp, vertical = 7.dp),
        ) {
            Caption(edge.describe(e.id) + " · " + other.course, color = Pine)
            Label(other.question, 15, lines = 2)
        }
        if (remove != null) Link("移除", onClick = remove)
    }
}

@Composable
internal fun LocalStars(vm: StudyModel, tasks: StudyTasks, e: Entry) {
    val links = tasks.neighbors(e.id)
    Column {
        Section("局部星图", "查看星图") { vm.go(Place.STARS, e.id) }
        StudyRoot(e) { vm.go(Place.STARS, e.id) }
        links.take(3).forEach { (edge, other) -> StarBranch(vm, e, edge, other) }
        if (links.isEmpty()) Link("关联先修或另一份材料") { vm.go(Place.STARS, e.id) }
    }
}

@Composable
internal fun StudyStars(vm: StudyModel, shelf: Shelf, id: String) {
    val tasks = remember(shelf) { StudyTasks(shelf) }
    val e = if (id.isEmpty()) tasks.current() else tasks.entry(id)
    if (e == null) {
        FlowPage(vm, "个人知识星图") {
            Head(if (id.isBlank()) "从自己的第一份材料开始" else "这条材料暂不可用", 22)
            Body(if (id.isBlank()) "没有记录时保留未知。加入自己的任务，关联前提和应用，再回查每一步。"
                else "材料可能受限、需要复核或正在作答。请回资料库检查。")
            Action("新建任务") { vm.go(Place.NEW_STUDY) }
            LightAction("资料库") { vm.go(Place.LIBRARY) }
            Link("复习计划") { vm.go(Place.REVIEW) }
        }
        return
    }
    val p = tasks.desk.page(e)
    var search by rememberSaveable(e.id) { mutableStateOf("") }
    var adding by rememberSaveable(e.id) { mutableStateOf(false) }
    var kind by rememberSaveable(e.id) { mutableStateOf("prior") }
    var removed by remember(e.id) { mutableStateOf<StudyEdge?>(null) }
    var error by remember(e.id) { mutableStateOf("") }
    val others = remember(tasks, search, e.id) {
        tasks.entries.filter { it.id != e.id && (it.course + " " + it.question).contains(search.trim(), true) }
    }
    val links = tasks.neighbors(e.id)
    fun update(edge: StudyEdge, remove: Boolean = false) {
        vm.job {
            try {
                study { it.connect(edge, remove) }
                removed = if (remove) edge else null
                adding = false
                search = ""
                error = ""
                vm.notice(if (remove) "关系已移除，两份原件都保留" else "关系已保存")
            } catch (ex: IllegalArgumentException) {
                if (ex.message != "循环先修") throw ex
                error = "会形成循环先修，请改用对照关系。"
                if (!adding) vm.notice(error)
            }
        }
    }
    FlowPage(vm, "个人知识星图", actions = { Link("到期复习") { vm.go(Place.REVIEW) } }) {
        Panel(bg = Bud) {
            Caption(e.course + "  ·  原件 v" + e.version)
            Column {
                StudyRoot(e) { vm.enterTask(e) }
                links.forEach { (edge, other) -> StarBranch(vm, e, edge, other) { update(edge, true) } }
            }
            if (links.isEmpty()) Body("还没有关系。可以把同一概念在不同课程中的用法连起来。", 14)
            removed?.let { edge -> Link("撤销移除") { update(edge.copy(at = now())) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action(if (p.matches(e)) "继续这一步" else "核对版本") { vm.enterTask(e) }
                if (p.matches(e)) LightAction("添加关系") {
                    search = ""
                    error = ""
                    adding = true
                }
            }
        }
        Section("依据与进度")
        Label(p.evidence(e))
        Caption("来自当前资料、本人作答和练习记录。关联由你指定，未作答没有能力评分。")
        LineItem("回查原件与作答", Icons.AutoMirrored.Outlined.MenuBook,
            e.attempts.size.toString() + " 次作答 · " + e.chat.size + " 条辅导记录") { vm.item(e.id) }
        p.rounds.take(5).forEach { x ->
            val name = vm.studyPolicy.actions.find { it.id == x.method }?.name ?: "历史学法"
            Body(name + (if (x.help) " · 有帮助" else " · 本人自述") + " · v" + x.version, 14)
        }
        shelf.projects.filter { !it.archived && it.origin?.id == e.id && it.origin?.lookup(shelf) != null }.forEach { x ->
            LineItem(x.goal.ifBlank { x.kind.label }, Icons.Outlined.Hub, "关联作品") { vm.go(Place.PROJECT, x.id) }
        }
        shelf.labs.filter { it.experiment?.parent?.id == e.id && it.experiment?.parent?.valid(e) == true }
            .forEach { x -> LineItem(x.name, Icons.Outlined.Science, "关联实验") { vm.go(Place.LAB, x.id) } }
        Section("切换材料")
        Field(search, { search = it }, "搜索课程或问题", max = 150)
        Column {
            others.take(40).forEach { other ->
                LineItem(other.question, Icons.Outlined.Hub, other.course) { vm.go(Place.STARS, other.id) }
            }
            if (others.size > 40) Caption("显示前 40 条，请缩小搜索范围。")
            Link("新建学习任务") { vm.go(Place.NEW_STUDY) }
        }
    }
    if (adding) AlertDialog(
        onDismissRequest = { adding = false; search = "" },
        title = { Head("添加知识关系", 21) }, containerColor = PaperWhite,
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Body("为「" + e.question + "」关联另一份材料。", 14, lines = 2)
                studyRelations.entries.chunked(2).forEach { row ->
                    StudyChoices(row.associate { it.toPair() }, kind) { kind = it; error = "" }
                }
                Caption(when (kind) {
                    "prior" -> "选择学习当前问题前需要先理解的内容。"
                    "example" -> "选择能用到当前知识的任务。"
                    "citation" -> "选择当前说法所引用的来源。"
                    else -> "选择要与当前内容对比的材料。"
                })
                if (error.isNotBlank()) Body(error, 14, Red)
                Field(search, { search = it }, "筛选要关联的材料", max = 150)
                if (others.isEmpty()) Body("没有其他符合条件的资料。可先新建一个任务，或在资料库核对权限。")
                others.take(40).forEach { other ->
                    LineItem(other.question, Icons.Outlined.Add, other.course) { update(StudyEdge(e.id, other.id, kind)) }
                }
            }
        },
        confirmButton = { Link("返回") { adding = false; search = "" } },
    )
}
