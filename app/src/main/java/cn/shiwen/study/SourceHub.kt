package cn.shiwen.study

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.*

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalLink(vm: StudyModel, d: ResourceIndex, registered: () -> Unit, close: () -> Unit) {
    var form by remember { mutableStateOf(SchoolLink()) }
    var choose by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(18.dp), color = PaperWhite) {
            Column(
                Modifier.heightIn(max = 600.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Head("登记校内入口", 20)
                Caption("只存网址和说明，不自动访问。不要填带学号、口令、邀请码的地址。仅当前设备保留，不随备份导出。")
                Field(form.title, { form = form.copy(title = it) }, "资源名", max = 100)
                Field(form.scope, { form = form.copy(scope = it) }, "院校、班级或适用范围", max = 100)
                Field(
                    form.url,
                    { form = form.copy(url = it.trim()) },
                    "官方入口",
                    "https://library.example.edu/catalog",
                    max = 380,
                )
                if (form.url.isNotBlank() && !ResourceIndex.safeAddress(form.url))
                    Caption("请用 HTTPS 英文域名和普通路径，去掉参数、锚点或登录信息。")
                Label("访问条件")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ResourceIndex.conditions.forEach { price ->
                        Choose(price, form.price == price) { form = form.copy(price = price) }
                    }
                }
                Label("主要语言")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("中文", "英文", "其他").forEach { lang ->
                        Choose(lang, form.language == lang) { form = form.copy(language = lang) }
                    }
                }
                Link(
                    "相关学科 · " + (vm.handbook.subjects.find { it.id == form.book }?.name ?: "不指定"),
                ) {
                    choose = !choose
                }
                if (choose) {
                    Link("不指定学科") {
                        form = form.copy(book = "")
                        choose = false
                    }
                    vm.handbook.subjects.forEach { b ->
                        Link(b.name) {
                            form = form.copy(book = b.id)
                            choose = false
                        }
                    }
                }
                val unique = form.valid && runCatching { d.add(form) }.isSuccess
                if (form.valid && !unique) Caption("该地址已记录或达到本机上限。")
                Action("仅保存入口", enabled = unique) {
                    val copy = form
                    vm.job {
                        settings { it.copy(resourceIndex = it.resourceIndex.add(copy)) }
                        vm.notice("已登记本机入口，尚未验证内容。")
                        registered()
                        close()
                    }
                }
                Link("取消登记") { close() }
            }
        }
    }
}

@Composable
private fun ReadingChoice(vm: StudyModel, s: Shelf, row: ResourceRow, close: () -> Unit) {
    var route by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val selected = s.growth.routes.find { it.id == route }
    val used = selected?.steps?.any { it.unit == row.id } == true
    val full = !used && selected != null && selected.steps.size >= 40
    val held = s.holdsChapter(row.id)
    val unavailable = route.isNotBlank() && selected == null
    AlertDialog(
        onDismissRequest = close,
        title = { Head("核对资料与去向", 19) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Label(row.scope + " · " + row.title)
                Body(
                    row.price +
                        " · " +
                        row.lang +
                        " · " +
                        row.access +
                        " · 约 " +
                        row.minutes +
                        " 分钟",
                )
                Caption(row.accessScope(held))
                Label("目标路线")
                Choose("新建今日短读路线", route == "") { route = "" }
                s.growth.routes.forEachIndexed { i, t ->
                    Choose((i + 1).toString() + ". " + t.goal + " · " + t.term, route == t.id) {
                        route = t.id
                    }
                }
                if (selected != null)
                    Caption(
                        when {
                            used -> "路线已有本章，已保留原进度。"
                            full -> "这条路线已有 40 步，请换一条路线。"
                            else -> "只追加本章，日期留待安排。原有步骤、日期和证明均保留。"
                        },
                    )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy && !full && !held && !unavailable,
                onClick = {
                    if (used) {
                        close()
                        vm.go(Place.PATHS, route)
                    } else {
                        busy = true
                        val destination = route
                        vm.job {
                            try {
                                val next = row.addReading(selected)
                                journal { existing ->
                                    val current = existing.routes.find { it.id == destination }
                                    require(
                                        destination.isBlank() ||
                                            current != null && current.updated == selected?.updated,
                                    )
                                    require(!vm.store.shelf.value.holdsChapter(row.id))
                                    existing.put(
                                        if (current == null) next else row.addReading(current),
                                    )
                                }
                                vm.notice(if (selected == null) "已建短读路线" else "已追加到路线末尾，请按需要安排日期。")
                                close()
                                vm.go(Place.PATHS, next.id)
                            } finally {
                                busy = false
                            }
                        }
                    }
                },
            ) {
                Text(if (used) "查看已有步骤" else "核对后加入路线")
            }
        },
        dismissButton = { TextButton(onClick = close) { Text("取消") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SourceHub(vm: StudyModel, s: Shelf) {
    val d = s.profile.resourceIndex
    var q by remember { mutableStateOf("") }
    var f by remember { mutableStateOf(ResourceFilter()) }
    var limit by remember { mutableIntStateOf(14) }
    var form by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<ResourceRow?>(null) }
    var deleting by remember { mutableStateOf("") }
    var setting by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val handler = LocalUriHandler.current
    var chosen by remember { mutableStateOf<ResourceRow?>(null) }
    val held =
        remember(s.booklets) {
            s.booklets
                .filterNot { it.done }
                .flatMap { p -> p.rows.map { it.question.id.substringBefore('-') } }
                .toSet()
        }
    val intent = remember(q, f) { searchIntent(q, f) }
    val active = intent.effective
    val results = remember(q, f, d, s.items, held) { d.find(vm.handbook, s.items, q, f, held) }
    fun apply(next: ResourceFilter) {
        f = next
        limit = 14
    }
    fun filters(next: ResourceFilter) {
        if (intent.labels.isNotBlank()) q = intent.topic
        apply(next)
    }
    fun put(edit: (ResourceIndex) -> ResourceIndex) {
        vm.job { settings { it.copy(resourceIndex = edit(it.resourceIndex)) } }
    }
    FlowPage(vm, "跨库找资料", actions = { Link("校内入口") { form = true } }) {
        Field(
            q,
            {
                q = it
                limit = 14
            },
            "跨库关键词",
            "如 回归入门、节拍、访谈",
            max = 80,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            ResourceIndex.facets.forEach { v -> Choose(v, f.type == v) { apply(f.copy(type = v)) } }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choose("中文", active.chinese) { filters(active.copy(chinese = !active.chinese)) }
            Choose("带练习", active.exercise) { filters(active.copy(exercise = !active.exercise)) }
            Choose("可下载", active.save) { filters(active.copy(save = !active.save)) }
            Choose("十分钟内", active.quick) { filters(active.copy(quick = !active.quick)) }
            Choose("仅书签", active.pins) { filters(active.copy(pins = !active.pins)) }
        }
        if (intent.labels.isNotEmpty()) Caption("搜索词已限定 · " + intent.labels + "。调整勾选会保留主题。")
        if (active.save && held.isNotEmpty()) Caption("可下载结果已排除尚未交卷的章节。")
        Caption("搜本机目录。时长按每分钟 180 字加 1 分钟估算，不含答题。外链只存入口。输入关键词或选择“个人”后才列个人资料。")
        Section("找到 " + results.size + " 条", "重置筛选") {
            q = ""
            apply(ResourceFilter())
        }
        if (results.isEmpty()) {
            Caption(
                if (f.type == "校内" && d.links.isEmpty()) "还没有登记校内入口。可保存本校课程主页。"
                else "当前目录没有符合全部条件的条目。试试取消时长或下载限制。",
            )
            Link("在原句、长文与字幕里找") { vm.go(Place.RECALL) }
        }
        results.take(limit).forEach { r ->
            val issue = d.flags.find { it.id == r.id }
            val pin = r.id in d.pins
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Caption(r.source + " · " + r.scope)
                        Head(r.title, 19)
                    }
                    if (r.personal.isBlank())
                        IconTouch(
                            if (pin) Icons.Outlined.Star else Icons.Outlined.StarOutline,
                            (if (pin) "取消书签 " else "加书签 ") + r.title,
                        ) {
                            put { it.pin(r.id) }
                        }
                }
                Body(
                    r.lang +
                        " · " +
                        r.price +
                        " · " +
                        r.access +
                        (if (r.minutes > 0) " · 约 " + r.minutes + " 分钟" else ""),
                    15,
                )
                Caption(r.accessScope(r.id in held))
                if (r.url.isNotBlank())
                    Caption(
                        java.net.URI(r.url).host +
                            " · " +
                            r.date +
                            (if (r.source == "外部") " 核对入口" else " 本人登记"),
                    )
                if (issue != null) Label("本人标记 · " + issue.label + " · " + issue.date, 15, Ochre)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    when {
                        r.unit.isNotEmpty() -> Link("读本章") { vm.go(Place.READING, r.unit) }
                        r.personal.isNotEmpty() -> Link("查看本人原件") { vm.item(r.personal) }
                        else -> Link("访问入口") { target = r }
                    }
                    if (r.unit.isNotEmpty() && r.id !in held) Link("加入路线") { chosen = r }
                    if (r.book.isNotBlank()) Link("规划该科路线") { vm.go(Place.NEW_PATH, r.book) }
                    if (r.unit == "rprob5") Link("去做双时段观察") { vm.go(Place.LABS) }
                }
                if (r.url.isNotBlank()) {
                    Link(if (setting == r.id) "收起访问情况" else "记录访问情况") {
                        focus.clearFocus()
                        setting = if (setting == r.id) "" else r.id
                    }
                    if (setting == r.id) {
                        Caption("仅在这台设备标记，不代表其他同学的权限。不会提交给学校。")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            ResourceIndex.warnings.forEach { v ->
                                Choose(v, issue?.label == v) { put { it.flag(r.id, v) } }
                            }
                        }
                        if (issue != null) Link("取消标记") { put { it.flag(r.id) } }
                        if (r.source == "校内") Link("移除入口") { deleting = r.id }
                    }
                }
                HorizontalDivider(color = Mist)
            }
        }
        if (results.size > limit) Link("再看 14 条") { limit += 14 }
    }
    chosen?.let { row -> ReadingChoice(vm, s, row) { chosen = null } }
    if (form)
        LocalLink(
            vm,
            d,
            {
                q = ""
                apply(ResourceFilter(type = "校内"))
            },
        ) {
            form = false
        }
    target?.let { r ->
        Confirm(
            "访问外部网站？",
            "将前往 " + java.net.URI(r.url).host + "，浏览器会向对方发起请求。请核对域名、登录要求和费用。",
            "继续访问",
            false,
            { target = null },
        ) {
            target = null
            runCatching { handler.openUri(r.url) }.onFailure { vm.notice("无法打开，请检查网络或默认浏览器。") }
        }
    }
    val linkToRemove = deleting
    if (linkToRemove.isNotBlank())
        Confirm("移除本机入口？", "移除书签与访问标记，不影响校内原件。", "确认移除入口", true, { deleting = "" }) {
            put { it.drop(linkToRemove) }
        }
}

@Composable
fun ChapterCopy(vm: StudyModel, s: Shelf, u: ReviewChapter) {
    val ctx = LocalContext.current
    val doc =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null)
                vm.job {
                    val ok = exportChapter(ctx, vm.store, u, uri)
                    vm.notice(if (ok) "本章已保存" else "请先交卷，未写出本章解析。")
                }
        }
    if (s.holdsChapter(u.id)) Caption("交卷后再下载本章解析")
    else Link("下载讲义与解析 TXT") { doc.launch("拾问-" + u.topic + ".txt") }
}

suspend fun exportChapter(ctx: Context, store: Store, u: ReviewChapter, uri: Uri) =
    withContext(Dispatchers.IO) {
        if (
            uri.scheme != "content" ||
                uri.authority == ctx.packageName + ".camera" ||
                store.shelf.value.holdsChapter(u.id)
        )
            return@withContext false
        checkNotNull(ctx.contentResolver.openOutputStream(uri, "wt")).use {
            it.write(u.plainText().toByteArray())
        }
        true
    }
