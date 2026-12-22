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

internal class RoomWork(val w: StudioWork, val id: String) {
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
    val saveContribution = rememberContributionSave(desk, visible)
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
        Body(
            permissionName(b.access, b.discussionOnly) + " · " + stampStudio(b.expires) + " 到期",
            14,
            Lime,
        )
        Head(b.title, 21, color = PaperWhite)
        Body(if (b.discussionOnly) "仅限确认的这一段 · 不开放原件或整稿" else b.source + " · 固定版本", 14, PaperWhite)
    }
    Section("共读室", "刷新房间") { scope.launch { desk.reload() } }
    val pages =
        when {
            b.nearby -> if (b.owner) listOf("发送内容", "当面核对") else listOf("独立作答", "接收与退出")
            card -> listOf("只看题面", "成员与邀请")
            b.discussionOnly -> listOf("单段评议", "成员与邀请")
            else -> listOf("对读", "成员与邀请", "分工", "共同稿") +
                if (b.workshop != null) listOf("跨科协作") else emptyList()
        }
    StudioTabs(pages.take(2), tab) { tab = it }
    if (pages.size > 2) StudioTabs(pages.drop(2), tab - 2) { tab = it + 2 }
    if (b.nearby) {
        if (tab == 0) QuestionAttempt(b) { tab = 1 } else QuestionPartners(desk, b)
        return
    }
    RoomCases(desk, b)
    val silenced = b.safety?.muted?.contains(w.user) == true
    val held = b.safety?.heldRows?.contains(row) == true
    if (b.offer?.user == w.user && tab != 1) Link("收到项目移交") { tab = 1 }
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
    val nextRow = destination
    if (nextRow > 0)
        Confirm("换到第 " + nextRow + " 段？", "当前未发送的批注会丢失。", "丢弃并切换", true, { destination = 0 }) {
            jump(nextRow, true)
        }
    when (tab) {
        0 -> {
            if (b.discussionOnly) Section("待评原段")
            else if (!card) {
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
            ReportEntry(desk, b, row)
            if (held) Caption("本段已暂停展示和互动。可在其他段落继续学习。")
            else if (silenced) Caption("你在本组已被禁言，仍可阅读或退出。")
            else if (b.writing) {
                val choices = roomKinds.keys.toList()
                val point = choices.indexOf(kind)
                Section(if (b.discussionOnly) "给作者的批注" else "写在第 $row 段旁")
                StudioTabs(roomKinds.values.take(2), point) { kind = choices[it] }
                StudioTabs(roomKinds.values.drop(2), point - 2) { kind = choices[it + 2] }
                val assoc = b.notes.find { it.id == parent }
                if (parent.isNotBlank()) Link("取消回复 " + (assoc?.alias ?: "已撤回批注")) { parent = "" }
                val cross = kind == "connection"
                if (b.discussionOnly)
                    Body(
                        when (kind) {
                            "support" -> "哪一句能支持这项判断？适用范围是什么？"
                            "limit" -> "哪个条件变了，结论就未必成立？"
                            "question" -> "需要作者补充哪个时间、样本或出处？"
                            else -> "从你的专业看，什么关系相似？哪里不一样？"
                        },
                        14,
                        Sub,
                    )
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
                if (b.discussionOnly) Body("同室成员可见。请勿粘贴受限材料或个人信息。", 14, Sub)
                else Toggle("同意署名并入", consent, "合并后会保留到房间到期或关闭。退出也不能单独撤回。") { consent = it }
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
                        "keep" to (!b.discussionOnly && consent),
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
                    key(n.id) { ReportEntry(desk, b, row, n) }
                    if (b.writing && !silenced && !held) Link("回复") { parent = n.id }
                    if (b.owner && n.keep && !n.merged)
                        LightAction("署名并入", enabled = !w.busy) {
                            desk.mutate("merge", "id" to n.id)
                        }
                    if (!n.merged && (n.user == w.user || b.owner))
                        Link("撤回批注", color = Red) { retract = n.id }
                }
            }
            val targetNote = retract
            if (targetNote.isNotBlank())
                Confirm("撤回未并入的批注？", "组员不再能看到这条批注。", "撤回", true, { retract = "" }) {
                    desk.mutate("retract", "id" to targetNote)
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
        4 -> DisciplineDesk(desk, b, row) { jump(it) }
        3 -> {
            if (b.writing && !b.discussionOnly) key(b.id, b.rev) {
                MyContributionPanel(desk, b, saveContribution)
            }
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
    var handTo by remember(b.id, b.access, b.offer) { mutableStateOf<RoomMember?>(null) }
    var takeOver by remember(b.offer) { mutableStateOf(false) }
    var exit by remember { mutableStateOf(false) }
    if (b.owner) {
        if (b.mode == "room")
            Toggle(if (b.discussionOnly) "允许新成员仅批注此段" else "允许新成员批注与认领", edit, "只影响下一个邀请码，默认仅读。") {
                edit = it
            }
        Action("生成短时邀请码", enabled = !w.busy) {
            desk.mutate("invite", "access" to if (edit) "edit" else "read")
        }
        desk.ticket?.let { v ->
            Panel(bg = Celery) {
                Body("一次性邀请码 · " + permissionName(v.access, b.discussionOnly))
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
                Body(
                    permissionName(v.access, b.discussionOnly) + " · " + stampStudio(v.expires),
                    14,
                    Sub,
                )
                if (v.user.isNotEmpty()) LightAction("确认加入", enabled = !w.busy) { accept = v }
                Link("作废邀请") { desk.mutate("cancel", "invite" to v.id) }
            }
        }
    }
    Section("谁能看，谁能写")
    val pending = b.offer
    val target = b.members.find { it.user == pending?.user }
    if (pending != null && target != null && (b.owner || target.user == w.user)) {
        Panel(bg = Celery) {
            Head(
                if (b.owner) "等 " + displayName(target.alias, target.user) + " 接管" else "邀请你接管本组项目",
                17,
            )
            Body(
                "仅移交本房间。保留原文、分工、批注和到期日，旧邀请码全部失效。原发起人保留批注权限，个人资料不移交。" +
                    stampStudio(pending.expires) +
                    " 前有效。",
                14,
                Sub,
            )
            if (!b.owner) Action("确认接管", enabled = !w.busy) { takeOver = true }
            Link(if (b.owner) "撤销移交" else "婉拒移交") {
                desk.mutate("cancelTransfer", "transfer" to pending.id)
            }
        }
        if (takeOver && !b.owner)
            Confirm(
                "接管「" + b.title + "」？",
                "你将负责成员管理、分工、合并与关闭房间。",
                "接管房间",
                false,
                { takeOver = false },
            ) {
                takeOver = false
                desk.mutate("acceptTransfer", "transfer" to pending.id)
            }
    }
    handTo?.let { m ->
        Confirm(
            "移交给 " + displayName(m.alias, m.user) + "？",
            "对方须在 24 小时内且房间到期前接管。届时旧邀请作废，你仅能批注和认领，不能再关闭房间。个人资料不随项目移交。",
            "发起移交",
            false,
            { handTo = null },
        ) {
            handTo = null
            desk.mutate("offerTransfer", "user" to m.user)
        }
    }
    b.members.forEach { m ->
        Body(displayName(m.alias, m.user) + " · " + permissionName(m.access, b.discussionOnly))
        key(m.user) { RoomControls(desk, b, m) }
        if (
            b.owner &&
                b.safety?.muted?.contains(m.user) != true &&
                pending == null &&
                b.mode == "room" &&
                !b.discussionOnly &&
                m.access == "edit"
        )
            Link("移交项目") { handTo = m }
        if (b.owner && m.user != w.user) Link("移出成员", color = Red) { kick = m }
    }
    Body(
        if (b.discussionOnly) "成员只能看这一段和评议批注，不开放其他资料、下载、分工、合并或移交。退出或被移除后撤回本人批注，无法收回已留存的副本。"
        else "仅在房间内阅读。不可调用 AI、下载房间内容或访问私人资料。可写成员可在共同稿导出本人的参与统计和另写的说明。退出或移除后会撤回未合并批注，释放未完成任务。已授权并入的内容和已完成的署名分工保留到期。不能远程擦除已有副本。",
        14,
        Sub,
    )
    LightAction(if (b.owner) "关闭并删除房间" else "退出房间", enabled = !w.busy, tint = Red) { exit = true }
    accept?.let { v ->
        Confirm(
            "核对 " + displayName(v.alias, v.user),
            "将开放 " +
                b.lines.size +
                " 段原文和房间批注。权限为" +
                permissionName(v.access, b.discussionOnly) +
                "。",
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
