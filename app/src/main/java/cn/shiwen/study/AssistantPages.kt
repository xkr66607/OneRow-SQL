package cn.shiwen.study

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import cn.shiwen.core.Role as Speaker
import kotlinx.coroutines.*

@Composable
fun Settings(vm: StudyModel, p: Profile) {
    var endpoint by remember { mutableStateOf(p.gateway.ifBlank { "http://127.0.0.1:8787" }) }
    var token by remember { mutableStateOf(p.token) }
    var on by remember { mutableStateOf(p.enabled) }
    var message by remember { mutableStateOf("") }
    FlowPage(
        vm,
        "模型服务",
        footer = {
            Foot {
                Action("保存设置", Modifier.fillMaxWidth()) {
                    val address = runCatching { Tutor.endpoint(endpoint) }.getOrNull()
                    when {
                        !on ->
                            vm.job {
                                settings { it.copy(enabled = false, gateway = "", token = "") }
                                vm.notice("服务已关闭，口令已移除")
                                vm.back()
                            }
                        address == null -> message = "请填写 HTTPS 服务根地址。本机调试可用 http://127.0.0.1:8787。"
                        token.trim().length !in 24..256 ||
                            token.trim().any { it.code !in 33..126 } ->
                            message = "需要中转服务生成的 24 位以上访问口令，请勿在此填写模型 API Key。"
                        token.trim().startsWith("sk-") -> message = "检测到疑似模型密钥。请只在服务端配置该密钥。"
                        else ->
                            vm.job {
                                settings {
                                    it.copy(enabled = true, gateway = address, token = token.trim())
                                }
                                vm.notice("已保存，每次发送仍需确认")
                                vm.back()
                            }
                    }
                }
            }
        },
    ) {
        Head("学习资料由你决定")
        Panel {
            Toggle("允许按次使用模型", on, "关闭并保存后清除地址和口令，隐藏此前的模型问答。") { on = it }
            if (on) {
                Field(
                    endpoint,
                    { endpoint = it },
                    "你的拾问服务地址",
                    "https://study.example.org",
                    max = 240,
                )
                Field(token, { token = it }, "拾问访问口令", "由服务管理员提供", password = true, max = 256)
            }
        }
        if (message.isNotBlank()) Notice(message, tone = Sand)
        Notice(
            "离线时仍可使用课堂录音、中文转写、图片识别、原句查找、课程示例、问答和遮挡卡。",
            "不连接也能使用",
            Bud,
            Icons.Outlined.OfflineBolt,
        )
        Label("服务如何使用资料")
        Body("可以连接你们自己部署的 DeepSeek 或 Ollama 服务。联网模式只能发送你在预览页确认的问题和文字片段，不会上传整本 PDF、原图、音频或其他课程的记录。")
        Body("材料会先进入你设置的服务器，再由配置的模型处理。请向服务提供者核实用途、计费和保留政策后再使用。发出后不能撤回，断线不会自动重发。")
        Caption("本地开发可执行 adb reverse tcp:8787 tcp:8787。配置方式和口令生成步骤见项目 README。")
    }
}

@Composable
fun Conversation(vm: StudyModel, s: Shelf, e: Entry) {
    val p = s.profile
    var mode by rememberSaveable {
        mutableStateOf(Teaching.entries.firstOrNull { it.code == vm.route.opt } ?: Teaching.LEAD)
    }
    var external by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf(e.question.take(400)) }
    var pending by
        remember(e, p.gateway, p.token, p.enabled, query, mode) { mutableStateOf<Request?>(null) }
    var error by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pairs by rememberSaveable { mutableIntStateOf(4) }
    var mem by remember { mutableStateOf<Entry?>(null) }
    val scope = rememberCoroutineScope()
    val cloudAvailable = !e.hidden && Dialogue.permitted(e, p.enabled)
    val history = remember(e, p.enabled) { Dialogue.history(e, p.enabled) }
    val cloud = external && cloudAvailable
    LaunchedEffect(cloudAvailable) {
        if (!cloudAvailable) {
            external = false
            pending = null
        }
    }
    val memories =
        if (p.memoryAllowed && !e.protected)
            s.real.filter {
                it.memo.isNotBlank() &&
                    it.id != e.id &&
                    it.accessible &&
                    !it.protected &&
                    !it.reviewSource
            }
        else emptyList()
    fun send(request: Request?) {
        val q = query.trim()
        val picked = mode
        val version = e.version
        val courseText = e.source
        val consent = p
        sending = true
        error = ""
        pending = null
        scope.launch {
            var ticket: SendNote? = null
            var outcome = "请求未完成 · 送达未知"
            try {
                val answer =
                    if (request != null) {
                        val current = vm.store.shelf.value
                        val fresh = checkNotNull(current.entry(e.id))
                        check(
                            Dialogue.permitted(fresh, current.profile.enabled) &&
                                fresh.version == version &&
                                fresh.source == courseText &&
                                current.profile.gateway == consent.gateway &&
                                current.profile.token == consent.token,
                        )
                        val note =
                            SendNote(
                                e.id,
                                version,
                                Tutor.endpoint(consent.gateway),
                                request.sources.map { it.id },
                                picked.code,
                            )
                        vm.store.authorise(note, consent, request, e)
                        ticket = note
                        val result = Gateway.ask(consent, request)
                        outcome = "已收到网关回复"
                        Turn(
                            result.answer,
                            Speaker.COACH,
                            attribution =
                                if (result.provider == "网关规则换题") result.provider
                                else "模型 · " + result.provider,
                            viaGateway = true,
                            version = version,
                            quotes = request.sources.filter { it.id in result.citations },
                            next = result.next,
                            reference = result.reference,
                            mode = picked.code,
                        )
                    } else
                        withContext(Dispatchers.Default) { Tutor.offline(e, q, picked, vm.catalog) }
                vm.store.edit(e.id) { old ->
                    check(
                        old.version == version &&
                            old.accessible &&
                            old.source == courseText &&
                            (request == null ||
                                (!old.hidden &&
                                    old.privacyEpoch == e.privacyEpoch &&
                                    Dialogue.permitted(old, vm.store.shelf.value.profile.enabled) &&
                                    vm.store.shelf.value.profile.gateway == consent.gateway &&
                                    vm.store.shelf.value.profile.token == consent.token)),
                    )
                    val help =
                        when (picked) {
                            Teaching.LEAD -> Aid.HINT
                            Teaching.EXPLAIN -> Aid.EXAMPLE
                            else -> Aid.NONE
                        }
                    val draft =
                        if (
                            (old.attempts.isEmpty() || old.draft != null) &&
                                help != Aid.NONE &&
                                !old.hidden
                        )
                            (old.draft ?: Work()).let { it.copy(help = it.help.plus(help)) }
                        else old.draft
                    old.copy(
                        chat =
                            old.chat +
                                Turn(q, Speaker.STUDENT, version = version) +
                                answer.copy(
                                    at = maxOf(answer.at, (old.chat.lastOrNull()?.at ?: 0L) + 1),
                                ),
                        draft = draft,
                    )
                }
                query = ""
            } catch (ex: CancellationException) {
                outcome = "本机已停止 · 可能已送达"
                throw ex
            } catch (t: GatewayError) {
                error = t.messageForUser
            } catch (_: Exception) {
                error = "未收到可用回应。请核对网络、材料权限或改用本机引导。本次请求不会自动重发。"
            } finally {
                ticket?.let { note -> vm.job { receipt(note.id, outcome) } }
                sending = false
            }
        }
    }
    FlowPage(
        vm,
        "学习伙伴",
        actions = { IconTouch(Icons.Outlined.Tune, "模型设置") { vm.go(Place.AI_SETTINGS) } },
    ) {
        Panel(bg = Bud) {
            Label(e.question, 16, lines = 3)
            Caption("${e.course} · v${e.version}")
            Link("回到原文") { vm.go(Place.SOURCE, e.id) }
        }
        if (!e.hidden && !e.reviewSource && !sending && !external)
            Link("本机分步辅导 · 不用配置") { vm.go(Place.GUIDE, e.id) }
        if (e.protected) Notice("这条疑问只能在本机学习。", tone = Sand, icon = Icons.Outlined.Lock)
        else if (p.enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Choose("本机引导", !external, Modifier.weight(1f)) {
                    external = false
                    error = ""
                }
                Choose("模型问答", external, Modifier.weight(1f)) {
                    external = true
                    error = ""
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption("本机使用原文检索和学习规则。", Modifier.weight(1f))
                Link("连接大模型") { vm.go(Place.AI_SETTINGS) }
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Teaching.entries.forEach { m -> Choose(m.label, mode == m) { if (!sending) mode = m } }
        }
        if (!external && !e.isDemo && !e.reviewSource) CourseMatch(vm, e, query)
        if (memories.isNotEmpty()) {
            Panel(bg = Celery, gap = 6) {
                Caption("曾经记下 · ${memories.first().course}")
                Body(memories.first().memo)
                Link("这次也用这种讲法") { mem = memories.first() }
            }
        }
        Field(query, { if (!sending) query = it }, "想问什么？", "可以先说说已经试到了哪一步", lines = 3, max = 600)
        if (cloud) Caption("只选择这条疑问的相关文字片段。提交前可以删减，保密材料不参与。")
        if (error.isNotBlank()) Notice(error, tone = Sand)
        Action(
            if (sending) "正在处理…" else if (cloud) "预览发送范围" else "获取本机引导",
            Modifier.fillMaxWidth(),
            Icons.AutoMirrored.Outlined.Send,
            enabled = query.isNotBlank() && !sending && e.accessible,
        ) {
            if (cloud) {
                pending =
                    runCatching { Tutor.request(e, query.trim(), mode) }
                        .getOrElse {
                            error = "缺少可引用的材料文字。先在疑问详情补充原文或识别选区。"
                            null
                        }
            } else send(null)
        }
        if (e.chat.isNotEmpty()) {
            Section("最近问答", "清空记录") { confirmClear = true }
            if (history.size * 2 < e.chat.size) Caption("部分问答及引用已隐藏。重新允许后可以查看，清空记录会同时删除隐藏内容。")
            history
                .asReversed()
                .sortedByDescending { it.reply.pendingReview }
                .take(pairs)
                .forEach { pair ->
                    val a = pair.reply
                    Panel {
                        Caption(formatTime(a.at) + "  ·  " + a.attribution)
                        Label(pair.question.text, 15)
                        if (a.version != e.version) Notice("这段问答依照旧版材料生成，请先对照新版。", tone = Sand)
                        Body(a.text)
                        if (a.quotes.isNotEmpty()) {
                            Separation()
                            Label("参考片段 · 请核实是否支持结论", 14, Pine)
                            a.quotes.forEach { ref -> Body("〔${ref.id}〕${ref.text}", 14, Sub) }
                        }
                        if (Dialogue.usesGateway(a)) {
                            key(a.at, a.pendingReview, a.reviewNote) {
                                ReviewReply(vm, e, a)
                            }
                        }
                        if (a.pendingReview) {
                            Caption("待核实 · 暂停采用这条回答，个人复习安排不变。", color = Ochre)
                        } else if (a.next.isNotBlank()) {
                            Label("换一个问题")
                            Body(a.next)
                            if (a.version == e.version && !e.reviewSource) {
                                if (a.mode == Teaching.TRANSFER.code && !e.isDemo && !e.hidden)
                                    Link("复核后设为换题") { vm.go(Place.TRANSFER, e.id, a.at.toString()) }
                                else
                                    Link("复核并制卡") {
                                        vm.go(Place.CARD, e.id, a.at.toString())
                                    }
                            }
                        } else if (e.source.isNotBlank())
                            Link("从材料做一张卡") { vm.go(Place.CARD, e.id) }
                    }
                }
            if (history.size > pairs) Link("更早的问答") { pairs += 4 }
        } else Caption("记录会留在这条疑问下。模型输出不能直接改变成绩、计划或你的记忆。")
    }
    pending?.let { req ->
        var ids by remember(req) { mutableStateOf(req.sources.map { it.id }) }
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = PaperWhite,
            title = { Head("确认这次发送", 20) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(11.dp),
                ) {
                    Caption("发送到 ${p.gateway}，由该服务配置的模型处理。")
                    Label("${mode.label} · ${req.question}", 15)
                    req.sources.forEach { row ->
                        val on = ids.contains(row.id)
                        Row(
                            Modifier.fillMaxWidth()
                                .clip(Mini)
                                .background(if (on) Bud else Milk)
                                .clickable { ids = if (on) ids - row.id else ids + row.id }
                                .padding(11.dp),
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                if (on) Icons.Outlined.CheckCircle
                                else Icons.Outlined.RadioButtonUnchecked,
                                row.id,
                                modifier = Modifier.size(20.dp),
                                tint = Pine,
                            )
                            Body(row.text, 14)
                        }
                    }
                    Caption("未勾选的文字、其他会话和原件不会发送。请确认你有权提供所选内容。")
                }
            },
            confirmButton = {
                Action("发送一次", enabled = ids.isNotEmpty()) {
                    send(req.copy(sources = req.sources.filter { it.id in ids }))
                }
            },
            dismissButton = { Link("取消") { pending = null } },
        )
    }
    mem?.let { x ->
        Confirm(
            "本次使用这条记忆？",
            "来自「${x.course}」的「${x.question.take(40)}」。确认后会加在问题末尾，你可以编辑。",
            "加入",
            close = { mem = null },
        ) {
            query = (query + "\n请参考我的学习偏好：" + x.memo).take(600)
        }
    }
    if (confirmClear)
        Confirm(
            "清空本条问答？",
            "删除本条全部问答和引用快照，包含已隐藏的记录。已记录的帮助程度不变。",
            "清空",
            true,
            { confirmClear = false },
        ) {
            vm.edit(e) { it.copy(chat = emptyList()) }
        }
}

@Composable
private fun ReviewReply(vm: StudyModel, e: Entry, a: Turn) {
    var editing by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(a.reviewNote) }
    fun update(pending: Boolean) {
        vm.edit(e) { old ->
            Dialogue.review(old, vm.store.shelf.value.profile.enabled, a, pending, note)
        }
        editing = false
    }
    if (editing) {
        Field(note, { note = it }, "核对备注（选填）", "哪一步需要再查原文？", lines = 2, max = 400)
        Row {
            Link(if (a.pendingReview) "保存核对备注" else "加入待核实") { update(true) }
            Link("取消") {
                note = a.reviewNote
                editing = false
            }
        }
    } else {
        if (a.reviewNote.isNotBlank()) Caption("核对备注 · ${a.reviewNote}")
        FlowRow {
            Link(if (a.pendingReview) "编辑核对备注" else "这条回答存疑") { editing = true }
            if (a.pendingReview) Link("结束核实") { update(false) }
        }
    }
}
