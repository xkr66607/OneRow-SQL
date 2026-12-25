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
    var target by remember { mutableStateOf(p.modelTarget) }
    var checking by remember { mutableStateOf(false) }
    val settingsScope = rememberCoroutineScope()
    fun checkGateway(saveAfter: Boolean = false) {
        val address = endpoint.trim()
        val secret = token.trim()
        if (checking || !on) return
        if (!Tutor.validToken(secret) && !secret.matches(Regex("[0-9]{8}"))) {
            message = "请使用启动窗口的 8 位码或独立网关口令，不要填模型密钥。"
            return
        }
        checking = true
        settingsScope.launch {
            try {
                val result = Gateway.connect(address, secret)
                if (on && endpoint.trim() == address && token.trim() == secret) {
                    token = result.token
                    target = result.label
                    val left = result.remaining?.let { "本次启动还可请求 $it 次。" }.orEmpty()
                    message = "已核对网关 · $target。$left" + "尚未调用模型。请保存设置。"
                    if (saveAfter) {
                        vm.job {
                            settings {
                                it.copy(
                                    enabled = true,
                                    gateway = Tutor.endpoint(address),
                                    token = result.token,
                                    modelTarget = result.label,
                                )
                            }
                            vm.notice("已连接 ${result.label}，每次发送仍需确认")
                            vm.back()
                        }
                    }
                }
            } catch (ex: CancellationException) {
                throw ex
            } catch (ex: GatewayError) {
                message = ex.messageForUser
            } catch (_: Exception) {
                message = "连接失败，请检查本机启动窗口、端口转发或 HTTPS 网关。"
            } finally {
                checking = false
            }
        }
    }
    FlowPage(
        vm,
        "模型服务",
        footer = {
            Foot {
                Action("保存设置", Modifier.fillMaxWidth(), enabled = !checking) {
                    val address = runCatching { Tutor.endpoint(endpoint) }.getOrNull()
                    when {
                        !on ->
                            vm.job {
                                settings {
                                    it.copy(
                                        enabled = false,
                                        gateway = "",
                                        token = "",
                                        modelTarget = "",
                                    )
                                }
                                vm.notice("服务已关闭，口令已移除")
                                vm.back()
                            }
                        address == null -> message = "请填写 HTTPS 服务根地址。本机调试可用 http://127.0.0.1:8787。"
                        token.trim().matches(Regex("[0-9]{8}")) -> checkGateway(saveAfter = true)
                        token.trim().length !in 24..256 ||
                            token.trim().any { it.code !in 33..126 } ->
                            message = "需要中转服务生成的 24 位以上访问口令，请勿在此填写模型 API Key。"
                        token.trim().startsWith("sk-", true) -> message = "检测到疑似模型密钥。请只在服务端配置该密钥。"
                        else ->
                            vm.job {
                                settings {
                                    it.copy(
                                        enabled = true,
                                        gateway = address,
                                        token = token.trim(),
                                        modelTarget = target,
                                    )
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
                    {
                        if (!checking) {
                            endpoint = it
                            target = ""
                            message = ""
                            token = ""
                        }
                    },
                    "你的拾问服务地址",
                    "https://study.example.org",
                    max = 240,
                )
                Field(
                    token,
                    {
                        if (!checking) {
                            token = it
                            target = ""
                            message = ""
                        }
                    },
                    "拾问访问口令",
                    "8 位连接码或独立网关口令",
                    password = true,
                    max = 256,
                )
                Action(
                    if (checking) "正在核对…" else "核对网关",
                    enabled = !checking && token.isNotBlank(),
                ) {
                    checkGateway()
                }
                if (target.isNotEmpty()) Label("网关模型 · $target", 15, Pine)
                Caption("仅核对电脑上的设置，不会发送资料或调用模型。请勿在这里填写 DeepSeek 密钥。")
                Caption(
                    "使用 USB 时在电脑执行 adb reverse tcp:8787 tcp:8787，运行拾问后输入 8 位码。连接码只用一次，按回车换码。重启服务后需要重新连接。",
                )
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
        Body(
            "可以连接你们自己部署的 DeepSeek 或 Ollama 服务。联网模式只能发送你在预览页确认的问题、所选原句和主动提供的尝试，不会上传整本 PDF、原图、音频或其他课程的记录。",
        )
        Body("材料会先进入你设置的服务器，再由配置的模型处理。请向服务提供者核实用途、计费和保留政策后再使用。发出后不能撤回，断线不会自动重发。")
        Caption("本地开发可执行 adb reverse tcp:8787 tcp:8787。配置方式和口令生成步骤见项目 README。")
    }
}

@Composable
fun Conversation(vm: StudyModel, s: Shelf, e: Entry) {
    val p = vm.tutorProfile(s.profile)
    val fromGuide =
        e.guidance.find {
            vm.route.opt == "step-" + it.id && it.current(e) && !e.protected && !e.waitingForCheck
        }
    var mode by rememberSaveable {
        mutableStateOf(
            if (fromGuide != null) Teaching.STEP
            else Teaching.entries.firstOrNull { it.code == vm.route.opt } ?: Teaching.LEAD,
        )
    }
    var external by rememberSaveable { mutableStateOf(fromGuide != null && p.enabled) }
    var query by rememberSaveable { mutableStateOf(fromGuide?.question ?: e.question.take(600)) }
    var attempt by remember { mutableStateOf(fromGuide?.tried.orEmpty()) }
    var pending by remember(e, p, query, mode, attempt, external) { mutableStateOf<Request?>(null) }
    // Keep only the IDs in this conversation. Never restore an excluded quote on retry.
    var retryIds by remember(e, p, mode, external, vm.studio) { mutableStateOf<Set<String>?>(null) }
    var error by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var pairs by rememberSaveable { mutableIntStateOf(4) }
    var mem by remember { mutableStateOf<Entry?>(null) }
    val scope = rememberCoroutineScope()
    val cloudAvailable = !e.hidden && Dialogue.permitted(e, p.enabled)
    val history = remember(e, p.enabled) { Dialogue.history(e, p.enabled) }
    val cloud = external && cloudAvailable
    val step = cloud && mode == Teaching.STEP
    val task = s.desk.pages.find { it.id == e.id && it.matches(e) }
    val selected = fromGuide?.takeIf { it.checked }?.segment
        ?: task?.segment?.takeIf { vm.route.opt == "study" && vm.route.n == it && StudyTasks(s).entry(e.id) != null }
    LaunchedEffect(cloudAvailable) {
        if (!cloudAvailable) {
            external = false
            if (mode == Teaching.STEP) mode = Teaching.LEAD
            pending = null
        }
    }
    val memories = remember(s, e) { TeachingMemory.candidates(s, e) }
    var suggestion by remember(e.id, external, mode) { mutableStateOf<Entry?>(null) }
    val validSuggestion = suggestion?.let { source -> TeachingMemory.current(s, e, source) } ?: true
    val activeMemory = suggestion?.takeIf { cloud && validSuggestion }
    val outbound = TeachingMemory.phrase(query, activeMemory)
    LaunchedEffect(validSuggestion, memories, cloud) {
        if (mem !in memories || !cloud) mem = null
        if (!validSuggestion) {
            pending = null
            suggestion = null
            error = "记忆已更新或关闭。请重新核对本次发送。"
        }
    }
    fun send(request: Request?) {
        if (sending || (mode == Teaching.STEP && request == null)) return
        val q = query.trim()
        val picked = mode
        val version = e.version
        val courseText = e.source
        val consent = p
        val reminder = activeMemory
        if (request != null && (!validSuggestion || request.question != outbound)) {
            pending = null
            error = "记忆或问题已改变。请重新预览。"
            return
        }
        sending = true
        error = ""
        pending = null
        scope.launch {
            var ticket: SendNote? = null
            var outcome = "请求未完成 · 送达未知"
            fun failed(message: String) {
                val sent = ticket
                if (sent != null) {
                    retryIds = sent.segments.toSet()
                    error = "$message 重试前请核对选句和剩余次数。"
                } else error = message
            }
            try {
                val answer =
                    if (request != null) {
                        val current = vm.store.shelf.value
                        val fresh = checkNotNull(current.entry(e.id))
                        check(
                            Dialogue.permitted(fresh, vm.tutorProfile(current.profile).enabled) &&
                                fresh.version == version &&
                                fresh.source == courseText &&
                                vm.tutorProfile(current.profile).gateway == consent.gateway &&
                                vm.tutorProfile(current.profile).token == consent.token &&
                                vm.tutorProfile(current.profile).modelTarget == consent.modelTarget,
                        )
                        val note =
                            SendNote(
                                e.id,
                                version,
                                Tutor.endpoint(consent.gateway),
                                request.sources.map { it.id },
                                picked.code,
                            )
                        vm.store.authorise(note, consent, request, e, vm::tutorProfile, reminder)
                        ticket = note
                        val result = Gateway.ask(consent, request)
                        outcome = "已收到网关回复"
                        Turn(
                            result.answer,
                            Speaker.COACH,
                            attribution =
                                if (result.provider.startsWith("网关规则")) result.provider
                                else "模型 · " + result.provider,
                            viaGateway = true,
                            version = version,
                            quotes = request.sources.filter { it.id in result.citations },
                            next = result.next,
                            reference = result.reference,
                            mode = picked.code,
                            probe =
                                if (picked == Teaching.STEP && result.next.isNotBlank())
                                    StepProbe(e.privacyEpoch, calculation = result.calculation)
                                else null,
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
                                    Dialogue.permitted(
                                        old,
                                        vm.tutorProfile(vm.store.shelf.value.profile).enabled,
                                    ) &&
                                    vm.tutorProfile(vm.store.shelf.value.profile).gateway ==
                                        consent.gateway &&
                                    vm.tutorProfile(vm.store.shelf.value.profile).token ==
                                        consent.token &&
                                    vm.tutorProfile(vm.store.shelf.value.profile).modelTarget ==
                                        consent.modelTarget)),
                    )
                    val help =
                        when (picked) {
                            Teaching.LEAD,
                            Teaching.STEP -> Aid.HINT
                            Teaching.EXPLAIN -> Aid.EXAMPLE
                            else -> Aid.NONE
                        }
                    val draft =
                        if (
                            (old.attempts.isEmpty() || old.draft != null) &&
                                help != Aid.NONE &&
                                !old.hidden
                        )
                            (old.draft ?: Work()).withAid(help)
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
                retryIds = null
                query = ""
                suggestion = null
                attempt = ""
            } catch (ex: CancellationException) {
                outcome = "本机已停止 · 可能已送达"
                throw ex
            } catch (t: GatewayError) {
                failed(t.messageForUser)
            } catch (_: Exception) {
                failed("未收到可用回应。请核对网络、材料权限或改用本机引导。本次请求不会自动重发。")
            } finally {
                ticket?.let { note -> vm.job { receipt(note.id, outcome) } }
                sending = false
            }
        }
    }
    val focusManager = LocalFocusManager.current
    FlowPage(
        vm,
        "学习伙伴",
        footer = {
            Foot {
                Action(
                    if (sending) "正在处理…" else if (cloud) "预览发送范围" else "获取本机引导",
                    Modifier.fillMaxWidth(),
                    Icons.AutoMirrored.Outlined.Send,
                    enabled =
                        query.isNotBlank() &&
                            validSuggestion &&
                            outbound.length <= 600 &&
                            !sending &&
                            e.accessible &&
                            (!step || (attempt.isNotBlank() && !e.waitingForCheck)),
                ) {
                    focusManager.clearFocus(force = true)
                    if (cloud) {
                        pending =
                            runCatching {
                                Tutor.request(e, query.trim(), mode, attempt, selected, restrictToSelected = vm.route.opt == "study")
                                    .copy(question = outbound)
                            }
                                .getOrElse {
                                    error = "缺少可引用的材料文字。先在疑问详情补充原文或识别选区。"
                                    null
                                }
                    } else send(null)
                }
            }
        },
        actions = { IconTouch(Icons.Outlined.Tune, "模型设置") { vm.go(Place.AI_SETTINGS) } },
    ) {
        Panel(bg = Bud) {
            Label(e.question, 16, lines = 3)
            Caption("${e.course} · v${e.version}")
            Link("回到原文") { vm.go(Place.SOURCE, e.id) }
        }
        if (!e.hidden && !e.reviewSource && !sending && !external)
            Link("本机分步辅导 · 不用配置") {
                if (vm.route.opt != "study") vm.go(Place.GUIDE, e.id)
                else if (task == null || selected == null) vm.notice("原文已变化，请回到学习任务重新选择。")
                else {
                    val hasLine = selected in Tutor.lines(e).indices
                    val segment = if (hasLine) selected else -1
                    val saved = e.guidance.find { it.current(e) && it.checked == hasLine && it.segment == segment }
                    val guide = saved ?: Guidance.new(e).copy(checked = hasLine, segment = segment)
                    val advice = vm.advice(StudyTasks(s), e, task)
                    vm.openStudyGuide(e, guide, attach = saved == null, assisted = advice?.action?.id)
                }
            }
        if (e.protected) Notice("这条疑问只能在本机学习。", tone = Sand, icon = Icons.Outlined.Lock)
        else if (p.enabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                Choose("本机引导", !external, Modifier.weight(1f)) {
                    if (!sending) {
                        external = false
                        if (mode == Teaching.STEP) mode = Teaching.LEAD
                        error = ""
                    }
                }
                Choose("模型问答", external, Modifier.weight(1f)) {
                    if (!sending) {
                        external = true
                        error = ""
                    }
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Caption("本机使用原文检索和学习规则。", Modifier.weight(1f))
                Link("连接大模型") { vm.go(Place.AI_SETTINGS) }
            }
            Link("用学习账号连接团队模型") { vm.go(Place.STUDIO) }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            val types =
                if (cloud)
                    listOf(Teaching.STEP) + Teaching.entries.filterNot { it == Teaching.STEP }
                else Teaching.entries.filterNot { it == Teaching.STEP }
            types.forEach { m -> Choose(m.label, mode == m) { if (!sending) mode = m } }
        }
        if (!external && !e.isDemo && !e.reviewSource) CourseMatch(vm, e, query)
        if (cloud && memories.isNotEmpty() && !sending) {
            val source = activeMemory ?: memories.first()
            val style = TeachingStyle.suggest(source.memo)
            Panel(bg = Celery, gap = 6) {
                Caption("曾经记下 · ${source.course} · v${source.version}")
                Body(source.memo)
                Caption("本次可附上通用讲法 · ${style.cue}")
                if (activeMemory == null)
                    Link("这次用${style.label}") {
                        focusManager.clearFocus(force = true)
                        mem = source
                    }
                else Link("取消本次使用") { suggestion = null }
            }
        }
        if (cloud && outbound.length > 600) Notice("加上讲法后超过 600 字，请精简问题或取消本次使用。", tone = Sand)
        Field(query, { if (!sending) query = it }, "想问什么？", "可以先说说已经试到了哪一步", lines = 3, max = 600)
        if (step) {
            Field(attempt, { if (!sending) attempt = it }, "我刚才试了这一步", "写下你的判断、算式或疑点", 2, max = 900)
            Caption("给一条提示和一道新题。可留到明天，作答后再看模型参考。")
        }
        if (cloud) Caption("先选原句，确认后才发送。保密材料不参与。")
        if (error.isNotBlank()) {
            Notice(error, tone = Sand)
            if (fromGuide != null) Link("回到本机提示") { vm.back() }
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
                        } else if (a.mode == Teaching.STEP.code) {
                            if (a.probe != null) StepCheck(vm, e, a, p.enabled)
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
    pending
        ?.takeIf { validSuggestion && it.question == outbound }
        ?.let { req ->
            var ids by
                remember(req, retryIds) {
                    val previous = retryIds
                    val offered = req.sources.map { it.id }
                    mutableStateOf(
                        if (previous == null) offered else offered.filter { it in previous },
                    )
                }
            val outgoing = req.copy(sources = req.sources.filter { it.id in ids })
            val gap = cn.shiwen.core.EvidenceGap.missingAmount(outgoing)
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
                        req.attempt?.let { Body("我的尝试 · $it") }
                        Caption(p.modelTarget.ifBlank { "模型未核对" } + " · 可能转交外部模型并计费。")
                        ModelAllowance(p)
                        if (retryIds != null)
                            Caption(
                                if (ids.isEmpty()) "请重新勾选允许发送的原句。"
                                else "重试时仅预选上次勾选且仍匹配的原句，确认后才会发送。",
                            )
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
                        if (gap) Body(cn.shiwen.core.EvidenceGap.message)
                        Caption("未勾选的文字、其他会话和原件不会发送。请确认你有权提供所选内容。")
                    }
                },
                confirmButton = {
                    Action("发送一次", enabled = ids.isNotEmpty() && !gap) {
                        send(outgoing)
                    }
                },
                dismissButton = { Link("取消") { pending = null } },
            )
        }
    mem?.takeIf { it in memories && cloud }
        ?.let { x ->
            Confirm(
                "本次使用这条记忆？",
                "来自「${x.course}」的「${x.question.take(40)}」。确认后只附上这句通用要求，不会上传私人提醒。\n${TeachingStyle.suggest(x.memo).cue}",
                "加入",
                close = { mem = null },
            ) {
                suggestion = x
                mem = null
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
            Dialogue.review(
                old,
                vm.tutorProfile(vm.store.shelf.value.profile).enabled,
                a,
                pending,
                note,
            )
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
