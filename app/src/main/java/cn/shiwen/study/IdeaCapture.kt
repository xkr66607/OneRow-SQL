package cn.shiwen.study

import androidx.compose.runtime.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*

@Composable
fun IdeaCapture(w: WritingDesk) {
    val v = w.m.thought
    var show by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    var rows by remember { mutableStateOf(emptyList<IdeaLine>()) }
    var busy by remember { mutableStateOf(false) }
    fun stage(value: String) {
        text = value
        rows = ideaLines(value)
    }
    fun reset() {
        show = false
        stage("")
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { reset() }
    if (!show) {
        LightAction("口述或手输想法") { show = true }
        return
    }
    Panel {
        Head("先说一段，再逐句整理", 18)
        Body("只录本人，限 20 秒。本机转写，不保存录音。切到后台即清空未采用的内容。", 14, Sub)
        if (text.isEmpty())
            Dictate(w.vm) { value ->
                if (value.length <= 420) stage(value) else w.vm.notice("口述超过 420 字，请分段。")
            }
        Field(text, ::stage, "待整理的想法", "我想做……。反例是……。比较……。", lines = 3, max = 420)
        Body("最多 420 字、8 句。按标点断句，用关键词建议位置。修改原话会重新分配，可自行调整或跳过。", 14, Sub)
        if (rows.size > 8) Body("超过 8 句，请分批整理。", 14, Ochre)
        else
            rows.forEachIndexed { i, row ->
                Body("第 " + (i + 1) + " 句　" + row.text)
                DeskOptions(IdeaSlot.entries.map { it.label }, row.slot.label) { label ->
                    val slot = IdeaSlot.entries.first { it.label == label }
                    rows = rows.mapIndexed { n, old -> if (n == i) old.copy(slot = slot) else old }
                }
            }
        val result = v.appendIdea(rows)
        if (rows.size in 1..8 && result == null)
            Body("至少选一句。追加后方向不能超过 180 字，其他各项不超过 1200 字。", 14, Ochre)
        Body("仅将选中的原话追加到编辑区，按项目设置保存和同步。", 14, Sub)
        Action("写入选中内容", enabled = !busy && result != null) {
            if (result != null && !busy) {
                busy = true
                w.vm.job {
                    try {
                        project(w.p.id) { saved ->
                            val m = checkNotNull(saved.manuscript)
                            check(!saved.archived && m.thought == v)
                            saved.copy(manuscript = m.copy(thought = result))
                        }
                        reset()
                    } finally {
                        busy = false
                    }
                }
            }
        }
        Link("丢弃口述草稿") { if (!busy) reset() }
    }
}
