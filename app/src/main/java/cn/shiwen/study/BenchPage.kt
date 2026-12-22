package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

fun StudyModel.newLab(item: LabNote) {
    val old = route.nonce
    job {
        openLab(item)
        if (route.nonce == old) go(Place.LAB, item.id)
    }
}

@Composable
fun BenchPage(vm: StudyModel, s: Shelf, r: Route) {
    val item = s.labs.find { it.id == r.id }
    when (r.place) {
        Place.LABS -> BenchList(vm, s)
        Place.CHANGES -> MyCorrections(vm, s, r.id)
        Place.NEWSPAPER -> Newspaper(vm)
        else -> {
            if (item == null) FailurePane("找不到这组实验", "实验可能已被删除。", "我的实验") { vm.replace(Place.LABS) }
            else
                FlowPage(
                    vm,
                    if (item.experiment != null) "改条件做实验"
                    else if (item.field != null) "双时段观察"
                    else if (item.loop != null) "循环推演" else "同比与环比",
                    actions = {
                        Link("所有实验") {
                            if (vm.stack.dropLast(1).lastOrNull()?.place == Place.LABS) vm.back()
                            else vm.replace(Place.LABS)
                        }
                    },
                ) {
                    item.experiment?.let { ExperimentDesk(vm, s, item, it) }
                    if (item.field != null) FieldDesk(vm, item.id, item.field!!)
                    item.loop?.let { loop ->
                        val python = loop.python
                        if (python != null) PythonLoopDesk(vm, item.id, python)
                        else RunTrace(vm, item.id, loop)
                    }
                    if (item.rate != null) ChangeChart(vm, item.id, item.rate!!)
                    if (item.loop?.python == null)
                        ProjectText(item.name, "实验名称", max = 80) { v ->
                            vm.job { lab(item.id) { it.copy(name = v) } }
                        }
                    if (item.loop?.python?.runs?.isEmpty() != true)
                        Caption("上次写入本机 · " + formatTime(item.updated, "HH:mm:ss"))
                }
        }
    }
}

@Composable
private fun BenchList(vm: StudyModel, s: Shelf) {
    var remove by remember { mutableStateOf("") }
    val labToRemove = remove
    if (labToRemove.isNotBlank())
        Confirm("删除这组实验？", "将移除这次的预测与复盘记录。", "删除实验", true, { remove = "" }) {
            vm.job { removeLab(labToRemove) }
        }
    Column(Modifier.fillMaxSize()) {
        Header(vm, "我的实验")
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Sides, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Head("换上自己的材料", 21)
                Body("每组实验分别保留输入、预测和改动。", color = Sub)
            }
            item {
                LineItem("改条件做实验", Icons.Outlined.AutoStories, "曲线与面积、运动、矩阵与电路", Celery to Pine) {
                    vm.newLab(LabNote(experiment = Experiment()))
                }
            }
            item {
                Panel(bg = Night, onClick = { vm.newLab(LabNote(loop = Loop())) }) {
                    Caption("PYTHON　/　逐轮推演", color = Lime)
                    Head("跑一段循环", 21, color = PaperWhite)
                    Text(
                        "total += km",
                        fontFamily = FontFamily.Monospace,
                        color = Color(0xffc6ebdf),
                        fontSize = 17.sp,
                    )
                    PythonLoopAction(vm)
                }
            }
            item {
                Panel(bg = Celery, onClick = { vm.newLab(LabNote(rate = Rate())) }) {
                    Caption("数据　/　换基期")
                    Head("比两个时段", 21)
                    Body("先选月份再改数，哪些结论会变？")
                }
            }
            item {
                LineItem("双时段观察", Icons.Outlined.Place, "采集客流，查漏计，调整观察占比") {
                    vm.newLab(LabNote(field = FieldSheet()))
                }
            }
            item {
                LineItem("用原文对读", Icons.Outlined.AutoStories, "在自己的两份材料里圈句", Sand to Ochre) {
                    vm.newProject(Project.create(ActivityKind.INQUIRY, vm.packs))
                }
            }
            item {
                LineItem("我的勘误", Icons.Outlined.History, "核对改判、收藏和保留的提醒", Sky to Ocean) {
                    vm.go(Place.CHANGES)
                }
            }
            item { Section("实验记录 · ${s.labs.size}", "先读故事") { vm.go(Place.NEWSPAPER) } }
            items(s.labs, key = { it.id }) { l ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(
                        Modifier.weight(1f)
                            .clickable { vm.go(Place.LAB, l.id) }
                            .padding(vertical = 10.dp),
                    ) {
                        Label(l.name.ifBlank { "未命名实验" })
                        Caption(
                            (l.experiment?.let {
                                it.input.mode.title + " · " + it.history.size + " 轮"
                            }
                                ?: l.field?.let {
                                    it.a + " / " + it.b + " · " + it.history.size + " 次"
                                }
                                ?: l.loop?.python?.let { "仅本机 · ${it.runs.size} 次推演" }
                                ?: l.loop?.let { "第 ${it.index} 轮 · " + it.input.take(30) }
                                ?: l.rate
                                    ?.let { it.which + " · " + it.data.joinToString(" / ") }
                                    .orEmpty()) + " · " + formatTime(l.updated),
                        )
                    }
                    IconTouch(Icons.Outlined.Delete, "删除实验 " + l.name) { remove = l.id }
                }
                HorizontalDivider(color = Mist)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
private fun RunTrace(vm: StudyModel, id: String, stored: Loop) {
    var w by remember(id) { mutableStateOf(stored) }
    fun change(block: (Loop) -> Loop) {
        val next = block(w)
        w = next
        vm.job {
            try {
                lab(id) { it.copy(loop = next) }
            } catch (t: Exception) {
                if (w == next) w = shelf.value.labs.find { it.id == id }?.loop ?: stored
                throw t
            }
        }
    }
    val focus = LocalFocusManager.current
    val viewport = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    fun jump(round: Int) {
        focus.clearFocus()
        change { it.at(round) }
        scope.launch {
            withFrameNanos {}
            viewport.bringIntoView()
        }
    }
    val rows = w.state()
    val current = rows.getOrNull(w.index - 1)
    val next = rows.getOrNull(w.index)
    val history = w.guesses.lastOrNull { it.round == w.index }
    val all = rows.joinToString(", ") { Loop.show(it.value) }
    val frame = Color(0xff102a30)
    val taken = next?.takeIf { w.lineByLine && w.loaded }
    val chosen = if (w.printed) 3 else if (taken != null) 1 else if (current == null) 0 else 2
    Column(
        Modifier.fillMaxWidth()
            .bringIntoViewRequester(viewport)
            .clip(Rounded)
            .background(frame)
            .padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row {
            Caption("PYTHON　/　循环求和", Modifier.weight(1f), Lime)
            Caption("第 ${taken?.number?:w.index} / ${rows.size} 轮", color = Bud)
        }
        listOf("total = 0", "for km in [$all]:", "    total += km", "print(total)")
            .forEachIndexed { i, line ->
                Row(
                    Modifier.fillMaxWidth()
                        .background(if (chosen == i) Color(0xff265052) else Color.Transparent)
                        .padding(horizontal = 5.dp, vertical = 2.dp),
                ) {
                    Text(
                        (i + 1).toString() + "  ",
                        fontFamily = FontFamily.Monospace,
                        color = if (i == chosen) Lime else Color(0xffaed9cc),
                        fontSize = 14.sp,
                    )
                    Text(
                        line,
                        fontFamily = FontFamily.Monospace,
                        color = if (i == chosen) Lime else PaperWhite,
                        fontSize = 15.sp,
                    )
                }
            }
        HorizontalDivider(color = Color(0xff406766))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Caption(
                if (taken != null) "km = " + Loop.show(taken.value)
                else if (current == null) "初始化"
                else if (w.printed) "输出" else "km = " + Loop.show(current.value),
                Modifier.weight(1f),
                Bud,
            )
            Label(
                when {
                    taken != null -> "total 仍为 " + Loop.show(taken.prior)
                    current == null -> "total = 0"
                    w.printed -> Loop.show(current.total)
                    else ->
                        Loop.show(current.prior) +
                            " + " +
                            (if (current.value < 0) "(" + Loop.show(current.value) + ")"
                            else Loop.show(current.value)) +
                            " → " +
                            Loop.show(current.total)
                },
                19,
                Lime,
            )
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Caption(
                when {
                    w.printed -> "已输出结果"
                    taken != null -> "刚取值 · 下一行再累加"
                    current == null -> "刚初始化 · 准备取值"
                    next != null -> "刚累加 · 下轮取 " + Loop.show(next.value)
                    else -> "累加结束 · 下一步输出"
                },
                Modifier.weight(1f),
                Bud,
            )
            Link(if (w.lineByLine) "切回整轮" else "拆开取值和累加", color = Lime) {
                change { it.copy(lineByLine = !it.lineByLine, loaded = false) }
            }
        }
        val list = rememberLazyListState()
        LaunchedEffect(w.index) {
            if (rows.size > 4) list.scrollToItem((w.index - 2).coerceAtLeast(0))
        }
        androidx.compose.foundation.lazy.LazyRow(
            state = list,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            items(rows.size) { i ->
                val row = rows[i]
                val active = (taken?.number ?: w.index) == i + 1
                Box(
                    Modifier.clip(Mini)
                        .background(if (active) Lime else Color(0xff284c50))
                        .clickable { change { it.at(row.number) } }
                        .heightIn(min = 44.dp)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Label("#${i+1}  " + Loop.show(row.value), 14, if (active) Ink else PaperWhite)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            IconTouch(Icons.Outlined.Refresh, "回到开头", Color(0xff284c50), PaperWhite) {
                change { it.at(0) }
            }
            Action(
                "上一步",
                Modifier.weight(1f),
                enabled = w.index > 0 || w.loaded || w.printed,
                tint = Color(0xff284c50),
            ) {
                change { it.move(-1) }
            }
            Action(
                if (next != null) "下一步" else "看输出",
                Modifier.weight(1f),
                enabled = !w.printed,
                tint = Lime,
                fg = Ink,
            ) {
                change { it.move(1) }
            }
        }
    }
    if (current != null && history != null) {
        val right = Loop.number(history.raw) == current.total
        Notice(
            (if (history.seen) "回看后填 " else "你预测 ") +
                history.raw +
                if (right) "，与本轮相符。" else "。先保留上一轮的 " + Loop.show(current.prior) + "，再加本次里程。",
            tone = if (right) Bud else Sand,
        )
    }
    if (next != null)
        key(w.index) {
            EditorAndAction {
                ProjectText(w.prediction, "预测累计值", "第 ${next.number} 轮之后 total 是多少？", max = 48) { v
                    ->
                    change { it.copy(prediction = v) }
                }
                Action("验证并前进", Modifier.fillMaxWidth(), enabled = Loop.valid(w.prediction)) {
                    focus.clearFocus()
                    change {
                        if (it.index == w.index && Loop.valid(it.prediction))
                            it.at(it.index + 1, it.prediction)
                        else it
                    }
                }
            }
        }
    w.firstMiss()?.let { m -> Link("首次偏差在第 ${m.round} 轮 · 查看 ${m.raw} 为什么不对") { jump(m.round) } }
    HorizontalDivider(color = Mist)
    ProjectText(w.edit, "每次跑步公里数", "逗号或空格分开", max = 600) { v -> change { it.copy(edit = v) } }
    val valid = Loop.numbers(w.edit).isNotEmpty()
    if (!valid) Caption("填 1 到 30 个数，各不超过一百万，最多三位小数。", color = Ochre)
    LightAction("用这组数据另做一次", enabled = valid) { vm.newLab(LabNote(loop = Loop(w.edit))) }
    ProjectText(w.paper, "我算的每轮累计", "按顺序输入累计值，找第一处偏差", max = 600) { v ->
        change { it.copy(paper = v, inspected = false) }
    }
    LightAction("找偏差", enabled = w.paper.isNotBlank()) {
        change {
            it.copy(
                inspected = true,
                peek =
                    it.different()?.let { n -> maxOf(it.peek, if (n == 0) rows.size else n) }
                        ?: it.peek,
            )
        }
    }
    if (w.inspected)
        when (val n = w.different()) {
            null -> Caption("请检查数值格式，共需 ${rows.size} 个累计数。", color = Ochre)
            0 -> Caption("逐轮都一致。", color = Pine)
            else -> Link("第 $n 轮开始不同，实际 ${Loop.show(rows[n-1].total)}。回到这一轮") { jump(n) }
        }
    ProjectText(w.note, "复盘一行", "哪步忘了上轮结果？", 2, max = 600) { v -> change { it.copy(note = v) } }
    if (w != stored) Caption("正在保存本次推演…")
    Caption("本地按固定求和程序推演，默认一步一轮，使用十进制计算，不运行任意代码。")
    PythonLoopAction(vm)
}

@Composable
private fun ChangeChart(vm: StudyModel, id: String, stored: Rate) {
    val focus = LocalFocusManager.current
    var r by remember(id) { mutableStateOf(stored) }
    fun change(block: (Rate) -> Rate) {
        val next = block(r)
        r = next
        vm.job {
            try {
                lab(id) { it.copy(rate = next) }
            } catch (t: Exception) {
                if (r == next) r = shelf.value.labs.find { it.id == id }?.rate ?: stored
                throw t
            }
        }
    }
    val amounts = r.values
    val moved = Rate.quantity(r.moved)
    val values = if (r.show && moved != null) listOf(moved, amounts[1], amounts[2]) else amounts
    val max = maxOf(1L, values.maxOrNull() ?: 0L)
    var editing by rememberSaveable { mutableStateOf(false) }
    val answer = if (r.target == Base.LAST) 1 else 0
    Caption("${r.which}　·　单位 ${r.unit}")
    Head("今年 ${r.month} 月比基期增长了多少？", 20)
    Caption("点比较的起点，也可以直接填数字。")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
        r.labels.forEachIndexed { i, name ->
            val base = if (i == 0) Base.YEAR else Base.LAST
            val selected = i < 2 && r.chosen == base
            Column(
                Modifier.weight(1f)
                    .clip(Mini)
                    .background(if (selected) Celery else PaperWhite)
                    .border(1.dp, if (selected) Pine else Mist, Mini)
                    .clickable(enabled = i < 2 && !r.graded) {
                        change { it.copy(chosen = if (it.chosen == base) null else base) }
                    }
                    .padding(horizontal = 4.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Caption(
                    when {
                        i == 2 -> "本期"
                        r.graded && i == answer -> "正确基数"
                        selected -> "已选基数"
                        i == 1 -> "上月"
                        else -> "同期"
                    },
                )
                Column(
                    Modifier.heightIn(min = 124.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    Label(Loop.show(values[i]), 17)
                    Box(
                        Modifier.fillMaxWidth(.52f)
                            .height((3 + 85f * values[i] / max).dp)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(listOf(Color(0xffcf8741), Color(0xff9dc7b4), Pine)[i]),
                    )
                }
                Body(name, 13)
            }
        }
    }
    when {
        r.graded ->
            Label(
                if (r.baseline == 0L) "基数为零，增长率无定义"
                else
                    "(${r.data[2]} − ${Loop.show(r.baseline)}) ÷ ${Loop.show(r.baseline)} = ${r.result}",
                color = Pine,
            )
        r.chosen != null ->
            Label(
                r.labels[if (r.chosen == Base.LAST) 1 else 0] + " → " + r.labels.last(),
                color = Pine,
            )
    }
    if (!r.graded) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Link("换成我的数据") { editing = !editing }
            Link("提示一步") { change { it.copy(hint = true) } }
        }
        if (r.hint) Notice(if (r.target == Base.LAST) "环比回到紧挨的上一个月。" else "同比往回一年，月份不变。")
        if (editing) RateInput(vm, r)
        if (r.verdict == Verdict.ASK) {
            Label("数值相符，你用的哪一个月？")
            ProjectText(r.follow, "说说比较依据", "也可以直接点上方月份", max = 600) { v ->
                change { it.copy(follow = v) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Action("提交解释", enabled = r.follow.isNotBlank() || r.chosen != null) {
                    focus.clearFocus(force = true)
                    change { it.checkAnswer() }
                }
                Link("保留为待核实") { change { it.copy(verdict = Verdict.LIMIT) } }
            }
        } else {
            ProjectText(r.reply, "我的答案", "按百分数填，保留两位小数，或填无定义", max = 32) { v ->
                change { it.copy(reply = v) }
            }
            ProjectText(r.why, "为什么用这个分母？", "选填 · 可直接点月份", max = 600) { v ->
                change { it.copy(why = v) }
            }
            Action("提交作答", Modifier.fillMaxWidth(), enabled = r.valid) {
                focus.clearFocus(force = true)
                change { if (it.verdict == Verdict.OPEN) it.checkAnswer() else it }
            }
        }
    } else {
        Caption(
            (if (r.hint) "看过提示"
            else if (r.tried > 1) "订正后" else if (r.transfer) "换题 · 首答" else "第一遍") +
                " · 作答 " +
                r.reply,
        )
        Notice(
            when (r.verdict) {
                Verdict.PASS -> "选对基期，无需追加追问。"
                Verdict.NUMBER -> "先算差值，再除以基期。基期为零时没有普通增长率。"
                Verdict.BASIS -> "数值相符，但依据对不上月份。检查一下时间跨度。"
                else -> "比较依据未核实。"
            },
            tone = if (r.verdict == Verdict.PASS) Bud else Sand,
        )
        if (r.tried > 1) Caption("首次作答 · " + r.first)
        if (r.verdict != Verdict.PASS) Link("改一次再核对") { change { it.retry() } }
        Section("只改去年同期，谁会变？")
        if (!r.show)
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("只有同比", "只有环比", "两个都变").forEach { x ->
                    Choose(x, r.forecast == x) { change { it.copy(forecast = x) } }
                }
            }
        ProjectText(r.moved, "调整去年同期", max = 16) { v -> change { it.copy(moved = v) } }
        val ceiling = (amounts[0] * 2).coerceIn(200_000L, 1_000_000_000L)
        Slider(
            value = (moved ?: amounts[0]).coerceAtMost(ceiling) / 1000f,
            onValueChange = { n -> change { it.copy(moved = n.toInt().toString()) } },
            valueRange = 0f..ceiling / 1000f,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Action("验证变化", enabled = moved != null && moved != amounts[0]) {
                focus.clearFocus(force = true)
                change { it.copy(show = true) }
            }
            if (amounts[0] != 100_000L)
                Link("去年改为 100") { change { it.copy(moved = "100", show = true) } }
        }
        if (r.show && moved != null) {
            val prior = Rate.pct(amounts[2], amounts[0])
            val newer = Rate.pct(amounts[2], moved)
            val monthly = Rate.pct(amounts[2], amounts[1])
            Label("同比　$prior → $newer", color = Ochre)
            Label("环比　$monthly → $monthly", color = Pine)
            Body(
                when {
                    moved == amounts[0] -> "已回到原来的基数。"
                    newer == prior -> "显示值相同，看看本期是否为零，或有无舍入影响。"
                    r.forecast == "只有同比" -> "预测相符。环比的起点仍然是上月。"
                    else -> "只动了同比的起点，环比仍用上月。"
                },
            )
        }
        Action("换一道题再试", Modifier.fillMaxWidth()) { vm.newLab(LabNote(rate = Rate.fresh())) }
    }
}

@Composable
private fun RateInput(vm: StudyModel, r: Rate) {
    var year by rememberSaveable { mutableStateOf(r.data[0]) }
    var prev by rememberSaveable { mutableStateOf(r.data[1]) }
    var current by rememberSaveable { mutableStateOf(r.data[2]) }
    var annual by rememberSaveable { mutableStateOf(r.target == Base.YEAR) }
    var month by rememberSaveable { mutableIntStateOf(r.month) }
    val values =
        Rate(
            listOf(year, prev, current),
            month,
            unit = r.unit,
            target = if (annual) Base.YEAR else Base.LAST,
        )
    Panel {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choose("同比", annual) { annual = true }
            Choose("环比", !annual) { annual = false }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            (2..12).forEach { i -> Choose("${i}月", month == i) { month = i } }
        }
        Field(year, { year = it }, values.labels[0] + "数量", max = 16)
        Field(prev, { prev = it }, values.labels[1] + "数量", max = 16)
        Field(current, { current = it }, values.labels[2] + "数量", max = 16)
        if (!values.ready) Caption("填 0 到一百万的数量，最多三位小数。")
        Action("保存为个人实验", enabled = values.ready) { vm.newLab(LabNote(rate = values)) }
    }
}

@Composable
fun GradeDelta(e: Entry, r: Revision, preview: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Column(Modifier.weight(1f).clip(Mini).background(SoftRed).padding(10.dp)) {
            Caption("原参考")
            Text(
                r.keyBefore.ifBlank { "未设置" },
                color = Red,
                textDecoration = TextDecoration.LineThrough,
                fontWeight = FontWeight.Bold,
            )
        }
        Column(Modifier.weight(1f).clip(Mini).background(Bud).padding(10.dp)) {
            Caption("修订后")
            Label(r.keyAfter, color = Pine)
        }
    }
    Body("依据　" + r.explanation)
    r.withdrawn.forEach { a ->
        Label(
            (if (preview) "将撤销　" else "已撤销　") + a.origin.label + " · " + dayTitle(a.due),
            14,
            Ochre,
        )
    }
    r.preserved.forEach { a -> Label("保留　" + a.origin.label + " · " + dayTitle(a.due), 14, Pine) }
    if (
        r.affected.any { id ->
            r.grades[id]?.result in
                listOf(cn.shiwen.core.Result.UNKNOWN, cn.shiwen.core.Result.OPEN) ||
                e.attempts.any { a ->
                    a.id == id &&
                        a.original.result == cn.shiwen.core.Result.OK &&
                        r.grades[id]?.result == cn.shiwen.core.Result.BAD
                }
        }
    )
        Notice("有旧判断需要本人核实，请对照题面和原始作答。", tone = Sand)
}

@Composable
private fun MyCorrections(vm: StudyModel, s: Shelf, id: String) {
    val rows =
        s.real
            .filter { it.revisions.isNotEmpty() }
            .sortedWith(
                compareByDescending<Entry> { it.id == id }
                    .thenByDescending { it.revisions.last().at },
            )
    var active by rememberSaveable {
        mutableStateOf(id.ifEmpty { rows.firstOrNull()?.id.orEmpty() })
    }
    FlowPage(vm, "我的勘误", actions = { Link("教学示例") { vm.go(Place.ERRATA) } }) {
        Body("只列本人修改过的题。新讲义先制成挖空卡，核对作答后在题目中更正参考。")
        if (rows.isEmpty()) Notice("当前没有收到更正的个人题目。")
        rows.forEach { e ->
            key(e.id) {
                Section(
                    if (e.protected) "仅本机的保密记录" else e.question,
                    if (e.id == active) "收起" else "展开",
                ) {
                    active = if (active == e.id) "" else e.id
                }
                if (!e.protected && e.id == active) {
                    e.revisions.reversed().forEach { r ->
                        key(r.at) {
                            Caption("第 ${r.previous+1} 版 · " + formatTime(r.at))
                            GradeDelta(e, r)
                            Body(r.message)
                            var open by rememberSaveable { mutableStateOf(false) }
                            Link(if (open) "收起作答" else "对照原始作答 · ${r.affected.size} 次") {
                                open = !open
                            }
                            if (open)
                                e.attempts
                                    .filter { it.id in r.affected }
                                    .forEach { a ->
                                        Caption(formatTime(a.at) + " · " + a.submitted.help.label)
                                        Label("我答了　" + a.submitted.response)
                                        if (a.submitted.reasoning.isNotBlank())
                                            Body(a.submitted.reasoning)
                                        Label(
                                            a.latest.result.label +
                                                " → " +
                                                (r.grades[a.id]?.result?.label ?: "待核对"),
                                            color = Pine,
                                        )
                                    }
                        }
                    }
                }
                Link("回到这道题") { vm.item(e.id) }
                HorizontalDivider(color = Mist)
            }
        }
        Section("选一份新材料")
        LightAction("去资料库", Modifier.fillMaxWidth()) { vm.go(Place.LIBRARY) }
        s.real
            .filter {
                !it.protected && !it.hidden && it.answer.isNotBlank() && it.revisions.isEmpty()
            }
            .take(5)
            .forEach { e ->
                LineItem(e.question, Icons.Outlined.Edit, "核对参考答案") { vm.go(Place.REVISE, e.id) }
            }
    }
}

@Composable
private fun Newspaper(vm: StudyModel) {
    val material = Lessons.history.first()
    var lines by rememberSaveable { mutableStateOf(listOf<Int>()) }
    var common by rememberSaveable { mutableStateOf(false) }
    var single by rememberSaveable { mutableStateOf(false) }
    var hint by rememberSaveable { mutableStateOf("") }
    var limit by rememberSaveable { mutableStateOf("") }
    FlowPage(
        vm,
        "原文对读",
        footer = {
            Foot {
                LightAction("换我的两篇材料", Modifier.fillMaxWidth()) {
                    vm.newProject(Project.create(ActivityKind.INQUIRY, vm.packs))
                }
            }
        },
    ) {
        Caption("虚构报刊 · 本页为练习，离开即重置")
        Head(material.topic, 21)
        Body("先点两句出自同一封信的报道，再找独立采访。")
        material.sentences.chunked(2).forEachIndexed { n, part ->
            Column(Modifier.fillMaxWidth().background(Color(0xfffaf3df)).padding(12.dp)) {
                Label(if (n == 0) "甲报 · 厂区通讯" else "乙报 · 地方纪事", color = Ochre)
                part.forEachIndexed { k, line ->
                    val i = 2 * n + k
                    Text(
                        line.code + "　" + line.text,
                        modifier =
                            Modifier.fillMaxWidth()
                                .background(
                                    if (i in lines) Color(0xfffae28e) else Color.Transparent,
                                )
                                .clickable {
                                    if (i == 0 || i == 2) common = false
                                    if (i == 3) single = false
                                    hint = ""
                                    lines = if (i in lines) lines - i else lines + i
                                }
                                .padding(7.dp),
                        color = Ink,
                        lineHeight = 25.sp,
                        fontSize = 16.sp,
                        fontFamily = FontFamily.Serif,
                    )
                }
            }
        }
        lines.lastOrNull()?.let { i ->
            Caption(
                listOf(
                    "家书描述开门，尚未说明准入条件。",
                    "评论中的愿望不能作为当时已经发生的事实。",
                    "同一封信的转引，不增加独立见证。",
                    "持工牌者进入，不能证明已经向全市开放。",
                )[i],
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action(
                if (common) "已关联家书" else "标出共同出处",
                Modifier.weight(1f),
                enabled = !common && lines.size > 1,
            ) {
                common = 0 in lines && 2 in lines
                hint = if (common) "两处转述只有一个上游。" else "先找两篇都提到的那封信。"
            }
            LightAction(
                if (single) "已另列" else "单列独立采访",
                Modifier.weight(1f),
                enabled = !single && lines.isNotEmpty(),
            ) {
                single = 3 in lines
                hint = if (single) "采访可以另列，但仍需核对范围。" else "哪一句来自现场见证者？"
            }
        }
        if (hint.isNotBlank()) Notice(hint)
        if (common && single) {
            Field(limit, { limit = it }, "还缺什么证据？", lines = 2)
            if (limit.isNotBlank()) material.examples.forEach { Body(it) }
        }
    }
}
