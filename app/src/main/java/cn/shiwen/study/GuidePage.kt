package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun GuidePage(vm: StudyModel, e: Entry, modelEnabled: Boolean) {
    val memoryShelf by vm.store.shelf.collectAsState()
    val reminder =
        remember(memoryShelf, e) { TeachingMemory.candidates(memoryShelf, e).firstOrNull() }
    val guide = vm.guide
    var s by
        remember(e.id) {
            mutableStateOf(
                e.guidance.firstOrNull { it.id == vm.route.opt && it.current(e) }
                    ?: e.guidance.firstOrNull { it.current(e) }
                    ?: Guidance.new(e),
            )
        }
    var brief by remember { mutableStateOf(false) }
    var modal by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var choices by remember { mutableStateOf(false) }
    var show by remember { mutableStateOf(false) }
    var article by remember { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var maths by remember { mutableStateOf(s.verify) }
    var pending by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val lines = remember(e.source, e.accessible) { Tutor.lines(e) }
    val line = if (s.checked) lines.getOrNull(s.segment) else null
    val ranked = remember(s.question, s.tried, line) { guide.suggested(s, line) }
    val focus =
        if (guide.scope(s.question) || s.pick !in setOf("", "topic")) null
        else remember(e, s, lines) { LocalPractice.match(e, s, lines) }
    var practice by remember(s.id) { mutableStateOf(false) }
    val previous = e.chat.firstOrNull { it.probe?.guide == s.id }
    val uncertain = focus == null && s.pick.isEmpty() && guide.askDirection(ranked)
    val m =
        focus?.example(guide.basic)
            ?: guide.methods.find { it.unit == s.pick }
            ?: if (uncertain || s.pick == "basic") guide.basic
            else ranked.firstOrNull()?.method ?: guide.basic
    val key = if (focus != null) "topic" else if (m == guide.basic) "basic" else m.unit
    val saved = e.guidance.any { it.id == s.id }
    fun reset(fresh: Guidance, temp: Boolean = false) {
        s = fresh
        brief = temp
        history = false
        show = false
        choices = false
        article = false
        maths = fresh.verify
        failed = false
    }
    fun change(v: Guidance, aid: Aid = Aid.NONE) {
        val value = v.copy(at = maxOf(s.at + 1, now()))
        s = value
        if (brief || failed) return
        pending++
        vm.job {
            try {
                edit(e.id) { old -> value.attach(old, aid) }
            } catch (x: Exception) {
                failed = true
                throw x
            } finally {
                pending--
            }
        }
    }
    fun select(o: Approach) {
        choices = false
        change(
            s.copy(
                pick = if (o == guide.basic) "basic" else o.unit,
                step = 0,
                contrast = false,
                compare = false,
                shared = false,
                done = false,
            ),
        )
    }
    if (practice && previous != null && !brief && !e.protected && s.current(e)) {
        AlertDialog(
            onDismissRequest = { practice = false },
            containerColor = PaperWhite,
            title = { Head("本机换题", 20) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Caption("本机出题 · 未调用模型")
                    StepCheck(vm, e, previous, modelEnabled)
                }
            },
            confirmButton = { Link("关闭") { practice = false } },
            dismissButton = { Link("回到今日") { vm.home() } },
        )
    }
    if (modal && s.current(e))
        SelectEvidence(guide, s, lines, { modal = false }) { i ->
            change(s.copy(segment = i, checked = true), Aid.EXAMPLE)
            modal = false
        }
    if (remove)
        Confirm("删除这一轮讨论？", "保留原资料和作答用过帮助的记录。", "删除本轮", true, { remove = false }) {
            remove = false
            val id = s.id
            vm.job {
                edit(e.id) { it.copy(guidance = it.guidance.filterNot { q -> q.id == id }) }
                reset(Guidance.new(e))
                vm.notice("已删除本轮")
            }
        }
    FlowPage(vm, "分步辅导", actions = { Link("历次 · " + e.guidance.size) { history = !history } }) {
        val origin = e.anchor.inkReturn
        if (origin != null && e.protected && !brief) {
            val current by vm.store.shelf.collectAsState()
            val source = current.entry(origin.owner)
            if (origin.resolve(e, source) == null) Caption("原稿已变更或不可用，保留这份已确认的副本。")
            else
                LightAction("回到原稿这一步", enabled = pending == 0 && !failed) {
                    val open = vm.route
                    vm.job {
                        edit(origin.owner) { owner ->
                            val selected =
                                checkNotNull(origin.resolve(shelf.value.entry(e.id), owner))
                            owner.copy(ink = selected)
                        }
                        if (vm.route == open) vm.go(Place.INK, origin.owner)
                    }
                }
        }
        if (history) {
            Section("我的讨论", "另开一轮") { reset(Guidance.new(e)) }
            e.guidance.forEach { v ->
                LineItem(
                    v.question.ifBlank { "未命名问题" },
                    Icons.Outlined.History,
                    formatTime(v.at) +
                        " · " +
                        when {
                            !v.current(e) -> "原文已变更"
                            v.done -> "已复述"
                            else -> "第 " + v.step + " 步"
                        },
                ) {
                    reset(v)
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Caption(
                when {
                    brief -> "临时讨论 · 退出清空"
                    failed -> "写入失败，请先保留当前内容"
                    pending > 0 -> "保存中…"
                    saved -> "已存本机 · v" + e.version
                    else -> "只在本机 · 不发送至网关"
                },
                Modifier.weight(1f),
            )
            if (saved) Link("删除本轮") { if (pending == 0) remove = true }
            else Link(if (brief) "回到普通讨论" else "临时讨论") { reset(Guidance.new(e), !brief) }
        }
        if (!s.current(e)) {
            Notice("原件已变更或待核实，暂停引用旧位置。", tone = Sand)
            Body(s.question)
            Body(s.own)
            Body(s.next)
            Link("返回资料") { vm.item(e.id) }
        } else {
            if (brief) Notice("临时讨论不保存内容，不参与评价。要独立自测，请换一道题。", tone = Sand)
            if (saved) Link("新问题") { reset(Guidance.new(e, "")) }
            if (s.step > 0 || s.own.isNotBlank() || s.compare || s.contrast) Head(s.question, 20)
            else
                Field(
                    s.question,
                    { change(s.copy(question = it, pick = "")) },
                    "辅导问题",
                    lines = 2,
                    max = 600,
                )
            if (guide.scope(s.question)) {
                Notice("本机无法确认本班考查内容，请核对任课老师的通知。", tone = Sand)
                key(s.id) { NoticeLookup(vm, memoryShelf.workbook) }
            }
            if (lines.isNotEmpty())
                Link(if (line == null) "找原文依据" else "换一句") {
                    change(s, Aid.EXAMPLE)
                    modal = true
                }
            else if (!brief) Link("回去补充原文") { vm.item(e.id) }
            if (line == null && focus != null) {
                Panel(bg = Celery, pad = 12, gap = 4) {
                    Caption("本机提示依据 · " + if (lines.size > 2) "先取前两句，可换选" else "原句")
                    focus.quotes.forEach { ref -> Body(ref.id + " " + ref.text, 15) }
                }
            }
            if (line != null) {
                Column(Modifier.fillMaxWidth().background(Color(0xfffff1c6), Mini).padding(12.dp)) {
                    Label("本人选取 · " + line.id, 14, Ochre)
                    Body(line.text, 16)
                }
                Link(if (article) "收起上下文" else "定位原句与上下文") { article = !article }
                if (article) {
                    Caption("原文位置 · v" + e.version + " · " + (s.segment + 1) + " / " + lines.size)
                    for (i in maxOf(s.segment - 1, 0)..minOf(lines.lastIndex, s.segment + 1)) {
                        val section = lines[i]
                        Body(section.id + "　" + section.text, 15, if (i == s.segment) Pine else Sub)
                    }
                }
            }
            Field(s.tried, { change(s.copy(tried = it)) }, "我试到哪一步", "写下判断或卡住的地方", 2, max = 900)
            if (
                !brief &&
                    !failed &&
                    !e.protected &&
                    !e.waitingForCheck &&
                    s.question.isNotBlank() &&
                    s.tried.isNotBlank() &&
                    lines.isNotEmpty() &&
                    saved &&
                    pending == 0
            ) {
                Link("让 AI 看这一步") {
                    if (vm.tutorProfile(vm.store.shelf.value.profile).enabled)
                        vm.go(Place.TALK, e.id, "step-" + s.id)
                    else vm.go(Place.AI_SETTINGS)
                }
            }
            Column(
                Modifier.fillMaxWidth().background(Night, Rounded).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Caption(
                    when {
                        focus != null -> "根据原句 · 本机引导"
                        s.pick != "" -> "当前思路"
                        uncertain -> "先核对方向"
                        ranked.isNotEmpty() -> "本机推荐"
                        else -> "暂未匹配到专项方法"
                    },
                    color = Bud,
                )
                Head(focus?.steps?.first() ?: m.label, 21, color = PaperWhite)
                if (uncertain && !choices) {
                    Caption("现在线索还不够。可选一个方向，或先用下面的通用提示。", color = Bud)
                    ranked.forEach { r -> LightAction("试试" + r.method.label) { select(r.method) } }
                }
                if (focus == null && s.pick.isEmpty() && !uncertain && ranked.isNotEmpty())
                    Caption("识别到 " + ranked.first().cues.joinToString("、") + "，可以手动改。", color = Bud)
                LightAction(if (choices) "收起思路" else "换个思路") { choices = !choices }
                if (choices)
                    (guide.methods + guide.basic).chunked(2).forEach { pair ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pair.forEach { o ->
                                LightAction(o.label, Modifier.weight(1f)) {
                                    select(o)
                                }
                            }
                        }
                    }
                if (s.tried.isBlank() && s.step == 0) Body("先写一步。我会留住后面的线索。", color = PaperWhite)
                (focus?.steps?.drop(1) ?: listOf(m.first, m.second, m.method))
                    .take(s.step)
                    .forEachIndexed { i, x ->
                        HorizontalDivider(color = Color(0xff44685d))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Caption("0" + (i + 1), color = Lime)
                            Body(x, color = PaperWhite)
                        }
                    }
                if (
                    focus != null &&
                        s.step > 0 &&
                        s.tried.isNotBlank() &&
                        !brief &&
                        !failed &&
                        !e.protected &&
                        saved &&
                        pending == 0
                ) {
                    LightAction(if (previous != null) "查看这道换题" else "换个情境试试") {
                        if (previous != null) practice = true
                        else {
                            val savedSession = s
                            pending++
                            vm.job {
                                try {
                                    edit(e.id) { LocalPractice.create(it, savedSession) }
                                    practice = true
                                } finally {
                                    pending--
                                }
                            }
                        }
                    }
                }
                if (
                    s.step > 0 &&
                        !brief &&
                        !failed &&
                        !e.waitingForCheck &&
                        s.current(e) &&
                        saved &&
                        pending == 0
                )
                    ExperimentDoor(vm, e, s, memoryShelf.labs)
                if (!brief && s.tried.isNotBlank() && reminder != null) {
                    val style = TeachingStyle.suggest(reminder.memo)
                    Panel(bg = Bud, gap = 6) {
                        Caption("曾在「${reminder.question.take(36)}」记下 · v${reminder.version}")
                        Body(reminder.memo)
                        Link("这次用${style.label}") {
                            if (TeachingMemory.current(vm.store.shelf.value, e, reminder)) {
                                when (style) {
                                    TeachingStyle.ANALOGY ->
                                        change(s.copy(compare = true, pick = key), Aid.EXAMPLE)
                                    TeachingStyle.CONTRAST ->
                                        change(s.copy(contrast = true, pick = key), Aid.EXAMPLE)
                                    TeachingStyle.STEPS ->
                                        change(
                                            s.copy(step = maxOf(1, s.step), pick = key),
                                            Aid.HINT,
                                        )
                                }
                            }
                        }
                    }
                }
                if (s.step < 3)
                    Action(
                        listOf("只给一步提示", "再给一个线索", "展开完整思路")[s.step],
                        enabled = s.tried.isNotBlank() && s.question.isNotBlank(),
                        tint = Lime,
                        fg = Ink,
                    ) {
                        change(
                            s.copy(step = s.step + 1, pick = key),
                            if (s.step == 2) Aid.EXAMPLE else Aid.HINT,
                        )
                    }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LightAction(if (s.contrast) "收起反例" else "举一个反例", Modifier.weight(1f)) {
                        change(s.copy(contrast = !s.contrast, pick = key), Aid.EXAMPLE)
                    }
                    LightAction(if (s.compare) "收起类比" else "换个讲法", Modifier.weight(1f)) {
                        change(s.copy(compare = !s.compare, pick = key), Aid.EXAMPLE)
                    }
                }
                if (s.contrast) {
                    Label("另举一例", 14, Lime)
                    Body(m.contrast, color = PaperWhite)
                }
                if (s.compare) {
                    Label("类比和边界", 14, Lime)
                    Body(m.analogy, color = PaperWhite)
                }
                Caption("例子来自拾问自编方法库，不能用来证明你的原文。", color = Bud)
            }
            if (!brief && (s.contrast || s.compare || s.step > 1))
                vm.handbook.chapters[m.unit]?.let { u ->
                    Link("自编讲义 · " + u.topic) {
                        change(s.copy(pick = key), Aid.EXAMPLE)
                        vm.go(Place.READING, u.id)
                    }
                }
            Link("检验等式 · 找一个不相等的值") { maths = !maths }
            if (maths) {
                Caption("只尝试寻找不相等的值，不求方程的解。请核对候选值是否符合题目条件。")
                Field(
                    s.test,
                    { change(s.copy(test = it, verify = false)) },
                    "要检查的等式",
                    "(x+1)^2=x^2+1",
                    max = 100,
                )
                LightAction("代入试算", enabled = s.test.isNotBlank()) {
                    change(s.copy(verify = true), Aid.EXAMPLE)
                }
                if (s.verify)
                    remember(s.test) { IdentityProbe.inspect(s.test) }
                        .let { Notice(it.detail, it.title) }
            }
            HorizontalDivider(color = Mist)
            Label("换你来讲", 19)
            Body(m.next)
            Field(
                s.own,
                { change(s.copy(own = it, pick = key, shared = false, done = false)) },
                "我的复述",
                "交代条件和依据",
                3,
                max = 1800,
            )
            if (!s.shared)
                LightAction("帮我检查遗漏", enabled = s.own.isNotBlank()) {
                    change(s.copy(shared = true, pick = key), Aid.HINT)
                }
            else {
                Caption("按用词给你几条线索，自行核对逻辑，不判分。")
                m.criteria.forEach { row ->
                    val words = row.split(',')
                    val used = words.find { it in s.own }
                    Label(
                        if (used == null) "检查是否交代 " + words.first() else "已提到 " + used,
                        15,
                        if (used == null) Ochre else Pine,
                    )
                }
                Field(
                    s.next,
                    { change(s.copy(next = it, done = false)) },
                    "还要核实什么",
                    "选填",
                    2,
                    max = 600,
                )
                Action(if (s.done) "已复述" else "完成本轮复述", enabled = !s.done) {
                    change(s.copy(done = true))
                }
                if (!brief && s.done) Link("回原题再试") { vm.startTest(e) }
            }
            Link("本机如何选择思路？") { show = !show }
            if (show)
                Caption(
                    "结合学科术语和 216 条自编问法做邻近匹配，从 12 种方法中推荐。只核对用词和有限数值，不验证整段推理。生成式对话请回原题点「问一问」另行确认。",
                )
        }
    }
}

@Composable
private fun SelectEvidence(
    g: Guide,
    s: Guidance,
    lines: List<Passage>,
    close: () -> Unit,
    pick: (Int) -> Unit,
) {
    var q by remember { mutableStateOf("") }
    val options =
        remember(q) {
            lines.indices.filter { i ->
                q.isBlank() || q.trim() in lines[i].text || q.trim().uppercase() == lines[i].id
            }
        }
    val top by
        produceState<List<Int>>(emptyList(), lines, s.question, s.tried) {
            value =
                withContext(Dispatchers.Default) { g.evidence(lines, s.question + " " + s.tried) }
        }
    androidx.compose.ui.window.Dialog(onDismissRequest = close) {
        Surface(shape = Rounded, color = PaperWhite) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Section("选一句作依据", "取消", close)
                Field(q, { q = it }, "按原句或编号查找", max = 100)
                LazyColumn(Modifier.weight(1f, false)) {
                    if (q.isBlank()) {
                        item { Label(if (top.isEmpty()) "可以在下方手动选择" else "按用词找回") }
                        items(top) { i -> ChoiceLine(lines[i], s.segment == i) { pick(i) } }
                    }
                    item { Label("全部原句 · " + options.size) }
                    items(options) { i -> ChoiceLine(lines[i], s.segment == i) { pick(i) } }
                }
            }
        }
    }
}

@Composable
private fun ChoiceLine(line: Passage, selected: Boolean, select: () -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(if (selected) Sand else PaperWhite, Mini)
            .clickable(onClick = select)
            .padding(10.dp),
    ) {
        Body(line.id + "　" + line.text, 15)
    }
}
