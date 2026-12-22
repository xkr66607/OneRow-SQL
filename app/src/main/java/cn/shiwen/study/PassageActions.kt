package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import java.time.LocalDate

@Composable
fun TextActions(
    vm: StudyModel,
    s: Shelf,
    title: String,
    text: String,
    source: String,
    topic: String = "",
    start: Int = 0,
    end: Int = 0,
) {
    if (text.isBlank() || text.length > 50000) return
    val entry =
        remember(title, text, source) {
            Entry(
                course = "章节摘录",
                question = title.take(2000),
                source = text,
                anchor = Anchor(fileLabel = source.take(2000)),
            )
        }
    val old =
        s.active.find {
            !it.protected &&
                !it.sample &&
                !it.reviewSource &&
                it.accessible &&
                it.course == entry.course &&
                it.source == text &&
                it.question == entry.question &&
                it.anchor == entry.anchor
        }
    val selected = remember(entry, start, end) { KeywordReview.pinpoint(entry, start, end) }
    key(start, end) {
        InlinePassage(
            vm,
            s,
            old ?: entry,
            selected?.segment ?: 0,
            old?.note.orEmpty(),
            topic,
            old == null,
            selected,
        )
    }
}

@Composable
fun PassageActions(vm: StudyModel, s: Shelf, e: Entry, segment: Int = 0, note: String = e.note) {
    if (!e.accessible || e.sample || e.hidden || e.reviewSource || e.source.isBlank()) return
    if (e.protected) PrivateActions(vm, e, segment, note)
    else InlinePassage(vm, s, e, segment, note, "", false)
}

@Composable
private fun InlinePassage(
    vm: StudyModel,
    s: Shelf,
    e: Entry,
    segment: Int,
    note: String,
    topic: String,
    created: Boolean,
    chosen: LineFocus? = null,
) {
    val lines = remember(e.source) { Tutor.lines(e) }
    var index by rememberSaveable(e.id, e.version, segment) { mutableIntStateOf(segment) }
    var open by rememberSaveable(e.id) { mutableStateOf(false) }
    var skipped by rememberSaveable(e.id) { mutableStateOf(false) }
    val pin = Pinpoint.from(e, index)
    val line = lines.getOrNull(index) ?: return
    val selected = chosen?.takeIf { it.segment == index }?.word
    val words =
        remember(line, selected) {
            (listOfNotNull(selected) + KeywordReview.terms(line.text)).distinctBy {
                line.text.substring(it.begin, it.end)
            }
        }
    val route = remember(line) { KeywordReview.ordered(line.text) }
    val preference =
        s.projects
            .find { p ->
                p.preference.isNotEmpty() &&
                    if (topic.isNotBlank()) CourseOrigin.sameTopic(topic, p.topic)
                    else
                        p.topic.isBlank() &&
                            (p.origin?.id == e.id ||
                                (!created &&
                                    e.course != "我的学习" &&
                                    p.origin?.lookup(s)?.course == e.course))
            }
            ?.preference
    val current = s.projects.find { !it.archived && it.retrieval != null && it.origin == pin }
    val pending =
        s.projects.find {
            val other = it.rounds.singleOrNull()?.ref
            !it.archived &&
                it.kind == ActivityKind.INQUIRY &&
                other != null &&
                other.id != pin.id &&
                other.lookup(s) != null
        }
    fun start(p: Project, old: Project? = null) {
        if (vm.creatingProject) return
        vm.creatingProject = true
        val from = vm.route
        vm.job {
            try {
                val guided = if (topic.isNotBlank()) p.copy(topic = topic) else p
                val r = guided.retrieval
                val ready = if (r != null) guided.copy(retrieval = r.onOpen()) else guided
                retainStudy(ready, e, note, created, old)
                if (vm.route == from) vm.go(Place.PROJECT, p.id)
            } finally {
                vm.creatingProject = false
            }
        }
    }
    fun recall(gaps: List<WordGap>) {
        val earlier =
            s.projects.find { project ->
                val targets = project.retrieval?.cues?.map { it.copy(due = null) }
                !project.archived && project.origin == pin && targets == gaps
            }
        val mode = if (gaps.size == 3) "route" else if (preference == "card") "card" else "cloze"
        start(earlier ?: KeywordReview.project(pin, topic, gaps, mode), earlier)
    }
    fun compare(previous: Project?) {
        val p = previous ?: Project(ActivityKind.INQUIRY, origin = pin, topic = topic)
        val origins = listOfNotNull(previous?.rounds?.firstOrNull()?.ref, pin)
        val state = if (created) s.copy(items = listOf(e) + s.items) else s
        start(p.addEvidence(state, origins), previous)
    }
    val hide = skipped || preference == "off"
    Column(
        Modifier.fillMaxWidth().background(Bud, Mini).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Label(if (!hide && words.isNotEmpty()) "遮住关键词，试着想起来" else "从这句开始", 16)
        if (chosen?.segment == index)
            Caption(
                when {
                    chosen.spansLines -> "已选多句，对照和自测从首句开始，可换下一句。"
                    selected != null -> "优先遮住刚才划出的词，保留上下文。"
                    else -> "已定位划选的原句。"
                },
            )
        if ((!hide || open) && words.isNotEmpty()) {
            Caption("主动回忆 · 点一个词就能自测。" + if (created) "选择后保存本节摘录，开启学习库同步后可同步。" else "按原件这版核对。")
            Choices(
                words.take(if (open) 16 else 4).map { line.text.substring(it.begin, it.end) },
                -1,
            ) { i ->
                recall(listOf(words[i]))
            }
            if (route.isNotEmpty()) Link("三项按顺序记 · 试试空间联想") { recall(route) }
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Link(if (pending == null) "加入对照" else "加入上次对照") { compare(pending) }
            if (pending != null) Link("另存一组") { compare(null) }
            Link(if (open) "收起" else line.id + " · 换一句") { open = !open }
        }
        pending?.rounds?.firstOrNull()?.ref?.lookup(s)?.let {
            Caption("上次只存了一句 · " + it.question.take(30))
        }
        if (current != null) Link("继续上次回忆") { start(current, current) }
        if (open) {
            LineSelect(lines, index, selectWord = { recall(listOf(it)) }) { index = it }
            if (preference != "off")
                Link(if (skipped) "恢复建议" else "本次跳过") {
                    skipped = !skipped
                    open = false
                }
        }
    }
}

@Composable
fun KeywordPanel(vm: StudyModel, s: Shelf, p: Project, update: ProjectWriter) {
    val pin = p.origin ?: return
    val r = p.retrieval ?: return
    val page = pin.excerpt(s)
    val text = page?.text.orEmpty()
    val answer = r.answer(text)
    if (page == null || answer.isBlank()) {
        Notice("原件已更改、删除或受限，暂停回忆。原来的作答统计保留。", tone = Sand)
        return
    }
    val ctx = LocalContext.current
    fun write(edit: (KeywordReview) -> KeywordReview) = update { q ->
        val current = q.retrieval
        if (
            current == null ||
                q.origin != pin ||
                current.active != r.active ||
                current.log.size != r.log.size
        )
            q
        else q.copy(retrieval = edit(current))
    }
    val at = r.active
    val last = r.log.firstOrNull()
    val route = r.mode == "route"
    val card = r.mode == "card"
    val title = if (route) "空间联想 · " + Project.places[at] else if (card) "关键词卡片" else "主动回忆"
    val due = r.cues[at].due
    val next = r.cues.indices.firstOrNull { i -> r.log.none { it.index == i } }
    fun score(used: Boolean) =
        r.log.count { it.help == used && it.right }.toString() +
            " / " +
            r.log.count { it.help == used }
    Panel(bg = Bud) {
        Caption(
            (if (r.revealed) page.e.anchor.fileLabel.ifBlank { page.e.course } else "原句") +
                " · 第 " +
                pin.version +
                " 版 · S" +
                (pin.segment + 1),
        )
        Label(title)
        if (r.cues.size == 3)
            Choices(if (route) Project.places else listOf("第 1 项", "第 2 项", "第 3 项"), at) { n ->
                if (n != at && (r.revealed || !r.hint && r.typed.isBlank())) write { it.retry(n) }
            }
        if (r.revealed && last != null) {
            Body(text)
            Label(
                (if (last.help) "借助提示" else "未用提示") +
                    " · " +
                    (if (last.right) "原词一致" else "这次没对上") +
                    "　" +
                    answer,
            )
            Caption("只核对原词。近义表达可对照原句，记对不代表会应用。")
            if (next != null) Action("回忆下一项") { write { it.retry(next) } }
            r.missing.forEach { i ->
                LightAction(if (r.cues.size == 1) "只练这个词" else "只练第 " + (i + 1) + " 项") {
                    write { it.retry(i) }
                }
            }
            if (at !in r.missing) Link("再试一次") { write { it.retry() } }
            Caption(
                (due?.date()?.toString() ?: "已取消") +
                    " · " +
                    if (last.help || !last.right) "这次用了帮助或有遗漏，先不延后。"
                    else "本次未用提示。跨日首答未用提示写对，再延后 3 天。",
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Link("改日期") {
                    val start = due?.date() ?: LocalDate.now()
                    DatePickerDialog(
                            ctx,
                            { _, y, m, d ->
                                val whenDue = LocalDate.of(y, m + 1, d).toEpochDay()
                                write { it.reschedule(whenDue) }
                            },
                            start.year,
                            start.monthValue - 1,
                            start.dayOfMonth,
                        )
                        .show()
                }
                if (due != null) Link("取消这次安排") { write { it.reschedule(null) } }
            }
        } else {
            Caption(
                if (r.log.find { it.index == at }?.help == true) "上次看了提示，这次先自己做。"
                else "看见空缺，先凭记忆补上原词。",
            )
            Body(if (route && !r.hint) "沿着门口、书桌、窗边回想。这里是哪一项？" else r.mask(text))
            if (r.hint) Caption("已记下使用帮助 · 共 " + answer.codePointCount(0, answer.length) + " 个字符。")
            key(p.id, at, r.log.size) {
                // Capture the text the learner can see, even while the previous write is pending.
                var editing by rememberSaveable { mutableStateOf<String?>(null) }
                LaunchedEffect(r.typed, editing) { if (editing == r.typed) editing = null }
                val response = editing ?: r.typed
                Field(
                    response,
                    { v ->
                        editing = v
                        write { it.copy(typed = v) }
                    },
                    "回忆原词",
                    "写下被遮住的词",
                    max = 320,
                )
                if (hasNotation(text)) Caption("公式区分大小写。用 ^ 标上标，用 _ 标下标，多位加括号。")
                if (response != r.typed) Caption("尚未写入本机，请保留页面。")
                Action(if (response.isBlank()) "想不起来，看原词" else "核对这次回忆") {
                    val shown = editing ?: r.typed
                    write { it.copy(typed = shown).evaluate(text) }
                }
            }
            if (!r.hint) Link("给一步提示") { write { it.copy(hint = true) } }
        }
        Link(if (!card) "换成卡片" else if (r.cues.size == 3) "换回空间联想" else "换回原句") {
            write {
                it.copy(mode = if (!card) "card" else if (r.cues.size == 3) "route" else "cloze")
            }
        }
        Link(if (r.revealed) "回原文" else "回原文 · 记为帮助") {
            vm.job {
                if (!r.revealed)
                    project(p.id) { q -> q.copy(retrieval = q.retrieval?.copy(hint = true)) }
                vm.openEvidence(p.id, pin)
            }
        }
        Caption("未用提示写对 " + score(false) + "　有帮助写对 " + score(true))
        val repeats = remember(r.log) { r.repeatSummary() }
        if (repeats.isNotEmpty()) Caption(repeats)
        var history by rememberSaveable { mutableStateOf(false) }
        Link("本课偏好与作答记录") { history = !history }
        if (history) {
            val values = listOf("cloze", "card", "off")
            Choices(
                listOf("默认遮词", "本课固定卡片", "本课不再推荐回忆"),
                values.indexOf(p.preference).coerceAtLeast(0),
            ) { i ->
                update { it.copy(preference = values[i]) }
            }
            r.log.take(24).forEach { t ->
                Caption(
                    formatTime(t.at) +
                        " · 第 " +
                        (t.index + 1) +
                        " 项 · " +
                        (if (t.help) "有帮助" else "独立") +
                        " · " +
                        if (t.right) "原词一致" else "待复习",
                )
            }
        }
    }
}
