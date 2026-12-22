package cn.shiwen.study

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*

@Composable
internal fun ReportEntry(desk: RoomWork, b: StudioRoom, row: Int, note: RoomNote? = null) {
    val guard = b.safety ?: return
    if (
        row in guard.heldRows ||
            (if (note != null) note.user == desk.w.user else !guard.canReportLines)
    )
        return
    val original = note?.text ?: b.lines.getOrNull(row - 1) ?: return
    if (original.isBlank()) return
    val label = if (note == null) "举报原段" else "举报批注"
    var open by remember(b.id, row, note?.id, original) { mutableStateOf(false) }
    Link(label, color = Sub) { open = true }
    if (!open) return
    // Release the excerpt with the live room on loss of access.
    var reason by remember { mutableIntStateOf(-1) }
    var selection by remember { mutableStateOf(TextFieldValue(original)) }
    var quote by remember { mutableStateOf(if (original.length <= 160) original else "") }
    val part = quote.trim()
    val valid = part.length in 1..160 && original.contains(part)
    Dialog(onDismissRequest = { if (!desk.w.busy) open = false }) {
        Panel(Modifier.verticalScroll(rememberScrollState())) {
            Head("$label · 第 $row 段", 19)
            Label("举报原因")
            val reasons = reportReasons.values.toList()
            StudioTabs(reasons.take(3), reason) { reason = it }
            StudioTabs(reasons.drop(3), reason - 3) { reason = it + 3 }
            OutlinedTextField(
                selection,
                { v ->
                    selection = v
                    if (!v.selection.collapsed)
                        quote = original.substring(v.selection.min, v.selection.max)
                },
                Modifier.fillMaxWidth(),
                readOnly = true,
                maxLines = 4,
                label = { Text("在原文中选中要提交的部分") },
            )
            Field(quote, { quote = it }, "证据预览", "选中或粘贴连续原文", lines = 2, max = 160)
            Caption(
                if (part.isNotEmpty() && !valid) "请保留不超过 160 字的连续原文。"
                else "${part.length} / 160 · 可删去两端信息，只保留必要片段。",
            )
            Caption("仅提交原因、证据和定位所需标识。系统不向其他成员显示举报人身份，小组成员仍可能从上下文猜到你。")
            Action("确认提交举报", enabled = reason in reasons.indices && valid && !desk.w.busy) {
                val fields =
                    mutableListOf<Pair<String, Any>>(
                        "kind" to if (note == null) "line" else "note",
                        "row" to row,
                        "reason" to reportReasons.keys.elementAt(reason),
                        "quote" to part,
                    )
                if (note != null) fields.add("id" to note.id)
                desk.mutate("report", *fields.toTypedArray()) { open = false }
            }
            if (desk.w.error.isNotBlank()) Caption("请刷新房间核对处理进度。")
            Link("取消") { if (!desk.w.busy) open = false }
        }
    }
}

@Composable
internal fun RoomControls(desk: RoomWork, b: StudioRoom, m: RoomMember) {
    val guard = b.safety ?: return
    if (m.user == desk.w.user) return
    val blocked = m.user in guard.blocked
    val muted = m.user in guard.muted
    val canMute = b.owner && m.access == "edit"
    val who = displayName(m.alias, m.user)
    var asking by remember(b.id, m.user, blocked, muted, canMute) { mutableStateOf("") }
    Link(if (blocked) "取消屏蔽" else "屏蔽批注") {
        if (blocked) desk.mutate("blockMember", "user" to m.user, "enabled" to false)
        else asking = "blockMember"
    }
    if (canMute)
        Link(if (muted) "解除禁言" else "禁言") {
            if (muted) desk.mutate("muteMember", "user" to m.user, "enabled" to false)
            else asking = "muteMember"
        }
    if (asking.isNotBlank()) {
        val action = asking
        val block = action == "blockMember"
        Confirm(
            if (block) "在本组屏蔽 $who 的批注？" else "在本组对 $who 禁言？",
            if (block) "你仍会看到共读原段和成员名单。" else "已有批注保留。解除禁言后可再发言或接管项目。",
            if (block) "确认屏蔽" else "确认禁言",
            close = { asking = "" },
        ) {
            desk.mutate(action, "user" to m.user, "enabled" to true)
        }
    }
}

@Composable
internal fun RoomCases(desk: RoomWork, b: StudioRoom) {
    val cases = b.safety?.cases?.takeIf { it.isNotEmpty() } ?: return
    var shown by remember(b.id) { mutableStateOf(false) }
    var appeal by remember(b.id) { mutableStateOf("") }
    Link((if (shown) "收起" else "") + "举报与申诉 · ${cases.size}") { shown = !shown }
    if (!shown) return
    Caption("初审后 48 小时内可申请复核。房间关闭、到期或退出后无法从这里查询。")
    cases.forEach { c ->
        Panel {
            val mine = if (c.role == "author") "涉及我发布的内容" else "我提交的举报"
            val target = if (c.kind == "note") "批注" else "原文"
            val outcome =
                when (c.outcome) {
                    "restored" -> " · 恢复展示"
                    "restricted" -> " · 维持限制"
                    else -> ""
                }
            Label("$mine · 第 ${c.row} 段$target")
            Body("${reportReasons[c.reason]} · ${caseStates[c.status]}$outcome")
            Caption(stampStudio(c.at) + " · " + c.id.take(8))
            if (c.canAppeal) {
                LightAction("提出申诉", enabled = !desk.w.busy) { appeal = c.id }
                if (appeal == c.id)
                    Confirm(
                        "申请复核？",
                        "将使用已有证据，不发送其他资料。",
                        "确认申诉",
                        close = { appeal = "" },
                    ) {
                        desk.mutate("appeal", "caseId" to c.id)
                        appeal = ""
                    }
            }
        }
    }
}
