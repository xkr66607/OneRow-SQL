package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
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

@Composable
private fun HomepageActions(
    primary: String,
    start: () -> Unit,
    secondary: String? = null,
    more: () -> Unit = {},
    capture: Boolean = false,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val stack = maxWidth < 211.dp * androidx.compose.ui.platform.LocalDensity.current.fontScale
        val width = if (stack) Modifier.fillMaxWidth() else Modifier
        val actions: @Composable () -> Unit = {
            Action(primary, width, icon = if (capture) Icons.Outlined.CenterFocusStrong else null,
                tint = Lime, fg = Night, onClick = start)
            if (secondary != null) Link(secondary, width, color = PaperWhite, onClick = more)
        }
        if (stack) Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { actions() }
        else Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (capture) 10.dp else 13.dp)) { actions() }
    }
}

@Composable
internal fun StudyFront(vm: StudyModel, tasks: StudyTasks, e: Entry?) {
    if (e == null) {
        BoxWithConstraints(
            Modifier.fillMaxWidth().clip(Rounded)
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Night, Pine)))
                .padding(18.dp),
        ) {
            val wide = maxWidth >= 280.dp && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.15f
            if (wide) Image(
                androidx.compose.ui.res.painterResource(R.drawable.study_orbit), null,
                Modifier.align(Alignment.CenterEnd).width(minOf(155.dp, maxWidth * .31f)),
            )
            Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Caption("从一份材料开始", color = Bud)
                Head("今天，想学会什么？", 21, color = PaperWhite)
                Body(if (wide) "圈出卡住的地方，选一种学法。\n试过之后，留下自己的发现。"
                    else "拍下问题或选一门课。\n下次能从这里接着学。",
                    14, PaperWhite, if (wide) Modifier.fillMaxWidth(.69f) else Modifier)
                HomepageActions("拍题或导入", { vm.go(Place.CAPTURE) },
                    "直接找课", { vm.go(Place.COURSES) }, capture = true)
            }
        }
        return
    }
    val p = tasks.desk.page(e)
    val a = vm.advice(tasks, e, p)
    var show by rememberSaveable(e.id) { mutableStateOf(false) }
    val line = remember(e.source, p.segment) { Tutor.lines(e).getOrNull(p.segment) }
    val old = !p.matches(e)
    Panel(bg = Night, pad = 18, gap = 11) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Body(studyTracks.getValue(p.goal) + "  /  " + e.course, 13, Bud, Modifier.weight(1f), lines = 1)
            if (a != null) Caption("约 " + a.minutes + " 分钟", color = Lime)
        }
        Row(Modifier.fillMaxWidth().clip(Mini).clickable(
            role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "查看原资料",
        ) { vm.item(e.id) }, verticalAlignment = Alignment.CenterVertically) {
            Label(e.question, 21, PaperWhite, Modifier.weight(1f), lines = 3)
            Icon(Icons.AutoMirrored.Outlined.OpenInNew, "查看原资料", Modifier.size(18.dp), Bud)
        }
        if (a != null && line != null && a.action.id != "rebuild" && e.kind == Kind.NOTE)
            Body(line.id + "  " + line.text, 14, Bud, lines = 2)
        if (a != null) Label(a.label, 16, Lime)
        Body(when {
            old -> "原件已变更，先确认是否沿用新版本。"
            a != null -> a.reason
            p.paused -> "本任务已关闭推荐，可以按自己的方法继续。"
            else -> "今天已跳过建议，任务和草稿都在。"
        }, 14, PaperWhite)
        HomepageActions(if (old) "核对版本" else "继续这一步", { vm.enterTask(e) },
            if (old) null else "换个学法", { show = true })
    }
    if (show && !old) StudyOptions(vm, tasks, e, p) { show = false }
}

@Composable
internal fun DeskShortcuts(vm: StudyModel) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        listOf(
            Triple("新建任务", Icons.Outlined.Add, Place.NEW_STUDY),
            Triple("录课堂", Icons.Outlined.MicNone, Place.LIVE),
            Triple("做实验", Icons.Outlined.Science, Place.LABS),
        ).forEachIndexed { i, (title, icon, place) ->
            if (i > 0) Spacer(Modifier.width(1.dp).height(40.dp).background(Mist))
            Column(
                Modifier.weight(1f).clip(Mini).clickable(role = androidx.compose.ui.semantics.Role.Button) {
                    vm.go(place)
                }.padding(vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(icon, null, Modifier.size(23.dp), listOf(Pine, Ochre, Ocean)[i])
                Label(title, 14)
            }
        }
    }
    Separation()
}

@Composable
internal fun RecentStudy(vm: StudyModel, tasks: StudyTasks, active: String?) {
    val recent = remember(tasks, active) {
        tasks.desk.pages.mapNotNull { tasks.entry(it.id) }.plus(tasks.entries.sortedByDescending { it.touched })
            .distinctBy { it.id }.filterNot { it.id == active }.take(3)
    }
    if (recent.isEmpty()) return
    Section("最近任务", "资料库") { vm.go(Place.LIBRARY) }
    Column {
        recent.forEach { other ->
            val p = tasks.desk.page(other)
            LineItem(other.question, Icons.Outlined.History,
                other.course + "  ·  " + studyTracks.getValue(p.goal)) { vm.enterTask(other) }
        }
    }
}

@Composable
internal fun LearningLibrary(vm: StudyModel, s: Shelf, first: Boolean) {
    Section("我的学习", "全部工具") { vm.go(Place.TOOLS) }
    Column {
        LineItem("课程中心", Icons.Outlined.AutoStories, vm.semesters.size.toString() + " 门公共课 · 选课与续学") {
            vm.go(Place.COURSES)
        }
        Separation()
        LineItem("资料库", Icons.Outlined.Bookmarks, "讲义、笔记、照片和录音") { vm.go(Place.LIBRARY) }
        Separation()
        val due = s.personalDue(vm.today).size
        LineItem("复习计划", Icons.Outlined.EventAvailable,
            if (due > 0) "有 " + due + " 条个人复习到期" else "到期复习、独立验证与改期") { vm.go(Place.REVIEW) }
        if (first) Link("用示例体验 · 可单独存档") { vm.go(Place.SAMPLES) }
    }
}
