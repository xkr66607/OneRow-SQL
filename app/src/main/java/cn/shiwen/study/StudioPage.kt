package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.*

fun stampStudio(ms: Long) =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(ms))

class StudioWork(
    val vm: StudyModel,
    val session: StudioSession,
    private val scope: CoroutineScope,
) {
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    val client = session.client
    val user = session.me.user

    fun failed(t: Exception) {
        if (t is CancellationException) throw t
        error = t.studioMessage()
        if (t is StudioProblem && t.code == 401 && vm.studio === session) {
            vm.leaveStudio(session)
            vm.notice(error)
        }
    }

    fun submit(block: suspend StudioClient.() -> Unit) {
        if (busy) return
        busy = true
        error = ""
        scope.launch {
            try {
                client.block()
            } catch (t: Exception) {
                failed(t)
            } finally {
                busy = false
            }
        }
    }

    fun clear() {
        vm.leaveStudio(session)
    }
}

@Composable
fun studioVisible(): Boolean {
    val life = LocalLifecycleOwner.current.lifecycle
    var visible by
        remember(life) { mutableStateOf(life.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    DisposableEffect(life) {
        val observer = LifecycleEventObserver { _, _ ->
            visible = life.currentState.isAtLeast(Lifecycle.State.RESUMED)
        }
        life.addObserver(observer)
        onDispose { life.removeObserver(observer) }
    }
    return visible
}

@Composable
fun StudioTabs(items: List<String>, tab: Int, on: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEachIndexed { i, label -> Choose(label, i == tab, Modifier.weight(1f)) { on(i) } }
    }
}

@Composable
fun StudioPage(vm: StudyModel, s: Shelf, r: Route) {
    val session = vm.studio
    if (session == null) {
        SignIn(vm)
        return
    }
    key(session, r.nonce) {
        val scope = rememberCoroutineScope()
        val w = remember { StudioWork(vm, session, scope) }
        val title =
            when (r.id) {
                "" -> "协作与接力"
                "device" -> "账号与设备"
                "pad" -> "私人接力"
                "new" -> "准备分享范围"
                "accept" -> "当面核对"
                else -> "小组共读"
            }
        FlowPage(
            vm,
            title,
            actions = { if (r.id != "device") Link("设备") { vm.go(Place.STUDIO, "device") } },
        ) {
            if (r.id.isEmpty())
                Caption(if (session.accountStore == null) "正在沿用本机库" else "独立账号库 · 退出后切回本机")
            if (w.error.isNotBlank()) Notice(w.error)
            when (r.id) {
                "" -> Lobby(w)
                "device" -> Account(w)
                "pad" -> Pads(w, s)
                "new" -> NewRoom(w, s)
                "accept" -> JoinRoom(w)
                else -> SharedRoom(w, r.id)
            }
        }
    }
}

@Composable
private fun SignIn(vm: StudyModel) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    val service = remember(url) { studyServiceAddress(url) }
    var login by remember { mutableStateOf("") }
    var alias by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var enroll by remember { mutableStateOf("") }
    var device by remember { mutableStateOf("我的安卓") }
    var reg by remember { mutableStateOf(false) }
    var lost by remember { mutableStateOf(false) }
    var recovery by remember { mutableStateOf("") }
    var changed by remember { mutableStateOf(false) }
    var trust by remember { mutableStateOf(false) }
    var personal by remember { mutableStateOf(false) }
    val mic by LectureService.state.collectAsState()
    var signing by remember { mutableStateOf<Job?>(null) }
    val busy = signing != null
    var error by remember { mutableStateOf("") }
    FlowPage(vm, "协作与接力") {
        if (busy) {
            Panel {
                Head("正在核验账号", 20)
                Body(service.orEmpty(), 14, Sub)
                LightAction("取消等待") {
                    signing?.cancel()
                    signing = null
                    password = ""
                    enroll = ""
                    recovery = ""
                    trust = false
                    error = "已停止等待。若刚才在注册或重置密码，请先尝试登录，核对操作是否已生效。"
                }
            }
            return@FlowPage
        }
        Panel(bg = Night) {
            Head("换台设备接着学", 20, color = PaperWhite)
            Body("用老师或队友提供的地址登录，可开启加密同步、共同批注，或连接团队提供的 AI。", 14, PaperWhite)
            Link("先不登录，去找课", color = Lime) { vm.home(Place.COURSES) }
        }
        StudioTabs(listOf("登录", "注册"), if (reg) 1 else 0) {
            if (!busy) {
                reg = it == 1
                lost = false
                changed = false
                recovery = ""
                password = ""
                enroll = ""
                error = ""
            }
        }
        Field(
            url,
            {
                if (url != it) {
                    password = ""
                    enroll = ""
                    recovery = ""
                    changed = false
                    error = ""
                }
                url = it
                trust = false
            },
            "共读服务地址",
            "粘贴团队提供的学习网址",
            max = 300,
        )
        if (url.isNotBlank() && service == null) {
            Caption("请使用团队的 HTTPS 根地址或以 /#/studio 结尾的学习网址。地址里不能有账号、口令或其他参数。")
        }
        if (reg) {
            Field(enroll, { enroll = it }, "服务注册口令", "向服务管理员获取", max = 100, password = true)
            Caption("向管理员单独领取。30 分钟内有效，注册成功后失效。共读邀请码不能用来注册。")
        }
        Field(login, { login = it }, "个人账号", "4 至 36 位字母、数字、点、横线或下划线", max = 36)
        if (reg) Field(alias, { alias = it }, "组内称呼", "建议使用化名", max = 28)
        Field(
            password,
            { password = it },
            if (lost) "新密码" else "独立密码",
            "至少 12 位",
            max = 128,
            password = true,
        )
        if (lost) {
            Field(recovery, { recovery = it }, "登录恢复码", max = 43, password = true)
            Caption("重置会让所有设备退出。登录恢复码不能解密接力稿和学习库。")
        } else Field(device, { device = it }, "本机名称", max = 40)
        if (!reg)
            Link(if (lost) "返回登录" else "使用登录恢复码重置密码") {
                if (!busy) {
                    lost = !lost
                    changed = false
                    recovery = ""
                    password = ""
                }
            }
        if (changed) Notice("请用新密码登录。原恢复码已失效，请另存一份新码。", "密码已重置")
        if (!lost) {
            Toggle(
                "沿用本机库（仅个人设备）",
                personal,
                if (personal) "退出后本机学习记录仍可见。共用设备请关闭此项。" else "默认打开独立账号库。退出或结束应用后回到本机库，重登同一账号可继续。",
            ) {
                if (!busy) personal = it
            }
            if (mic.busy) Caption("请先结束当前课堂录音再切换学习库。")
        }
        Toggle("我信任此服务", trust, "由 ${service ?: "已核对的地址"} 处理账号、设备与共读正文。登录仅保留在当前应用进程。") {
            trust = it && service != null
        }
        if (error.isNotEmpty()) Body(error, 15, Red)
        Action(
            if (reg) "创建个人账号" else if (lost) "重置密码并退出所有设备" else "登录服务",
            enabled =
                trust &&
                    service != null &&
                    !mic.busy &&
                    !busy &&
                    login.isNotBlank() &&
                    password.trim().length >= 12 &&
                    (if (lost) recovery.length == 43 else device.isNotBlank()) &&
                    (!reg || alias.isNotBlank() && enroll.isNotBlank()),
        ) {
            val endpoint = service ?: return@Action
            val transfer =
                scope.launch(start = CoroutineStart.LAZY) {
                    try {
                        if (lost) {
                            StudioClient(endpoint)
                                .call<StudioAck>(
                                    "recover",
                                    "login" to login.trim(),
                                    "password" to password,
                                    "recovery" to recovery.trim(),
                                )
                            ensureActive()
                            lost = false
                            changed = true
                            password = ""
                            recovery = ""
                            return@launch
                        }
                        val params =
                            mutableListOf(
                                "login" to login,
                                "password" to password,
                                "device" to device,
                            )
                        if (reg) {
                            params += ("alias" to alias)
                            params += ("enroll" to enroll.trim())
                        }
                        val u =
                            StudioClient(endpoint)
                                .call<StudioUser>(
                                    if (reg) "register" else "login",
                                    *params.toTypedArray(),
                                )
                        require(u.token.isNotBlank())
                        val signed = StudioClient(endpoint, u.token)
                        try {
                            ensureActive()
                            password = ""
                            enroll = ""
                            val separate =
                                if (personal) null
                                else Store.forAccount(vm.getApplication(), endpoint, u.user)
                            ensureActive()
                            check(!LectureService.state.value.busy && vm.studio == null)
                            vm.studio = StudioSession(signed, u, separate)
                            vm.videoOnToday = false
                            vm.home(Place.STUDIO)
                        } catch (t: Exception) {
                            withContext(NonCancellable) {
                                runCatching { signed.call<StudioAck>("logout") }
                            }
                            if (t is CancellationException) throw t
                            error = "账号验证成功，但未能打开学习库。原资料未更改，请重试。"
                        }
                    } catch (t: CancellationException) {
                        throw t
                    } catch (t: Exception) {
                        ensureActive()
                        error =
                            if (t is IllegalArgumentException) "核对 HTTPS 服务根地址或本机地址。"
                            else if (reg && t is StudioProblem && t.code == 403)
                                "请核对服务地址和单次注册口令。若上次注册时掉线，先试登录。口令失效请联系管理员重发。"
                            else t.studioMessage()
                    } finally {
                        if (signing === coroutineContext[Job]) signing = null
                    }
                }
            signing = transfer
            transfer.start()
        }
        Body("没有默认云端。开发者用 Node.js 24 运行项目内的共读服务。本地调试需转发端口，远程连接使用 HTTPS。", 14, Sub)
    }
}

@Composable
private fun Lobby(w: StudioWork) {
    val visible = studioVisible()
    var current by remember { mutableStateOf<StudioList?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(visible, tick) {
        current = null
        if (visible && w.session.me.discussionAvailable) {
            val status = w.vm.reviewDiscussions()
            if (status.isNotBlank()) w.vm.notice(status)
        }
        while (visible) {
            try {
                current = w.client.call<StudioList>("rooms")
                w.error = ""
            } catch (t: Exception) {
                current = null
                w.failed(t)
            }
            delay(7000)
        }
    }
    val vm = w.vm
    if (!visible) return
    Panel(bg = Night) {
        Body(w.session.me.who, 15, Lime)
        Head("共读与限时题面", 21, color = PaperWhite)
        Body("分享一次快照，双方确认后才开放正文。各自的批注可以署名并入成果。", 15, PaperWhite)
    }
    AccountModel(w)
    LibraryControl(w)
    Action("发起共读或分享", icon = Icons.Outlined.Add) { vm.go(Place.STUDIO, "new") }
    Body("只请同学批注一段？在研究与写作里保留一版，再到导出页选段评议。", 14, Sub)
    LightAction("输入共读邀请码") { vm.go(Place.STUDIO, "accept") }
    LightAction("私人接力", icon = Icons.Outlined.Lock) { vm.go(Place.STUDIO, "pad") }
    Section("我的房间", "刷新列表") { tick++ }
    val list = current ?: return
    if (list.rooms.isEmpty()) Body("还没有参与的共读。可先让同学当面出示邀请。", 15, Sub)
    list.rooms.forEach { r ->
        LineItem(
            r.title,
            Icons.Outlined.Groups,
            (when {
                r.nearby && r.access == "owner" -> "我分享的单题"
                r.nearby -> "收到的单题"
                r.mode == "card" -> "限时题面"
                else -> permissionName(r.access, r.discussionOnly)
            }) + " · " + stampStudio(r.expires) + " 到期",
        ) {
            vm.go(Place.STUDIO, r.id)
        }
        if (r.nearby && r.access == "owner") RevokeQuestion(w, r) { tick++ }
    }
    list.waiting.forEach { v ->
        if (v.mark.isNotEmpty()) QuestionWait(w, v)
        Body("等待确认 · " + permissionName(v.access) + " · " + stampStudio(v.expires))
        Link("取消申请") {
            w.submit {
                call<StudioAck>("cancel", "invite" to v.id)
                tick++
            }
        }
    }
}

@Composable
private fun Account(w: StudioWork) {
    val u = w.session.me
    var erase by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<StudioDevice?>(null) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { w.submit { w.session.refresh() } }
    Head(u.who, 19)
    ResetLogin(w)
    LibraryControl(w)
    Body(w.client.endpoint + " · " + u.login, 14, Sub)
    Section("登录设备", "更新清单") { w.submit { w.session.refresh() } }
    u.devices.forEach { d ->
        Panel {
            Head(d.label + if (u.device == d.id) " · 此设备" else "", 17)
            Body("最近活动 " + stampStudio(d.seen), 14, Sub)
            if (u.device != d.id) Link("终止登录") { confirm = d }
        }
    }
    confirm?.let { d ->
        Confirm(
            "终止 " + d.label + " 的登录？",
            "旧设备无法继续访问。已留存的副本无法远程擦除。",
            "终止",
            true,
            { confirm = null },
        ) {
            confirm = null
            w.submit {
                call<StudioAck>("revoke", "device" to d.id)
                w.session.refresh()
            }
        }
    }
    Caption(
        if (w.session.accountStore == null) "正在沿用本机库，退出后本机学习记录仍然可见。"
        else "独立账号库留在此设备。重新登录可访问，未同步的内容只在此处。",
    )
    Action("退出本机登录", enabled = !w.busy) {
        w.submit {
            call<StudioAck>("logout")
            w.clear()
        }
    }
    Link("离线清除当前凭据") { w.clear() }
    Body("离线清除不会终止服务端会话。在另一台设备可终止旧登录。", 14, Sub)
    if (!erase) Link("申请注销账号", color = Red) { erase = true }
    else {
        Notice(
            "注销后将无法通过此账号重新打开独立账号库，请先导出要保留的资料。不可恢复。注销将删除账号、共读室、服务端接力稿和当前设备的接力草稿。其他房间内已合并的内容匿名留存到期，另存副本仍在。",
        )
        Caption("实作课的表格、照片与作品留在各台设备，注销后无法再登录找回。请先在用过的设备上另存或删除。")
        LightAction("先整理本机实作课", enabled = !w.busy) {
            password = ""
            erase = false
            w.vm.go(Place.PATHS, "works")
        }
        Field(password, { password = it }, "重新输入账号密码", max = 128, password = true)
        LightAction("确认永久注销", enabled = !w.busy && password.length >= 12, tint = Red) {
            w.submit {
                call<StudioAck>("erase", "password" to password)
                try {
                    reviewRecords(ctx, u.user + w.session.accountStore?.db?.fileScope.orEmpty())
                        .edit()
                        .clear()
                        .apply()
                    val ok =
                        withContext(Dispatchers.IO) {
                            ctx.applicationContext
                                .getSharedPreferences(
                                    "pending-" + u.user,
                                    android.content.Context.MODE_PRIVATE,
                                )
                                .edit()
                                .clear()
                                .commit()
                        }
                    if (!ok) w.vm.notice("已注销。未能删除本机加密草稿，请检查存储。")
                } finally {
                    w.clear()
                }
            }
        }
        Link("取消注销") {
            erase = false
            password = ""
        }
    }
    Section("近期操作")
    val labels =
        mapOf(
            "registered" to "注册",
            "signedIn" to "设备登录",
            "signedOut" to "一台设备退出",
            "revoked" to "终止其他设备",
            "paired" to "启用接力",
            "created" to "创建共读",
            "invited" to "生成邀请",
            "requested" to "收到申请",
            "admitted" to "确认加入",
            "joined" to "加入共读",
            "cancelled" to "取消邀请",
            "memberLeft" to "成员离开",
            "transferSent" to "已发起共读移交",
            "transferAsked" to "收到共读移交请求",
            "transferCancelled" to "共读移交已取消",
            "transferDone" to "已移交共读室",
            "transferReceived" to "接管共读室",
            "accessEnded" to "结束访问",
            "merged" to "批注合并",
            "closed" to "关闭房间",
            "padDeleted" to "删除接力稿",
        )
    u.events.take(25).forEach {
        Body(stampStudio(it.at) + "　" + labels[it.kind].orEmpty(), 14, Sub)
    }
}

@Composable
private fun JoinRoom(w: StudioWork) {
    var code by remember { mutableStateOf("") }
    var v by remember { mutableStateOf<InvitationView?>(null) }
    Body("我的称呼　" + w.session.me.who, 15, Pine)
    Field(
        code,
        {
            code = it
            v = null
        },
        "共读邀请码",
        max = 40,
    )
    LightAction("先看邀请范围", enabled = !w.busy && code.isNotBlank()) {
        val key = code
        w.submit {
            val next = call<InvitationView>("peek", "code" to key)
            if (code == key) v = next
        }
    }
    v?.let { x ->
        if (x.nearby) {
            QuestionPreview(w, x, code) {
                code = ""
                v = null
            }
            return@let
        }
        Panel(bg = Bud) {
            Head(x.title, 19)
            Body(
                displayName(x.alias, x.host) +
                    " 邀请你读 " +
                    x.count +
                    " 段 · " +
                    permissionName(x.access, x.discussionOnly),
            )
            Body(stampStudio(x.expires) + " 前有效。仅提交化名和账号标识，对方核对前不传正文。", 14, Sub)
            Action("核对无误，申请加入", enabled = !w.busy) {
                w.submit {
                    call<InvitationView>(
                        "request",
                        "invite" to x.invite,
                        "code" to code,
                        "accept" to true,
                    )
                    w.vm.notice("请等待对方确认")
                    w.vm.back()
                }
            }
            Link("拒绝并清空") {
                code = ""
                v = null
            }
        }
    }
    Body(nearbyNotice, 14, Sub)
}

@Composable
private fun NewRoom(w: StudioWork, s: Shelf) {
    var card by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var allow by remember { mutableStateOf(false) }
    var days by remember { mutableIntStateOf(7) }
    val room = remember { uid() }
    StudioTabs(listOf("共读一份原文", "只分享题面"), if (card) 1 else 0) {
        if (card != (it == 1) && !w.busy) {
            card = it == 1
            allow = false
            body = ""
            title = ""
            source = ""
        }
    }
    if (card) {
        QuestionComposer(w, s, room)
        return
    }
    Field(
        title,
        {
            title = it
            allow = false
        },
        "邀请标题",
        "确认前可见，请勿填写敏感内容",
        max = 72,
    )
    Field(
        source,
        {
            source = it
            allow = false
        },
        "来源与版本",
        max = 100,
    )
    Field(
        body,
        {
            body = it
            allow = false
        },
        "共读正文",
        "每行一段，最多 160 段。",
        lines = 5,
        max = 12000,
    )
    Body("留存期限")
    val terms = listOf(1, 7, 30)
    StudioTabs(terms.map { "$it 天" }, terms.indexOf(days)) {
        days = terms[it]
        allow = false
    }
    Body("服务可处理这份快照，不随原稿改变。不开放 AI 和导出。撤销不能收回同学另存的副本。", 14, Sub)
    Toggle("我有权分享", allow, "我已去除私人和受限内容，同意将以上内容交给此服务。") { allow = it }
    Action(
        "创建共读室",
        enabled =
            !w.busy && allow && body.isNotBlank() && title.isNotBlank() && source.isNotBlank(),
    ) {
        w.submit {
            val r =
                call<StudioRoom>(
                    "createRoom",
                    "room" to room,
                    "title" to title,
                    "source" to source,
                    "body" to body,
                    "mode" to "room",
                    "days" to days,
                )
            w.vm.replace(Place.STUDIO, r.id)
        }
    }
}
