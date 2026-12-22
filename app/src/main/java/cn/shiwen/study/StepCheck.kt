package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlinx.coroutines.CancellationException

@Composable
fun StepCheck(vm: StudyModel, e: Entry, a: Turn, enabled: Boolean) {
    val p = a.probe ?: return
    if (!StepChecks.usable(e, a, enabled)) {
        Caption("这道题已暂停。原记录保留，请先核对原文与答复。")
        return
    }
    val calc = p.calculation
    var waiting by remember(e.id, a.at) { mutableStateOf(false) }
    fun update(block: (Entry, Boolean) -> Entry) {
        if (waiting) return
        waiting = true
        vm.job {
            try {
                edit(e.id) { current ->
                    block(current, vm.tutorProfile(vm.store.shelf.value.profile).enabled)
                }
            } finally {
                waiting = false
            }
        }
    }
    Caption(if (calc != null) "程序出题 · 两个数值分别核算，理由请自行核对" else "模型拟题 · 尚未复核，如有问题请标记回答存疑")
    if (p.opened == null) {
        Label("还有一道新题", 16, Pine)
        Caption(
            if (p.due != null) "已留到 ${requireNotNull(p.due).date()}。从「今日」直接作答。"
            else "现在试，或留到明天。打开前不展示题面，作答之前不展示参考。",
        )
        Action("现在试一道", enabled = !waiting) { update { item, on -> StepChecks.open(item, a, on) } }
        Link(if (p.due == null) "留到明天" else "取消提醒") {
            update { item, on ->
                StepChecks.plan(item, a, on, if (p.due == null) day() + 1 else null)
            }
        }
    } else {
        Label(if (p.submitted != null) "核对你的思路" else "换一个条件试试", 16, Pine)
        Body(a.next)
        if (p.submitted == null) {
            key(StepScratch.key(e, a)) {
                StepDraftForm(vm, e, a, waiting) { proposed ->
                    val answers =
                        if (calc == null) emptyList() else listOf(proposed.first, proposed.second)
                    update { item, on ->
                        StepChecks.submit(
                            item,
                            a,
                            on,
                            proposed.text,
                            requireNotNull(proposed.help),
                            answers,
                        )
                    }
                }
            }
        } else {
            Label("我的作答", 14)
            calc?.results(p.values)?.forEachIndexed { i, label ->
                Body(label + "    " + p.values.getOrNull(i).orEmpty())
            }
            Body(p.response)
            Caption(
                (if (day(requireNotNull(p.opened)) > day(a.at)) "跨日首次打开" else "当日已看题") +
                    " · " +
                    if (p.usedHelp) "本人报告用过帮助" else "本人报告未用帮助",
            )
            Label(if (calc != null) "计算过程 · 核对理由" else "模型参考 · 请对照核实", 14)
            Body(a.reference)
            Caption("已保存在原疑问的问答记录里。未自动判分，不改动原答卷。")
        }
    }
}

@Composable
private fun StepDraftForm(
    vm: StudyModel,
    e: Entry,
    a: Turn,
    waiting: Boolean,
    submit: (StepScratch) -> Unit,
) {
    val calc = a.probe?.calculation
    var draft by remember { mutableStateOf(StepScratch()) }
    var loaded by remember { mutableStateOf(false) }
    var writing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    var restore by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LaunchedEffect(retry) {
        try {
            val value = vm.store.scratch(e.id, a)
            draft = value
            saved = value.stamp
            loaded = true
            failed = false
        } catch (err: CancellationException) {
            throw err
        } catch (_: Exception) {
            failed = true
        }
    }
    // A view-model job survives leaving the page. While typing, at most one
    // transaction is running and one (the newest value) waits for it.
    fun persist() {
        if (writing || !loaded) return
        writing = true
        failed = false
        vm.job {
            try {
                do {
                    val value = draft
                    scratch(e.id, a, value, saved)
                    saved = value.stamp
                } while (saved != draft.stamp)
            } catch (err: CancellationException) {
                throw err
            } catch (_: Exception) {
                failed = true
            } finally {
                writing = false
            }
        }
    }
    fun revise(value: StepScratch) {
        if (waiting) return
        draft = value.copy(stamp = uid())
        persist()
    }
    if (failed) {
        Caption("本页草稿没有保存。请检查本机空间，或核对另一页是否已改动。")
        if (loaded) Link("重试保存") { persist() }
        Link("读取本机草稿") {
            if (loaded && draft.hasInput) restore = true
            else {
                failed = false
                retry++
            }
        }
    }
    if (!loaded) {
        if (!failed) Caption("正在读取本机草稿…")
        return
    }
    calc?.labels?.forEachIndexed { i, label ->
        Field(
            if (i == 0) draft.first else draft.second,
            { v -> revise(if (i == 0) draft.copy(first = v) else draft.copy(second = v)) },
            label,
            "填数字，负数保留负号",
            max = 20,
        )
    }
    Field(draft.text, { revise(draft.copy(text = it)) }, "这一次我会怎么做", "写下判断和理由", 3, max = 1200)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Choose("我没用帮助", draft.help == false, Modifier.weight(1f)) {
            revise(draft.copy(help = false))
        }
        Choose("我用过帮助", draft.help == true, Modifier.weight(1f)) { revise(draft.copy(help = true)) }
    }
    Caption(
        when {
            writing -> "正在保存…"
            failed -> "本页输入未保存"
            draft.hasInput -> "草稿已存本机"
            else -> "未交内容自动存入本机"
        },
    )
    if (draft.hasInput && !failed) Link("清空草稿") { if (!waiting) clearing = true }
    Caption("草稿不发给模型，也不随同步和备份带走。交题后清除。")
    Action(
        "提交再看参考",
        enabled =
            draft.text.isNotBlank() &&
                draft.help != null &&
                calc?.accepts(listOf(draft.first, draft.second)) != false &&
                !waiting &&
                !writing &&
                !failed &&
                draft.stamp == saved,
    ) {
        submit(draft)
    }
    if (clearing)
        Confirm(
            "清空草稿？",
            "清空这道题的数字、理由和帮助选择。",
            "确认清空",
            true,
            { clearing = false },
        ) {
            clearing = false
            revise(StepScratch())
        }
    if (restore)
        Confirm(
            "读取最新草稿？",
            "本页还没有保存的输入会丢失。",
            "重新读取",
            true,
            { restore = false },
        ) {
            restore = false
            loaded = false
            failed = false
            retry++
        }
}

@Composable
fun StepDue(vm: StudyModel, s: Shelf, enabled: Boolean = true) {
    val profile = vm.tutorProfile(s.profile)
    val task =
        remember(s, vm.today, profile.enabled) {
            StepChecks.next(s.copy(profile = profile), vm.today)
        }
    var show by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val key = show
    if (key == null) {
        if (!enabled) return
        task ?: return
        Panel(bg = Pine, pad = 18, gap = 10) {
            Caption(task.first.course + " · 上次的换题", color = Bud)
            val opened = task.second.probe?.opened != null
            Label(if (opened) "继续这道未交的新题" else "今天试试，不看提示能做吗？", 19, PaperWhite)
            Action(if (opened) "回到题目" else "先独立作答", tint = Lime, fg = Night) {
                show = task.first.id to task.second.at
            }
        }
        return
    }
    val e = s.entry(key.first)
    val a = e?.chat?.find { it.role == Role.COACH && it.at == key.second }
    AlertDialog(
        onDismissRequest = { show = null },
        containerColor = PaperWhite,
        title = { Head("先独立试一次", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (e != null && a != null) StepCheck(vm, e, a, profile.enabled)
                else Caption("资料已变化，暂时不能打开。")
            }
        },
        confirmButton = { Link("关闭") { show = null } },
    )
}
