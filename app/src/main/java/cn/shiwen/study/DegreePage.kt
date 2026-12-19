package cn.shiwen.study

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.shiwen.core.*
import kotlinx.coroutines.*

private val enrollmentTabs = listOf("培养要求", "已修成绩", "学期开课")
private val enrollmentColumns =
    listOf(
        "类别，所需学分，依据",
        "代码，课程，学分，类别，状态，依据，认定代码（选填）",
        "代码，课程，学分，类别，教师，时段，校区，先修代码，考核，依据，开放状态，章节（选填）",
    )
private val enrollmentHint =
    listOf(
        "必修,28.5,培养方案第3页",
        "M1,微积分,3,必修,已确认,成绩单第2页",
        "S1,统计学,3,必修,张老师,周一08:00-09:40单,本部,M1,报告,开课表3页,可选,抽样+编程",
    )

private fun DegreeProfile.title() = "$school · $cohort · $major · $term"

@Composable
private fun SeatTabs(choices: List<String>, active: Int, change: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        choices.forEachIndexed { i, label ->
            Choose(label, active == i, Modifier.weight(1f)) { change(i) }
        }
    }
}

@Composable
private fun DegreeEdit(vm: StudyModel, previous: DegreeProfile?, fork: Boolean, exit: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val original = remember {
        when {
            previous == null -> DegreeProfile()
            fork -> previous.blankFork()
            else -> previous
        }
    }
    var d by remember { mutableStateOf(original) }
    var tab by remember { mutableIntStateOf(0) }
    var quit by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var sheet by remember { mutableIntStateOf(0) }
    fun body(index: Int) =
        when (index) {
            0 -> d.rules
            1 -> d.earned
            else -> d.offers
        }
    fun write(index: Int, s: String) {
        msg = ""
        d =
            when (index) {
                0 -> d.copy(rules = s)
                1 -> d.copy(earned = s)
                else -> d.copy(offers = s)
            }
    }
    val reader =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                scope.launch {
                    waiting = true
                    val dest = sheet
                    try {
                        val text =
                            readUtf8(ctx, uri, 30000)
                                .replace("\r\n", "\n")
                                .replace('\r', '\n')
                                .trimEnd()
                        val next =
                            listOf(body(dest).trimEnd(), text)
                                .filter { it.isNotBlank() }
                                .joinToString("\n")
                        require(
                            text.isNotBlank() && next.length <= 30000 && !text.contains('\u0000'),
                        )
                        write(dest, next)
                        tab = dest
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        msg = "检查文件是否为 UTF-8 文本，每类合并后不超过三万字。"
                    } finally {
                        waiting = false
                    }
                }
        }
    val report = remember(d.rules, d.earned, d.offers, d.campus) { d.audit() }
    fun cancel() {
        if (waiting) return
        if (d != original) quit = true else exit()
    }
    Dialog(
        onDismissRequest = { cancel() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(Modifier.fillMaxSize().background(Milk).safeDrawingPadding().imePadding()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Head(if (fork) "另一届或方向" else "核对本人方案", 20, Modifier.weight(1f))
                Link("取消") { cancel() }
            }
            Column(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (fork) Notice("只带入学校和方向信息，不沿用原学分、班次或要求。")
                Field(d.school, { d = d.copy(school = it) }, "学校", max = 120)
                Field(d.alias, { d = d.copy(alias = it) }, "校名别称", max = 120)
                Field(d.cohort, { d = d.copy(cohort = it) }, "入学届别", max = 120)
                Field(d.major, { d = d.copy(major = it) }, "专业与方向", max = 120)
                Field(d.campus, { d = d.copy(campus = it) }, "校区", max = 120)
                Field(d.term, { d = d.copy(term = it) }, "目标学期", max = 120)
                SeatTabs(enrollmentTabs, tab) { tab = it }
                Body("一行一条，粘贴表格或逗号分列。请勿填姓名和学号。")
                Body(enrollmentColumns[tab], 14, Sub)
                key(tab) {
                    Field(
                        body(tab),
                        { write(tab, it) },
                        enrollmentTabs[tab] + "数据",
                        enrollmentHint[tab],
                        lines = 5,
                        max = 30000,
                    )
                }
                if (tab == 1) Body("只计算有依据且状态为“已确认”的学分。重修和已互认的课程填写同一认定代码。", 14, Sub)
                if (tab == 2) Body("先修为空填 -，多项用 + 分隔。时段可写周一08:00-09:40单。开放的班次写“可选”。", 14, Sub)
                LightAction("追加 TXT / CSV / TSV", enabled = !waiting) {
                    sheet = tab
                    reader.launch(
                        arrayOf(
                            "text/*",
                            "application/csv",
                            "application/vnd.ms-excel",
                            "application/octet-stream",
                        ),
                    )
                }
                if (msg.isNotEmpty()) Body(msg, 14, Red)
                report.errors.take(6).forEach { Body(it, 14, Red) }
                report.warnings.forEach { Body(it, 14, Ochre) }
                if (!d.ready(report) && report.errors.isEmpty())
                    Body("填写学校、届别、专业、学期和至少一行资料。", 14, Sub)
            }
            Action("保存个人方案", Modifier.padding(14.dp), enabled = !waiting && d.ready(report)) {
                waiting = true
                val saved =
                    d.copy(
                        locked = d.locked.filter { k -> report.offers.any { it.id == k } },
                        updated = now(),
                    )
                vm.job {
                    try {
                        degree { list ->
                            check(
                                list.firstOrNull { it.id == saved.id } ==
                                    previous?.takeIf { !fork },
                            )
                            listOf(saved) + list.filterNot { it.id == saved.id }
                        }
                        exit()
                        if (previous == null || fork) vm.go(Place.DEGREE, saved.id)
                        vm.notice("已保存个人方案，未向学校提交")
                    } finally {
                        waiting = false
                    }
                }
            }
        }
        if (quit) Confirm("离开编辑？", "未保存的方案将丢失。", "放弃修改", true, { quit = false }) { exit() }
    }
}

@Composable
fun DegreePage(vm: StudyModel, s: Shelf, r: Route) {
    val current = s.degrees.firstOrNull { it.id == r.id }
    var form by remember(r.nonce) { mutableStateOf("") }
    FlowPage(vm, "选课与学分") {
        if (r.id.isEmpty()) {
            Panel(bg = Night) {
                Chip("私人方案", Lime, Night)
                Head("按自己的培养计划核对", 21, color = PaperWhite)
                Body("从成绩单或开课表开始，检查重复、待确认和撞课。按届别分开，不提交选课。", 15, PaperWhite)
            }
            Action("添加个人方案", enabled = s.degrees.size < 60) { form = "add" }
            if (s.degrees.isNotEmpty()) {
                var q by remember { mutableStateOf("") }
                Field(q, { q = it }, "按校名、简称或方向查找", max = 120)
                val filtered =
                    s.degrees.filter {
                        (it.title() + it.alias + it.campus).contains(q.trim(), true)
                    }
                if (filtered.isEmpty()) Notice("没有匹配的方案。")
                filtered.forEach { d ->
                    Panel(onClick = { vm.go(Place.DEGREE, d.id) }) {
                        Head(d.title(), 18)
                        Body(d.campus + "　已固定 " + d.locked.size + " 个班次", 14, Sub)
                    }
                }
            }
        } else if (current != null) DegreeAudit(vm, s.degrees, current) { form = it }
        else Notice("这份方案已移除。")
    }
    if (form.isNotEmpty()) DegreeEdit(vm, current, form == "fork") { form = "" }
}

@Composable
private fun DegreeAudit(
    vm: StudyModel,
    list: List<DegreeProfile>,
    d: DegreeProfile,
    edit: (String) -> Unit,
) {
    val a = remember(d) { d.audit() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var remove by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun save(change: (DegreeProfile) -> DegreeProfile?) {
        if (busy) return
        busy = true
        vm.job {
            try {
                degree { all ->
                    val live = all.first { it.id == d.id }
                    check(d == live)
                    listOfNotNull(change(live)?.copy(updated = now())) +
                        all.filterNot { it.id == d.id }
                }
                if (remove) vm.back()
            } finally {
                busy = false
                remove = false
            }
        }
    }
    Body(d.title(), 17, Pine)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Link("修正本方案") { edit("edit") }
        if (list.size < 60) Link("另一届或方向") { edit("fork") }
    }
    SeatTabs(listOf("学分核对", "选课推演", "跨校对照"), tab) { tab = it }
    a.warnings.forEach { Body(it, 14, Ochre) }
    when (tab) {
        0 -> {
            a.quotas.forEach { q ->
                Panel(bg = Bud) {
                    Head(q.group + " · " + points(q.got) + " / " + points(q.required) + " 学分", 18)
                    LinearProgressIndicator(
                        progress = {
                            if (q.required == 0) 1f else minOf(1f, q.got.toFloat() / q.required)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        color = Pine,
                        trackColor = PaperWhite,
                    )
                    Body("差 " + points(q.missing) + " 学分 · " + q.source, 14, Sub)
                }
            }
            Section("列入计算 " + a.credits.count { it.accepted } + " 条")
            Body("按提供的记录估算。毕业、替代和互认以学校审核为准。", 14, Sub)
            var n by remember { mutableIntStateOf(30) }
            a.credits.take(n).forEach { x ->
                Head(x.code + "　" + x.label + " · " + points(x.value) + " 学分", 17)
                Body("第 " + x.row + " 行 · " + x.group + " · " + x.source.ifBlank { "缺依据" }, 14, Sub)
                if (x.accepted) Chip("计入 " + x.key)
                else Body(x.flags.joinToString(" · "), 14, Ochre)
                HorizontalDivider(color = Mist)
            }
            if (n < a.credits.size) Link("更多成绩") { n += 30 }
        }
        1 -> DegreeOptions(d, a, busy) { f -> save(f) }
        2 -> CompareDegrees(a, list.filterNot { it.id == d.id })
    }
    Link("移除本方案", color = Red) { if (!busy) remove = true }
    if (remove)
        Confirm("移除这份方案？", "本方案的成绩、开课与选择将一同移除。其他方案不变。", "移除", true, { remove = false }) {
            save { null }
        }
}

@Composable
private fun DegreeOptions(
    d: DegreeProfile,
    a: DegreeCheck,
    busy: Boolean,
    save: ((DegreeProfile) -> DegreeProfile) -> Unit,
) {
    var interest by remember(d.focus) { mutableStateOf(d.focus) }
    var fixed by remember { mutableStateOf(false) }
    var preview by remember(d) { mutableStateOf<List<String>?>(null) }
    var n by remember { mutableIntStateOf(25) }
    val ranked = remember(d) { a.rank(d) }
    val rows = if (fixed) ranked.filter { it.lock } else ranked
    Field(
        interest,
        {
            interest = it
            preview = null
        },
        "兴趣或目标",
        "写作 访谈",
        max = 120,
    )
    LightAction("重新排序", enabled = !busy) { save { it.copy(focus = interest) } }
    Toggle("仅看固定 " + d.locked.size + " 门", fixed) { fixed = it }
    Body("先保留固定课，再按已知条件、兴趣、学分缺口顺序挑选。不会替你排除固定课的冲突。", 14, Sub)
    if (interest != d.focus) Body("先重新排序，应用新兴趣。", 14, Ochre)
    Action("试排组合", enabled = !busy && ranked.isNotEmpty() && interest == d.focus) {
        preview = a.plan(d)
    }
    preview?.let { ids ->
        val added = ranked.filter { it.offer.id in ids && !it.lock }
        Panel(bg = Celery) {
            Head("新建议 " + added.size + " 门", 19)
            added.forEach { Body(it.offer.label + " " + it.offer.teacher + " · " + it.offer.times) }
            if (added.isEmpty()) Body("当前没有满足已知条件且符合兴趣或缺口的新班次。")
            if (ranked.any { it.lock && it.why.isNotEmpty() }) Body("固定班次仍有待核项，保存后请先解决。", 14, Ochre)
            Action("存为拟选组合", enabled = !busy && added.isNotEmpty()) {
                save { it.copy(locked = ids) }
            }
            Link("收起建议") { preview = null }
        }
    }
    if (rows.isEmpty()) Notice(if (fixed) "尚未固定课程。" else "请在修正本方案中添加学期开课。")
    rows.take(n).forEach { r ->
        val x = r.offer
        key(x.id) {
            Panel(bg = if (r.lock) Bud else PaperWhite) {
                Head(x.label + " · " + x.teacher, 18)
                Body(x.code + " · " + x.group + " " + points(x.value) + " 学分 · " + x.exam, 14)
                Body(x.times + " · " + x.campus + " · " + x.status, 15)
                if (r.why.isNotEmpty()) Body(r.why.joinToString("\n"), 14, Ochre)
                else Body("已知条件相符 · 可补 " + points(r.useful) + " 学分 · 兴趣命中 " + r.interest, 14, Pine)
                Body("依据 " + x.source.ifBlank { "待核" } + " · 第 " + x.row + " 行", 14, Sub)
                LightAction(
                    (if (r.lock) "松开" else "固定") + x.label + " " + x.teacher,
                    enabled = !busy && (r.lock || d.locked.size < 150),
                ) {
                    save { it.copy(locked = if (r.lock) it.locked - x.id else it.locked + x.id) }
                }
            }
        }
    }
    if (rows.size > n) Link("更多开课") { n += 25 }
}

@Composable
private fun <T> selectCourse(title: String, items: List<T>, label: (T) -> String): T {
    var index by remember(items) { mutableIntStateOf(0) }
    var open by remember { mutableStateOf(false) }
    val v = items[index]
    Box {
        LightAction(title + " · " + label(v)) { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            items.forEachIndexed { i, x ->
                DropdownMenuItem(
                    text = { Text(label(x)) },
                    onClick = {
                        index = i
                        open = false
                    },
                )
            }
        }
    }
    return v
}

@Composable
private fun CompareDegrees(a: DegreeCheck, others: List<DegreeProfile>) {
    val choices =
        remember(others) {
            others.map { it to it.audit().offers }.filter { it.second.isNotEmpty() }
        }
    if (a.offers.isEmpty() || choices.isEmpty()) {
        Notice("需要两份方案各有至少一门开课。成绩与日程保持分开。")
        return
    }
    Section("只比课程覆盖，不换算学分")
    val x = selectCourse("本方案课程", a.offers) { it.label + " " + it.teacher }
    val side = selectCourse("另一份方案", choices) { it.first.title() }
    val y = selectCourse("对方课程", side.second) { it.label + " " + it.teacher }
    Body("共同章节　" + x.shared(y).joinToString("、").ifBlank { "未找到同名章节" }, 17, Pine)
    listOf(x to y, y to x).forEach { (left, right) ->
        Panel {
            Head(left.label + " · " + left.teacher, 17)
            Body("独有　" + left.distinct(right).joinToString("、").ifBlank { "未列出" })
            Body("考核 " + left.exam + " · 依据 " + left.source, 14, Sub)
        }
    }
    Body("仅按输入的章节名称匹配。教学深度、实验要求和能否互认请向学校核实。", 14, Sub)
}
