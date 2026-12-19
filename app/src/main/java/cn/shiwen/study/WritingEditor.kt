package cn.shiwen.study

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
fun WritePart(w: WritingDesk, at: Int) {
    val draft = w.m.draft
    val p = w.p
    val check = w.p.paperReview(w.shelf)
    val a = draft.paragraphs
    val i = at.coerceIn(a.indices)
    val current = check.paragraphs[i]
    val part = current.part
    var settings by rememberSaveable { mutableStateOf(draft.author.isBlank()) }
    var full by rememberSaveable { mutableStateOf(false) }
    var remove by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun update(op: (ClaimNote) -> ClaimNote) = w.draft { it.change(part.id, op) }
    fun replace(list: List<ClaimNote>, index: Int) {
        if (busy) return
        busy = true
        val before = w.vm.route
        w.vm.job {
            try {
                project(p.id) { q ->
                    val m = checkNotNull(q.manuscript)
                    require(m.draft.paragraphs == a && list.size in 1..36)
                    q.copy(manuscript = m.copy(draft = m.draft.copy(paragraphs = list)))
                }
                if (w.vm.route == before) w.go("正文", index)
            } finally {
                busy = false
            }
        }
    }
    fun move(i: Int, j: Int) {
        val list = a.toMutableList()
        list.add(j, list.removeAt(i))
        replace(list, j)
    }
    Link(if (settings) "收起作品设置" else "作品设置 · " + draft.author) { settings = !settings }
    if (settings)
        Panel {
            ProjectText(draft.title, "作品标题", max = 180) { x -> w.draft { it.copy(title = x) } }
            ProjectText(draft.author, "本人署名", max = 180) { x -> w.draft { it.copy(author = x) } }
            ProjectText(draft.audience, "目标听众", max = 180) { x ->
                w.draft { it.copy(audience = x) }
            }
            ProjectText(draft.limit, "正文字数上限", "仅统计非空白字符", max = 6) { x ->
                w.draft { it.copy(limit = x) }
            }
            ProjectText(draft.rubric, "任务要求和评分标准", lines = 2, max = 1200) { x ->
                w.draft { it.copy(rubric = x) }
            }
        }
    Section("第 " + (i + 1) + " 段 / " + a.size, "加一段") {
        if (a.size < 36) replace(a + ClaimNote("第 " + (a.size + 1) + " 段"), a.size)
        else w.vm.notice("每份作品最多 36 段")
    }
    if (a.size > 1) {
        Link(if (full) "收起段落" else "切换段落") { full = !full }
        if (full)
            check.paragraphs.forEachIndexed { j, x ->
                Link(
                    "编辑第 " +
                        (j + 1) +
                        " 段 · " +
                        x.part.heading +
                        if (x.issues.isNotEmpty()) " · 需核对" else "",
                ) {
                    w.go("正文", j)
                }
            }
    }
    Panel(bg = Color(0xfffffdf3)) {
        ProjectText(part.heading, "段落标题", max = 180) { x -> update { it.copy(heading = x) } }
        ProjectText(part.text, "本段正文", "先写自己的判断，再从下方挑选依据。", lines = 5, max = 3000) { x ->
            update { it.copy(text = x, ignored = emptyList()) }
        }
        Body("全文 " + draft.chars + " 字 · 本段 " + current.count + " 个已标出处", 14, Sub)
        part.suggestions.forEach { (from, to) ->
            Body("本机文字检查　$from → $to", 15)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Link("接受替换") { update { it.revise(from, true) } }
                Link("保留原话") { update { it.revise(from, false) } }
            }
        }
        if (a.size > 1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                if (i > 0) Link("上移") { move(i, i - 1) }
                if (i < a.lastIndex) Link("下移") { move(i, i + 1) }
                Link("删除本段", color = Red) { remove = true }
            }
    }
    if (remove)
        Confirm("从草稿移除这一段？", "已保留的版本不变。", "移除", true, { remove = false }) {
            replace(a - part, maxOf(0, i - 1))
        }
    ClaimLinks(w, part.links) { op -> update { it.copy(links = op(it.links)) } }
    Section("插入实测摘要")
    if (w.m.runs.isEmpty()) Link("去记录一组数据") { w.go("实测") }
    else {
        w.m.runs.forEachIndexed { j, r ->
            Choose((j + 1).toString() + " · " + r.name, r.id == part.run) {
                update { it.copy(run = if (it.run == r.id) "" else r.id) }
            }
        }
        if (current.run != null && current.issues.isEmpty())
            Panel(bg = Bud) { Body(checkNotNull(current.run).describe().joinToString("\n"), 15) }
    }
    ProjectText(part.reason, "条件差异与局限", "支持与反例同时存在时，说明差异或待解问题。", lines = 2, max = 1200) { x ->
        update { it.copy(reason = x) }
    }
    ProjectText(part.speak, "口头讲解", lines = 2, max = 1200) { x -> update { it.copy(speak = x) } }
    current.issues.forEach { Body(it, 15, Red) }
    current.alerts.forEach { Body(it, 14, Ochre) }
    Action("检查整篇") { w.go("导出") }
}

@Composable
fun PaperHistory(w: WritingDesk) {
    val m = w.m
    var reason by rememberSaveable { mutableStateOf("") }
    var chosen by rememberSaveable { mutableIntStateOf(-1) }
    var confirm by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val i = if (chosen in m.versions.indices) chosen else m.versions.lastIndex
    val missing = m.draft.author.isBlank() || m.draft.title.isBlank()
    fun submit(restore: Boolean) {
        val explanation = reason
        busy = true
        w.vm.job {
            try {
                var total = 0
                project(w.p.id) { p ->
                    val old = checkNotNull(p.manuscript)
                    check(old.versions == m.versions)
                    val new = if (restore) old.restore(i) else old.publish(explanation)
                    total = new.versions.size
                    p.copy(manuscript = new)
                }
                reason = ""
                chosen = -1
                w.vm.notice("已保留第 $total 版")
            } finally {
                busy = false
            }
        }
    }
    Head("修订记录", 20)
    Body("输入自动保存在本机。需要对照或恢复时，给这一版留个说明。", 15, Sub)
    Field(reason, { reason = it }, "这次改动", max = 180)
    if (missing) Link("先补标题与署名") { w.go("正文") }
    if (m.versions.size < 40)
        Action(
            "保留为第 " + (m.versions.size + 1) + " 版",
            enabled = !busy && reason.isNotBlank() && !missing,
        ) {
            submit(false)
        }
    else Body("已达 40 版，可导出后另建项目。")
    if (i < 0) return
    Section("与当前草稿对照")
    m.versions.forEachIndexed { j, v ->
        Choose("第 " + (j + 1) + " 版　" + v.reason, i == j, Modifier.fillMaxWidth()) { chosen = j }
    }
    val v = m.versions[i]
    val changes = v.draft.diff(m.draft)
    val blocked = w.p.paperReview(w.shelf, v.draft).blocked.map { it.number }
    Body(stamp(v.at) + " · " + v.draft.author + " · " + v.reason, 15, Sub)
    if (blocked.isNotEmpty())
        Notice("按当前权限与依据，第 " + blocked.joinToString("、") + " 段需重核。恢复不会重新授权。", tone = Sand)
    if (changes.isEmpty()) Body("文字与引用没有变化。")
    changes.forEach { (label, before, after) ->
        Label(label, 16)
        Panel(bg = SoftRed) { Body("旧版　" + before.ifEmpty { "空" }, 15) }
        Panel(bg = Bud) { Body("当前　" + after.ifEmpty { "空" }, 15) }
    }
    val need = if (m.versions.last().draft == m.draft) 1 else 2
    LightAction(
        "从第 " + (i + 1) + " 版恢复",
        enabled = !busy && !missing && changes.isNotEmpty() && m.versions.size + need <= 40,
    ) {
        confirm = true
    }
    if (confirm)
        Confirm("恢复为新修订？", "先保留当前草稿。原有版本仍可查看，旧引用会再次核对。", "保留并恢复", close = { confirm = false }) {
            submit(true)
        }
}

@Composable
fun Rehearse(w: WritingDesk) {
    val d = w.m
    var pos by rememberSaveable { mutableIntStateOf(0) }
    var role by rememberSaveable { mutableStateOf("方法评委") }
    var content by rememberSaveable { mutableStateOf("") }
    var retry by rememberSaveable { mutableStateOf(false) }
    val part = d.draft.paragraphs[pos]
    val ask = part.question(role)
    var busy by remember { mutableStateOf(false) }
    Head("模拟答辩", 20)
    Body("按角色给出本机追问，练习结果由自己标记。", 15, Sub)
    DeskOptions(listOf("方法评委", "跨专业同学", "组会导师"), role) { role = it }
    if (d.draft.paragraphs.size > 1)
        d.draft.paragraphs.forEachIndexed { i, x ->
            Choose((i + 1).toString() + " · " + x.heading, i == pos) { pos = i }
        }
    Panel(bg = Bud) { Body(ask) }
    Link("回看本段与依据") { w.go("正文", pos) }
    Field(content, { content = it }, "我的回答", lines = 4)
    Toggle("下次再练", retry) { retry = it }
    Action("记录这一轮", enabled = !busy && content.isNotBlank() && d.practice.size < 80) {
        busy = true
        val entry = Rehearsal(role, ask, content, retry, part.id)
        w.vm.job {
            try {
                project(w.p.id) { p ->
                    val old = checkNotNull(p.manuscript)
                    p.copy(manuscript = old.copy(practice = old.practice + entry))
                }
                if (entry.reply == content) {
                    content = ""
                    retry = false
                }
            } finally {
                busy = false
            }
        }
    }
    d.practice.asReversed().forEach { x ->
        var shown by rememberSaveable(x.at) { mutableStateOf(false) }
        Link(x.role + " · " + stamp(x.at) + if (x.retry) " · 待重练" else " · 已练") { shown = !shown }
        if (shown)
            Panel {
                Body(x.question, 15, Sub)
                Body(x.reply)
            }
    }
}

@Composable
fun PaperExport(w: WritingDesk) {
    val m = w.m
    val result = w.p.paperReview(w.shelf)
    val ctx = LocalContext.current
    var before by remember { mutableStateOf<PrintablePaper?>(null) }
    var agree by remember { mutableStateOf(false) }
    var deck by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    val vm = w.vm
    fun save(uri: Uri?) {
        val file = uri
        val proof = before
        val html = deck
        waiting = false
        if (file == null || proof == null || !agree) return
        before = null
        agree = false
        vm.job {
            val saved = savePaperFile(ctx, vm.store, w.p, proof, html, file)
            vm.notice(if (saved) "已导出核对后的作品" else "资料或权限已改变，文件未写入。")
        }
    }
    val slides =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/html")) {
            save(it)
        }
    val text =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            save(it)
        }
    fun preview(html: Boolean) {
        val s = vm.store.shelf.value
        val b = s.projects.find { it.id == w.p.id }
        if (w.p != b) {
            vm.notice("稿件已变化，请核对后重试。")
            return
        }
        deck = html
        agree = false
        before = runCatching { w.p.printable(s) }.getOrNull()
        if (before == null) vm.notice("当前引用或内容尚未通过检查。")
    }
    Head("交付前检查", 20)
    Body(m.draft.title, 18)
    Body(
        m.draft.author.ifBlank { "待署名" } +
            " · " +
            m.draft.audience.ifBlank { "听众未指定" } +
            " · " +
            m.draft.chars +
            " 字",
        15,
        Sub,
    )
    if (m.draft.rubric.isNotBlank()) Body(m.draft.rubric)
    result.errors.forEach { Body(it, 15, Red) }
    result.alerts.forEach { Body(it, 15, Ochre) }
    result.paragraphs.forEach { x ->
        Panel(
            bg = if (x.issues.isEmpty()) PaperWhite else SoftRed,
            onClick = { w.go("正文", x.number - 1) },
        ) {
            Label("第 " + x.number + " 段　" + x.part.heading, 16)
            Body(
                x.uses.size.toString() +
                    " 项引用 · " +
                    x.count +
                    " 个已标出处" +
                    if (x.run != null) " · 1 组数据" else "",
                15,
                Sub,
            )
            x.issues.forEach { Body(it, 15, Red) }
            x.alerts.forEach { Body(it, 14, Ochre) }
        }
    }
    Body("仅检查定位、版本和填写情况。论点、授权及署名由本人核对。明文文件含正文、讲稿、索引和统计摘要，不带原始数据行。", 15, Sub)
    if (!result.allow) Notice("点上方段落处理未解决的项目后再导出。", tone = Sand)
    Action("预览报告", enabled = result.allow) { preview(false) }
    LightAction("预览演示", enabled = result.allow) { preview(true) }
    before?.let { v ->
        Dialog(onDismissRequest = { if (!waiting) before = null }) {
            Panel(Modifier.verticalScroll(rememberScrollState())) {
                Head(if (deck) "离线演示预览" else "报告预览", 19)
                if (deck) {
                    Panel(bg = Night) {
                        Head(v.title, 21, color = PaperWhite)
                        Body(v.author + " " + v.audience, 15, Lime)
                        v.notes.forEach { Body(it, 14, Lime) }
                    }
                    v.parts.forEach { x ->
                        Panel(bg = Bud) {
                            Label(x.title)
                            x.lines.forEach { Body(it, 15) }
                            if (x.speech.isNotBlank()) Body("讲解提示　" + x.speech, 14, Sub)
                        }
                    }
                    Label("引用索引")
                    v.citations.forEach { Body(it, 14, Sub) }
                } else Body(v.plain(), 15)
                Toggle("我已核实内容、引用权限和署名", agree) { agree = it }
                Action(if (deck) "保存离线演示" else "保存报告", enabled = agree && !waiting) {
                    waiting = true
                    if (deck) slides.launch("拾问-研究汇报.html") else text.launch("拾问-研究报告.txt")
                }
                Link("关闭预览") { if (!waiting) before = null }
            }
        }
    }
}

suspend fun savePaperFile(
    ctx: Context,
    store: Store,
    p: Project,
    proof: PrintablePaper,
    html: Boolean,
    file: Uri,
): Boolean =
    withContext(Dispatchers.IO) {
        val bytes = (if (html) proof.slides() else proof.plain()).toByteArray()
        val s = store.shelf.value
        val fresh = s.projects.firstOrNull { it.id == p.id }
        if (
            file.scheme != "content" ||
                file.authority == ctx.packageName + ".camera" ||
                fresh == null ||
                fresh != p ||
                runCatching { fresh.printable(s) != proof }.getOrDefault(true)
        )
            return@withContext false
        checkNotNull(ctx.contentResolver.openOutputStream(file, "wt")).use { out ->
            out.write(bytes)
        }
        true
    }
