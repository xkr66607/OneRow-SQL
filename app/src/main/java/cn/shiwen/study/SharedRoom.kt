package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*

private class RoomWork(val w: StudioWork, val id: String) {
    var current by mutableStateOf<StudioRoom?>(null)
    var ticket by mutableStateOf<GuestPass?>(null)
    var stamp by mutableLongStateOf(0L)
    var epoch = 0
    var enabled = false
    var refreshing = false
    var touched by mutableIntStateOf(0)

    fun hide() {
        current = null
        ticket = null
        epoch++
    }

    fun accept(r: StudioRoom) {
        require(r.id == id)
        current = r
        stamp = now()
        if (r.invites.none { it.id == ticket?.invite }) ticket = null
    }

    suspend fun reload() {
        if (w.busy || refreshing || !enabled) return
        val n = epoch
        refreshing = true
        try {
            val r = w.client.call<StudioRoom>("room", "room" to id)
            if (n == epoch && enabled) {
                accept(r)
                w.error = ""
            }
        } catch (t: Exception) {
            if (n == epoch) {
                hide()
                w.failed(t)
            }
        } finally {
            refreshing = false
        }
    }

    fun mutate(action: String, vararg fields: Pair<String, Any>, done: () -> Unit = {}) {
        if (w.busy || !enabled) return
        val b = current ?: return
        val n = ++epoch
        w.submit {
            try {
                val args = listOf("room" to id, "rev" to b.rev) + fields
                when (action) {
                    "invite",
                    "cancel" -> {
                        val v =
                            if (action == "invite") call<GuestPass>(action, *args.toTypedArray())
                            else {
                                call<StudioAck>(action, *args.toTypedArray())
                                null
                            }
                        val r = call<StudioRoom>("room", "room" to id)
                        if (n == epoch && enabled) {
                            ticket = v
                            accept(r)
                        }
                    }
                    "close",
                    "leave" -> {
                        call<StudioAck>(action, *args.toTypedArray())
                        if (n == epoch && enabled) {
                            hide()
                            w.vm.back()
                        }
                    }
                    else -> {
                        val r = call<StudioRoom>(action, *args.toTypedArray())
                        if (n == epoch && enabled) accept(r)
                    }
                }
                if (n == epoch) done()
            } catch (t: Exception) {
                if (t is StudioProblem && t.code in setOf(0, 401, 403)) hide()
                throw t
            }
        }
    }
}

@Composable
fun SharedRoom(w: StudioWork, id: String) {
    val desk = remember(w, id) { RoomWork(w, id) }
    val visible = studioVisible()
    val scope = rememberCoroutineScope()
    DisposableEffect(visible, desk) {
        desk.enabled = visible
        if (!visible) desk.hide()
        onDispose {
            desk.enabled = false
            desk.hide()
        }
    }
    LaunchedEffect(visible, desk) {
        while (visible) {
            desk.reload()
            delay(4500)
        }
    }
    LaunchedEffect(visible, desk) {
        while (visible) {
            delay(1000)
            val b = desk.current
            if (b != null && (now() - desk.stamp > 13000L || b.expires <= now())) desk.hide()
        }
    }
    var tab by remember { mutableIntStateOf(0) }
    var row by remember { mutableIntStateOf(1) }
    val b = desk.current
    if (!visible || b == null) {
        Body("仅在联网且获准后展示房间。", 15, Sub)
        LightAction("重新核对") { scope.launch { desk.reload() } }
        return
    }
    val card = b.mode == "card"
    Panel(bg = Night) {
        Body(permissionName(b.access) + " · " + stampStudio(b.expires) + " 到期", 14, Lime)
        Head(b.title, 21, color = PaperWhite)
        Body(b.source + " · 固定版本", 14, PaperWhite)
    }
    Section("共读室", "刷新房间") { scope.launch { desk.reload() } }
    val pages = if (card) listOf("只看题面", "成员与邀请") else listOf("对读", "成员与邀请", "分工", "共同稿")
    StudioTabs(pages.take(2), tab) { tab = it }
    if (!card) StudioTabs(pages.drop(2), tab - 2) { tab = it + 2 }
    if (b.invites.any { it.user.isNotBlank() } && tab != 1) Link("收到加入申请") { tab = 1 }
    // Keep unsent input for tab switches. A revoked room never stores it on disk.
    var input by remember { mutableStateOf("") }
    var boundary by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("support") }
    var parent by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf("") }
    var taskId by remember { mutableStateOf(uid()) }
    var noteId by remember { mutableStateOf(uid()) }
    var destination by remember { mutableIntStateOf(0) }
    fun jump(i: Int, discard: Boolean = false) {
        if (i != row) {
            if (!discard && (input.isNotBlank() || boundary.isNotBlank())) {
                destination = i
                return
            }
            row = i
            input = ""
            boundary = ""
            parent = ""
            consent = false
            noteId = uid()
        }
        tab = 0
    }
    if (destination > 0)
        Confirm("换到第 " + destination + " 段？", "当前未发送的批注会丢失。", "丢弃并切换", true, { destination = 0 }) {
            jump(destination, true)
            destination = 0
        }
    when (tab) {
        0 -> {
            if (!card) {
                Section("原文 · 第 $row / " + b.lines.size + " 段")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    if (row > 1) Link("上一段") { jump(row - 1) }
                    var open by remember { mutableStateOf(false) }
                    Box {
                        Link("按段落找") { open = true }
                        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                            b.lines.forEachIndexed { i, v ->
                                DropdownMenuItem(
                                    text = { Text((i + 1).toString() + " · " + v.take(24)) },
                                    onClick = {
                                        open = false
                                        jump(i + 1)
                                    },
                                )
                            }
                        }
                    }
                    if (row < b.lines.size) Link("下一段") { jump(row + 1) }
                }
            } else Body("本次只收到了题面。", 14, Sub)
            Panel(bg = Celery) { Body(b.lines.getOrNull(row - 1).orEmpty(), 17, Ink) }
            if (b.writing) {
                val choices = roomKinds.keys.toList()
                val point = choices.indexOf(kind)
                Section("写在第 $row 段旁")
                StudioTabs(roomKinds.values.take(2), point) { kind = choices[it] }
                StudioTabs(roomKinds.values.drop(2), point - 2) { kind = choices[it + 2] }
                val assoc = b.notes.find { it.id == parent }
                if (parent.isNotBlank()) Link("取消回复 " + (assoc?.alias ?: "已撤回批注")) { parent = "" }
                val cross = kind == "connection"
                Field(
                    input,
                    {
                        input = it
                        noteId = uid()
                    },
                    if (cross) "类比依据" else "我的批注",
                    lines = 3,
                    max = if (cross) 460 else 1000,
                )
                if (cross)
                    Field(
                        boundary,
                        {
                            boundary = it
                            noteId = uid()
                        },
                        "类比何时失效",
                        lines = 2,
                        max = 460,
                    )
                Toggle("同意署名并入", consent, "合并后会保留到房间到期或关闭。退出也不能单独撤回。") { consent = it }
                val body = if (cross) input.trim() + "\n失效条件　" + boundary.trim() else input
                Action(
                    "提交批注",
                    enabled =
                        !w.busy &&
                            input.isNotBlank() &&
                            body.length <= 1000 &&
                            (!cross || boundary.isNotBlank()) &&
                            (parent.isBlank() || assoc != null),
                ) {
                    val orig = noteId
                    desk.mutate(
                        "post",
                        "id" to orig,
                        "kind" to kind,
                        "keep" to consent,
                        "row" to row,
                        "parent" to parent,
                        "text" to body,
                    ) {
                        if (noteId == orig) {
                            input = ""
                            boundary = ""
                            consent = false
                            parent = ""
                            noteId = uid()
                        }
                    }
                }
            }
            val notes = b.notes.filter { it.row == row }
            var retract by remember { mutableStateOf("") }
            notes.forEach { n ->
                Panel {
                    Body(roomKinds[n.kind].orEmpty() + " · " + n.credit, 14, Pine)
                    notes
                        .firstOrNull { it.id == n.parent }
                        ?.let { Body("回应 " + it.alias + " · " + it.text.take(60), 14, Sub) }
                    Head(n.text, 17)
                    Body(
                        if (n.merged) "已并入 · 署名留存" else if (n.keep) "允许并入，尚未合并" else "仅讨论，离开时撤回",
                        14,
                        Sub,
                    )
                    if (b.writing) Link("回复") { parent = n.id }
                    if (b.owner && n.keep && !n.merged)
                        LightAction("署名并入", enabled = !w.busy) {
                            desk.mutate("merge", "id" to n.id)
                        }
                    if (!n.merged && (n.user == w.user || b.owner))
                        Link("撤回批注", color = Red) { retract = n.id }
                }
            }
            if (retract.isNotBlank())
                Confirm("撤回未并入的批注？", "组员不再能看到这条批注。", "撤回", true, { retract = "" }) {
                    desk.mutate("retract", "id" to retract)
                    retract = ""
                }
        }
        1 -> RoomPeople(desk, b)
        2 -> {
            if (b.owner) {
                Field(
                    task,
                    {
                        task = it
                        taskId = uid()
                    },
                    "新增分工",
                    max = 180,
                )
                Action("发布任务", enabled = !w.busy && task.isNotBlank()) {
                    val orig = taskId
                    desk.mutate("task", "id" to orig, "text" to task) {
                        if (orig == taskId) {
                            task = ""
                            taskId = uid()
                        }
                    }
                }
            }
            Section("已完成 " + b.tasks.count { it.done } + " / " + b.tasks.size)
            b.tasks.forEach { t ->
                Panel {
                    Head(t.text, 17)
                    Body(
                        (if (t.done) "已完成 · " else "") +
                            if (t.alias.isBlank()) "待认领" else displayName(t.alias, t.user),
                        14,
                        Sub,
                    )
                    if (b.writing) {
                        if (t.done) {
                            if (b.owner) Link("重新打开") { desk.mutate("reopen", "id" to t.id) }
                        } else if (t.user.isBlank())
                            Link("认领") { desk.mutate("claim", "id" to t.id) }
                        else {
                            if (t.user == w.user)
                                Link("我已完成") { desk.mutate("finish", "id" to t.id) }
                            if (t.user == w.user || b.owner)
                                Link("释放") { desk.mutate("release", "id" to t.id) }
                        }
                    }
                }
            }
        }
        3 -> {
            val joint = b.report()
            Section("共同稿 · " + joint.opinions.size + " 条")
            Body("只合并同段、同类型且文字相同的批注。少数意见单列。", 14, Sub)
            joint.opinions.forEach { r ->
                Panel {
                    val n = r.note
                    Link("回到原文 §" + n.row) { jump(n.row) }
                    Head(roomKinds[n.kind].orEmpty(), 17)
                    Body(n.text)
                    Body(
                        (if (r.authors.size > 1) "共同提出" else "单独提出") +
                            " · " +
                            r.authors.joinToString("、"),
                        14,
                        Pine,
                    )
                }
            }
            Panel(bg = Bud) {
                Head("交付前再看", 18)
                Body("没有合并意见的段落　" + joint.missing.joinToString("、").ifBlank { "无" })
                Body("同时标支持与局限的段落　" + joint.contrast.joinToString("、").ifBlank { "无" })
                Body("未完成分工 " + b.tasks.count { !it.done } + " / " + b.tasks.size)
                b.tasks.forEach {
                    Body(
                        (if (it.done) "已完成" else "待办") +
                            " · " +
                            it.text +
                            " · " +
                            it.alias.ifBlank { "待认领" },
                        14,
                        Sub,
                    )
                }
            }
        }
    }
}

@Composable
private fun RoomPeople(desk: RoomWork, b: StudioRoom) {
    val w = desk.w
    var edit by remember { mutableStateOf(false) }
    var accept by remember { mutableStateOf<Admission?>(null) }
    var kick by remember { mutableStateOf<RoomMember?>(null) }
    var exit by remember { mutableStateOf(false) }
    if (b.owner) {
        if (b.mode == "room") Toggle("允许新成员批注与认领", edit, "只影响下一个邀请码，默认仅读。") { edit = it }
        Action("生成短时邀请码", enabled = !w.busy) {
            desk.mutate("invite", "access" to if (edit) "edit" else "read")
        }
        desk.ticket?.let { v ->
            Panel(bg = Celery) {
                Body("一次性邀请码 · " + permissionName(v.access))
                SelectionContainer {
                    Text(v.code, fontFamily = FontFamily.Monospace, color = Ink, fontSize = 16.sp)
                }
                Body("有效至 " + stampStudio(v.expires) + "。请私下展示，当面核对账号标识。", 14, Sub)
            }
        }
        b.invites.forEach { v ->
            Panel {
                Head(
                    if (v.user.isBlank()) "等待接收 · " + v.id.take(8)
                    else displayName(v.alias, v.user) + " 申请加入",
                    17,
                )
                Body(permissionName(v.access) + " · " + stampStudio(v.expires), 14, Sub)
                if (v.user.isNotEmpty()) LightAction("确认加入", enabled = !w.busy) { accept = v }
                Link("作废邀请") { desk.mutate("cancel", "invite" to v.id) }
            }
        }
    }
    Section("谁能看，谁能写")
    b.members.forEach { m ->
        Body(displayName(m.alias, m.user) + " · " + permissionName(m.access))
        if (b.owner && m.user != w.user) Link("移出成员", color = Red) { kick = m }
    }
    Body(
        "仅在房间内阅读。不可调用 AI、下载或访问私人资料。退出或移除后会撤回未合并批注，释放未完成任务。已授权并入的内容和已完成的署名分工保留到期。不能远程擦除已有副本。",
        14,
        Sub,
    )
    LightAction(if (b.owner) "关闭并删除房间" else "退出房间", enabled = !w.busy, tint = Red) { exit = true }
    accept?.let { v ->
        Confirm(
            "核对 " + displayName(v.alias, v.user),
            "将开放 " + b.lines.size + " 段原文和房间批注。权限为" + permissionName(v.access) + "。",
            "同意开放",
            false,
            { accept = null },
        ) {
            accept = null
            desk.mutate("admit", "invite" to v.id, "user" to v.user, "access" to v.access)
        }
    }
    kick?.let { m ->
        Confirm(
            "移出 " + displayName(m.alias, m.user) + "？",
            "未合并批注将撤回，未用邀请全部失效。",
            "确认移出",
            true,
            { kick = null },
        ) {
            kick = null
            desk.mutate("kick", "user" to m.user)
        }
    }
    if (exit)
        Confirm(
            if (b.owner) "永久关闭房间？" else "确认退出？",
            if (b.owner) "所有人都将失去原文和成果。" else "你将无法继续阅读，未并入的批注会撤回。",
            "确认",
            true,
            { exit = false },
        ) {
            exit = false
            desk.mutate(if (b.owner) "close" else "leave")
        }
}
