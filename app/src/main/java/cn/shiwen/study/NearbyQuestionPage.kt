package cn.shiwen.study

import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import cn.shiwen.core.*

internal const val nearbyNotice = "当面输入短时码，需要联网。未使用 NFC、定位或自动发现设备。"

@Composable
internal fun QuestionComposer(w: StudioWork, s: Shelf, room: String) {
    val choices = s.real.filter(NearbyQuestion::eligible)
    var selected by remember { mutableStateOf("") }
    var opened by remember { mutableStateOf(false) }
    var manual by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var redacted by remember { mutableStateOf<String?>(null) }
    val source = choices.find { it.id == selected }
    val raw =
        if (selected.isEmpty()) manual else if (source == null) "" else redacted ?: source.question
    val issue =
        if (selected.isNotEmpty() && source == null) "原题权限已变化，请重新选择。"
        else NearbyQuestion.issue(title, raw)
    var preview by
        remember(selected, source?.version, source?.touched, raw, title) { mutableStateOf(false) }
    var approved by remember(preview) { mutableStateOf(false) }
    if (preview && issue.isEmpty()) {
        Panel(bg = Celery) {
            Head("发送前核对", 18)
            Body("申请前可见　" + title.trim() + " · " + w.session.me.who + " · 1 道题")
            Body("同学确认后仍需你核对账号和屏幕码", 14, Sub)
            Body(raw.trim(), 17, Ink)
            Body("仅上方题面。没有答案、提示、笔记、原文件或附件。不会调用模型。", 14, Ink)
        }
        Body("确认后共读服务先保存快照，15 分钟后失效。开放前对方收不到题面。可以从共读室列表直接撤销，无法收回对方截图或另存的副本。原稿修改不会同步。", 14, Sub)
        Toggle("我有权分享", approved, "已检查只有一道题，不含答案或私人信息，同意交给当前服务。") { approved = it }
        Action("创建限时题面", enabled = !w.busy && approved) {
            w.submit {
                val item =
                    call<StudioRoom>("shareQuestion", *NearbyQuestion.draft(room, title, raw))
                require(item.nearby && item.lines.single() == raw.trim())
                w.vm.replace(Place.STUDIO, item.id)
            }
        }
        LightAction("返回修改", enabled = !w.busy) { preview = false }
        return
    }
    Body(nearbyNotice, 14, Sub)
    Field(title, { title = it }, "公开课程简称", "例如，城市交通", max = 24)
    Body("申请前可见。请勿填写题目、答案、学号或具体班级。", 14, Sub)
    if (choices.isNotEmpty()) {
        Link(if (opened) "收起题目" else "从本机选普通文字题") { opened = !opened }
        if (opened) {
            var search by remember { mutableStateOf("") }
            Field(search, { search = it }, "查找题面", max = 100)
            val matches = choices.filter { it.question.contains(search, true) }
            Body("找到 " + matches.size + " 条，最多展示前 30 条。", 14, Sub)
            matches.take(30).forEach { e ->
                Link(e.question.take(80)) {
                    selected = e.id
                    opened = false
                    redacted = null
                }
            }
        }
    }
    if (selected.isNotEmpty()) {
        Panel(bg = Celery) {
            if (redacted == null) Body(raw.ifEmpty { "原题权限已变化。" })
            if (source != null && redacted == null) Link("只在本次删改题面") { redacted = source.question }
            if (source != null && redacted != null)
                Field(raw, { redacted = it }, "只发这道题", lines = 5, max = 1800)
            Link("改为手写") {
                selected = ""
                redacted = null
            }
        }
    } else Field(manual, { manual = it }, "只发这道题", "仅题干，可附必要选项", lines = 5, max = 1800)
    Body("只取一条普通文字题的题面，可以另写。常见的答案标记会被拦截，隐含的解法仍需本人检查。", 14, Sub)
    if (raw.isNotBlank() && title.isNotBlank() && issue.isNotEmpty()) Notice(issue)
    Action("预览实际发送内容", enabled = !w.busy && issue.isEmpty()) { preview = true }
}

@Composable
private fun LiveCode(value: String, large: Boolean = false) {
    SelectionContainer {
        Text(
            value,
            modifier = Modifier.testTag(if (large) "question-check" else "question-invite"),
            fontFamily = FontFamily.Monospace,
            color = Ink,
            fontSize = if (large) 28.sp else 19.sp,
            lineHeight = if (large) 34.sp else 27.sp,
        )
    }
}

@Composable
internal fun QuestionWait(w: StudioWork, v: Admission) {
    Panel(bg = Celery) {
        Head(v.title + " · " + displayName(v.alias, v.user), 17)
        Body("请出示给当面的发起人 · 我的标识 " + w.session.me.who, 14, Sub)
        LiveCode(v.mark, true)
        Body("单题核对码。请勿转发。认错人请立即取消申请。", 14, Sub)
    }
}

@Composable
internal fun RevokeQuestion(w: StudioWork, r: RoomTitle, refresh: () -> Unit) {
    var confirm by remember(r.id, r.rev) { mutableStateOf(false) }
    Link("撤销这次分享", color = Red) { confirm = true }
    if (confirm)
        Confirm(
            "撤销「" + r.title + "」并删除单题？",
            "所有邀请及访问将失效，无法收回另存副本。",
            "确认撤销分享",
            true,
            { confirm = false },
        ) {
            w.submit {
                call<StudioAck>("close", "room" to r.id, "rev" to r.rev)
                w.vm.notice("已撤销此次单题分享。")
                refresh()
            }
        }
}

@Composable
internal fun QuestionPreview(w: StudioWork, x: InvitationView, code: String, clear: () -> Unit) {
    var decline by remember(x.invite) { mutableStateOf(false) }
    Panel(bg = Bud) {
        Head(x.title, 19)
        Body(displayName(x.alias, x.host) + " 邀请你查看一道题 · 仅读")
        Body(stampStudio(x.expires) + " 前有效。申请只发送你的化名和账号标识。", 14, Sub)
        Body("没有答案、提示或附件。限时访问可撤销，独立作答只在本页保留。", 14, Sub)
        when {
            x.copy.isNotEmpty() -> {
                Body("已有这道题的访问记录，不再创建副本。")
                Action("打开已收到的题", enabled = !w.busy) { w.vm.replace(Place.STUDIO, x.copy) }
            }
            x.pending -> {
                Body("已经申请过，请在等待记录中出示核对码。")
                Link("回到等待记录") { w.vm.back() }
            }
            else -> {
                Action("申请接收这道题", enabled = !w.busy) {
                    w.submit {
                        val response =
                            call<InvitationView>(
                                "request",
                                "invite" to x.invite,
                                "code" to code,
                                "accept" to true,
                            )
                        require(response.nearby)
                        w.vm.notice("已申请，请当面出示核对码。未开放前看不到题面。")
                        w.vm.back()
                    }
                }
                LightAction("拒收并作废此码", enabled = !w.busy) { decline = true }
            }
        }
    }
    if (decline)
        Confirm("拒收此题？", "拒收后此邀请码将作废。不会收到题面。", "确认拒收", true, { decline = false }) {
            w.submit {
                call<StudioAck>(
                    "declineQuestion",
                    "invite" to x.invite,
                    "code" to code,
                    "decline" to true,
                )
                clear()
                w.vm.notice("已拒收，此邀请码已作废。")
            }
        }
}

@Composable
internal fun QuestionAttempt(b: StudioRoom, invite: () -> Unit) {
    Panel(bg = Celery) {
        Body(if (b.owner) "只给一位同学看这一题" else "限时查看 · 只有题面", 14, Sub)
        Body(b.lines.single(), 17, Ink)
    }
    if (b.owner) {
        Body(if (b.members.size > 1) "已开放给一位同学，可随时撤销。" else "请对方打开同一服务的共读室，核对课程与账号。")
        Action(if (b.members.size > 1) "查看接收与撤销" else "当面邀请一位同学", onClick = invite)
        return
    }
    var first by remember(b.id) { mutableStateOf("") }
    var again by remember(b.id) { mutableStateOf("") }
    var step by remember(b.id) { mutableIntStateOf(0) }
    Section("独立试一试")
    Body("没有标准答案，不判分。作答只留在本页内存里，不发送、不计入掌握记录。离开、切到后台或访问失效时清空。", 14, Sub)
    when (step) {
        0 -> {
            Field(first, { first = it }, "我的独立作答", lines = 4, max = 1800)
            Action("遮住初答再试", enabled = first.isNotBlank()) { step = 1 }
        }
        1 -> {
            Field(again, { again = it }, "再答一次", lines = 4, max = 1800)
            Action("对照两次回答", enabled = again.isNotBlank()) { step = 2 }
            Link("回看初答") { step = 0 }
        }
        else -> {
            Panel {
                Body("初答", 14, Sub)
                Body(first)
                Body("第二次", 14, Sub)
                Body(again)
            }
            Body(if (first.trim() == again.trim()) "两次文字一致。请与同学核对依据。" else "两次表述有变化，哪一处需要查证？")
        }
    }
    if (first.isNotEmpty() || again.isNotEmpty())
        Link("清空我的作答") {
            first = ""
            again = ""
            step = 0
        }
}

@Composable
internal fun QuestionPartners(d: RoomWork, b: StudioRoom) {
    val owner = b.members.find { it.access == "owner" }
    val peer = b.members.find { it.access == "read" }
    val v = b.invites.firstOrNull()
    val code = d.ticket?.takeIf { it.invite == v?.id }?.code
    var mark by remember(v?.id) { mutableStateOf("") }
    var confirm by remember(b.id, v?.id, peer?.user) { mutableStateOf("") }
    val busy = d.w.busy
    Section(if (b.owner) "当面核对一位同学" else "这道题来自")
    if (owner != null) Body("发起人　" + displayName(owner.alias, owner.user))
    if (peer != null) Body("收件人　" + displayName(peer.alias, peer.user))
    Body(nearbyNotice, 14, Sub)
    if (b.owner) {
        if (peer == null && v == null)
            Action("生成当面邀请码", enabled = !busy) { d.mutate("invite", "access" to "read") }
        if (v != null && v.user.isBlank()) {
            Panel(bg = Celery) {
                if (code != null) {
                    Body("请对方在「共读邀请码」输入，只含随机码。", 14, Sub)
                    LiveCode(code.chunked(4).joinToString(" "))
                } else Body("邀请码只显示一次。如需重新出示，请先作废。")
                Body("有效至 " + stampStudio(v.expires) + "，等待对方申请。", 14, Sub)
            }
        }
        if (v != null && v.user.isNotBlank()) {
            Head("申请人　" + displayName(v.alias, v.user), 17)
            Body("当面核对对方屏幕上的称呼和账号标识，再输入对方等待页的 6 位核对码。请勿只按同名称呼放行。", 14, Sub)
            Field(mark, { mark = it.filter { c -> c in '0'..'9' } }, "对方屏幕核对码", max = 6)
            Panel(bg = Celery) {
                Body("将开放「" + b.title + "」中的一道题", 14, Sub)
                Body(b.lines.single())
            }
            Action("核对无误，开放题面", enabled = !busy && mark.length == 6) { confirm = "allow" }
        }
        if (v != null)
            LightAction(if (v.user.isBlank()) "作废此次邀请码" else "拒绝并作废邀请", enabled = !busy) {
                d.mutate("cancel", "invite" to v.id)
            }
        if (peer != null) LightAction("撤销对方访问", enabled = !busy) { confirm = "kick" }
    }
    Body("只读这份快照。不附带笔记、答案或附件。截图、手抄及另存副本无法收回。", 14, Sub)
    Link(if (b.owner) "撤销并删除此题" else "退出此题", color = Red) { confirm = "exit" }
    when (confirm) {
        "allow" ->
            if (v != null)
                Confirm(
                    "确认给 " + displayName(v.alias, v.user) + " 仅读这一题？",
                    "不带答案，已另存的副本无法收回。",
                    "确认开放单题",
                    close = { confirm = "" },
                ) {
                    d.mutate(
                        "admit",
                        "invite" to v.id,
                        "user" to v.user,
                        "access" to "read",
                        "accept" to true,
                        "mark" to mark,
                    )
                }
        "kick" ->
            if (peer != null)
                Confirm(
                    "撤销 " + displayName(peer.alias, peer.user) + " 的访问？",
                    "无法收回已另存的副本。",
                    "确认撤销访问",
                    true,
                    { confirm = "" },
                ) {
                    d.mutate("kick", "user" to peer.user)
                }
        "exit" ->
            Confirm(
                if (b.owner) "撤销并删除此题？" else "退出此题？",
                if (b.owner) "所有邀请同时失效。" else "退出后无法继续查看，作答也会清空。",
                "确认",
                true,
                { confirm = "" },
            ) {
                d.mutate(if (b.owner) "close" else "leave")
            }
    }
}
