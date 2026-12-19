package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*

@Composable
fun StepCheck(vm: StudyModel, e: Entry, a: Turn, enabled: Boolean) {
    val p = a.probe ?: return
    if (!StepChecks.usable(e, a, enabled)) {
        Caption("这道题已暂停。原记录保留，请先核对原文与答复。")
        return
    }
    var text by remember(e.id, a.at) { mutableStateOf("") }
    val calc = p.calculation
    var values by
        remember(e.id, a.at) { mutableStateOf(if (calc == null) emptyList() else listOf("", "")) }
    var usedHelp by remember(e.id, a.at) { mutableStateOf<Boolean?>(null) }
    var waiting by remember(e.id, a.at) { mutableStateOf(false) }
    fun update(block: (Entry, Boolean) -> Entry) {
        if (waiting) return
        waiting = true
        vm.job {
            try {
                edit(e.id) { current -> block(current, vm.store.shelf.value.profile.enabled) }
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
            calc?.labels?.forEachIndexed { i, label ->
                Field(
                    values[i],
                    { v -> values = values.toMutableList().apply { this[i] = v } },
                    label,
                    "填数字，负数保留负号",
                    max = 20,
                )
            }
            Field(text, { text = it }, "这一次我会怎么做", "写下判断和理由", 3, max = 1200)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Choose("我没用帮助", usedHelp == false, Modifier.weight(1f)) { usedHelp = false }
                Choose("我用过帮助", usedHelp == true, Modifier.weight(1f)) { usedHelp = true }
            }
            Caption("作答只存本机，不发给模型。未交内容离开后清空。")
            Action(
                "提交再看参考",
                enabled =
                    text.isNotBlank() &&
                        usedHelp != null &&
                        calc?.accepts(values) != false &&
                        !waiting,
            ) {
                val input = text
                val helped = requireNotNull(usedHelp)
                val numbers = values
                update { item, on -> StepChecks.submit(item, a, on, input, helped, numbers) }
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
fun StepDue(vm: StudyModel, s: Shelf) {
    val task = remember(s, vm.today) { StepChecks.next(s, vm.today) }
    var show by remember { mutableStateOf<Pair<String, Long>?>(null) }
    val key = show
    if (key == null) {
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
                if (e != null && a != null) StepCheck(vm, e, a, s.profile.enabled)
                else Caption("资料已变化，暂时不能打开。")
            }
        },
        confirmButton = { Link("关闭") { show = null } },
    )
}
