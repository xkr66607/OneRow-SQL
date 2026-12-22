package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.animation.*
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
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*

@Composable
fun Exam(vm: StudyModel, e: Entry, v: Int) {
    if (!e.accessible || e.reviewSource || (v == 1 && !e.canVary)) {
        FailurePane("材料已变更", "已暂停练习，请回到疑问查看最新资料。", "返回") { vm.back() }
        return
    }
    val initial = remember { e.draft?.takeIf { e.draftVariant == v } ?: Work() }
    var response by rememberSaveable { mutableStateOf(initial.response) }
    var why by rememberSaveable { mutableStateOf(initial.reasoning) }
    var lineCodes by rememberSaveable { mutableStateOf(initial.lines.joinToString(",")) }
    var relation by rememberSaveable { mutableStateOf(initial.link) }
    var limit by rememberSaveable { mutableStateOf(initial.limit) }
    var help by rememberSaveable { mutableStateOf(initial.help) }
    var dictated by rememberSaveable { mutableStateOf(initial.dictated) }
    var first by remember { mutableStateOf(initial.initialAnswer) }
    var artwork by rememberSaveable { mutableStateOf(initial.artwork) }
    val focus = LocalFocusManager.current
    var drawing by remember { mutableStateOf(false) }
    var changingArt by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var submitted by rememberSaveable { mutableStateOf(false) }
    var askKey by remember { mutableStateOf(false) }
    val history = e.kind == Kind.HISTORY
    val codes = lineCodes.split(",").filter { it.isNotBlank() }
    val work = Work(response, why, codes, relation, limit, help, artwork, dictated, first)
    val latest by rememberUpdatedState(work)
    val date = remember(e.id) { e.attempts.lastOrNull()?.id }
    val saved = remember { e.version }
    val allowsArtwork = !history && (!e.isRule || (v == 1 && !e.isDemo))
    val canSend =
        !changingArt &&
            (response.isNotBlank() || (allowsArtwork && artwork.isNotBlank())) &&
            (!history ||
                (codes.any { it.startsWith("甲") } &&
                    codes.any { it.startsWith("乙") } &&
                    relation.isNotBlank() &&
                    limit.isNotBlank()))
    fun persist(w: Work) {
        if (submitted || changingArt || (w == Work() && initial == Work() && e.draft == null))
            return
        vm.edit(e) { old ->
            if (old.attempts.lastOrNull()?.id != date || old.version != saved || old.hidden) old
            else
                old.copy(
                    draft = w.inheritAid(old.draft?.takeIf { old.draftVariant == v }).takeUnless { it == Work() },
                    draftVariant = v,
                    seenKeys =
                        if (v == 0 && w.help == Aid.EXAMPLE) old.seenKeys + saved else old.seenKeys,
                )
        }
    }
    fun putDrawing(bytes: suspend () -> ByteArray) {
        if (changingArt || submitted) return
        changingArt = true
        vm.job {
            try {
                val name = "drawing-" + uid()
                val content = withContext(Dispatchers.Default) { bytes() }
                val replacement = latest.copy(artwork = name)
                edit(e.id, name to content) { old ->
                    check(
                        old.version == saved &&
                            old.attempts.lastOrNull()?.id == date &&
                            !old.hidden,
                    )
                    old.copy(draft = replacement.inheritAid(old.draft?.takeIf { old.draftVariant == v }), draftVariant = v)
                }
                artwork = name
            } finally {
                changingArt = false
            }
        }
    }
    val picker =
        androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.GetContent(),
        ) { uri ->
            if (uri != null)
                putDrawing {
                    val bytes = Paper.import(ctx, uri)
                    check(!Paper.isPdf(bytes))
                    Paper.jpg(Paper.decode(ctx, bytes).bitmap)
                }
        }
    LaunchedEffect(work) {
        if (!submitted) {
            delay(450)
            persist(work)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { persist(latest) }
    DisposableEffect(e.id) { onDispose { persist(latest) } }
    fun assistance(a: Aid) {
        val next = work.withAid(a)
        help = next.help
        first = next.initialAnswer
        persist(next)
    }
    fun submit() {
        if (submitted || !canSend) return
        submitted = true
        vm.job {
            var completed = false
            try {
                var attempt = ""
                edit(e.id) { old ->
                    check(old.attempts.lastOrNull()?.id == date && old.version == saved)
                    Practice.submit(old, work, v).also { attempt = it.attempts.last().id }
                }
                completed = true
                if (vm.route.place == Place.TEST && vm.route.id == e.id)
                    vm.replace(Place.RESULT, e.id, attempt)
            } finally {
                if (!completed) submitted = false
            }
        }
    }
    FlowPage(
        vm,
        if (v == 1) "换个情境" else "先自己试一次",
        actions = {
            Link("稍后继续") {
                persist(work)
                vm.back()
            }
        },
        footer = {
            Foot {
                Action(
                    if (submitted) "保存中" else "提交作答",
                    Modifier.fillMaxWidth(),
                    enabled = canSend && !submitted,
                ) {
                    submit()
                }
            }
        },
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Chip(if (v == 1) "换题复测" else e.kind.label)
            Chip(
                help.label,
                if (help == Aid.NONE) Celery else Sand,
                if (help == Aid.NONE) Pine else Ochre,
            )
            if (e.sample) Chip("示例", Lilac, Purple)
        }
        if (v == 1 && e.attempts.lastOrNull()?.onDay == vm.today)
            Caption("这是提前练习，今天完成的两次作答不会被计作跨日验证。")
        if (history) {
            val reading = Lessons.history[v]
            Head(reading.topic, 21)
            Body(reading.question, 15, Sub)
            Caption("虚构教学材料。请在甲、乙两篇中各选至少一句，可多选。")
            reading.sentences
                .groupBy { it.code.take(1) }
                .forEach { (group, rows) ->
                    Panel(pad = 12, gap = 7) {
                        Label("报道 $group", 16, Pine)
                        rows.forEach { s ->
                            val checked = s.code in codes
                            Row(
                                Modifier.fillMaxWidth()
                                    .clip(Mini)
                                    .background(if (checked) Bud else Milk)
                                    .semantics { selected = checked }
                                    .clickable {
                                        lineCodes =
                                            (if (checked) codes - s.code else codes + s.code)
                                                .joinToString(",")
                                    }
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.spacedBy(9.dp),
                            ) {
                                Icon(
                                    if (checked) Icons.Outlined.CheckCircle
                                    else Icons.Outlined.RadioButtonUnchecked,
                                    if (checked) "已选 ${s.code}" else "选中 ${s.code}",
                                    Modifier.size(21.dp),
                                    Pine,
                                )
                                Body("${s.code}  ${s.text}", 15)
                            }
                        }
                    }
                }
            Field(relation, { relation = it }, "原句之间的关系", "哪些说法来自同一个人？哪些是独立记录？", 3)
            Field(response, { response = it }, "你的判断", "引用句号编号，说明这些材料能支持什么。", 3)
            Field(limit, { limit = it }, "还有什么无法确定？", "说明局限，或写下还缺的证据。", 2)
            if (!canSend) Caption("选好原句，写下来源关系、判断和限制即可提交。允许暂缓结论。")
        } else {
            if (e.isDemo)
                Panel(bg = Bud, gap = 8) {
                    Label(
                        if (e.kind == Kind.RATIO) if (v == 0) "月度销量" else "图书馆借阅量" else "阅读代码",
                        15,
                        Pine,
                    )
                    if (e.kind == Kind.RATIO) {
                        val data =
                            if (v == 0)
                                listOf("去年 3 月" to "120", "今年 2 月" to "120", "今年 3 月" to "132")
                            else listOf("去年 5 月" to "500", "今年 4 月" to "400", "今年 5 月" to "460")
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            data.forEach { (label, n) ->
                                Column(
                                    Modifier.weight(1f)
                                        .clip(Mini)
                                        .background(PaperWhite)
                                        .padding(vertical = 13.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Body(label, 12, Sub)
                                    Head(n, 22, color = Night)
                                    Body(if (v == 0) "件" else "册", 12, Sub)
                                }
                            }
                        }
                    } else
                        Text(
                            Lessons.material(e, v),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 15.sp,
                            lineHeight = 25.sp,
                            color = Ink,
                        )
                }
            Head(Lessons.prompt(e, v), if (Lessons.prompt(e, v).length > 60) 18 else 21)
            if (v == 0 && e.kind == Kind.COVER) StoredPage(vm, e, covered = help != Aid.EXAMPLE)
            Field(
                response,
                { response = it },
                if (e.kind == Kind.RATIO) "增长率（%）" else "我的答案",
                if (e.kind == Kind.RATIO) "可以直接填百分数" else "尝试用自己的话回答",
                if (e.isRule && (v == 0 || e.isDemo)) 1 else 3,
                max = 2500,
            )
            AnswerCapture(vm, response) {
                response = it
                dictated = true
            }
            if (dictated) Caption("本次采用过口述，仍可在答案框修改。")
            Field(
                why,
                { why = it },
                if (e.kind == Kind.RATIO) "比较依据 · 可选" else "理由与步骤 · 可选",
                if (e.kind == Kind.RATIO) "哪一个月作分母？" else "写下关键过程",
                lines = 2,
            )
        }
        if (!history) {
            if (artwork.isNotBlank()) {
                Label("随答卷保存的图", 14)
                StoredPage(vm, e.copy(anchor = Anchor(image = artwork)))
                Caption("附图只在本机。此条暂停同步，其他设备保留此前文字。")
                AnswerCapture(vm, response, artwork) { response = it }
                Link("移除附图") {
                    artwork = ""
                    persist(work.copy(artwork = ""))
                }
            } else if (changingArt) Caption("正在加密保存图片…")
            else {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Link("手写推导") {
                        focus.clearFocus(force = true)
                        drawing = true
                    }
                    Link("附作品图片") {
                        focus.clearFocus(force = true)
                        picker.launch("image/*")
                    }
                }
                Caption(if (allowsArtwork) "本题可直接交图，交卷后对照自评。图片只保存在本机。" else "附图仅供回看，本机规则只检查文字答案。")
            }
        }
        if (help != Aid.NONE) Notice(Lessons.hint(e, v), "一步提示", Sand, Icons.Outlined.Lightbulb)
        if (help == Aid.EXAMPLE && Lessons.key(e, v).isNotBlank()) Notice(Lessons.key(e, v), "参考讲解")
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            LightAction(
                "提示一步",
                Modifier.weight(1f),
                Icons.Outlined.Lightbulb,
                enabled = help == Aid.NONE,
            ) {
                assistance(Aid.HINT)
            }
            if (Lessons.key(e, v).isNotBlank() || (v == 0 && e.kind == Kind.COVER))
                LightAction("看讲解", Modifier.weight(1f), enabled = help != Aid.EXAMPLE) {
                    askKey = true
                }
        }
        Caption("查看帮助会如实记在本次记录中，不扣分。中途退出会保留填写进度。")
    }
    if (drawing)
        Handwriting(
            { bitmap ->
                drawing = false
                putDrawing { Paper.jpg(bitmap) }
            },
            { drawing = false },
            answer = true,
        )
    if (askKey)
        Confirm("现在查看讲解？", "可以继续作答，这次会标为“看过讲解”。", "查看", close = { askKey = false }) {
            assistance(Aid.EXAMPLE)
        }
}

@Composable
fun Results(vm: StudyModel, e: Entry, aid: String) {
    val a = e.attempts.firstOrNull { it.id == aid } ?: return
    val g = e.grade(a)
    val current =
        a.id == e.attempts.lastOrNull()?.id &&
            a.version == e.version &&
            e.accessible &&
            !e.reviewSource &&
            !e.hidden
    val cloze =
        current &&
            e.kind == Kind.CLOZE &&
            a.variant == 0 &&
            !e.invalid(a) &&
            a.objection.isBlank() &&
            e.answer.isNotBlank() &&
            g.result in listOf(Result.OK, Result.BAD)
    val previous =
        if (cloze)
            e.attempts.getOrNull(e.attempts.lastIndex - 1)?.takeIf {
                it.version == a.version &&
                    it.variant == 0 &&
                    it.prompt == a.prompt &&
                    it.objection.isBlank() &&
                    !e.invalid(it) &&
                    e.grade(it).result == Result.BAD
            }
        else null
    var rehearsal by remember(aid, e.version) { mutableStateOf(false) }
    var rewritten by remember(aid, e.version) { mutableStateOf("") }
    var corrected by remember(aid, e.version) { mutableStateOf(false) }
    var off by remember(aid, e.version) { mutableStateOf(false) }
    if (rehearsal && cloze && g.result == Result.BAD) {
        androidx.activity.compose.BackHandler {
            rehearsal = false
            rewritten = ""
        }
        FlowPage(vm, "当场订正") {
            Head(a.prompt, 22)
            Caption("只练这一次，不改原答、复习时间或独立作答记录。")
            Field(
                rewritten,
                {
                    rewritten = it
                    off = false
                },
                "重新写下原词",
                lines = 2,
                max = 1200,
            )
            if (off) Notice("仍有差别。请检查大小写和词中空格。", tone = Sand)
            Action("核对订正", enabled = rewritten.isNotBlank()) {
                if (Grader.exact(e.answer, rewritten).result == Result.OK) {
                    rehearsal = false
                    corrected = true
                    rewritten = ""
                } else off = true
            }
            Link("返回本次反馈") {
                rehearsal = false
                rewritten = ""
            }
        }
        return
    }
    var details by rememberSaveable(aid) { mutableStateOf(false) }
    var explain by rememberSaveable(aid) { mutableStateOf(false) }
    var follow by rememberSaveable(aid) { mutableStateOf("") }
    var editing by rememberSaveable { mutableStateOf(false) }
    var objection by rememberSaveable { mutableStateOf(a.objection) }
    var samples by remember { mutableStateOf(false) }
    val wait = current && g.probe == Probe.OFFER && a.objection.isBlank()
    fun change(transform: (Attempt) -> Attempt) {
        vm.edit(e) { old ->
            val last = old.attempts.last()
            if (last.id == a.id && last.version == old.version)
                Practice.change(old, transform(last))
            else old
        }
    }
    FlowPage(
        vm,
        "作答记录",
        footer = {
            Foot {
                LightAction("回到疑问", Modifier.weight(1f)) { vm.item(e.id) }
                if (wait)
                    LightAction("先跳过", Modifier.weight(1f)) { change { Grader.follow(it, null) } }
                else
                    Action(if (e.sample) "回到示例" else "回到复习", Modifier.weight(1f)) {
                        if (e.sample) {
                            vm.home()
                            vm.go(Place.SAMPLES)
                        } else vm.home(Place.REVIEW)
                    }
            }
        },
    ) {
        Head(
            when {
                wait -> "数字答对了，你比较的是哪个月？"
                e.invalid(a) -> "旧题已退出判断"
                a.objection.isNotEmpty() -> "已标记，等待核实"
                g.reason == Reason.WRONG && g.result == Result.OK -> "数字对了，再看比较对象"
                g.result == Result.OK && g.reason == Reason.MISSING -> "结果正确，依据待确认"
                g.result == Result.OPEN -> "留下判断，对照依据"
                else -> g.result.label
            },
            23,
        )
        if (!wait)
            Panel(bg = if (g.result == Result.BAD || g.reason == Reason.WRONG) Sand else Bud) {
                Body(g.detail)
                if (a.follow.isNotBlank()) Caption("补充说明  ·  ${a.follow}")
                if (a.objection.isNotBlank()) Caption("我的异议  ·  ${a.objection}")
                if (a.mistake.isNotBlank()) Caption("我想再看  ·  ${a.mistake}  ${a.takeaway}")
                if (a.submitted.help != Aid.NONE) Caption(a.submitted.help.label + " · 本次记录会保留帮助情况")
            }
        if (wait)
            Panel {
                Caption("一次可选追问 · 两个月的数值碰巧一样，只看数字还分不清。")
                Label(Lessons.probe(a.variant), 17)
                if (!explain) {
                    Action("说说理由", Modifier.fillMaxWidth()) { explain = true }
                    Caption("可以先跳过，不会因此新增复习。")
                } else {
                    Field(follow, { follow = it }, "会变吗？为什么？", lines = 2)
                    Action("提交解释", Modifier.fillMaxWidth(), enabled = follow.isNotBlank()) {
                        change { Grader.follow(it, follow.trim()) }
                    }
                }
            }
        if (cloze) {
            if (previous != null) {
                Label("对照上次错误")
                Caption(formatTime(previous.at) + " · " + previous.submitted.help.label)
                Body("上次写成　" + previous.submitted.response)
                if (previous.mistake.isNotBlank())
                    Caption(previous.mistake + "　" + previous.takeaway)
            }
            if (previous != null || g.result == Result.BAD) {
                Body("本次作答　" + a.submitted.response)
                if (g.result == Result.BAD) {
                    Label("讲义原词　" + e.answer, 16, Pine)
                    if (corrected) Caption("本次订正相符。首次答卷和复习安排未改。")
                    else
                        LightAction("遮住原词再写一次") {
                            off = false
                            rewritten = ""
                            rehearsal = true
                        }
                }
            }
        }
        Link(if (details) "收起判断依据" else "查看判断依据") { details = !details }
        if (details)
            Panel {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Chip(a.submitted.help.label, if (a.submitted.help == Aid.NONE) Bud else Sand)
                    Chip(if (g.result == Result.OPEN) "个人复核" else "本机规则", Sky, Ocean)
                    Chip("原版 v${a.version}", MilkyTag, Sub)
                }
                if (wait) Body(g.detail)
                if (a.original != g) Caption("初次反馈  ·  ${a.original.detail}")
                Caption(formatTime(a.at) + "  ·  " + if (a.variant == 0) "最初情境" else "换题情境")
                Label(a.prompt)
                if (a.submitted.lines.isNotEmpty())
                    Caption("你选了 " + a.submitted.lines.joinToString("、"))
                if (e.kind == Kind.HISTORY)
                    Lessons.history[a.variant]
                        .sentences
                        .filter { it.code in a.submitted.lines }
                        .forEach { Caption(it.code + "  " + it.text) }
                Separation()
                Label("我的作答", 14, Pine)
                if (a.submitted.response.isNotBlank()) Body(a.submitted.response)
                if (e.accessible && !e.reviewSource && !e.hidden) {
                    if (a.submitted.artwork.isNotEmpty()) AttachedAnswer(vm, e, a)
                    AnswerTrace(e, a)
                }
                listOf(a.submitted.reasoning, a.submitted.link, a.submitted.limit)
                    .filter { it.isNotEmpty() }
                    .forEach { Body(it, 14, Sub) }
                if (!wait && e.accessible && !e.invalid(a) && !e.reviewSource) {
                    if (e.kind == Kind.COVER && a.variant == 0) StoredPage(vm, e)
                    val paired = a.alternate
                    val answer = paired?.reference ?: Lessons.key(e, a.variant)
                    if (paired != null) {
                        Caption("出题依据 · " + paired.origin)
                        Body(paired.focus, 14, Sub)
                        if (paired.version != e.version) Notice("这是提交时的换题参考，原始材料现已更新。", tone = Sand)
                    }
                    if (answer.isNotBlank()) {
                        Separation()
                        Label("参考依据 · v${paired?.version?:e.version}", 14, Pine)
                        Body(answer)
                    } else if (e.source.isNotBlank()) {
                        Separation()
                        Label("材料原文", 14, Pine)
                        Body(e.source)
                    }
                    LightAction(
                        "回到原文",
                        Modifier.fillMaxWidth(),
                        Icons.AutoMirrored.Outlined.MenuBook,
                    ) {
                        vm.go(Place.SOURCE, e.id)
                    }
                }
            }
        if (e.kind == Kind.RATIO && !wait && e.accessible) ConditionLab(a.variant)
        if (e.kind == Kind.HISTORY && e.accessible) {
            Panel(bg = Sand) {
                Label("逐项复看", 16, Ochre)
                Body("① 能区分转述与独立来源吗？\n② 每个主张能指到原句吗？\n③ 说明了材料的局限吗？")
                Caption("只检查引用结构，不按立场判分。最终判断由你或教师复核。")
                Link(if (samples) "收起样例" else "看两份不同立场的例答") { samples = !samples }
                if (samples)
                    Lessons.history[a.variant].examples.forEachIndexed { n, x ->
                        Body("${n+1}. $x")
                    }
            }
        }
        if (!wait && current) {
            Label("你现在感觉如何？")
            if (
                g.result == Result.BAD ||
                    g.reason == Reason.WRONG ||
                    a.reflection in listOf(Reflection.AGAIN, Reflection.WEAK)
            )
                MistakeEditor(a) { name, summary ->
                    change { it.copy(mistake = name, takeaway = summary) }
                }
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Reflection.entries.forEach { v ->
                    Choose(v.label, a.reflection == v) { change { it.copy(reflection = v) } }
                }
            }
            Caption("这是自评。独立完成与跨日表现会另行记录。")
        }
        if (current) {
            Link(if (editing) "收起" else "反馈有误？写下你的判断") { editing = !editing }
            if (editing)
                Panel {
                    Field(objection, { objection = it }, "我的说明", "记录分歧后，先暂停用这次结果做判断。", 2)
                    Action("标为待核实", enabled = objection.isNotBlank()) {
                        change { it.copy(objection = objection) }
                        editing = false
                    }
                    if (a.objection.isNotEmpty())
                        Link("撤回异议") {
                            change { it.copy(objection = "") }
                            editing = false
                        }
                }
        }
        if (!wait && e.accessible && !e.reviewSource && !e.hidden) Schedule(vm, e)
    }
}

@Composable
private fun MistakeEditor(a: Attempt, save: (String, String) -> Unit) {
    var reason by rememberSaveable(a.id) { mutableStateOf(a.mistake) }
    var tip by rememberSaveable(a.id) { mutableStateOf(a.takeaway) }
    Panel(gap = 7) {
        Label("刚才卡在哪里？", 15)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listOf("概念混淆", "漏掉条件", "记忆偏差", "计算失误", "先修知识", "推理", "漏写依据", "其他").forEach { t ->
                Choose(t, reason == t) { reason = t }
            }
        }
        Field(tip, { tip = it }, "下次提醒自己", "用一句话写下刚才的发现", 2, max = 400)
        if (reason != a.mistake || tip != a.takeaway)
            Link("保存这次反思") { save(reason.ifBlank { "其他" }, tip.trim()) }
        else if (a.mistake.isNotBlank()) Caption("已保留在这次答卷中，复测前不展示。")
    }
}

val MilkyTag = Color(0xFFEBEFE9)

@Composable
fun Schedule(vm: StudyModel, e: Entry) {
    val context = LocalContext.current
    fun personal(d: Long) {
        vm.edit(e) { it.plan(Origin.PERSONAL, d) }
    }
    fun datePicker(shiftPending: Boolean = false) {
        val d = (e.due ?: vm.today + 1).date()
        DatePickerDialog(
                context,
                { _, y, m, x ->
                    val target = LocalDate.of(y, m + 1, x).toEpochDay()
                    if (shiftPending) vm.edit(e) { it.moveDue(target) } else personal(target)
                },
                d.year,
                d.monthValue - 1,
                d.dayOfMonth,
            )
            .show()
    }
    Panel(gap = 8) {
        Label("下一次复习")
        if (e.plans.isEmpty()) Caption("尚未安排。可以自己决定什么时候再看。")
        e.plans.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Label(
                        if (p.origin == Origin.RETEST && !e.canVary) "原题复测" else p.origin.label,
                        14,
                        Pine,
                    )
                    Caption(
                        "${p.due.date()} · " +
                            (p.done?.let { "已于 ${it.date()} 完成" } ?: dayName(p.due, vm.today)),
                    )
                }
                Link(if (p.origin == Origin.STAR) "取消收藏" else "取消这项", color = Sub) {
                    vm.edit(e) { it.cancel(p.origin) }
                }
            }
        }
        if (e.plans.size > 1) Caption("同一道题只展示一次。可以分别取消各个原因，保留其他日期。")
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Link("加入明天") { personal(vm.today + 1) }
            Link("自选日期") { datePicker() }
            if (e.plans.any { it.done == null }) Link("未完成项统一改期") { datePicker(true) }
            Link(if (e.starred) "已收藏" else "收藏复习") {
                if (!e.starred) vm.edit(e) { it.plan(Origin.STAR, it.due ?: vm.today + 1) }
                else vm.notice("可在上方取消收藏。")
            }
        }
    }
}
