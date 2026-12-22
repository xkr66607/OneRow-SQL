package cn.shiwen.study

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import cn.shiwen.core.*
import java.time.LocalDate

@Composable
fun PrivateActions(vm: StudyModel, e: Entry, segment: Int, note: String) {
    if (!e.canRecallHere) return
    val lines = remember(e.source) { Tutor.lines(e) }
    var index by remember(e.id, e.version, e.privacyEpoch, segment) { mutableIntStateOf(segment) }
    var expanded by remember(e.id) { mutableStateOf(false) }
    var saved by remember(e.id) { mutableStateOf(false) }
    var current by
        remember(e.id, e.version, e.privacyEpoch) { mutableStateOf<PrivateTarget?>(null) }
    val line = lines.getOrNull(index) ?: return
    val words = remember(line) { KeywordReview.terms(line.text) }
    val cues = e.privateCues()
    fun start(target: PrivateTarget) {
        if (note == e.note) current = target
        else
            vm.job {
                edit(e.id) { x ->
                    check(x.touched == e.touched && x.canRecallHere)
                    x.copy(note = note)
                }
                current = target
            }
    }
    Column(
        Modifier.fillMaxWidth().background(Bud, Mini).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Label("只在本机练 · 遮住关键词", 16)
        Caption("点一个词自测。只把位置、核对结果和日期留在这里，不生成对外项目。")
        if (words.isEmpty()) Caption("这句没有适合遮住的词，可以换一句。")
        Choices(
            words.take(if (expanded) 16 else 4).map { line.text.substring(it.begin, it.end) },
            -1,
        ) {
            val w = words[it]
            start(PrivateTarget(index, w.begin, w.end))
        }
        Link(if (expanded) "收起" else line.id + " · 换一句") { expanded = !expanded }
        if (expanded)
            LineSelect(
                lines,
                index,
                selectWord = { start(PrivateTarget(index, it.begin, it.end)) },
            ) {
                index = it
            }
        if (cues.isNotEmpty()) {
            Link("这份材料的回忆 · ${cues.size} 项") { saved = !saved }
            if (saved)
                cues.forEach { c ->
                    val t = c.target
                    val text = lines.getOrNull(t.segment)?.text.orEmpty()
                    if (t.end <= text.length)
                        Link(
                            "S${t.segment + 1} · ${text.substring(t.begin, t.end)} · " +
                                (c.due?.date()?.toString() ?: "暂不安排"),
                        ) {
                            start(t)
                        }
                }
        }
    }
    current?.let { t -> PrivateReview(vm, e, t, { current = null }) }
}

private data class PrivateSession(
    val id: String,
    val version: Int,
    val epoch: Long,
    val target: PrivateTarget,
)

@Composable
fun PrivateCueQueue(vm: StudyModel, s: Shelf) {
    var active by remember { mutableStateOf<PrivateSession?>(null) }
    val list = remember(s.items, vm.today) { s.privateQueue(vm.today) }
    fun start(row: PrivateTask) {
        val e = s.entry(row.id) ?: return
        active = PrivateSession(e.id, e.version, e.privacyEpoch, row.cue.target)
    }
    if (list.isNotEmpty()) LightAction("本机回忆 · ${list.size} 项待练") { start(list.first()) }
    val session = active ?: return
    val e = s.entry(session.id)
    if (
        e == null ||
            e.version != session.version ||
            e.privacyEpoch != session.epoch ||
            !e.canRecallHere
    ) {
        LaunchedEffect(session) { active = null }
        return
    }
    val other = list.firstOrNull { it.id != session.id || it.cue.target != session.target }
    key(session) {
        PrivateReview(
            vm,
            e,
            session.target,
            { active = null },
            if (other == null) null
            else {
                { start(other) }
            },
        )
    }
}

@Composable
private fun PrivateReview(
    vm: StudyModel,
    e: Entry,
    target: PrivateTarget,
    close: () -> Unit,
    next: (() -> Unit)? = null,
) {
    val text = e.privateLine(target)
    if (text.isBlank()) {
        LaunchedEffect(Unit) { close() }
        return
    }
    val context = LocalContext.current
    // Never use rememberSaveable for the answer, even on activity recreation.
    var typed by remember { mutableStateOf("") }
    var revealed by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf("") }
    val c = e.cueFor(target)
    val r = c.practice()
    val last = c.log.firstOrNull()
    val answer = r.answer(text)
    fun store(action: CueAction) {
        if (busy) return
        val saved = e.privateCues()
        if (saved.size >= 64 && saved.none { it.target == target }) {
            failure = "这份材料已存 64 项回忆，请先移除一项。"
            return
        }
        failure = ""
        busy = true
        vm.job {
            try {
                edit(e.id) { current ->
                    check(
                        current.touched == e.touched &&
                            current.version == e.version &&
                            current.privacyEpoch == e.privacyEpoch,
                    )
                    current.recordCue(target, action)
                }
                if (action is CueAction.Answer) {
                    typed = ""
                    revealed = true
                }
                if (action == CueAction.Remove) close()
            } catch (ex: Exception) {
                failure = "尚未保存。请检查原件和本机空间，再试一次。"
                throw ex
            } finally {
                busy = false
            }
        }
    }
    Dialog(
        onDismissRequest = close,
        properties =
            DialogProperties(
                usePlatformDefaultWidth = false,
                securePolicy = SecureFlagPolicy.SecureOn,
            ),
    ) {
        Surface(color = PaperWhite, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier.fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Head("本机回忆")
                Caption("第 ${e.version} 版 · S${target.segment + 1}　输入内容不保存")
                if (failure.isNotBlank()) Notice(failure, tone = Sand)
                if (revealed && last != null) {
                    Body(text)
                    Label(
                        (if (last.help) "借助提示" else "未用提示") +
                            " · " +
                            (if (last.right) "原词一致" else "这次没对上") +
                            "　" +
                            answer,
                    )
                    Caption(
                        "只核对原词。" +
                            if (last.help || !last.right) "今天再试一次。" else "隔日再试，跨日首答未用提示写对再延后 3 天。",
                    )
                    Action("再试一次") { revealed = false }
                    if (next != null) LightAction("练下一项") { next() }
                    Caption(c.due?.date()?.toString()?.plus(" · 在复习页找回") ?: "已取消安排")
                    Link("改日期") {
                        val start = c.due?.date() ?: LocalDate.now()
                        DatePickerDialog(
                                context,
                                { _, y, m, d ->
                                    store(
                                        CueAction.Schedule(LocalDate.of(y, m + 1, d).toEpochDay()),
                                    )
                                },
                                start.year,
                                start.monthValue - 1,
                                start.dayOfMonth,
                            )
                            .show()
                    }
                    if (c.due != null) Link("取消这次安排") { store(CueAction.Schedule(null)) }
                } else {
                    Body(r.mask(text))
                    if (c.hint)
                        Caption("已记下使用帮助 · 共 ${answer.codePointCount(0,answer.length)} 个字符。")
                    if (hasNotation(text)) Caption("公式区分大小写。用 ^ 标上标，用 _ 标下标，多位加括号。")
                    Field(typed, { typed = it }, "回忆原词", "写下被遮住的词", max = 320)
                    Action(if (typed.isBlank()) "想不起来，看原词" else "核对这次回忆", enabled = !busy) {
                        store(CueAction.Answer(typed))
                    }
                    if (!c.hint) Link("给一步提示") { store(CueAction.Help) }
                }
                if (c.log.isNotEmpty())
                    Caption(
                        "最近 ${c.log.size} 次 · 未用提示写对 " +
                            c.log.count { it.right && !it.help } +
                            " 次 · 提示后写对 " +
                            c.log.count { it.right && it.help } +
                            " 次",
                    )
                val repeats = remember(r.log) { r.repeatSummary() }
                if (repeats.isNotEmpty()) Caption(repeats)
                Link("结束本机回忆") { close() }
                if (c.log.isNotEmpty() || c.hint) {
                    if (asking) {
                        Caption("只删除这项回忆和日期，保留原件。")
                        Link("保留") { asking = false }
                        Link("确认移除") { store(CueAction.Remove) }
                    } else Link("移除这项回忆") { asking = true }
                }
            }
        }
    }
}
