package cn.shiwen.study

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*

internal class ProjectUi(
    val vm: StudyModel,
    val owner: String,
    val scope: CoroutineScope,
    val input: String,
) {
    private val archive = ProjectArchive(vm.store.db, owner)
    var shelf by mutableStateOf<ProjectShelf?>(null)
    var kind by mutableStateOf<ProjectKind?>(null)
    var page by mutableStateOf("")
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var remove by mutableStateOf<ProjectKind?>(null)
    var skip by mutableStateOf(false)
    var submitted by mutableStateOf(false)
    var goal by mutableStateOf(input)
    var ledgerDraft by mutableStateOf(LedgerDraft())
    var portraitDraft by mutableStateOf(PortraitDraft(null))

    private fun restoreDraft() {
        ledgerDraft = LedgerDraft(course?.ledgerDraft)
        portraitDraft = PortraitDraft(course)
    }

    val date: LocalDate
        get() = LocalDate.now()

    val course
        get() = kind?.let { shelf?.entries?.get(it) }

    fun back() {
        if (busy) return
        when {
            page.isNotEmpty() -> page = ""
            kind != null -> {
                kind = null
                goal = ""
                restoreDraft()
            }
            else -> vm.back()
        }
    }

    fun fault(s: String) {
        error = s
        vm.notice(s)
    }

    fun load() {
        if (busy) return
        busy = true
        scope.launch {
            try {
                shelf = archive.read()
                restoreDraft()
                error = ""
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                fault("未能读取本机作业。原作业未覆盖，请稍后重试。")
            } finally {
                busy = false
            }
        }
    }

    private fun update(entries: Map<ProjectKind, ProjectCourse>, done: () -> Unit) {
        val previous = shelf ?: return
        if (busy) return
        busy = true
        scope.launch {
            try {
                val oldKind = kind
                val oldStage = course?.stage
                shelf = archive.update(previous, entries) { owner == projectOwner(vm) }
                error = ""
                done()
                if (oldKind != kind || oldStage != course?.stage) restoreDraft()
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalArgumentException) {
                fault(e.message ?: "保存失败，请检查材料。")
            } catch (_: Exception) {
                fault("未能保存。请检查剩余存储空间后重试。")
            } finally {
                busy = false
            }
        }
    }

    fun start(k: ProjectKind) {
        val current = shelf ?: return
        if (k in current.entries) {
            kind = k
            restoreDraft()
        } else
            save(ProjectCourse.create(k, if (projectGoal(goal) == k) goal else k.goal, date)) {
                kind = k
            }
    }

    fun delete(k: ProjectKind) {
        val current = shelf ?: return
        update(current.entries - k) {
            kind = null
            page = ""
            goal = ""
            vm.notice("已从本机删除这一门课。")
        }
    }

    fun save(c: ProjectCourse, done: () -> Unit = {}) {
        val current = shelf ?: return
        update(current.entries + (c.kind to c), done)
    }
}

@Composable
fun ProjectCoursePage(vm: StudyModel, input: String) {
    val owner = projectOwner(vm)
    key(owner) {
        val scope = rememberCoroutineScope()
        val ui = remember { ProjectUi(vm, owner, scope, input) }
        LaunchedEffect(ui) { ui.load() }
        BackHandler(enabled = ui.kind != null) { ui.back() }
        val c = ui.course
        key(ui.kind, ui.page, c?.stage) {
            FlowPage(
                vm,
                when (ui.page) {
                    "plan" -> "调整计划"
                    "mini" -> "八分钟练习"
                    "work" -> "本机作品"
                    "help" -> "本机短讲"
                    else -> ui.kind?.title ?: "带着自己的材料开课"
                },
                onBack = ui::back,
            ) {
                if (ui.busy) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Pine)
                if (ui.error.isNotEmpty()) {
                    Body(ui.error, color = Red)
                    Link("重新读取") { ui.load() }
                }
                if (ui.shelf == null) return@FlowPage
                if (c == null) ProjectMenu(ui)
                else
                    when (ui.page) {
                        "plan" -> ProjectPlanEditor(ui, c)
                        "mini" -> ProjectMini(ui, c)
                        "work" -> ProjectWorks(ui, c)
                        "help" -> {
                            Head(c.lesson.read, 21)
                            Body(c.lesson.demo)
                            if (c.kind == ProjectKind.Ledger)
                                Panel(bg = Night) {
                                    Body(
                                        "import csv\nwith open(\"ledger.csv\", encoding=\"utf-8-sig\", newline=\"\") as f:\n    records = list(csv.DictReader(f))\nprint(records[0][\"金额\"])",
                                        15,
                                        Lime,
                                    )
                                    Body(
                                        "上面示范在自己的 Python 里读原表。课内用已清洗的 rows，列名统一成 date、month、category、cents。",
                                        14,
                                        PaperWhite,
                                    )
                                    Body(
                                        if (c.stage == 0) "r[\"category\"] == \"交通\""
                                        else "r[\"month\"] == \"2026-04\"",
                                        16,
                                        Lime,
                                    )
                                }
                            Action("回到原处练习") { ui.back() }
                        }
                        else -> ProjectClassroom(ui, c)
                    }
            }
        }
        ui.remove?.let { k ->
            Confirm(
                "删除这门课的本机作业？",
                k.title + "的材料、运行记录、照片、计划与成果会一起删除。原文件与另存的副本不受影响。",
                "确认删除本课",
                true,
                { ui.remove = null },
            ) {
                ui.delete(k)
            }
        }
        if (c != null && ui.skip)
            Confirm("跳过这节？", "已交作品保留，不把跳过计作掌握。之后点这节课即可回来。", "确认跳过", close = { ui.skip = false }) {
                ui.save(c.move(c.stage + 1, true))
            }
        if (c != null && ui.submitted && c.work.isNotEmpty()) {
            val w = c.work.first()
            AlertDialog(
                onDismissRequest = { ui.submitted = false },
                title = { Head("作品已留在本机", 20) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        Label(w.name)
                        Caption(w.help)
                        Body(w.next)
                    }
                },
                confirmButton = {
                    if (c.stage < 2)
                        Link("进入下一节") { ui.save(c.move(c.stage + 1)) { ui.submitted = false } }
                    else
                        Link("查看作品") {
                            ui.submitted = false
                            ui.page = "work"
                        }
                },
                dismissButton = { Link("留在这里复查") { ui.submitted = false } },
                containerColor = PaperWhite,
            )
        }
    }
}

@Composable
private fun ProjectMenu(ui: ProjectUi) {
    Panel(bg = Night) {
        Caption("三节实作课 / 我的第一份作品", color = Lime)
        Head("今天，你想做出什么？", 24, color = PaperWhite)
        Field(ui.goal, { ui.goal = it }, "一句话学习目标", ProjectKind.Ledger.goal, 2, 140)
        val chosen = projectGoal(ui.goal)
        if (chosen != null)
            Action(
                (if (ui.shelf?.entries?.get(chosen) == null) "现在开课" else "接着学") +
                    " · " +
                    chosen.title,
                tint = Lime,
                fg = Ink,
            ) {
                ui.start(chosen)
            }
        else
            Body(
                if (ui.goal.isBlank()) "说出想学的技能和每天有几分钟，或直接选课。" else "暂时只支持费用表与人像实作。可返回学习路线自定义其他目标。",
                15,
                PaperWhite,
            )
    }
    ProjectKind.entries.forEach { k ->
        val ledger = k == ProjectKind.Ledger
        val entry = ui.shelf?.entries?.get(k)
        Panel(bg = if (ledger) Bud else Sand) {
            Caption(
                if (entry != null) "上次学到第 " + (entry.stage + 1) + " 节"
                else if (ledger) "可用脱敏表或练习表" else "需自备授权照片",
            )
            Head(k.title, 21)
            Body(entry?.plan?.goal ?: k.goal)
            k.lessons.forEachIndexed { i, v -> Caption((i + 1).toString() + "　" + v.title) }
            Action(
                (if (entry != null) "继续" else "开始") + (if (ledger) "月报课" else "摄影课"),
                icon = Icons.Outlined.ArrowForward,
            ) {
                ui.start(k)
            }
            if (entry != null) Link("删除本机课程", color = Red) { ui.remove = k }
        }
    }
    Caption(
        (if (ui.owner == "device") "未登录，访客共用本机作品。" else "按当前服务与账号分开保存，退出后作品保留。") +
            "仅本机加密，不参与同步。清除应用数据会丢失作业，公共设备请在用完后删除。",
    )
}

@Composable
private fun ProjectClassroom(ui: ProjectUi, c: ProjectCourse) {
    var expanded by remember { mutableStateOf(false) }
    val dates = c.schedule()
    Panel(bg = Night) {
        Caption(
            "第 " + (c.stage + 1) + " / 3 节 · " + c.plan.minutes + " 分钟 / 天 · " + dates[c.stage],
            color = Lime,
        )
        Head(c.lesson.title, 23, color = PaperWhite)
        Body(c.lesson.brief, 16, PaperWhite)
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Link("调整计划", color = Lime) { ui.page = "plan" }
            Link("我的作品 " + c.work.size, color = Lime) { ui.page = "work" }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Link(if (expanded) "收起路线" else "整条路线") { expanded = !expanded }
        Link("跳过本节") { ui.skip = true }
        Link("只有八分钟") { ui.page = "mini" }
    }
    if (expanded)
        Panel {
            Body(c.plan.goal)
            c.kind.lessons.forEachIndexed { i, l ->
                Choose((i + 1).toString() + " · " + l.title + "　" + dates[i], i == c.stage) {
                    ui.save(c.move(i))
                }
            }
        }
    if (c.plan.start > ui.date.toString()) {
        Head("课程已暂停至 " + c.plan.start, 20)
        Body("材料和记录仍在，可调整日期或先做八分钟练习。")
        LightAction("预览恢复安排") { ui.page = "plan" }
    } else {
        Panel(bg = Bud) {
            Label(c.plan.resource.ifBlank { c.lesson.read })
            Caption(
                (if (c.plan.resource.isBlank()) "本机短讲 · 免费 · 不联网。" else "自选教材备注，外部资料请自行打开。") +
                    "打开示范会记录为看过提示。",
            )
            Link(if (c.stage in c.hints) "再看提示" else "查看示范与提示") {
                ui.save(c.hint()) { ui.page = "help" }
            }
        }
        if (c.kind == ProjectKind.Ledger) ProjectLedgerDesk(ui, c) else ProjectPortraitDesk(ui, c)
    }
    Link("删除本机课程", color = Red) { ui.remove = c.kind }
}

@Composable
private fun ProjectWorks(ui: ProjectUi, c: ProjectCourse) {
    if (c.work.isEmpty()) Body("交一次作业后，就能在这里复看自己的口径、依据和改进建议。")
    var selected by remember(c.work.size) { mutableIntStateOf(-1) }
    var deleting by remember { mutableIntStateOf(-1) }
    if (deleting in c.work.indices) {
        val index = deleting
        Confirm("删除这一版作品？", "同时移除这版的本机快照。当前练习、其他版本和另存副本不受影响。", "确认删除作品", true, { deleting = -1 }) {
            ui.save(c.copy(work = c.work.filterIndexed { i, _ -> i != index }))
        }
    }
    c.work.forEachIndexed { i, w ->
        Panel {
            Link(w.date + " · " + w.name) { selected = if (selected == i) -1 else i }
            if (selected == i) {
                if (w.previews.isNotEmpty())
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        w.previews.forEachIndexed { n, s ->
                            val bmp =
                                remember(s) {
                                    val bytes = Base64.decode(s, Base64.NO_WRAP)
                                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                                        .asImageBitmap()
                                }
                            Image(
                                bmp,
                                "交卷时第 " + (n + 1) + " 张缩略图",
                                Modifier.weight(1f).aspectRatio(bmp.width.toFloat() / bmp.height),
                            )
                        }
                    }
                Body(w.written.take(4000), 15)
                w.source?.let { source ->
                    var open by remember(source) { mutableStateOf(false) }
                    Link(if (open) "收起交卷原表" else "按交卷原表逐行回放") { open = !open }
                    if (open) {
                        val grid = remember(source) { ProjectLedger.parse(source.raw) }
                        val result = remember(source) { ProjectLedger.report(grid, source.task) }
                        ProjectTrace(grid, result)
                    }
                }
                if (w.written.length > 4000) Caption("屏幕预览前 4000 字，可另存完整记录。")
                Caption("明文记录不附原表或照片。说明、类别与计算结果仍可能含个人信息，分享前请自行检查。")
                ProjectExport(ui.vm, "另存明文记录", "学习记录.txt") { w.written.encodeToByteArray() }
                if (w.source != null || w.previews.isNotEmpty()) {
                    Caption(
                        "作品包包含这一版的学习记录和" +
                            (if (w.source != null) "交卷原表全文" else "交卷缩略图") +
                            "，未加密。请核对隐私和授权，另存的副本需自行保管。",
                    )
                    ProjectExport(
                        ui.vm,
                        "另存含材料的作品包",
                        "实作课作品.zip",
                        "application/zip",
                        if (w.source != null) "交卷原表全文（包含未计入的行）" else "交卷照片缩略图",
                    ) {
                        w.projectZip()
                    }
                }
                Link("删除这一版作品", color = Red) { deleting = i }
            }
        }
    }
}

@Composable
private fun ProjectPlanEditor(ui: ProjectUi, c: ProjectCourse) {
    var p by remember { mutableStateOf(c.plan) }
    var minutes by remember { mutableStateOf(c.plan.minutes.toString()) }
    val next =
        p.copy(
            goal = p.goal.trim(),
            minutes = minutes.toIntOrNull() ?: 0,
            resource = p.resource.trim(),
        )
    val preview = runCatching { c.schedule(next) }
    Field(p.goal, { p = p.copy(goal = it) }, "调整目标", lines = 2, max = 140)
    Field(p.resource, { p = p.copy(resource = it) }, "改用教材或视频", "本人教材名、页码或视频时间点", 2, 140)
    Caption("留空则使用各节免费短讲。这里只改选材备注，不打开外链。")
    Field(minutes, { minutes = it }, "每天几分钟", max = 3)
    Field(p.start, { p = p.copy(start = it) }, "从哪天继续", "YYYY-MM-DD", max = 10)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        LightAction("暂停一周", Modifier.weight(1f)) {
            p = p.copy(start = ui.date.plusDays(7).toString())
        }
        LightAction("今天继续", Modifier.weight(1f)) { p = p.copy(start = ui.date.toString()) }
    }
    if (preview.isFailure) Body(preview.exceptionOrNull()?.message ?: "请检查输入。", color = Red)
    else
        Panel(bg = Bud) {
            Label("预览本课日程")
            val dates = c.schedule()
            c.kind.lessons.forEachIndexed { i, l ->
                Body(l.title + "　" + dates[i] + " → " + preview.getOrThrow()[i], 15)
            }
            Caption("只重排未完成的实作课，不写入系统日历。已交作品保留原目标与选材。")
        }
    Action("确认调整", enabled = preview.isSuccess) {
        ui.save(c.copy(plan = next, history = listOf(c.plan.summary) + c.history)) { ui.page = "" }
    }
    if (c.history.isNotEmpty()) {
        Section("之前的计划")
        c.history.forEach { Caption(it) }
    }
}

@Composable
private fun ProjectMini(ui: ProjectUi, c: ProjectCourse) {
    var guess by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }
    val ledger = c.kind == ProjectKind.Ledger
    val question =
        if (ledger) "同号同内容的 21 元支出有两行，另有 4 元退款。只留一次支出，净额多少元？" else "照片高 1200 像素。若眼睛在上方三分线，距离顶边多少像素？"
    val reason = if (ledger) "只算一次支出，再扣退款。21 − 4 = 17 元。" else "从顶边量，1200 ÷ 3 = 400 像素。"
    Body(question)
    Field(guess, { guess = it }, "我的数字答案", max = 24)
    if (feedback.isEmpty())
        Action("核对并保存", enabled = guess.isNotBlank()) {
            val ok = guess.toDoubleOrNull() == (if (ledger) 17.0 else 400.0)
            val result = (if (ok) "这次相符。" else "再核对一步。") + reason
            ui.save(c.hand("八分钟练习", question, guess, "内置小练习，不计作独立作品", result, ui.date, true)) {
                feedback = result
            }
        }
    else {
        Body(feedback)
        Action("回到原项目") { ui.back() }
    }
}
