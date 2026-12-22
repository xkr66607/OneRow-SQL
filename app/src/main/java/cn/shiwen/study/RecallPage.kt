package cn.shiwen.study

import android.app.DatePickerDialog
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import java.time.LocalDate
import kotlinx.coroutines.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickMemory(vm: StudyModel, e: Entry, granted: () -> Unit, close: () -> Unit) {
    val p = Recall.active(e)
    var field by remember { mutableStateOf(p?.field ?: if (e.note.isNotBlank()) "笔记" else "原文") }
    var picked by remember { mutableStateOf(p?.selected.orEmpty()) }
    var q by remember { mutableStateOf("") }
    var limit by remember { mutableIntStateOf(20) }
    val rows = remember(field) { Recall.lines(e, field) }
    val choices =
        remember(field, q) { rows.indices.filter { Recall.key(rows[it]).contains(Recall.key(q)) } }
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(20.dp), color = PaperWhite) {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 580.dp).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Head("选出当时的原句", 20)
                    Body(e.question)
                    Caption(
                        e.course +
                            " · " +
                            recallDate(e.created) +
                            " · v" +
                            e.version +
                            "。题名、课程、日期和所选句子用于本人查询和导出。重新授权会替换上次选择。",
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("笔记", "原文")
                            .filter {
                                if (it == "笔记") e.note.isNotBlank() else e.source.isNotBlank()
                            }
                            .forEach { k ->
                                Choose(k, k == field) {
                                    if (field != k) {
                                        field = k
                                        picked = emptyList()
                                        q = ""
                                        limit = 20
                                    }
                                }
                            }
                    }
                    Field(
                        q,
                        {
                            q = it
                            limit = 20
                        },
                        "筛选待授权原句",
                        max = 90,
                    )
                    choices.take(limit).forEach { i ->
                        val selected = i in picked
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = selected || picked.size < 16) {
                                    picked = if (selected) picked - i else picked + i
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                selected,
                                onCheckedChange = null,
                                modifier = Modifier.padding(end = 9.dp),
                            )
                            Body("S" + (i + 1) + "　" + rows[i])
                        }
                    }
                    if (choices.size > limit) Link("再看 20 句") { limit += 20 }
                    if (picked.isNotEmpty())
                        Caption(
                            "已选 " +
                                picked.sorted().joinToString("、") { "S" + (it + 1) } +
                                "。改字、归档或保密后授权撤销。",
                        )
                }
                Action("仅授权选中 " + picked.size + " 句", enabled = picked.isNotEmpty()) {
                    val items = picked
                    val k = field
                    vm.job {
                        edit(e.id) {
                            require(it == e)
                            Recall.grant(it, k, items)
                        }
                        vm.notice("选中的原句已授权，仅用于本机笔记分身。")
                        granted()
                        close()
                    }
                }
                Link("取消选句") { close() }
            }
        }
    }
}

@Composable
private fun PickDay(label: String, value: String, set: (String) -> Unit) {
    val ctx = LocalContext.current
    Link(label + " · " + value.ifBlank { "不限" }) {
        val d = value.takeIf { it.isNotBlank() }?.let { LocalDate.parse(it) } ?: LocalDate.now()
        DatePickerDialog(
                ctx,
                { _, y, m, t -> set(LocalDate.of(y, m + 1, t).toString()) },
                d.year,
                d.monthValue - 1,
                d.dayOfMonth,
            )
            .show()
    }
}

suspend fun writeRecall(
    ctx: Context,
    store: Store,
    selected: List<Recalled>,
    expected: String,
    uri: Uri,
) =
    withContext(Dispatchers.IO) {
        if (uri.scheme != "content" || uri.authority == ctx.packageName + ".camera")
            return@withContext false
        val fresh = runCatching { Recall.digest(store.shelf.value, selected) }.getOrNull()
        if (fresh == null || fresh != expected) return@withContext false
        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use { out ->
            if (runCatching { Recall.digest(store.shelf.value, selected) }.getOrNull() != fresh)
                return@withContext false
            out.write(fresh.toByteArray())
        }
        true
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RecallPage(vm: StudyModel, s: Shelf) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var q by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var managing by remember { mutableStateOf(false) }
    var scope by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf("") }
    var course by remember { mutableStateOf("") }
    var from by remember { mutableStateOf("") }
    var until by remember { mutableStateOf("") }
    var movies by remember { mutableStateOf(false) }
    var size by remember { mutableIntStateOf(12) }
    var dialog by remember { mutableStateOf<Entry?>(null) }
    var select by remember { mutableStateOf<List<String>>(emptyList()) }
    var focused by remember { mutableStateOf<Recalled?>(null) }
    var preview by remember { mutableStateOf<Pair<List<Recalled>, String>?>(null) }
    var saving by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val mirror = mode == 1
    val available =
        remember(s.items) {
            s.items
                .filter { Recall.visible(it) && (it.source.isNotBlank() || it.note.isNotBlank()) }
                .sortedByDescending { it.touched }
        }
    val signed =
        remember(available) {
            available.mapNotNull { e -> Recall.active(e)?.let { e.id to it } }.toMap()
        }
    val choices =
        remember(available, filter) {
            available
                .filter { Recall.key(it.course + it.question).contains(Recall.key(filter)) }
                .sortedByDescending { it.id in signed }
        }
    val dates =
        RecallFilter.days(from, until)
            .copy(
                course = course,
                category = if (mirror) "" else category,
                movies = movies && !mirror,
            )
    var limit by remember { mutableIntStateOf(12) }
    val matches by
        produceState<List<Recalled>?>(emptyList(), s, query, mode, dates) {
            value = if (query.isEmpty() || mode == 2) emptyList() else null
            if (value == null)
                value = withContext(Dispatchers.Default) { Recall.find(s, query, mirror, dates) }
        }
    val dup by
        produceState<List<List<Entry>>?>(null, s.items, mode) {
            value = null
            if (mode == 2) value = withContext(Dispatchers.Default) { Recall.duplicates(available) }
        }
    val groups = remember(matches) { Recall.grouped(matches.orEmpty()) }
    val picked = matches.orEmpty().filter { it.key in select }
    val target =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            val current = preview
            saving = false
            preview = null
            if (current != null && uri != null)
                vm.job {
                    vm.notice(
                        if (writeRecall(ctx, vm.store, current.first, current.second, uri))
                            "已导出本人的摘录"
                        else "资料或授权已改变，没有写入。",
                    )
                }
        }
    fun clear() {
        query = ""
        select = emptyList()
        focused = null
        preview = null
        limit = 12
    }
    fun jump(h: Recalled) {
        if (h.kind == "资料") {
            vm.item(h.id)
            return
        }
        vm.job {
            if (h.kind == "长文") {
                volume(h.id) { b ->
                    check(!b.lock && h.modified == b.updated)
                    b.go(LineSpot(h.edition, h.index)).copy(focus = true)
                }
                vm.go(Place.VOLUME, h.id)
            } else {
                movie(h.id) { m ->
                    check(m.updated == h.modified)
                    m.copy(position = h.time, loop = false)
                }
                vm.go(Place.FILM, h.id)
            }
        }
    }
    FlowPage(
        vm,
        "找回原句",
        actions = { Link("公共资料") { vm.go(Place.RESOURCES) } },
        footer = {
            if (mirror && picked.isNotEmpty())
                Foot {
                    Action("预览摘录 · " + picked.size + " 句") {
                        val text = runCatching {
                            Recall.digest(vm.store.shelf.value, picked)
                        }
                            .getOrNull()
                        if (text == null) {
                            clear()
                            vm.notice("资料已变化，请重新查询。")
                        } else preview = picked to text
                    }
                }
        },
    ) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("搜资料", "问旧笔记", "同文核对").forEachIndexed { i, title ->
                Choose(title, mode == i) {
                    mode = i
                    clear()
                    filter = ""
                    size = 12
                    managing = false
                }
            }
        }
        if (mode == 2) {
            val list = dup
            if (list == null) Caption("正在核对…")
            else {
                Head(if (list.isEmpty()) "没有完全相同的正文" else list.size.toString() + " 组相同正文", 19)
                Caption("至少八个字符，合并显示连续空格和全半角差异。来源、大小写与备注可能不同，原件全部保留。")
                list.take(limit).forEach { set ->
                    Body(set.first().source.take(240))
                    set.take(limit).forEach { e ->
                        LineItem(
                            e.question,
                            Icons.Outlined.Description,
                            e.course +
                                " · " +
                                recallDate(e.created) +
                                " · v" +
                                e.version +
                                if (e.note.isNotBlank()) " · 有独立笔记" else "",
                        ) {
                            vm.item(e.id)
                        }
                    }
                    if (set.size > limit) Link("查看其余 " + (set.size - limit) + " 份") { limit += 12 }
                    HorizontalDivider(color = Mist)
                }
                if (list.size > limit) Link("查看更多同文") { limit += 12 }
                key(available) { MaterialPairs(vm, available) }
            }
        } else {
            if (mirror) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Mist)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Head("本人笔记分身 · 已授权 " + signed.size + " 份", 18)
                    Caption("只按选中的原句回答。历史记录不代表现在的观点。")
                    if (signed.isNotEmpty())
                        Link(if (managing) "收起授权" else "管理授权") { managing = !managing }
                    if (signed.isEmpty() || managing) {
                        if (available.isEmpty()) Link("先记下一段材料和疑问") { vm.go(Place.CAPTURE) }
                        else {
                            Field(
                                filter,
                                {
                                    filter = it
                                    size = 12
                                },
                                "按课程或题名筛选",
                                max = 100,
                            )
                            choices.take(size).forEach { e ->
                                val p = signed[e.id]
                                Body(e.question)
                                Caption(
                                    e.course +
                                        " · " +
                                        recallDate(e.created) +
                                        " · " +
                                        if (p == null) "未授权"
                                        else
                                            p.field +
                                                " " +
                                                p.selected.size +
                                                " 句 · " +
                                                recallDate(p.at) +
                                                " 授权",
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Link(if (p == null) "选句授权" else "核对授权") { dialog = e }
                                    if (p != null)
                                        Link("撤回授权") {
                                            vm.job {
                                                edit(e.id) {
                                                    require(it.permit == p)
                                                    it.copy(permit = null)
                                                }
                                                clear()
                                                vm.notice("已撤回，仍保留原件。")
                                            }
                                        }
                                }
                                HorizontalDivider(color = PaperWhite)
                            }
                            if (size < choices.size) Link("再看 12 份") { size += 12 }
                        }
                        Caption("仅普通问答资料。保密、已归档、待核查、草稿与关联练习不参与。")
                    }
                }
            }
            if (!mirror || signed.isNotEmpty()) {
                Field(
                    q,
                    {
                        q = it
                        clear()
                    },
                    if (mirror) "问当时的记录" else "关键词",
                    "上周 样本量",
                    max = 120,
                )
                Section("限定范围", if (scope) "收起筛选" else "课程与日期") { scope = !scope }
                if (scope) {
                    Field(
                        course,
                        {
                            course = it
                            clear()
                        },
                        "课程包含",
                        max = 48,
                    )
                    if (!mirror) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("", "文字", "图片", "PDF", "录音", "长文", "视频").forEach { v ->
                                Choose(v.ifEmpty { "全部" }, v == category) {
                                    category = v
                                    clear()
                                }
                            }
                        }
                        Toggle("本次也查本机字幕", movies) {
                            movies = it
                            clear()
                        }
                    }
                    PickDay("从哪天起", from) {
                        from = it
                        clear()
                    }
                    PickDay("到哪天止", until) {
                        until = it
                        clear()
                    }
                    Link("取消日期限制") {
                        from = ""
                        until = ""
                        clear()
                    }
                    Caption("按创建日、长文版本日或视频更新日。输入“上周”等时间词会取交集。")
                }
                Action(if (mirror) "查原句" else "查找", enabled = q.isNotBlank()) {
                    keyboard?.hide()
                    clear()
                    query = q.trim()
                }
                if (!mirror) PictureSearch(vm, s, dates.withTime(q).second)
                if (query.isEmpty() && !mirror) {
                    Caption("只查本机，不保留查询。查题名、笔记、录音标记和已解除保密的长文；字幕需单独勾选。保密、存档、待核查与未交练习不参与。")
                    Link("导入讲义") { vm.go(Place.CAPTURE) }
                    Link("打开长文书架") { vm.go(Place.VOLUMES) }
                }
            }
            if (query.isNotEmpty()) {
                val period = dates.withTime(query).second
                if (period.from > 0 || period.until != Long.MAX_VALUE)
                    Caption(
                        "日期　" +
                            (if (period.from == 0L) "不限" else recallDate(period.from).toString()) +
                            " 至 " +
                            (if (period.until == Long.MAX_VALUE) "不限"
                            else recallDate(period.until - 1).toString()),
                    )
                when {
                    matches == null -> Caption("正在本机找原句…")
                    period.from >= period.until -> Caption("日期没有交集，请调整范围。")
                    !mirror && category == "视频" && !movies -> Caption("请在筛选中勾选本次也查本机字幕。")
                    groups.isEmpty() ->
                        Caption(
                            if (mirror) "授权范围内没有找到相关原句。试试记录里的词，或核对日期与授权。"
                            else "请换个关键字，或核对资料的保密和草稿状态。",
                        )
                    else -> {
                        Section((if (mirror) "根据当时记录" else "定位到") + " · " + groups.size + " 处")
                        Caption("本机关键词匹配 · 同句合并显示 · 最多 80 条")
                        if (mirror) {
                            val different = Recall.different(matches.orEmpty())
                            if (different.isNotEmpty()) {
                                Head("数字有差异，核对日期、单位和口径", 17)
                                different.take(4).forEach { set ->
                                    set.take(4).forEach { h ->
                                        Caption(recallDate(h.at).toString() + "　" + h.text)
                                    }
                                }
                            }
                        }
                        groups.take(limit).forEach { set ->
                            Column(
                                Modifier.fillMaxWidth().background(Mist).padding(13.dp),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Body(set.first().text, 17)
                                if (set.size > 1) Caption("同句共 " + set.size + " 处 · 分别核对来源")
                                set.forEach { h ->
                                    LineItem(h.title, Icons.Outlined.Description, h.label) {
                                        if (h.kind == "资料") focused = h else jump(h)
                                    }
                                    if (mirror)
                                        Choose(
                                            if (h.key in select) "已选" else "摘录",
                                            h.key in select,
                                        ) {
                                            select =
                                                when {
                                                    h.key in select -> select - h.key
                                                    select.size >= 16 -> {
                                                        vm.notice("每次最多选 16 句")
                                                        select
                                                    }
                                                    else -> select + h.key
                                                }
                                        }
                                }
                            }
                        }
                        if (groups.size > limit) Link("再看 12 处") { limit += 12 }
                    }
                }
            }
        }
    }
    dialog?.let { e ->
        if (e == s.entry(e.id))
            PickMemory(
                vm,
                e,
                {
                    managing = false
                    filter = ""
                    clear()
                },
            ) {
                dialog = null
            }
    }
    focused?.let { h ->
        val e = s.entry(h.id)
        if (e != null && e.touched == h.modified && Recall.visible(e))
            AlertDialog(
                onDismissRequest = { focused = null },
                title = { Head("定位原句", 20) },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Caption(h.title + " · " + h.label)
                        if (mirror || h.index < 0) Body(h.text)
                        else {
                            val list = Recall.lines(e, h.field)
                            list.forEachIndexed { i, v ->
                                if (i == h.index) Body("S" + (i + 1) + "　" + v, 17, Pine)
                                else if (kotlin.math.abs(i - h.index) == 1)
                                    Caption("S" + (i + 1) + "　" + v)
                            }
                        }
                    }
                },
                confirmButton = {
                    Link("打开本人原件") {
                        focused = null
                        jump(h)
                    }
                },
                dismissButton = { Link("关闭") { focused = null } },
            )
    }
    preview?.let { before ->
        if (runCatching { Recall.digest(s, before.first) }.getOrNull() == before.second)
            AlertDialog(
                onDismissRequest = { if (!saving) preview = null },
                title = { Head("预览本人摘录", 20) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Body(before.second)
                        Caption("将导出未加密的文本。撤权后无法收回导出的副本。")
                    }
                },
                confirmButton = {
                    Link("导出 TXT") {
                        if (!saving) {
                            saving = true
                            target.launch("拾问-本人摘录.txt")
                        }
                    }
                },
                dismissButton = { Link("关闭摘录") { if (!saving) preview = null } },
            )
    }
}

@Composable
private fun MaterialPairs(vm: StudyModel, entries: List<Entry>) {
    var q by remember { mutableStateOf("") }
    var limit by remember(q) { mutableIntStateOf(4) }
    val result by
        produceState<NearMaterials.Matches?>(null, entries, q) {
            value = null
            value = withContext(Dispatchers.Default) { NearMaterials.near(entries, q) }
        }
    Head("相似材料，哪里改了？", 19)
    Field(q, { q = it }, "在相似材料中筛选", "题名、文件名或课程", max = 80)
    val r = result
    if (r == null) Caption("正在核对…")
    else {
        Caption("在筛出的 ${r.count} 份普通原件里，核对最近 48 份各前 3,000 字。按连续四字找线索，逐句显示差异，保留原件。")
        if (r.pairs.isEmpty()) Body("没有足够相似且有差异的材料。可换个关键词，或回原件核对。")
        r.pairs.take(limit).forEach { p ->
            Panel(bg = Bud, gap = 8) {
                Label("可能相关 · ${p.shared} 个相同四字片段")
                p.both?.let {
                    Body(
                        "两份都有 · " +
                            it.original.take(120) +
                            if (it.original.length > 120) "…" else "",
                    )
                }
                p.pair.forEach { side ->
                    val e = side.entry
                    Panel(gap = 7) {
                        Caption("${e.course} · ${recallDate(e.created)} · v${e.version}")
                        Label(e.question, 15)
                        Caption(if (side.only.isEmpty()) "未见独有句子" else "仅这份有 · ${side.only.size} 句")
                        side.only.take(3).forEach { t ->
                            Body(
                                "第 ${t.index} 句 · ${t.original.take(280)}" +
                                    if (t.original.length > 280) "…" else "",
                            )
                        }
                        if (
                            side.short ||
                                side.only.size > 3 ||
                                side.only.any { it.original.length > 280 }
                        )
                            Caption("仅展示片段，打开原件查看其余内容。")
                        Link("打开原件 · " + e.question.take(25)) { vm.item(e.id) }
                    }
                }
            }
        }
        if (r.pairs.size > limit) Link("再看 4 组差异") { limit += 4 }
    }
}
