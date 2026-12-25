package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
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

private fun Entry.originLabel() = when {
    anchor.recording.isNotBlank() -> "录课 " + stamp(anchor.markMs)
    anchor.image.isNotBlank() -> "第 " + anchor.page + " 页" + if (anchor.box != null) " · 已圈选" else ""
    source.isNotBlank() -> "原文 v" + version
    else -> "个人任务"
}

@Composable
internal fun StudyEditor(vm: StudyModel, shelf: Shelf, id: String) {
    val tasks = remember(shelf) { StudyTasks(shelf) }
    val e = tasks.entry(id)
    if (e == null) {
        FailurePane("学习任务暂不可用", "请先核对资料状态，或完成正在进行的独立作答。", "打开资料库") {
            vm.go(Place.LIBRARY)
        }
        return
    }
    val p = tasks.desk.page(e)
    val advice = vm.advice(tasks, e, p)
    var show by rememberSaveable(id) { mutableStateOf(false) }
    var failed by remember(id) { mutableStateOf(false) }
    var discard by remember(id) { mutableStateOf(false) }
    fun leave() { if (failed) discard = true else vm.back() }
    androidx.activity.compose.BackHandler(failed) { leave() }
    if (discard) AlertDialog(
        onDismissRequest = { discard = false },
        title = { Head("还有未保存的修改", 20) },
        text = { Body("可以返回重试，或放弃最近一次没有写入的内容。") },
        dismissButton = { Link("返回重试") { discard = false } },
        confirmButton = { Link("放弃修改", color = Red) { vm.back() } },
    )
    if (show && p.matches(e)) StudyOptions(vm, tasks, e, p) { show = false }
    FlowPage(vm, "学习任务", onBack = { leave() }, actions = {
        if (!failed) Link("星图") { vm.go(Place.STARS, e.id) }
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption(e.course + "  ·  " + e.originLabel(), Modifier.weight(1f))
            if (!failed) Link("原资料") { vm.item(e.id) }
        }
        if (!failed) tasks.returnAfterPrior(id)?.let { parent ->
            Panel(bg = Bud, pad = 8) {
                LineItem("回原任务", Icons.Outlined.History, parent.question) { vm.enterTask(parent) }
            }
        }
        Label(e.question, 21)
        if (!p.matches(e)) {
            Notice("草稿和练习仍按旧版本保留。对照原件后，再确认是否使用新版。", "材料已更新", Sand)
            LightAction("核对原资料") { vm.item(id) }
            Action("使用当前版本") { vm.job { study { t -> t.edit(e, rebind = true) { it } } } }
        } else {
            if (!failed) StudyChoices(studyTracks, p.goal) { goal ->
                if (goal != p.goal) vm.job { study { t -> t.edit(e) { it.switchGoal(goal) } } }
            }
            if (advice == null) {
                Notice("草稿和历史记录都在。可以自己选学法，或只查看原资料。",
                    if (p.paused) "本任务已关闭推荐" else "今天已跳过建议")
                LightAction("选择学法") { show = true }
            } else key(e.id, e.version, e.privacyEpoch, p.segment, p.goal, advice.action.id, p.rounds.size) {
                PracticePiece(vm, shelf, e, p, advice, { show = true }) { failed = it }
            }
        }
        if (!failed) {
            LocalStars(vm, tasks, e)
            StudyHistory(vm, e, p)
        }
    }
}

@Composable
private fun PracticePiece(
    vm: StudyModel, shelf: Shelf, e: Entry, p: StudyPage, advice: StudyAdvice,
    change: () -> Unit, reportFailure: (Boolean) -> Unit,
) {
    val a = advice.action
    val lines = remember(e.source) { Tutor.lines(e) }
    var draft by remember { mutableStateOf(p.draft(a.id) ?: p.blank(a.id)) }
    var reading by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var pending by remember { mutableIntStateOf(0) }
    var sequence by remember { mutableIntStateOf(0) }

    fun persist(piece: StudyPiece, finish: Boolean? = null, after: () -> Unit = {}) {
        if (busy) return
        val next = piece.copy(at = now())
        val serial = ++sequence
        val route = vm.route.nonce
        pending++
        draft = next
        if (finish != null) busy = true
        vm.job {
            try {
                study { tasks -> tasks.edit(e) { it.write(next, finish) } }
                if (sequence == serial && vm.route.nonce == route) {
                    failed = false
                    reportFailure(false)
                    after()
                }
            } catch (error: Exception) {
                if (sequence == serial && vm.route.nonce == route) {
                    failed = true
                    reportFailure(true)
                }
                throw error
            } finally {
                pending--
                if (finish != null) busy = false
            }
        }
    }
    Panel(pad = 15, gap = 10) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption("约 " + advice.minutes + " 分钟", Modifier.weight(1f), Pine)
            if (!failed && !busy) Link("换个学法", onClick = change)
        }
        Head(advice.label, 21)
        Body(advice.reason, 14, Pine)
        Body(a.hint)
        if (a.id == "prior" && !failed) {
            val priors = remember(shelf) {
                StudyTasks(shelf).neighbors(e.id).filter { (edge, _) -> edge.from == e.id && edge.kind == "prior" }
            }
            priors.take(3).forEach { (_, other) ->
                LineItem("去补先修", Icons.Outlined.AutoStories, other.question) { vm.enterTask(other) }
            }
            Link("查看或关联先修") { vm.go(Place.STARS, e.id) }
        }
        if (lines.isNotEmpty()) Panel(bg = Bud, pad = 11, gap = 5) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Label("原文 S" + (p.segment + 1) + "  ·  v" + p.version, 14, Pine, Modifier.weight(1f))
                Link(if (reading) "收起原文" else "查看原文") {
                    if (reading) reading = false
                    else persist(draft.copy(help = true)) { reading = true }
                }
            }
            if (reading) {
                Body(lines.getOrNull(p.segment)?.text ?: "原句不可用，请重新选择。")
                if (lines.size > 1 && !failed) Link("切换原句") { picking = true }
            } else Caption("先写自己的想法。展开后，这一步会注明看过材料。")
        }
        Field(draft.first, { persist(draft.copy(first = it)) }, a.first, lines = 3, max = 2000)
        Field(draft.second, { persist(draft.copy(second = it)) }, a.second, lines = 2, max = 2000)
        Caption(when {
            pending > 0 -> "正在保存…"
            failed -> "本机写入失败"
            p.draft(a.id) != null -> "本机草稿已保存"
            else -> "输入后自动保存到本机"
        } + if (draft.help) " · 看过材料或使用帮助" else " · 个人练习，不自动评分")
        if (failed) LightAction("重试保存草稿") { persist(draft) }
        val ready = !busy && !failed && draft.first.isNotBlank()
        Action("记录这次尝试", Modifier.fillMaxWidth(), enabled = ready) {
            persist(draft, false) { vm.notice("尝试已记录，可在下方对照。") }
        }
        LightAction("还有疑问", Modifier.fillMaxWidth(), enabled = ready) {
            persist(draft, true) { vm.notice("疑问已保留，可以回看前提。") }
        }
    }
    if (picking) AlertDialog(
        onDismissRequest = { picking = false }, containerColor = PaperWhite,
        title = { Head("切换原句", 21) },
        text = {
            androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 440.dp)) {
                item { Caption("各句分开保留草稿。") }
                items(lines.size) { i ->
                    val line = lines[i]
                    LineItem(line.id, Icons.Outlined.FormatQuote, line.text) {
                        vm.job {
                            study { t -> t.edit(e) {
                                val at = it.copy(segment = i)
                                val saved = at.draft(a.id) ?: at.blank(a.id)
                                at.write(saved.copy(help = true, at = now()))
                            } }
                            picking = false
                        }
                    }
                }
            }
        },
        confirmButton = { Link("返回") { picking = false } },
    )
    if (!failed && !busy) StudyTools(vm, shelf, e, p, lines.isNotEmpty()) { next ->
        persist(draft.copy(help = true)) { next() }
    }
}

@Composable
private fun StudyTools(
    vm: StudyModel, shelf: Shelf, e: Entry, p: StudyPage, hasLine: Boolean, helped: (() -> Unit) -> Unit,
) {
    val segment = if (hasLine) p.segment else -1
    val current = e.guidance.find { it.current(e) && it.segment == segment && it.checked == hasLine }
    val g = current ?: remember(e.id, p.segment, p.version) {
        Guidance.new(e).copy(checked = hasLine, segment = segment)
    }
    val pin = Pinpoint.from(e, p.segment)
    fun prior(kind: ActivityKind) = shelf.projects.find { !it.archived && it.kind == kind && it.origin == pin }
    fun open(kind: ActivityKind) {
        val old = prior(kind)
        if (old != null) vm.go(Place.PROJECT, old.id)
        else {
            val project = Project.create(kind, vm.packs, pin)
            vm.newProject(if (kind == ActivityKind.INQUIRY && hasLine)
                project.copy(preview = listOf(pin), documents = listOf(pin.copy(segment = 0))) else project)
        }
    }
    Section("用这份材料继续")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        LightAction("问 AI 教师", icon = Icons.Outlined.AutoAwesome) {
            vm.go(Place.TALK, e.id, "study", p.segment)
        }
        LightAction("分步辅导", icon = Icons.Outlined.Lightbulb) {
            helped { vm.openStudyGuide(e, g, attach = current == null) }
        }
        ExperimentDoor(vm, e, g, shelf.labs, attach = current == null)
        LightAction(if (prior(ActivityKind.INQUIRY) == null) "对照原句" else "继续原文对读",
            icon = Icons.AutoMirrored.Outlined.CompareArrows) { open(ActivityKind.INQUIRY) }
        LightAction(if (prior(ActivityKind.SKILL) == null) "对比两次尝试" else "继续技能训练",
            icon = Icons.Outlined.Timeline) { open(ActivityKind.SKILL) }
        LightAction(if (e.draft == null) "自己试一次" else "继续作答",
            icon = Icons.Outlined.Edit) { vm.startTest(e) }
        Caption("只关联当前资料。学法草稿不随工具自动发送。问 AI 时可查看实际选段和服务渠道。")
    }
}

@Composable
private fun StudyHistory(vm: StudyModel, e: Entry, p: StudyPage) {
    if (p.drafts.isEmpty() && p.rounds.isEmpty() && e.attempts.isEmpty()) return
    Section("我的尝试", "原件与作答") { vm.item(e.id) }
    var expanded by remember { mutableStateOf<StudyPiece?>(null) }
    var limit by remember { mutableIntStateOf(10) }
    val pieces = p.drafts + p.rounds
    Column {
        pieces.take(limit).forEachIndexed { index, x ->
            val draft = index < p.drafts.size
            val valid = p.matches(e) && p.version == x.version && p.revision == x.revision
            val name = vm.studyPolicy.actions.find { it.id == x.method }?.name ?: "历史学法"
            val details = "v" + x.version + (if (valid && e.source.isBlank()) "" else " / S" + (x.segment + 1)) +
                (if (valid) "" else " · 旧版") + (if (x.help) " · 有帮助" else " · 本人自述")
            LineItem((if (draft) "草稿 · " else if (x.gap) "还有疑问 · " else "") + name,
                Icons.Outlined.History, details) { expanded = if (expanded == x) null else x }
            if (expanded == x) Panel {
                Caption(studyTracks.getValue(x.goal) + " · " + formatTime(x.at))
                Body(x.first)
                if (x.second.isNotBlank()) Body(x.second)
                if (draft && valid) Link("继续这份草稿") {
                    vm.job { study { t -> t.edit(e) { it.copy(goal = x.goal, segment = x.segment, chosen = x.method) } } }
                }
            }
        }
        if (pieces.size > limit) Link("查看更多尝试") { limit += 10 }
    }
}
