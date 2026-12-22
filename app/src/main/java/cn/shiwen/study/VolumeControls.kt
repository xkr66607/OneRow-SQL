package cn.shiwen.study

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
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
private fun Branch(b: Volume, v: Int, omit: Int = -1, choose: (Int) -> Unit) {
    if (b.editions.size > 1)
        b.editions.forEachIndexed { i, e ->
            if (i != omit) {
                if (i == v) Chip("正在查看 · " + e.meta.label.take(24), Celery, Pine)
                else Link("查看 " + e.meta.label) { choose(i) }
            }
        }
    val e = b.editions[v]
    Body(
        listOf(
                e.meta.label,
                e.meta.author,
                e.meta.publisher,
                e.meta.code,
                e.kind,
                e.lines.size.toString() + " 句",
            )
            .filter { it.isNotBlank() }
            .joinToString(" · "),
        14,
        Sub,
    )
}

@Composable
fun Contents(vm: StudyModel, b: Volume) {
    var v by rememberSaveable { mutableIntStateOf(b.current.v) }
    var q by rememberSaveable { mutableStateOf("") }
    var n by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableStateOf("") }
    Branch(b, v) {
        v = it
        n = ""
        page = ""
    }
    key(v) {
        val e = b.editions[v]
        fun go(i: Int) = vm.openLine(b, LineSpot(v, i), true)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Field(n, { n = it.filter(Char::isDigit) }, "句子编号", max = 5)
                val at = (n.toIntOrNull() ?: 0) - 1
                LightAction("按句定位", enabled = at in e.lines.indices) { go(at) }
            }
            Column(Modifier.weight(1f)) {
                Field(page, { page = it.filter(Char::isDigit) }, "文件页", max = 4)
                val at = remember(e, page) { e.lines.indexOfFirst { it.p == page.toIntOrNull() } }
                LightAction("按页定位", enabled = at >= 0) { go(at) }
            }
        }
        if (page.isNotBlank() && (page.toIntOrNull() ?: 0) in e.gaps)
            Body("这一页没有提取到文字。请核对原件。", 14, Ochre)
        Field(q, { q = it }, "搜索这一版的原文", max = 100)
        val hits =
            remember(e, q) {
                if (q.isBlank()) e.heads.map { it.i }
                else e.lines.indices.filter { e.lines[it].t.contains(q.trim(), true) }
            }
        var take by rememberSaveable(q) { mutableIntStateOf(20) }
        Section((if (q.isBlank()) "目录" else "匹配句子") + " · " + hits.size)
        hits.take(take).forEach { i ->
            val spot = LineSpot(v, i)
            Panel(bg = if (spot == b.current) Celery else PaperWhite, onClick = { go(i) }) {
                Body(b.spot(spot), 14, Sub)
                Body(e.lines[i].t)
            }
        }
        if (hits.size > take) LightAction("再看 20 条") { take += 20 }
    }
}

@Composable
fun InspectEdition(vm: StudyModel, b: Volume) {
    var v by rememberSaveable { mutableIntStateOf(b.current.v) }
    Branch(b, v) { v = it }
    val e = b.editions[v]
    val check by
        produceState<BookCheck?>(null, e) {
            value = null
            value = withContext(Dispatchers.Default) { e.checkEdition() }
        }
    val result = check
    if (result == null) {
        Body("正在逐句比对…")
        return
    }
    Body("按原文查找完全相同的长句、例题标记和可疑字符。重复可能用于强调，空页也可能是插图。", 15, Sub)
    val gaps = e.gaps
    Panel(bg = if (gaps.isEmpty()) Bud else Sand) {
        Head("空白页 " + gaps.size + " · 可疑字符 " + result.marks.size)
        if (gaps.isNotEmpty())
            Body("未读到文字的文件页 " + gaps.take(120).joinToString("、") + if (gaps.size > 120) "…" else "")
        Body("重复句 " + result.repeats.size + " · 例题标记 " + result.examples.size)
    }
    @Composable
    fun group(name: String, hits: List<Int>, reason: (Int) -> String = { "" }) {
        if (hits.isEmpty()) return
        Section(name + " · " + hits.size)
        var n by remember(hits) { mutableIntStateOf(8) }
        hits.take(n).forEach { i ->
            val s = LineSpot(v, i)
            Link(reason(i) + "第 " + (i + 1) + " 句　" + e.lines[i].t.take(80)) {
                vm.openLine(b, s, true)
            }
        }
        if (hits.size > n) Link("继续展开") { n += 8 }
    }
    InspectPrintedPages(vm,b,v)
    InspectSections(vm,b,v)
    group("核对缺字", result.marks)
    val repeat = remember(result) { result.repeats.associate { it.second to it.first } }
    group("可能重复", repeat.keys.toList()) { i -> "对照第 " + (repeat.getValue(i) + 1) + " 句 → " }
    group("含例题标记", result.examples)
    b.editions.forEachIndexed { j, other ->
        if (j != v) {
            val diff by
                produceState<List<Int>>(emptyList(), other, e) {
                    value = withContext(Dispatchers.Default) { e.uniqueExamples(other) }
                }
            group("在「" + other.meta.label + "」未找到整句相同的例题", diff)
        }
    }
}

@Composable
fun BookNotes(vm: StudyModel, b: Volume) {
    var q by rememberSaveable { mutableStateOf("") }
    var quotes by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<Pair<Volume, Boolean>?>(null) }
    val ctx = LocalContext.current
    val create =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            val consent = pending
            pending = null
            if (uri != null && consent != null)
                vm.job {
                    val (target, include) = consent
                    fun allowed() =
                        uri.scheme == "content" &&
                            !target.lock &&
                            shelf.value.volumes.find { it.id == target.id } == target
                    if (!allowed()) {
                        vm.notice("本书或权限已改变，请重新预览。")
                        return@job
                    }
                    withContext(Dispatchers.IO) {
                        val data = target.output(vm.lexicon, include).toByteArray()
                        check(allowed())
                        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { file ->
                            file.write(data)
                        }
                    }
                    vm.notice("已导出本书批注")
                }
        }
    val lex = vm.lexicon
    if (b.marks.isEmpty()) {
        Body("回到原句，收进术语或写下疑问，就可以在这里找到。")
        return
    }
    if (b.editions.size > 1) LightAction("换版核对") { vm.replace(Place.VOLUME, b.id, "map") }
    if (b.lock) Body("本书未允许导出。", 14, Sub)
    else {
        Toggle("导出时包含对应原句", quotes, "文件为明文，导出全部批注、译文、术语及定位，搜索不会缩小导出范围。") { quotes = it }
        LightAction("导出全部批注 · " + b.marks.size, enabled = pending == null) {
            pending = b to quotes
            create.launch("拾问-批注.txt")
        }
    }
    Field(q, { q = it }, "查找批注、疑问、译文或术语", max = 100)
    val list =
        remember(b, q) {
            b.marks.filter { m ->
                q.isBlank() ||
                    listOf(m.note, m.ask, m.translation, b.at(m.source).t).any {
                        it.contains(q, true)
                    } ||
                    m.terms.any { (lex[it].name + " " + lex[it].en).contains(q, true) }
            }
        }
    var n by rememberSaveable(q) { mutableIntStateOf(12) }
    Body("找到 " + list.size + " 处", 14, Sub)
    list.take(n).forEach { m ->
        Panel {
            Body(b.spot(m.source), 14, Pine)
            Body(b.at(m.source).t, 16)
            if (m.note.isNotBlank()) Body(m.note)
            if (m.ask.isNotBlank()) Body("待解　" + m.ask)
            if (m.translation.isNotBlank()) Body(m.translation + " · " + m.provider)
            if (m.terms.isNotEmpty())
                Body(m.terms.joinToString("、") { lex[it].name + " " + lex[it].en }, 15, Sub)
            Link("定位原句") { vm.openLine(b, m.source, true) }
            m.to.forEach { s -> Link("查看关联　" + b.spot(s)) { vm.openLine(b, s, true) } }
        }
    }
    if (list.size > n) Link("再看 12 条") { n += 12 }
}

@Composable
fun Rebind(vm: StudyModel, b: Volume) {
    if (b.editions.size < 2 || b.marks.isEmpty()) {
        Body("先给原句留一条批注或术语，再加入另一版。旧版会一直保留。")
        return
    }
    var id by rememberSaveable { mutableStateOf(b.original()?.id ?: b.marks.first().id) }
    val m = b.marks.firstOrNull { it.id == id } ?: b.marks.first()
    var expanded by rememberSaveable { mutableStateOf(false) }
    Link(if (expanded) "收起批注列表" else "改选批注 · " + b.marks.size) { expanded = !expanded }
    if (expanded) {
        var q by rememberSaveable { mutableStateOf("") }
        Field(q, { q = it }, "搜索批注和原文", max = 120)
        val list =
            remember(b, q) {
                b.marks.filter {
                    listOf(b.at(it.source).t, it.ask, it.note, it.translation).any { x ->
                        x.contains(q.trim(), true)
                    }
                }
            }
        var n by rememberSaveable(q) { mutableIntStateOf(12) }
        list.take(n).forEach { mark ->
            Link(b.spot(mark.source) + "\n" + b.at(mark.source).t.take(58)) {
                id = mark.id
                expanded = false
            }
        }
        if (list.size > n) Link("再看 12 条") { n += 12 }
    }
    key(m.id) {
        var v by rememberSaveable {
            mutableIntStateOf(b.editions.indices.last { it != m.source.v })
        }
        Panel(bg = Bud) {
            Body(b.spot(m.source), 14, Pine)
            Body(b.at(m.source).t)
            listOf(m.ask, m.note, m.translation)
                .filter { it.isNotBlank() }
                .forEach { Body(it, 15, Sub) }
            Link("回到这条原句") { vm.openLine(b, m.source, true) }
        }
        Section("在哪一版找到它")
        Branch(b, v, m.source.v) { v = it }
        key(v) {
            val existing = remember(m, v) { m.to.filter { it.v == v }.map { it.i }.sorted() }
            val e = b.editions[v]
            var selected by rememberSaveable(existing) { mutableStateOf(existing) }
            var q by rememberSaveable { mutableStateOf("") }
            var n by rememberSaveable(q) { mutableIntStateOf(10) }
            var saving by remember { mutableStateOf(false) }
            val suggestions by
                produceState<List<MatchLine>?>(null, m.source, v) {
                    value = withContext(Dispatchers.Default) { b.suggest(m.source, v) }
                }
            val hits =
                remember(q, suggestions) {
                    val i = (q.trim().toIntOrNull() ?: 0) - 1
                    if (q.isBlank()) suggestions.orEmpty()
                    else
                        e.lines.indices
                            .filter { it == i || e.lines[it].t.contains(q.trim(), true) }
                            .map { MatchLine(it, if (it == i) "指定位置" else "原文包含", 0.0) }
                }
            Body("句子可能被拆开。最多选两句，确认后才会关联，译文和原批注不随之改写。", 15, Sub)
            Field(q, { q = it }, "查原文或输入句子编号", max = 100)
            if (hits.isEmpty())
                Body(
                    if (q.isBlank() && suggestions == null) "正在比对相邻句…"
                    else "未找到合适的位置。可换关键词，或先保留旧批注。",
                    14,
                    Sub,
                )
            val visible = hits.take(n)
            val all =
                visible +
                    selected
                        .filter { at -> visible.none { it.i == at } }
                        .map { MatchLine(it, "已选", 0.0) }
            all.forEach { item ->
                val i = item.i
                val chosen = i in selected
                Panel(
                    bg = if (chosen) Celery else PaperWhite,
                    onClick = {
                        if (!saving)
                            when {
                                chosen -> selected = selected - i
                                selected.size < 2 -> selected = (selected + i).sorted()
                                else -> vm.notice("最多关联两句，请先取消其中一句。")
                            }
                    },
                ) {
                    Head((if (chosen) "已选第 " else "选择第 ") + (i + 1) + " 句", 17, color = Pine)
                    Body(item.reason + " · " + e.heading(i).h + " · 文件页 " + e.lines[i].p, 14, Sub)
                    Body(e.lines[i].t)
                }
            }
            if (hits.size > n) Link("再看 10 条") { n += 10 }
            fun applyMap(to: List<Int>) {
                if (saving) return
                saving = true
                vm.job {
                    try {
                        volume(b.id) { cur ->
                            check(cur.marks.find { it.id == m.id } == m)
                            cur.mapTo(m.id, v, to)
                        }
                        vm.notice(if (to.isEmpty()) "已撤销这版关联" else "已关联，旧批注仍在")
                    } finally {
                        saving = false
                    }
                }
            }
            Body(
                if (existing.isEmpty()) "这一版还没有关联。"
                else "已关联第 " + existing.joinToString("、") { (it + 1).toString() } + " 句",
                15,
                Pine,
            )
            Action(
                "确认关联 · " + selected.size + " 句",
                enabled = !saving && selected.isNotEmpty() && selected != existing,
            ) {
                applyMap(selected)
            }
            if (existing.isNotEmpty()) {
                existing.forEach { at ->
                    Link("去第 " + (at + 1) + " 句核对") { vm.openLine(b, LineSpot(v, at), true) }
                }
                Link("撤销这版关联", color = Red) { applyMap(emptyList()) }
            }
        }
    }
}

@Composable
fun VolumeSettings(vm: StudyModel, b: Volume) {
    var ask by remember { mutableStateOf("") }
    var take by remember { mutableIntStateOf(12) }
    fun lock(value: Boolean) = vm.job { volume(b.id) { it.copy(lock = value) } }
    Head(b.title, 21)
    Body("本机保存文字副本、阅读位置、批注和版次。独立于原文件。关闭外发不能撤回此前导出或发送的内容。", 15, Sub)
    Toggle("允许朗读、导出与单句翻译", !b.lock, "启用后，书架也能匹配正文和批注。发给模型前还会单独确认。") {
        if (it) ask = "on" else lock(true)
    }
    Section("单句翻译记录 · " + b.receipts.size)
    if (b.receipts.isEmpty()) Body("尚无网关请求。查本机概念卡无需联网。", 15, Sub)
    else {
        Link("清空本书记录", color = Red) { ask = "clear" }
        b.receipts.take(take).forEach { r ->
            Panel(onClick = { vm.openLine(b, r.from, true) }) {
                Body(r.status + " · " + stamp(r.at), 15, Pine)
                Body(b.spot(r.from), 15)
                Body(r.service, 14, Sub)
            }
        }
        if (b.receipts.size > take) Link("再看 12 条") { take += 12 }
    }
    Section("本机数据")
    Body(b.editions.size.toString() + " 版 · " + b.marks.size + " 处批注", 15, Sub)
    Link("移除整本书", color = Red) { ask = "remove" }
    when (ask) {
        "on" ->
            Confirm(
                "允许使用本书的文字？",
                "可交给设备的离线语音服务朗读、导出明文批注、确认后把选中原句发给你的个人网关。请先核对授权。",
                "允许本书",
                close = { ask = "" },
            ) {
                lock(false)
            }
        "clear" ->
            Confirm("清空请求记录？", "只移除本机的请求时间和定位，保留译文。不能清除网关日志。", "清空记录", true, { ask = "" }) {
                vm.job { volume(b.id) { it.copy(receipts = emptyList()) } }
            }
        "remove" ->
            Confirm(
                "移除「" + b.title + "」？",
                "本书所有版次、阅读进度、译文及批注都将移除，无法撤销。原文件不变。",
                "确认移除",
                true,
                { ask = "" },
            ) {
                val here = vm.route
                vm.job {
                    eraseBook(b.id)
                    if (vm.route == here)
                        while (vm.route.place == Place.VOLUME && vm.route.id == b.id) vm.back()
                    vm.notice("已从长文书架移除")
                }
            }
    }
}
