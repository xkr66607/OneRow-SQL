package cn.shiwen.study

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.shiwen.core.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.*

private val dateClock = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

private fun paperTime(at: Long) =
    if (at == 0L) "尚无"
    else Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(dateClock)

@Composable
internal fun PaperStatusPanel(w: WritingDesk) {
    val owner = projectOwner(w.vm)
    val options =
        remember(w.p.rounds, w.shelf) {
            buildList {
                add(DoiOption(PaperStatus.PROJECT, PaperStatus.PROJECT, "仅本项目 · 不指定依据"))
                w.p.rounds.forEachIndexed { i, r ->
                    if (r.ref != null && r.problem(w.shelf).isBlank()) {
                        val label = r.family.ifBlank { "可核原件" }.take(38)
                        val pin = checkNotNull(r.ref)
                        val version =
                            listOf(
                                    r.edition.ifBlank { r.id },
                                    pin.id,
                                    pin.version,
                                    pin.generation,
                                    pin.segment,
                                )
                                .joinToString("/")
                        add(DoiOption(r.id, version, "依据 ${i+1} · $label"))
                    }
                }
            }
        }
    key(w.p.id, owner, options) { StatusEditor(w, owner, options) }
}

private enum class LookupMode {
    ONCE,
    SUBSCRIBE,
    DAILY,
    FILE,
}

@Composable
private fun StatusEditor(w: WritingDesk, owner: String, options: List<DoiOption>) {
    val ctx = LocalContext.current.applicationContext
    val store = remember { StatusVault(w.vm.store.db, owner, w.p.id) }
    val scope = rememberCoroutineScope()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var visible by remember {
        mutableStateOf(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    var book by remember { mutableStateOf<StatusBook?>(null) }
    var open by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    var link by remember { mutableStateOf(options.first()) }
    var choosing by remember { mutableStateOf(false) }
    var limit by remember { mutableIntStateOf(12) }
    var ask by remember { mutableStateOf<WatchedPaper?>(null) }
    var picked by remember { mutableStateOf<WatchedPaper?>(null) }
    var issue by remember { mutableStateOf("") }
    var clock by remember { mutableLongStateOf(now()) }
    var job by remember { mutableStateOf<Job?>(null) }
    var looking by remember { mutableStateOf<WatchedPaper?>(null) }
    var remove by remember { mutableStateOf<WatchedPaper?>(null) }
    val paused = remember { mutableMapOf<String, Long>() }
    val doi = PaperStatus.name(input)
    val rows = book?.rows.orEmpty()
    val shown = rows.filter { it.option(options) != null }
    val risk = shown.count {
        it.risks(clock).isNotEmpty() || it.copies.firstOrNull()?.received != it.chosen
    }
    val proposed = WatchedPaper(doi, link.row, link.edition)
    val draft = rows.find { it.key == proposed.key } ?: proposed
    val busy = job != null
    fun stop() {
        looking?.let { r ->
            paused[r.key] = now() + PaperStatus.DAY
            job?.cancel()
            issue = "已停止，未排队重试。已订阅的记录如需停用，请点退订。"
        }
    }
    fun work(action: suspend () -> Unit) {
        if (job != null) return
        val pending =
            scope.launch(start = CoroutineStart.LAZY) {
                try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    issue = "未能读取或写入本机记录，请重新打开对照页核对。"
                } finally {
                    job = null
                    looking = null
                }
            }
        job = pending
        pending.start()
    }
    suspend fun persist(previous: StatusBook, r: WatchedPaper, drop: Boolean = false) {
        if (projectOwner(w.vm) != owner) return
        val remaining = previous.rows.filterNot { it.key == r.key }
        val next = if (drop) remaining else listOf(r) + remaining
        book = store.write(previous, next)
        clock = now()
        ask = null
        issue = if (drop) "已移除本机跟踪及历史。" else "已保存到本机，仅供本人核对。"
    }
    fun update(r: WatchedPaper, drop: Boolean = false) {
        val previous = book ?: return
        work { persist(previous, r, drop) }
    }
    fun run(r: WatchedPaper, mode: LookupMode, file: Uri? = null) {
        val previous = book ?: return
        if (projectOwner(w.vm) != owner || job != null || r.option(options) == null) return
        if (mode != LookupMode.FILE && !visible) return
        if (rows.size >= PaperStatus.MAX && rows.none { it.key == r.key }) {
            issue = "本项目最多保留 8 条，先移除不需要的记录。"
            return
        }
        ask = null
        looking = r
        issue = ""
        work {
            val current = store.read()
            if (current.revision != previous.revision) {
                book = current
                issue = "本机记录已变化，本次未查询。请重新核对。"
                return@work
            }
            if (mode == LookupMode.DAILY && current.rows.none { it.key == r.key && it.due(now()) })
                return@work
            if (owner != projectOwner(w.vm) || mode != LookupMode.FILE && !visible) return@work
            val prior = if (mode == LookupMode.SUBSCRIBE) r.copy(daily = true) else r
            val next =
                try {
                    val facts =
                        if (file != null) importStatus(ctx, file, r.doi) else onlinePaper(r.doi)
                    prior.received(facts, file == null, now())
                } catch (e: Exception) {
                    if (e is CancellationException && e !is TimeoutCancellationException) throw e
                    val msg = PaperStatus.safeIssue(e)
                    if (file != null) {
                        issue = if (msg == PaperStatus.TIMEOUT) PaperStatus.FORMAT else msg
                        return@work
                    }
                    prior.failed(msg, now())
                }
            currentCoroutineContext().ensureActive()
            persist(previous, next)
            if (mode != LookupMode.DAILY) {
                input = ""
                open = true
            }
        }
    }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            val request = picked
            picked = null
            if (uri != null && request != null) run(request, LookupMode.FILE, uri)
        }
    LaunchedEffect(store) {
        try {
            val original = store.read()
            // Changing or revoking the source invalidates its prior polling consent.
            val safe =
                original.rows.map {
                    if (it.daily && it.option(options) == null) it.copy(daily = false) else it
                }
            book = if (safe == original.rows) original else store.write(original, safe)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            issue = "本机加密记录暂时不可读。"
        }
    }
    DisposableEffect(lifecycle) {
        val events = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    visible = true
                    clock = now()
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    visible = false
                    ask = null
                    stop()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(events)
        onDispose { lifecycle.removeObserver(events) }
    }
    LaunchedEffect(visible) {
        if (visible)
            while (isActive) {
                delay(60000)
                clock = now()
            }
    }
    LaunchedEffect(visible, book?.revision, clock, busy, ask, picked, remove) {
        if (!visible || busy || ask != null || picked != null || remove != null)
            return@LaunchedEffect
        val due =
            shown.find { it.due(clock) && (paused[it.key] ?: 0L) <= clock } ?: return@LaunchedEffect
        delay(2000)
        if (visible && job == null && ask == null) run(due, LookupMode.DAILY)
    }
    Panel(bg = Bud) {
        Row(Modifier.fillMaxWidth()) {
            Link("论文状态复核", Modifier.weight(1f)) {
                open = !open
                ask = null
            }
            Caption(if (open) "收起" else "展开")
        }
        Caption(
            (if (risk > 0) "$risk 条需核对" else "查公开 DOI 的更正与撤稿关联") +
                " · " +
                shown.count { it.daily } +
                " 条订阅",
        )
        if (issue.isNotBlank()) Body(issue, 14, Sub)
        looking?.let { r ->
            Caption("正在核对 " + r.doi)
            Link("停止本次") { stop() }
        }
        if (open && book != null) {
            Caption(
                "本机按项目保存。" +
                    (if (owner == "device") "访客共用本机记录。" else "") +
                    "不会写入稿件、同步或发给团队。删除项目前请在此移除不需要的记录。",
            )
            Field(
                input,
                {
                    input = it
                    ask = null
                },
                "公开 DOI",
                "10.1021/am300292v",
                max = 220,
            )
            LightAction("本地关联 · " + link.label, enabled = !busy) {
                choosing = !choosing
                ask = null
            }
            if (choosing) {
                options.take(limit).forEach { o ->
                    Choose(o.label, o == link, Modifier.fillMaxWidth()) {
                        link = o
                        choosing = false
                        ask = null
                    }
                }
                if (limit < options.size) Link("更多可用依据") { limit += 12 }
            }
            if (input.isNotEmpty() && doi.isEmpty())
                Caption("请填完整公开 DOI 或 https://doi.org/ 链接。不接受查询参数、片段及其他网址。")
            LightAction("预览查询", enabled = doi.isNotBlank() && !busy) { ask = draft }
            LightAction("导入公开元数据 JSON", enabled = doi.isNotBlank() && !busy) {
                picked = draft
                picker.launch("*/*")
            }
            Caption("可导入不超过 1 MiB 的 Crossref 单篇作品 JSON。只提取题名、日期、标识与更新关系，不上传文件。")
        }
    }
    if (open && book != null) {
        rows.forEach { r ->
            key(r.key) {
                Panel {
                    val a = r.option(options)
                    if (a == null) Caption("原依据已变更、缺失或受限。已停查，不显示标识与记录。")
                    else {
                        Label(a.label, 15, Pine)
                        Head(r.doi, 18)
                        Caption("上次尝试 " + paperTime(r.attempt) + "　在线成功 " + paperTime(r.success))
                        Caption(
                            when {
                                !r.daily -> "未订阅"
                                r.copies.size >= 20 -> "已暂停"
                                else -> "前台每日复核 · 下次不早于 " + paperTime(r.attempt + PaperStatus.DAY)
                            },
                        )
                        r.risks(clock).forEach { Body(it, 14, Ochre) }
                        if (r.copies.isNotEmpty())
                            key(r.copies.first().received) {
                                PaperHistoryCard(w, r, busy) { update(r.choose(it, now())) }
                            }
                        LightAction(
                            if (r.daily) "手动复核" else "复核或订阅",
                            enabled = !busy && r.copies.size < 20,
                        ) {
                            ask = r
                        }
                    }
                    if (r.daily)
                        LightAction("退订每日复核", enabled = !busy) { update(r.copy(daily = false)) }
                    LightAction("移除此条跟踪", enabled = !busy) { remove = r }
                }
            }
        }
    }
    ask?.let { r ->
        androidx.compose.ui.window.Dialog(onDismissRequest = { ask = null }) {
            Panel(Modifier.verticalScroll(rememberScrollState())) {
                Head("只查询下方公开 DOI", 19)
                Body(PaperStatus.url(r.doi))
                Caption("本地保留　" + r.option(options)?.label.orEmpty())
                Body(
                    "仅把 DOI 发送给 Crossref。来源会看到 IP 和应用信息。不会发送项目、笔记、原文或账号。订阅后仅在本项目材料对照页位于前台时，每 24 小时复核一次。离开会中止进行中的请求。",
                    15,
                )
                Action("确认本次查询", enabled = !busy) { run(r, LookupMode.ONCE) }
                if (!r.daily)
                    LightAction("确认查询并订阅每日复核", enabled = !busy) { run(r, LookupMode.SUBSCRIBE) }
                Link("取消查询") { ask = null }
            }
        }
    }
    remove?.let { r ->
        Confirm("移除本机跟踪和历史？", "不会改稿件或删除原依据。", "确认移除跟踪", true, close = { remove = null }) {
            remove = null
            update(r, true)
        }
    }
}

@Composable
private fun PaperHistoryCard(
    w: WritingDesk,
    r: WatchedPaper,
    busy: Boolean,
    choose: (Long) -> Unit,
) {
    val uri = LocalUriHandler.current
    var selected by remember { mutableLongStateOf(r.copies.first().received) }
    var confirm by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf("") }
    val current = r.copies.find { it.received == selected } ?: r.copies.first()
    val base = r.baseline
    val cmp = base?.takeIf { it.received != selected } ?: r.copies.find { it.received != selected }
    fun original(doi: String) {
        runCatching { uri.openUri(PaperStatus.url(doi)) }.onFailure { w.vm.notice("请确认浏览器可用且联网。") }
    }
    Label(r.copies.first().facts.label, 15)
    Caption("新到记录需本人确认 · 当前基准 " + paperTime(r.chosen) + " · 设置于 " + paperTime(r.decided))
    Link("历史与差异 · ${r.copies.size} 版") { history = !history }
    if (history) {
        Field(filter, { filter = it }, "按接收日或通知日期筛选", "YYYY-MM-DD", max = 10)
        val matches =
            r.copies.withIndex().filter { (_, s) ->
                filter in paperTime(s.received).take(10) ||
                    s.facts.changes.any { filter in it.date }
            }
        if (matches.isEmpty()) Caption("该日期没有记录，当前对照未变。")
        matches.forEach { (i, s) ->
            Choose(
                "查看第 " + (r.copies.size - i) + " 版",
                s.received == selected,
                Modifier.fillMaxWidth(),
            ) {
                selected = s.received
            }
            Caption(paperTime(s.received))
        }
        if (cmp != null) {
            val incoming = current.facts.changes - cmp.facts.changes.toSet()
            val gone = cmp.facts.changes - current.facts.changes.toSet()
            val label =
                cmp.facts.title != current.facts.title ||
                    cmp.facts.published != current.facts.published
            Body(
                "与" +
                    (if (cmp == base) "所选基准" else "另一版") +
                    "相比 · 新增 ${incoming.size} 条，未再列出 ${gone.size} 条" +
                    if (label) "，题名或发布日期变化" else "",
                14,
            )
            gone.forEach { Caption("未再列出　" + it.label + " · " + it.doi) }
        }
    }
    Label(
        (if (current == r.copies.first()) "最近接收" else "历史快照") +
            " · " +
            if (current.online) "Crossref 在线" else "本机文件 · 未验证",
    )
    Body(current.facts.title.ifBlank { "题名待核" }, 15)
    Caption(
        "出版 " +
            current.facts.published.ifBlank { "日期未知" } +
            "　索引 " +
            paperTime(current.facts.indexed) +
            "　接收 " +
            paperTime(current.received),
    )
    if (current.older) Caption("这版索引可能早于先前记录。")
    current.facts.changes.forEach { c ->
        Body(c.label + " · " + c.credit + " · " + c.date.ifBlank { "日期未知" }, 15)
        Link(c.doi + " ↗") { original(c.doi) }
    }
    if (current.facts.changes.isEmpty()) Caption("元数据未列出更新关系，不足以证明无变化。")
    Caption("通知日期不代表生效日。具体原因、适用范围和是否撤销请核对出版方原文。")
    Link("核对在线元数据 ↗") { original(r.doi) }
    if (selected != r.chosen)
        LightAction(if (current == r.copies.first()) "确认用这版作对照" else "回退到这版对照", enabled = !busy) {
            confirm = true
        }
    if (confirm)
        Confirm("切换本机对照基准？", "不会更改稿件、引用、权限或最新记录。", "确认切换", close = { confirm = false }) {
            confirm = false
            choose(selected)
        }
    val row = w.p.rounds.find { it.id == r.row }
    if (row == null) Caption("限本项目，未指定引用依据。")
    else {
        val effects = w.p.withdrawalPreview(w.shelf, row)
        Label("本项目待查 · ${effects.size} 段")
        effects.forEach { x ->
            val direct = w.m.links(w.m.draft.paragraphs[x.number - 1]).any { it.row == r.row }
            Link(
                "核对第 ${x.number} 段 · " +
                    (if (direct) "直接引用" else "同上游或同原件") +
                    if (x.missingData) " · 含统计图" else "",
            ) {
                w.go("正文", x.number - 1)
            }
        }
        val old =
            w.m.versions.mapIndexedNotNull { i, v ->
                if (w.p.withdrawalPreview(w.shelf, row, v.draft).isEmpty()) null else i + 1
            }
        if (old.isNotEmpty()) Caption("曾用于历史版本 " + old.joinToString("、"))
    }
}
