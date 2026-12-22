package cn.shiwen.study

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import cn.shiwen.core.Box as PageArea
import kotlinx.coroutines.*

/** Only the new capture screen can offer this. Existing attachments never pass through the form. */
@Composable
fun CaptureRelay(vm: StudyModel, sheet: Page, region: PageArea, course: String, prompt: String) {
    var open by remember(sheet, region) { mutableStateOf(false) }
    LightAction("仅用圈内文字接力", Modifier.fillMaxWidth()) { open = true }
    Caption("想在别的设备继续写？只誊写一处选区，不会把原图、文件名或其他材料放进这条疑问。")
    if (open)
        key(sheet, region) {
            RelayPreview(vm, sheet, region, course, prompt) { open = false }
        }
}

@Composable
private fun RelayPreview(
    vm: StudyModel,
    sheet: Page,
    region: PageArea,
    course: String,
    prompt: String,
    close: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val start = remember { vm.route.nonce }
    val owner = remember { vm.store }
    val preview = remember { Paper.crop(sheet.bitmap, region).asImageBitmap() }
    var page by remember { mutableStateOf(sheet.number.toString()) }
    var subject by remember { mutableStateOf(course.take(36)) }
    var ask by remember { mutableStateOf(prompt.takeIf { it.length <= 160 }.orEmpty()) }
    var quote by remember { mutableStateOf("") }
    var review by remember { mutableStateOf<RelayForm?>(null) }
    var consent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf("") }
    var warning by remember { mutableStateOf("") }
    val checked = review
    fun verify() {
        warning = ""
        consent = false
        try {
            review = PaperRelay.review(RelayForm(quote, ask, subject, page))
        } catch (e: IllegalArgumentException) {
            warning = e.message.orEmpty()
        }
    }
    fun save() {
        if (
            checked == null ||
                !consent ||
                busy.isNotEmpty() ||
                vm.store !== owner ||
                vm.route.nonce != start
        )
            return
        busy = "正在保存…"
        vm.job {
            try {
                check(vm.store === owner && vm.route.nonce == start)
                val before = owner.shelf.value
                val item = PaperRelay.prepare(before, checked)
                val first = before.entry(item.id) == null
                if (first)
                    insert(
                        item,
                        verify = { now ->
                            check(vm.store === owner && vm.route.nonce == start)
                            check(now.entry(PaperRelay.prepare(now, checked).id) == null) {
                                "这页的问题刚刚保存过，请重新打开原接力。"
                            }
                        },
                    )
                if (vm.store === owner && vm.route.nonce == start) {
                    vm.replace(Place.ITEM, item.id)
                    vm.notice(if (first) "已存为一条普通疑问。其他设备请在资料库搜索“纸面接力”。" else "已打开原接力，没有新增记录。")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                warning = "尚未新建。若同页已有这条问题，请先在原记录核对。"
            } finally {
                busy = ""
            }
        }
    }
    AlertDialog(
        onDismissRequest = { if (busy.isEmpty()) close() },
        title = { Head(if (checked == null) "从纸面接着学" else "确认要接力的文字", 20) },
        text = {
            key(checked != null) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Image(
                        preview,
                        "纸面选区预览",
                        Modifier.fillMaxWidth().heightIn(max = 124.dp),
                        contentScale = ContentScale.Fit,
                    )
                    if (checked == null) {
                        Caption("按图誊写。试读只处理这个选区，手写字和公式请自己校准。")
                        LightAction("试读圈内文字", enabled = busy.isEmpty() && quote.isEmpty()) {
                            if (busy.isEmpty()) {
                                busy = "正在识别…"
                                warning = ""
                                scope.launch {
                                    try {
                                        val result =
                                            withContext(Dispatchers.Default) {
                                                LocalMedia.readText(ctx, sheet.bitmap, region)
                                            }
                                        if (
                                            quote.isEmpty() &&
                                                result.isNotBlank() &&
                                                result.length <= 280
                                        ) {
                                            quote = result
                                            warning = "请对照选区核对文字、数字和符号。"
                                        } else warning = "请手动誊写或缩小选区。"
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (_: Exception) {
                                        warning = "这次没读出短句，可以直接誊写。"
                                    } finally {
                                        busy = ""
                                    }
                                }
                            }
                        }
                        Field(quote, { quote = it }, "圈内原句", "只写希望保留的一处", 2, max = 280)
                        Field(page, { page = it }, "纸面页码", "请填写书上标的页码", max = 5)
                        Field(subject, { subject = it }, "接力课程", "我的学习", max = 36)
                        Field(ask, { ask = it }, "接力问题", "想在电脑上继续解答什么？", 2, max = 160)
                    } else {
                        Label(checked.course + " · 第 " + checked.page + " 页")
                        Body(checked.quote)
                        Body(checked.question)
                        Caption(
                            "保存为普通文字疑问。开启学习库同步后，同一账号已授权的设备都能接收。离线时先保存在本机。原图、文件名、音视频和其他输入不随此条保存。",
                        )
                        Toggle("我核对过选区，有权把这些文字加入普通学习库", consent) {
                            if (busy.isEmpty()) consent = it
                        }
                        Link("返回改字") {
                            if (busy.isEmpty()) {
                                review = null
                                consent = false
                                warning = ""
                            }
                        }
                    }
                    if (warning.isNotBlank()) Caption(warning)
                    if (busy.isNotBlank()) Caption(busy)
                }
            }
        },
        confirmButton = {
            if (checked == null) Action("预览接力范围", enabled = busy.isEmpty()) { verify() }
            else Action("确认保存接力", enabled = consent && busy.isEmpty()) { save() }
        },
        dismissButton = { Link("取消接力") { if (busy.isEmpty()) close() } },
    )
}

@Composable
private fun CompareRelay(vm: StudyModel, e: Entry, note: String, write: (String) -> Unit) {
    val sync = vm.studio?.library ?: return
    val conflict = sync.status.conflicts.firstOrNull { it.id == "n/" + e.id } ?: return
    val other = remember(e, conflict) { PaperRelay.other(e, conflict) }
    if (other == null) {
        Caption("这条记录有其他改动。请在学习库同步中核对版本。")
        return
    }
    Label("另一台设备也写了笔记")
    Body(other)
    val target = PaperRelay.append(note, other)
    if (target.length > 8000) Caption("两份笔记合计超过 8000 字，请先手动整理。")
    else if (target != note) LightAction("把两端不同段落放入草稿") { write(target) }
    else if (note != e.note) Caption("请检查两端的段落，先保存笔记。")
    else {
        Caption("采用后只保留这一个版本。确认两端段落都已保留，且没有互相矛盾的地方。")
        LightAction("确认采用已合并的本机笔记", enabled = !sync.status.busy) {
            if (
                sync === vm.studio?.library &&
                    conflict in sync.status.conflicts &&
                    vm.store.shelf.value.entry(e.id) == e
            )
                sync.decide(conflict, LibraryChoice.HERE)
        }
    }
}

@Composable
fun RelayDesk(vm: StudyModel, s: Shelf, e: Entry, note: String, write: (String) -> Unit) {
    val dirty = note != e.note
    var word by remember { mutableStateOf(e.source) }
    var hits by remember { mutableStateOf<List<RelayHit>?>(null) }
    var choice by remember { mutableStateOf<RelayHit?>(null) }
    var edit by remember { mutableStateOf(false) }
    var quote by remember { mutableStateOf(e.source) }
    var page by remember { mutableStateOf(PaperRelay.page(e).toString()) }
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val selected = choice?.takeIf { PaperRelay.current(s, e, it) }
    fun look(byPage: Boolean = false) {
        if (searching) return
        searching = true
        choice = null
        val phrase = word
        hits = null
        scope.launch {
            try {
                hits =
                    withContext(Dispatchers.Default) {
                        PaperRelay.search(s, e, vm.handbook.subjects, phrase, byPage)
                    }
            } finally {
                searching = false
            }
        }
    }
    fun open(h: RelayHit) {
        if (dirty || !PaperRelay.current(vm.store.shelf.value, e, h)) return
        if (!h.book) vm.go(Place.READING, h.id)
        else {
            val at = vm.route.nonce
            vm.job {
                volume(h.id) { b ->
                    check(
                        !b.lock &&
                            b.updated == h.edited &&
                            PaperRelay.current(vm.store.shelf.value, e, h),
                    )
                    b.go(LineSpot(h.version, h.line))
                }
                if (vm.route.nonce == at && this === vm.store) vm.go(Place.VOLUME, h.id)
            }
        }
    }
    Label(e.anchor.fileLabel)
    Body(e.source)
    Caption("在同一账号已开启同步的设备上，搜索“纸面接力”可继续写这条笔记。")
    CompareRelay(vm, e, note, write)
    if (!dirty && PaperRelay.canRevise(s, e)) {
        Link("校对接力原句") {
            quote = e.source
            page = PaperRelay.page(e).toString()
            edit = true
        }
        if (edit)
            AlertDialog(
                onDismissRequest = { edit = false },
                title = { Head("校对接力原句", 20) },
                text = {
                    Column(
                        Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Field(quote, { quote = it }, "修正圈内原句", lines = 3, max = 280)
                        Field(page, { page = it }, "修正纸面页码", max = 5)
                        Caption("修改同一条普通疑问。已开启学习库同步的设备也会收到这次更正。")
                    }
                },
                confirmButton = {
                    Action(
                        "保存原句校对",
                        enabled = runCatching { PaperRelay.revise(s, e, quote, page) }.isSuccess,
                    ) {
                        val revised = quote
                        val number = page
                        vm.edit(e) { old ->
                            check(old == e)
                            PaperRelay.revise(vm.store.shelf.value, old, revised, number)
                        }
                        edit = false
                    }
                },
                dismissButton = { Link("取消") { edit = false } },
            )
    }
    if (hits == null && !searching) LightAction("对照本机课件") { look() }
    if (searching) Caption("正在查找…")
    hits?.let { found ->
        Caption("仅查本机允许使用的课件和内置讲义，跳过锁定课件和未交卷章节。请自己核对候选。")
        Field(word, { word = it }, "课件定位词", "选原句中有辨识度的几个字", 2, max = 280)
        LightAction("按文字查找", enabled = word.isNotBlank()) { look() }
        LightAction("按纸面页码查找") { look(true) }
        val current = found.filter { PaperRelay.current(s, e, it) }
        if (current.isEmpty()) Caption("未找到可用段落。可缩短定位词，或先在书架检查课件、页码与权限。")
        current.forEach { h -> Link("候选 · " + h.title + " · " + h.location) { choice = h } }
        selected?.let { h ->
            Label("请对照两处文字")
            Body(e.source)
            Body(h.excerpt)
            Caption(h.stamp + " 只写入这句位置说明，不抄录课件正文。")
            LightAction(if (h.book) "打开课件原页" else "打开讲义原章", enabled = !dirty) { open(h) }
            if (dirty) Caption("先保存笔记再离开。")
            val next = PaperRelay.append(note, h.stamp)
            LightAction("核对后加入笔记草稿", enabled = next.length <= 8000) {
                if (PaperRelay.current(vm.store.shelf.value, e, h)) write(next)
            }
            if (next.length > 8000) Caption("笔记超过 8000 字，请先缩短。")
        }
        Link("收起课件对照") {
            choice = null
            hits = null
        }
    }
}
