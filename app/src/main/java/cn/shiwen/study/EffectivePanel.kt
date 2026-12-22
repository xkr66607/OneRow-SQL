package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.delay

private fun checkedAt(at: Long) = formatTime(at, "yyyy年M月d日 HH:mm")

private fun RuleJob.title(): String =
    when {
        edition == "old" -> "本项仍适用旧版"
        live?.action == "new" -> "本项已选新版"
        live?.action == "old" -> "本项已选沿用旧版"
        live?.action == "later" -> "稍后核对 · " + checkedAt(requireNotNull(live).until)
        notify -> "规则待核对"
        else -> "未选择版本"
    }

@Composable
private fun RuleDate(name: String, value: String, set: (String) -> Unit) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Field(value, set, name, "YYYY-MM-DD", max = 10) }
        Link("日历") {
            val day = if (Agenda.validDay(value)) LocalDate.parse(value) else LocalDate.now()
            DatePickerDialog(
                    ctx,
                    { _, y, m, d -> set(LocalDate.of(y, m + 1, d).toString()) },
                    day.year,
                    day.monthValue - 1,
                    day.dayOfMonth,
                )
                .show()
        }
    }
}

@Composable
private fun RulePair(vm: StudyModel, state: RuleState) {
    val a = state.before
    val b = state.after
    val diff = if (a != null && b != null) changedPhrases(a.text, b.text) else null
    for ((index, piece) in listOf(a, b).withIndex()) {
        val edition = if (index == 0) state.rule.before else state.rule.after
        val name = if (index == 0) "旧版" else "新版"
        Panel(bg = if (index == 0) Sand else Celery, pad = 12, gap = 6) {
            Label(name + " · " + edition.since + " 生效")
            Caption(edition.published + " 发布")
            if (piece == null) Caption("此版原件不可用，不再显示原句。")
            else {
                if (diff == null) Body(piece.text)
                else
                    Text(
                        buildAnnotatedString {
                            append(diff.prefix)
                            withStyle(
                                SpanStyle(
                                    fontWeight = FontWeight.Bold,
                                    background = PaperWhite,
                                    color = if (index == 0) Ochre else Pine,
                                ),
                            ) {
                                append(if (index == 0) diff.old else diff.fresh)
                            }
                            append(diff.suffix)
                        },
                        color = Ink,
                    )
                Caption("第 " + (edition.line + 1) + " 段 · " + checkedAt(piece.source.at) + " 记录")
                Link(piece.source.title.take(80)) {
                    vm.go(
                        if (piece.source.kind == "card") Place.ITEM else Place.AGENDA,
                        piece.source.source,
                    )
                }
            }
        }
    }
}

private data class DaySource(
    val key: String = "",
    val line: Int = 0,
    val posted: String = "",
    val starts: String = "",
) {
    fun edition(doc: RuleSource) = doc.edition(line, posted, starts)
}

private fun RuleEdition?.draftDay() =
    if (this == null) DaySource() else DaySource(key, line, published, since)

@Composable
private fun SourcePick(
    label: String,
    sources: List<RuleSource>,
    draft: DaySource,
    locked: Boolean,
    update: (DaySource) -> Unit,
) {
    val doc = sources.find { it.key == draft.key }
    var show by remember { mutableStateOf(false) }
    var find by remember { mutableStateOf("") }
    var parts by remember(draft.key) { mutableStateOf(false) }
    val rows = remember(doc) { doc?.linesOf().orEmpty() }
    Head(label, 19)
    if (!locked) Link(label + "来源") { show = !show }
    if (show && !locked) {
        Field(find, { find = it }, "查找" + label + "材料或通知", max = 90)
        val options = sources.filter {
            it.title.contains(find.trim(), true) || it.text.contains(find.trim(), true)
        }
        options.take(24).forEach { s ->
            Choose(s.title.take(72) + " · " + checkedAt(s.at), s.key == draft.key) {
                update(draft.copy(key = s.key, line = 0))
                show = false
            }
        }
        if (options.size > 24) Caption("先显示 24 条，可以按标题或内容查找。")
        if (options.isEmpty()) Caption("没有找到有权使用的普通资料或手填通知。")
    }
    if (doc != null) {
        Caption(doc.title.take(80))
        rows.getOrNull(draft.line)?.let { Body(it) }
        if (rows.size > 1 && !locked) {
            Link(label + "依据段落") { parts = !parts }
            if (parts) {
                var query by remember { mutableStateOf("") }
                Field(query, { query = it }, "查找" + label + "原句", max = 100)
                val hits = rows.withIndex().filter { it.value.contains(query.trim(), true) }
                hits.take(24).forEach { (i, line) ->
                    Choose("第 " + (i + 1) + " 段 · " + line.take(64), i == draft.line) {
                        update(draft.copy(line = i))
                        parts = false
                    }
                }
                if (hits.size > 24) Caption("先显示 24 段，请缩小查找范围。")
            }
        }
    } else Caption("请选择一条普通资料或文字通知。")
    RuleDate(label + "发布日期", draft.posted) { update(draft.copy(posted = it)) }
    RuleDate(label + "生效日", draft.starts) { update(draft.copy(starts = it)) }
}

private fun Todo.ruleName() = date + " · " + course + " · " + kind + " · " + title

@Composable
private fun RuleEdit(
    vm: StudyModel,
    term: Term,
    sources: List<RuleSource>,
    previous: EffectiveRule?,
    busy: Boolean,
    save: (EffectiveRule) -> Unit,
) {
    val key = remember { previous?.id ?: uid() }
    var a by remember { mutableStateOf(previous?.before.draftDay()) }
    var b by remember { mutableStateOf(previous?.after.draftDay()) }
    var target by remember { mutableStateOf(previous?.anchor.orEmpty()) }
    var scopeTag by remember { mutableLongStateOf(previous?.scopeTag ?: 0L) }
    var selected by remember { mutableStateOf(previous?.targets.orEmpty()) }
    var whole by remember { mutableStateOf(previous?.whole == true) }
    var through by remember { mutableStateOf(previous?.through.orEmpty()) }
    var agree by remember { mutableStateOf(false) }
    var choose by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val srcA = sources.find { it.key == a.key }
    val srcB = sources.find { it.key == b.key }
    val anchor = term.tasks.find { it.id == target && it.scopeTag() == scopeTag }
    val error = ruleDateError(a.posted, a.starts, b.posted, b.starts, through)
    val draft =
        if (
            srcA == null ||
                srcB == null ||
                anchor == null ||
                error.isNotEmpty() ||
                (!whole && selected.isEmpty())
        )
            null
        else
            runCatching {
                EffectiveRule(
                    before = a.edition(srcA),
                    after = b.edition(srcB),
                    through = through,
                    anchor = target,
                    scopeTag = scopeTag,
                    whole = whole,
                    targets = if (whole) emptyList() else selected,
                    id = key,
                    enabled = previous?.enabled != false,
                    paused = previous?.paused == true,
                )
            }
                .getOrNull()
    val invalid = error.ifEmpty { draft?.editError(term, sources) ?: "请核对两个来源，选择相关任务。" }
    Body("先把两版原文放入资料，或使用手动拆过的文字通知。点选要对照的句子，发布日期以发布方标注为准。")
    SourcePick("旧版", sources, a, previous != null) {
        a = it
        agree = false
    }
    HorizontalDivider(color = Mist)
    SourcePick("新版", sources, b, previous != null) {
        b = it
        agree = false
    }
    Head("哪些安排受影响", 19)
    Link("范围基准任务") { choose = !choose }
    if (choose) {
        Field(query, { query = it }, "按课程或任务查找", max = 90)
        val options = term.tasks.filter { it.ruleName().contains(query.trim(), true) }
        options.take(24).forEach { t ->
            Choose(t.ruleName(), target == t.id) {
                target = t.id
                scopeTag = t.scopeTag()
                selected = listOf(t.id)
                whole = false
                agree = false
                choose = false
            }
        }
        if (options.size > 24) Caption("先显示 24 条，可输入课程和标题缩小范围。")
    }
    if (anchor != null) {
        Caption("只含 " + anchor.course + " 的“" + anchor.kind + "”。同名课请核对班级和学期，默认只跟进勾选项。")
        Toggle("本范围全部适用", whole, "包括后来新增的安排。") {
            whole = it
            agree = false
        }
        if (!whole) {
            var count by remember(target) { mutableIntStateOf(24) }
            val group = term.tasks.filter { anchor.sameRuleScope(it) }.sortedBy { it.date }
            group.take(count).forEach { t ->
                Toggle(
                    "适用 " + t.title + " " + t.date,
                    t.id in selected,
                    if (t.closed || t.done > 0L) "已结束" else "",
                ) { on ->
                    selected = if (on) selected + t.id else selected - t.id
                    agree = false
                }
            }
            if (group.size > count) Link("再看 24 条安排") { count += 24 }
        }
    }
    RuleDate("适用截止日（选填）", through) {
        through = it
        agree = false
    }
    if (previous != null) Caption("更正后按新日期重新核对每项选择。原通知、日程和来源不会被改写。")
    if (invalid.isNotEmpty()) Caption(invalid)
    else if (draft != null) {
        val state = draft.copy(enabled = true, paused = false).ruleState(term, sources)
        RulePair(vm, state)
        Label("生效后仍未到期的相关安排 · " + state.affected.size + " 项")
        state.affected.take(24).forEach { Caption(it.task.date + " · " + it.task.title) }
        if (state.affected.size > 24) Caption("预览前 24 项，保存后可查看其余安排。")
    }
    Toggle("我已逐句核对发布者、日期和适用范围", agree) { agree = it }
    Action(
        if (previous == null) "保存本机追踪" else "确认更正并重算",
        enabled = agree && !busy && invalid.isEmpty() && draft != null,
    ) {
        if (draft != null) save(draft.copy(verified = now(), updated = now()))
    }
}

@Composable
internal fun EffectivePanel(vm: StudyModel, s: Shelf, task: Todo? = null) {
    var view by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(LocalDate.now().toString()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    val term = s.term
    if (task != null && term.effective.isEmpty() && view == "") return
    val tick by
        produceState(now()) {
            while (true) {
                delay(30000)
                value = now()
            }
        }
    val today = LocalDate.now().toString()
    val needed = term.effective.isNotEmpty() || view != ""
    val sources = remember(s, needed) { if (needed) s.ruleSources() else emptyList() }
    val states =
        remember(sources, term, today, tick) {
            term.effective.map { it.ruleState(term, sources, today, tick) }
        }
    val state = states.find { it.rule.id == key }
    val rule = state?.rule
    fun open(name: String, id: String = "") {
        view = name
        key = id
        error = ""
    }
    fun change(
        prior: EffectiveRule?,
        validate: Boolean = false,
        build: (RuleState?) -> EffectiveRule?,
    ) {
        if (busy) return
        busy = true
        vm.job {
            try {
                var next: EffectiveRule? = null
                agenda { t ->
                    val live = shelf.value
                    val available = live.ruleSources()
                    val updated = build(prior?.ruleState(t, available))
                    if (validate && updated != null) {
                        val reason = updated.editError(t, available)
                        require(reason.isBlank()) { reason }
                    }
                    next = updated
                    t.recordRule(prior, updated)
                }
                open(if (next == null) "list" else "detail", next?.id.orEmpty())
            } catch (_: IllegalArgumentException) {
                error = "日期、任务或来源已变化，请重看适用范围。"
            } finally {
                busy = false
            }
        }
    }
    if (task == null) {
        val pending = states.flatMap { it.pending }.distinctBy { it.task.id }.size
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Link("规则变更") {
                day = today
                open("list")
            }
            Caption(
                if (pending > 0) "待核对 $pending 项" else "按生效日核对课程要求",
                color = if (pending > 0) Ochre else Sub,
            )
        }
    } else
        for (item in states) {
            val job = item.jobs.find { it.task.id == task.id } ?: continue
            if (
                item.inactive.isNotEmpty() ||
                    (job.live == null && !job.notify && job.edition == "new")
            )
                continue
            Caption(job.title() + " · " + item.rule.after.since + " 生效")
            Link("查看适用版本") {
                day = task.date
                open("detail", item.rule.id)
            }
        }
    if (view == "") return
    val title =
        when (view) {
            "new" -> "登记新旧规则"
            "edit" -> "更正日期与范围"
            "remove" -> "删除这条追踪？"
            else -> "规则变更"
        }
    AlertDialog(
        onDismissRequest = { if (!busy) open("") },
        title = { Head(title, 20) },
        text = {
            androidx.compose.runtime.key(view, key) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (error.isNotBlank()) Caption(error, color = Ochre)
                    when {
                        view == "new" || (view == "edit" && rule != null) -> {
                            val old = if (view == "edit") rule else null
                            RuleEdit(vm, term, sources, old, busy) { next ->
                                change(old, true) { next }
                            }
                        }
                        view == "remove" && rule != null -> {
                            Body("移除本机版本指针、范围与选择。原始资料、通知和任务不会被删除。")
                            Action("确认删除追踪", enabled = !busy) { change(rule) { null } }
                        }
                        view == "detail" && rule != null && state != null -> {
                            Link("全部追踪") { open("list") }
                            Label(state.anchor?.let { it.course + " · " + it.kind } ?: "范围已失效")
                            Caption(
                                (if (rule.whole) "同课程同类型全部安排" else "只跟进选中的安排") +
                                    if (rule.through.isNotEmpty()) " · 截至 " + rule.through else "",
                            )
                            Caption(
                                "上次本人核验 " +
                                    checkedAt(rule.verified) +
                                    " · " +
                                    state.inactive.ifEmpty { "本机追踪中" },
                            )
                            RulePair(vm, state)
                            RuleDate("按日期查版本", day) { day = it }
                            val edition = rule.editionOn(day)
                            val piece = if (edition == "new") state.after else state.before
                            Label(
                                when (edition) {
                                    "new" -> "这天适用新版"
                                    "old" -> "这天适用旧版"
                                    else -> "日期不在已登记的适用期内"
                                },
                            )
                            if (edition != null) Body(piece?.text ?: "原件不可用，请重新核验。")
                            if (state.inactive.isEmpty()) {
                                Head("受影响的未来任务 · " + state.affected.size + " 项", 18)
                                Caption("仅记录本项采用哪版，不改原文或截止日。稍后核对最多推迟一天，并在截止前恢复。")
                                var count by remember { mutableIntStateOf(16) }
                                state.affected.take(count).forEach { j ->
                                    Panel(bg = Celery, pad = 12, gap = 6) {
                                        Link(j.task.date + " · " + j.task.title) {
                                            vm.go(Place.AGENDA, j.task.id)
                                        }
                                        Label(j.title())
                                        val options =
                                            if (j.live != null) listOf("undo" to "重新选择")
                                            else
                                                listOf(
                                                    "new" to "本项用新版",
                                                    "old" to "本项沿用旧版",
                                                    "later" to "稍后核对",
                                                )
                                        for ((action, text) in options) LightAction(
                                            text,
                                            enabled = !busy,
                                        ) {
                                            change(rule) { current ->
                                                requireNotNull(current).applyChoice(j.task, action)
                                            }
                                        }
                                    }
                                }
                                if (state.affected.size > count) Link("再看 16 项") { count += 16 }
                            }
                            HorizontalDivider(color = Mist)
                            if (state.before != null && state.after != null)
                                Link("更正日期与范围") { open("edit", rule.id) }
                            if (state.error.isEmpty())
                                Link(if (rule.paused) "已核对来源，恢复" else "暂停来源") {
                                    change(rule, rule.paused) {
                                        rule.copy(
                                            paused = !rule.paused,
                                            verified = if (rule.paused) now() else rule.verified,
                                            updated = now(),
                                        )
                                    }
                                }
                            if (rule.enabled || state.error.isEmpty())
                                Link(if (rule.enabled) "退订本规则" else "重新订阅") {
                                    change(rule, !rule.enabled) {
                                        rule.copy(enabled = !rule.enabled, updated = now())
                                    }
                                }
                            Link("删除追踪", color = Ochre) { open("remove", rule.id) }
                        }
                        else -> {
                            Body("核对自己保存的两版校规、考纲或通知。在本机日程提示受影响的待办，不联网抓取。")
                            Action(
                                "登记新旧规则",
                                enabled =
                                    sources.isNotEmpty() &&
                                        term.tasks.isNotEmpty() &&
                                        states.size < 48,
                            ) {
                                open("new")
                            }
                            if (sources.isEmpty()) Caption("请先在资料中保存原文，或通过“拆通知”添加文字通知。")
                            if (term.tasks.isEmpty())
                                Link("先登记一条日程") { vm.go(Place.AGENDA, "notice") }
                            if (states.size >= 48) Caption("已达 48 条，请先清理不再需要的追踪。")
                            states.forEach { row ->
                                Panel(bg = Celery, pad = 12, gap = 6) {
                                    Label(
                                        row.anchor?.let { it.course + " · " + it.kind } ?: "范围已失效",
                                    )
                                    Caption(
                                        row.rule.after.since +
                                            " 生效 · " +
                                            row.inactive.ifEmpty {
                                                "待核对 " + row.pending.size + " 项"
                                            },
                                    )
                                    Link("对照版本与任务") { open("detail", row.rule.id) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(enabled = !busy, onClick = { open("") }) { Text("关闭") } },
        dismissButton = {
            if (view == "new" || view == "edit" || view == "remove")
                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (rule != null) open("detail", rule.id) else open("list")
                    },
                ) {
                    Text(if (view == "remove") "取消" else "放弃编辑")
                }
        },
    )
}
