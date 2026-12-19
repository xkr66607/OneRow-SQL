package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@Composable
fun Pads(w: StudioWork, s: Shelf) {
    val visible = studioVisible()
    val ctx = LocalContext.current
    var phrase by remember { mutableStateOf("") }
    var raw by remember { mutableStateOf("") }
    var lock by remember { mutableStateOf<HandoffLock?>(null) }
    var loaded by remember { mutableStateOf(false) }
    val paired = w.session.me.proof.isNotBlank()
    LaunchedEffect(Unit) {
        w.submit {
            w.session.refresh()
            loaded = true
        }
    }
    LaunchedEffect(visible) {
        if (!visible) {
            delay(60000)
            lock = null
            phrase = ""
            raw = ""
        }
    }
    if (!visible) return
    if (!loaded) {
        Body("核对设备和接力区状态…")
        Link("重新核对") {
            w.submit {
                w.session.refresh()
                loaded = true
            }
        }
        return
    }
    val active = lock
    if (active == null) {
        Panel(bg = Night) {
            Chip("独立文字稿", Lime, Night)
            Head("接着写上次的稿", 22, color = PaperWhite)
            Body("标题和正文先在本机加密，服务仍可见账号、设备、版本、编号、大小与时间。", 15, PaperWhite)
        }
        Body("恢复码与登录密码分开保管。遗失后无法找回。拿到恢复码和密文的人可能读取原文，请勿放进共读室。", 15, Sub)
        if (!paired) {
            if (phrase.isBlank()) LightAction("生成个人恢复码") { phrase = HandoffLock.create() }
            else {
                Body("仅此一次。离线保管以下 43 位字符。")
                SelectionContainer { Text(phrase, fontFamily = FontFamily.Monospace) }
            }
        }
        if (paired || phrase.isNotBlank()) {
            Field(
                raw,
                { raw = it },
                if (paired) "输入恢复码" else "再次输入已保存的恢复码",
                max = 60,
                password = true,
            )
            Action(if (paired) "解锁接力稿" else "验证并启用", enabled = !w.busy && raw.isNotBlank()) {
                if (!paired && phrase != raw.trim()) w.error = "两次输入不一致。"
                else
                    w.submit {
                        try {
                            lock = w.session.open(raw)
                            phrase = ""
                            raw = ""
                        } catch (e: StudioProblem) {
                            throw e
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            w.error = "无法解锁，请核对完整恢复码和账号。"
                        }
                    }
            }
        }
    } else
        key(active) {
            val local = remember { LocalHandoff(ctx, active) }
            PadList(w, s, active, local) { lock = null }
        }
}

private class WritingState(
    val first: PendingPage,
    val local: LocalHandoff,
    val session: StudioSession,
    draft: Boolean = false,
) {
    var value by mutableStateOf(first)
    var modified by mutableStateOf(draft || first.base == 0)
    var kept by mutableStateOf(if (draft) first.op else "")
    var auto by mutableStateOf(false)
    var remote by mutableStateOf<PendingPage?>(null)
    var removed by mutableStateOf(false)
    var saving by mutableStateOf(false)
    var status by
        mutableStateOf(
            if (draft) "本机加密草稿，尚未发送。" else if (first.base > 0) "已核对云端版本。" else "新建接力稿，尚未发送。",
        )
    private val mutex = Mutex()

    fun change(p: HandoffPage) {
        value = value.edit(p.copy(device = session.me.label))
        modified = true
        status = "已修改，等待同步。"
    }

    fun fork() {
        val p = value.item
        value =
            PendingPage(
                p.copy(
                    id = uid(),
                    title = p.title.take(150) + " · 本机副本",
                    device = session.me.label,
                ),
            )
        modified = true
        remote = null
        removed = false
        auto = false
        status = "已另存新稿，请核对后手动上传。"
    }

    suspend fun store() {
        mutex.withLock {
            val p = value
            if (!modified || p.op == kept || p.item.empty && kept.isEmpty()) return
            withContext(NonCancellable) {
                local.put(p, kept)
                kept = p.op
            }
        }
    }

    private suspend fun accept(p: PendingPage, info: String) {
        mutex.withLock {
            if (p.op != value.op && modified) {
                value = value.copy(base = p.base, op = uid())
                status = "第 " + p.base + " 版已收到，新输入仍在本机。"
                return
            }
            modified = false
            value = p.copy(op = uid())
            withContext(NonCancellable) {
                local.remove(kept)
                kept = ""
            }
            status = info
        }
    }

    suspend fun sync(upload: Boolean) {
        if (saving || removed || remote != null) return
        if (upload && (!modified || value.item.title.isBlank())) return
        saving = true
        try {
            store()
            val p = value
            val latest = session.tips(local.lock).find { it.id == p.item.id }
            if (latest?.removed == 1 || latest == null && p.base > 0) {
                removed = true
                auto = false
                status = "云端稿已移除或无法访问，不会写回。"
                return
            }
            if (latest != null && latest.rev != p.base) {
                if (latest.rev < p.base) {
                    auto = false
                    status = "云端版本落后，请先核对。"
                    return
                }
                val peer = session.fetch(local.lock, p.item.id)
                if (modified && peer.op != p.op) {
                    remote = peer
                    auto = false
                    status = "另一台设备也做了修改。保留两份，可逐项核对。"
                    return
                }
                accept(peer.copy(op = p.op), "已接上 " + peer.item.device + " 的第 " + peer.base + " 版。")
                return
            }
            if (!upload) {
                status = if (modified) "本机改动还没发送。" else "已是最新。"
                return
            }
            val rev = session.push(local.lock, p)
            accept(p.copy(base = rev), "已同步第 $rev 版。")
        } catch (t: StudioProblem) {
            if (t.code == 401) throw t
            if (t.code != 0) auto = false
            status = t.studioMessage()
        } finally {
            saving = false
        }
    }
}

@Composable
private fun PadList(
    w: StudioWork,
    s: Shelf,
    key: HandoffLock,
    local: LocalHandoff,
    close: () -> Unit,
) {
    var drafts by remember { mutableStateOf<List<PendingPage>>(emptyList()) }
    var tips by remember { mutableStateOf<List<PageTip>>(emptyList()) }
    var names by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var refresh by remember { mutableIntStateOf(0) }
    var count by remember { mutableIntStateOf(10) }
    var drop by remember { mutableStateOf("") }
    var active by remember { mutableStateOf<WritingState?>(null) }
    val x = active
    if (x != null) {
        WritePage(w, s, x) {
            active = null
            refresh++
        }
        return
    }
    LaunchedEffect(refresh, count) {
        try {
            val (data, skipped) = local.copies()
            drafts = data
            if (skipped > 0) w.error = "部分草稿未能校验，未删除。"
            tips = w.session.tips(key).filter { it.removed == 0 }
            names = emptyMap()
            for (t in tips.take(count)) {
                val p = w.session.fetch(key, t.id)
                names = names + (t.id to p.item.title)
            }
        } catch (t: Exception) {
            w.failed(t)
        }
    }
    Section("我的接力稿", "锁定接力区", close)
    Body("只接力文字。标题在本机解密。离开页面锁定，未同步草稿单独加密。清除应用数据前请先同步。", 14, Sub)
    Action("新建接力稿", enabled = !w.busy) {
        active =
            WritingState(PendingPage(HandoffPage(device = w.session.me.label)), local, w.session)
    }
    Section("待同步的本机草稿 · " + drafts.size)
    drafts.forEach { p ->
        Panel(bg = Bud) {
            Link(p.item.title.ifBlank { "无标题草稿" } + " · 本机") {
                active = WritingState(p, local, w.session, true)
            }
            Link("丢弃", color = Red) { drop = p.op }
        }
    }
    Section("已同步 · " + tips.size, "刷新接力稿") { refresh++ }
    tips.take(count).forEach { t ->
        LineItem(
            names[t.id] ?: "加密稿 " + t.id.take(8),
            Icons.Outlined.Lock,
            "第 " + t.rev + " 版 · " + stampStudio(t.updated),
        ) {
            w.submit {
                val p = w.session.fetch(key, t.id)
                active = WritingState(p, local, w.session)
            }
        }
    }
    if (tips.size > count) Link("再读十份") { count += 10 }
    if (drop.isNotBlank())
        Confirm("丢弃本机草稿？", "未同步内容将永久消失。", "丢弃", true, { drop = "" }) {
            w.submit {
                local.remove(drop)
                drop = ""
                refresh++
            }
        }
}

@Composable
private fun WritePage(w: StudioWork, s: Shelf, x: WritingState, done: () -> Unit) {
    val page = x.value.item
    val latest = x.value
    val busy = w.busy || x.saving
    var drop by remember { mutableStateOf(false) }
    var local by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Entry?>(null) }
    fun run(push: Boolean) {
        if (!busy) w.submit { x.sync(push) }
    }
    fun back() {
        if (!busy)
            w.submit {
                x.store()
                done()
            }
    }
    androidx.activity.compose.BackHandler { back() }
    DisposableEffect(x) {
        onDispose { if (x.modified && x.kept != x.value.op) w.vm.job { x.store() } }
    }
    LaunchedEffect(x, latest) {
        delay(280)
        try {
            x.store()
        } catch (t: Exception) {
            w.failed(t)
        }
    }
    LaunchedEffect(x.auto, latest, x.remote, x.removed) {
        if (x.auto && x.remote == null && !x.removed) {
            delay(if (x.modified) 1800L else 8000L)
            while (x.auto && x.remote == null && !x.removed) {
                if (!x.saving && !w.busy)
                    try {
                        x.sync(x.modified)
                    } catch (t: Exception) {
                        w.failed(t)
                    }
                delay(8000)
            }
        }
    }
    Section("版本 " + latest.base + " · " + page.device, "接力稿列表") { back() }
    if (latest.base == 0 && x.remote == null) {
        val choices =
            s.real.filter {
                it.accessible &&
                    !it.hidden &&
                    !it.protected &&
                    !it.reviewSource &&
                    it.movie == null &&
                    it.links.isEmpty() &&
                    it.question.length <= 160 &&
                    it.source.length <= 12000 &&
                    it.anchor.recording.isBlank()
            }
        if (choices.isNotEmpty()) {
            Link(if (selected) "收起选择" else "从本机选一份普通文字材料") { selected = !selected }
            if (selected) {
                Body("仅带入题面和原句，不含附件、答案和历史。删除原件不会收回这份独立副本。", 14, Sub)
                choices.take(50).forEach { e -> Link(e.question.take(70)) { preview = e } }
                choices
                    .find { it == preview }
                    ?.let { e ->
                        Panel(bg = Celery) {
                            Head(e.question, 16)
                            Body(e.source)
                            LightAction("替换标题和原句", enabled = !busy) {
                                x.change(page.copy(title = e.question, source = e.source))
                                preview = null
                                selected = false
                            }
                        }
                    }
            }
        }
    }
    Field(page.title, { x.change(x.value.item.copy(title = it)) }, "接力稿标题", max = 160)
    Field(page.source, { x.change(x.value.item.copy(source = it)) }, "所选原句", lines = 3, max = 12000)
    Field(page.body, { x.change(x.value.item.copy(body = it)) }, "我的接力笔记", lines = 5, max = 16000)
    Field(page.cursor, { x.change(x.value.item.copy(cursor = it)) }, "下一步做什么", max = 240)
    val peer = x.remote
    if (peer != null) {
        Panel(bg = Sand) {
            Head("另一端 · 第 " + peer.base + " 版", 18)
            Body(peer.item.device + " 也做了修改。下方只列不同项。未选择的项沿用当前输入。")
            val y = peer.item
            if (y.title != page.title) {
                Body(y.title)
                Link("采用对方标题") { x.change(page.copy(title = y.title)) }
            }
            if (y.source != page.source) {
                Body(y.source)
                Link("采用对方原句") { x.change(page.copy(source = y.source)) }
            }
            if (y.body != page.body) {
                Body(y.body)
                Link("采用对方笔记") { x.change(page.copy(body = y.body)) }
                if (y.body.length + page.body.length + 2 <= 16000)
                    Link("把两份笔记并列") { x.change(page.copy(body = page.body + "\n\n" + y.body)) }
            }
            if (y.cursor != page.cursor) {
                Body(y.cursor)
                Link("采用对方接着做") { x.change(page.copy(cursor = y.cursor)) }
            }
            Action("按当前输入结束核对") {
                x.value = x.value.copy(base = peer.base, op = uid())
                x.remote = null
                x.modified = true
                x.status = "核对完成。点击同步此稿发布新版本。"
            }
            Link("把本机版另存一份") { x.fork() }
        }
    }
    Panel(bg = Bud) {
        Body("只放普通资料。正文在手机上加密，不传恢复码。", 14, Sub)
        Body(x.status, 16, Pine)
        Body(
            if (!x.modified) "没有待传修改"
            else if (x.kept == latest.op) "本机草稿已加密保存" else if (page.empty) "请输入内容" else "等待本机保存",
            14,
            Sub,
        )
        if (!x.removed && peer == null) {
            Toggle("自动同步此稿", x.auto, "只在本页前台同步，重连先核对版本。") { x.auto = it }
            Action("同步此稿", enabled = !busy && x.modified && page.title.isNotBlank()) { run(true) }
            LightAction("核对云端", enabled = !busy) { run(false) }
        } else if (x.removed) LightAction("保留为另一份私人稿") { x.fork() }
    }
    if (latest.base > 0 && !x.modified && !x.removed) {
        LightAction("另存到本机学习", enabled = !busy) { local = true }
        Link("删除这份云端稿", color = Red) {
            if (!busy) {
                x.auto = false
                drop = true
            }
        }
    }
    if (drop)
        Confirm("删除接力稿？", "其他设备已有的本地副本不会消失。旧稿无法再次同步。", "删除", true, { drop = false }) {
            drop = false
            w.submit {
                call<PageReceipt>(
                    "trash",
                    "capability" to x.local.lock.capability,
                    "id" to page.id,
                    "op" to uid(),
                    "rev" to latest.base,
                )
                done()
            }
        }
    if (local)
        Confirm("作为普通资料保存？", "本机资料库副本不沿用接力稿恢复码，删除云端稿不会删除该副本。", "另存", false, { local = false }) {
            local = false
            w.vm.job {
                val e =
                    Entry(
                        question = page.title,
                        source = page.source,
                        note =
                            listOf(page.body, page.cursor)
                                .filter { it.isNotBlank() }
                                .joinToString("\n"),
                    )
                insert(e)
                w.vm.item(e.id)
            }
        }
}
