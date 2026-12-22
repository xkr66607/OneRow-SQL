package cn.shiwen.study

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.shiwen.core.*

@Composable
internal fun PythonLoopAction(vm: StudyModel) {
    var opening by remember { mutableStateOf(false) }
    LightAction("推演我的 Python", Modifier.fillMaxWidth(), enabled = !opening) {
        if (opening) return@LightAction
        val nonce = vm.route.nonce
        opening = true
        vm.job {
            try {
                val existing = shelf.value.labs.firstOrNull { it.loop?.python != null }
                val item = existing ?: LabNote(name = "我的 Python 推演", loop = Loop(python = PythonNotebook()))
                if (existing == null) openLab(item)
                if (vm.route.nonce == nonce) vm.go(Place.LAB, item.id)
            } finally {
                opening = false
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PythonLoopDesk(vm: StudyModel, id: String, book: PythonNotebook) {
    val run = book.current
    var editing by remember(id) { mutableStateOf(run == null) }
    var saving by remember(id) { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val start = remember(id) { BringIntoViewRequester() }
    LaunchedEffect(run?.number, run?.cursor, editing) {
        withFrameNanos {}
        start.bringIntoView()
    }

    fun save(next: PythonNotebook, done: () -> Unit = {}) {
        if (saving) return
        focus.clearFocus()
        if (next == book) {
            done()
            return
        }
        saving = true
        vm.job {
            try {
                lab(id) { old ->
                    val loop = checkNotNull(old.loop)
                    check(loop.python == book)
                    old.copy(loop = loop.copy(python = next))
                }
                check(shelf.value.labs.any { it.id == id && it.loop?.python == next })
                done()
            } finally {
                saving = false
            }
        }
    }

    Head("推演我的 Python", 21, Modifier.bringIntoViewRequester(start))
    Caption("按整数循环规则在本机逐轮计算，不运行 Python。只在本机保存你确认的最近 12 次和复盘。不发给 AI，不自动同步，不随个人文字记录导出。")
    if (editing || run == null) {
        if (book.runs.size == 12) Caption("保存下一次会移除最早的一次。本次输入尚未保存。", color = Ochre)
        PythonEditor(
            run,
            busy = saving,
            cancel = { editing = false },
            submit = { code, guess ->
                save(book.check(code, guess)) { editing = false }
            },
        )
        return
    }

    var note by remember(id, run.number) { mutableStateOf(run.note) }
    val dirty = note != run.note
    val previous = book.previous
    PythonPlayback(run, saving) { save(book.move(it)) }
    if (previous != null) {
        Panel(bg = Sky, gap = 7) {
            Label("第 ${previous.number} 次与第 ${run.number} 次对照", 16, Ocean)
            Body(run.trace.differenceFrom(previous.trace))
            val before = previous.trace.frames.getOrNull(run.cursor - 1)
            if (run.cursor > 0) {
                Caption(before?.let { "对照记录 · " + previous.trace.describe(it) }
                    ?: "对照记录已在这一轮之前结束。", color = Ocean)
            }
        }
    } else if (run.comparedWith != null) {
        Caption("对照记录已超出最近 12 次。仍可回看本次推演。")
    }
    LightAction("改一个条件再预测", Modifier.fillMaxWidth(), enabled = !saving && !dirty) {
        editing = true
    }
    HorizontalDivider(color = Mist)
    EditorAndAction {
        Field(note, { note = it }, "本次复盘", "哪一轮与你想的不一样？", lines = 2, max = 600)
        Action("保存本次复盘", Modifier.fillMaxWidth(), enabled = !saving && dirty) {
            val trimmed = note.trim()
            save(book.reflect(trimmed)) {
                note = trimmed
                vm.notice("本次复盘已保存在本机")
            }
        }
        if (dirty) {
            Caption("切换记录前请先保存。未确认的文字离开后会丢失。")
            Link("放弃复盘改动") { note = run.note }
        }
    }
    PythonQuestion(vm, run, previous, !dirty && !saving)
    if (book.runs.size > 1) {
        HorizontalDivider(color = Mist)
        Head("本机记录", 18)
        for (index in book.runs.indices.reversed()) {
            val time = book.runs[index]
            if (index == book.selected) {
                Caption("正在看第 ${time.number} 次 · ${time.trace.frames.size} 轮")
            } else {
                LightAction("回放第 ${time.number} 次", enabled = !dirty && !saving) {
                    save(book.replay(index))
                }
            }
        }
    }
}

@Composable
private fun PythonEditor(
    run: PythonRun?,
    busy: Boolean,
    cancel: () -> Unit,
    submit: (String, String) -> Unit,
) {
    // Deliberately not saveable. Pasted source stays out of saved state and the lab until confirmation.
    var source by remember { mutableStateOf(run?.code.orEmpty()) }
    var predicted by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<PythonTrace?>(null) }
    var error by remember { mutableStateOf("") }
    var more by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun edit(text: String) {
        source = text
        error = ""
        preview = null
        predicted = ""
    }

    Caption("粘贴 4 行，末尾可加一行 print。只填可在本机保存的内容，勿含身份信息或密钥。未确认的输入离开后会清空。")
    Link(if (more) "收起支持范围" else "查看写法与限制") { more = !more }
    if (more) {
        Body(
            "首行定义 1 到 64 个整数的列表，第二行设初值，第三行直接遍历列表，或用 range 指定下标。" +
                "第四行须缩进，用 +=、-= 或 = 更新同一变量。可在第五行输出它。\n" +
                "range 接受 1 到 3 个整数或 len(列表名)，支持负步长、负下标，最多 64 轮。" +
                "整数绝对值不超过 1000000，不写多余的前导零。变量名限 40 个英文字母、数字或下划线，数字不开头，名称不重复。" +
                "不能用关键字、print、range、len 作变量名。不接受注释、表达式、导入或其他语句。最多 4096 个字符。",
            14,
            Sub,
        )
        Body("按值遍历也可写成\nfor value in daily:\n    current += value", 14, Sub)
    }
    if (source.isEmpty()) LightAction("填入示例") { edit(PythonLoop.example) }
    EditorAndAction {
        // One extra character makes an overlong paste fail rather than validating a truncated prefix.
        Field(
            source, ::edit, "我的 Python 程序", PythonLoop.example, lines = 5,
            max = PythonLoop.maxLength + 1,
        )
        if (preview == null) {
            Action("核对变量和范围", Modifier.fillMaxWidth(), enabled = !busy && source.isNotBlank()) {
                focus.clearFocus()
                try {
                    preview = PythonLoop.read(source)
                } catch (bad: IllegalArgumentException) {
                    error = bad.message ?: "无法按整数循环规则推演，请检查程序。"
                }
            }
        }
    }
    if (error.isNotEmpty()) Notice(error, "还没有保存", tone = Sand)
    preview?.let { trace ->
        Notice(trace.preview(), "先确认程序含义")
        val check = remember(trace, predicted) {
            runCatching { PythonLoop.predictions(predicted, trace.frames.size) }
        }
        EditorAndAction {
            val hint = if (trace.frames.isEmpty()) "写出循环后的变量值"
            else "依次写 ${trace.frames.size} 个数，或只填最终值"
            Field(predicted, { predicted = it }, "逐轮或最终预测", hint, lines = 2, max = 1025)
            if (predicted.isNotBlank() && check.isFailure)
                Caption(check.exceptionOrNull()?.message.orEmpty(), color = Ochre)
            else Caption("写每轮赋值后的结果，用空格或逗号隔开。只预测最终值时无法定位第一处偏差。")
            Action("确认范围，保存并核对", Modifier.fillMaxWidth(), enabled = !busy && check.isSuccess) {
                submit(source, predicted)
            }
        }
    }
    if (run != null) LightAction("不保存，回到原推演", enabled = !busy) {
        focus.clearFocus()
        cancel()
    }
}

@Composable
private fun PythonPlayback(
    run: PythonRun,
    busy: Boolean,
    move: (Int) -> Unit,
) {
    var aim by remember(run.number) { mutableStateOf("") }
    var code by remember(run.number) { mutableStateOf(false) }
    val trace = run.trace
    val row = trace.frames.getOrNull(run.cursor - 1)
    val end = run.cursor == trace.frames.size
    Panel(bg = Color(0xff102a30), pad = 14, gap = 8) {
        Caption("第 ${run.number} 次推演 · 第 ${run.cursor} / ${trace.frames.size} 轮", color = Bud)
        Text(
            "${trace.total} ${trace.operator} " +
                if (trace.range == null) trace.variable else "${trace.list}[${trace.variable}]",
            fontFamily = FontFamily.Monospace,
            fontSize = 17.sp,
            color = Lime,
        )
        if (row == null) Body("初始化 · ${trace.total} = ${trace.initial}", 17, PaperWhite)
        else {
            Body(trace.describe(row), 16, PaperWhite)
            if (run.allRounds) Caption("本轮预测 ${run.guesses[run.cursor - 1]}", color = Bud)
        }
        if (end) {
            val output = if (trace.prints) "输出" else "最终值"
            Label("$output ${trace.result}", 18, Lime)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("退一轮", Modifier.weight(1f), enabled = !busy && run.cursor > 0, tint = Color(0xff265052)) {
                move(run.cursor - 1)
            }
            Action("下一轮", Modifier.weight(1f), enabled = !busy && !end, tint = Lime, fg = Ink) {
                move(run.cursor + 1)
            }
        }
        Link(if (code) "收起程序" else "查看本次程序", color = Lime) { code = !code }
        if (code) Text(run.code, fontFamily = FontFamily.Monospace, fontSize = 14.sp, color = PaperWhite)
    }
    if (trace.frames.isNotEmpty()) {
        val sequence = trace.frames.joinToString(" → ", limit = 8, truncated = "…") { it.after.toString() }
        Caption("各轮结果 · " + sequence)
    }
    val miss = run.firstMiss
    Notice(run.feedback(), tone = if (miss != null || run.guesses.last() != trace.result) Sand else Bud)
    run.checkPrediction().takeIf { it.isNotEmpty() }?.let { Caption(it) }
    if (miss != null) LightAction("回到第一处偏差", enabled = !busy) { move(miss.round) }
    if (trace.frames.isNotEmpty()) {
        EditorAndAction {
            Field(aim, { aim = it }, "断点轮次", "填 1 到 ${trace.frames.size}", max = 6)
            val target = aim.toIntOrNull()?.takeIf { it in 1..trace.frames.size }
            if (aim.isNotEmpty() && target == null) Caption("请填写已有的轮次。", color = Ochre)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LightAction("跳到这一轮", Modifier.weight(1f), enabled = !busy && target != null) {
                    if (target != null) move(target)
                }
                LightAction("从头回放", Modifier.weight(1f), enabled = !busy && run.cursor > 0) { move(0) }
            }
        }
    }
}

@Composable
private fun PythonQuestion(vm: StudyModel, run: PythonRun, previous: PythonRun?, enabled: Boolean) {
    var open by remember(run.number, run.cursor) { mutableStateOf(false) }
    var draft by remember(run.number, run.cursor) { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    LightAction(if (open) "收起本轮追问" else "从这一轮追问", enabled = enabled && !sending) {
        open = !open
    }
    if (open) {
        val source = run.evidence(previous)
        Body(source, 14, Sub)
        Caption("只将上面的摘要和你的问题另存为本机疑问。不会附带整段程序，也不会自动发给模型。删除实验不会同时删除这条疑问。")
        EditorAndAction {
            Field(draft, { draft = it }, "本轮问题", "想弄清哪一步？", 2, max = 280)
            Action(
                "确认存为本机疑问",
                Modifier.fillMaxWidth(),
                enabled = enabled && !sending && draft.isNotBlank(),
            ) {
                if (sending) return@Action
                focus.clearFocus()
                val question = Entry(
                    question = draft.trim(),
                    source = source,
                    course = "Python 循环",
                    protected = true,
                )
                val nonce = vm.route.nonce
                sending = true
                vm.job {
                    try {
                        insert(question)
                        if (vm.route.nonce == nonce) vm.go(Place.GUIDE, question.id)
                    } finally {
                        sending = false
                    }
                }
            }
        }
    }
}
