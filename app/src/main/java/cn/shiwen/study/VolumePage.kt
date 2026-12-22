package cn.shiwen.study

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import cn.shiwen.core.*
import kotlinx.coroutines.*

fun StudyModel.openLine(b: Volume, s: LineSpot, back: Boolean = false) = job {
    volume(b.id) { it.go(s) }
    if (back && route.place == Place.VOLUME && route.id == b.id && route.opt.isNotEmpty())
        this@openLine.back()
}

@Composable
fun VolumePage(vm: StudyModel, s: Shelf, r: Route) {
    val b = s.volumes.find { it.id == r.id }
    val title =
        when (r.opt) {
            "add" -> if (r.id.isEmpty()) "放入长文书架" else "加入新版"
            "toc" -> "目录与定位"
            "audit" -> "资料体检"
            "marks" -> "我的批注与术语"
            "map" -> "换版核对"
            "settings" -> "本书设置"
            else -> b?.title ?: "长文书架"
        }
    val article = r.place == Place.VOLUME && r.opt.isEmpty() && b != null
    key(r.nonce, if (article) b?.current else null) {
        FlowPage(
            vm,
            title,
            actions = { if (article) Link("本书设置") { vm.go(Place.VOLUME, r.id, "settings") } },
        ) {
            when {
                r.opt == "add" && (b != null || r.id.isBlank()) -> AddVolume(vm, s, b)
                r.place == Place.VOLUMES -> LibraryVolumes(vm, s)
                b == null -> Notice("这本书已移除。")
                r.opt == "toc" -> Contents(vm, b)
                r.opt == "audit" -> InspectEdition(vm, b)
                r.opt == "marks" -> BookNotes(vm, b)
                r.opt == "map" -> Rebind(vm, b)
                r.opt == "settings" -> VolumeSettings(vm, b)
                else -> StudyLine(vm, b, vm.tutorProfile(s.profile))
            }
        }
    }
}

@Composable
private fun LibraryVolumes(vm: StudyModel, s: Shelf) {
    var query by rememberSaveable { mutableStateOf("") }
    val list =
        remember(s.volumes, query) {
            s.volumes.filter { b ->
                query.isBlank() ||
                    b.title.contains(query, true) ||
                    b.course.contains(query, true) ||
                    (!b.lock &&
                        (b.marks.any {
                            it.note.contains(query, true) || it.ask.contains(query, true)
                        } ||
                            b.editions.any { e ->
                                e.meta.author.contains(query, true) ||
                                    e.lines.any { it.t.contains(query, true) }
                            }))
            }
        }
    Action("放入长文", icon = Icons.Outlined.Add, enabled = s.volumes.size < 80) {
        vm.go(Place.VOLUMES, opt = "add")
    }
    if (s.volumes.isEmpty())
        Panel(bg = Night) {
            Chip("第一本书", Lime, Night)
            Head("上次卡住的那句，\n下次从这里接着读。", 21, color = PaperWhite)
            Body("带上自己的讲义或论文。换版前保留原文，核对后再迁移批注。", 15, PaperWhite)
            Link("没有文件，先看公共讲义", color = Lime) { vm.go(Place.RESOURCES) }
        }
    else {
        Field(query, { query = it }, "搜索书名、正文和批注", max = 120)
        Body("关闭外发的书只匹配书名与课程。进入书内可查全文。", 14, Sub)
        if (list.isEmpty()) Body("没有匹配的书。")
        list.forEachIndexed { i, v ->
            Panel(
                bg = listOf(Night, Ocean, Purple, Ochre)[i % 4],
                onClick = { vm.go(Place.VOLUME, v.id) },
            ) {
                Body(v.editions.size.toString() + " 版 · " + v.marks.size + " 处批注", 14, PaperWhite)
                Head(v.title, 20, color = PaperWhite)
                Body(if (v.lock) "本书已关闭外发" else v.at().t.take(100), 15, PaperWhite)
                Body(
                    if (v.lock)
                        v.editions[v.current.v].meta.label + " · 第 " + (v.current.i + 1) + " 句"
                    else v.spot(),
                    14,
                    PaperWhite,
                )
            }
        }
    }
}

@Composable
private fun StudyLine(vm: StudyModel, b: Volume, profile: Profile) {
    val from = b.current
    val i = from.i
    val e = b.editions[from.v]
    var size by rememberSaveable { mutableIntStateOf(19) }
    val source = b.at().t
    val stored = b.original()
    var m by remember { mutableStateOf(stored ?: MarginNote(from)) }
    var dirty by remember { mutableStateOf(false) }
    var lookup by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var action by remember { mutableStateOf(false) }
    fun edit(x: MarginNote) {
        m = x
        dirty = true
    }
    fun store(v: Volume, x: MarginNote): Volume {
        val prior = v.original(from)
        return v.write(
            x.copy(
                id = prior?.id ?: x.id,
                terms = prior?.terms.orEmpty(),
                to = prior?.to.orEmpty(),
            ),
        )
    }
    fun save(then: () -> Unit = {}) {
        if (action) return
        if (!dirty) {
            then()
            return
        }
        val snapshot = m
        action = true
        vm.job {
            try {
                volume(b.id) { v ->
                    require(v.current == from)
                    store(v, snapshot)
                }
                if (m == snapshot) {
                    dirty = false
                    then()
                }
            } finally {
                action = false
            }
        }
    }
    fun nav(option: String) = save { vm.go(Place.VOLUME, b.id, option) }
    fun jump(i: Int) = save { vm.openLine(b, from.copy(i = i)) }
    fun prior(k: String) = save { vm.job { volume(b.id) { it.descend(vm.lexicon, k) } } }
    LaunchedEffect(m, dirty, action) {
        if (dirty && !action) {
            delay(600)
            save()
        }
    }
    DisposableEffect(from) {
        onDispose {
            if (dirty) {
                val x = m
                vm.job { volume(b.id) { v -> store(v, x) } }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Link("目录与定位") { nav("toc") }
        Link("我的批注 · " + b.marks.size) { nav("marks") }
    }
    Panel(bg = Color(0xfffffdf3)) {
        Body(b.spot(), 14, Pine)
        ReadCurrentSection(vm,b)
        LinearProgressIndicator(
            progress = { (i + 1).toFloat() / e.lines.size },
            modifier = Modifier.fillMaxWidth(),
            color = Pine,
            trackColor = Mist,
        )
        if (!b.focus && i > 0) Body(e.lines[i - 1].t.takeLast(110), 15, Sub)
        SelectionContainer {
            Text(
                source,
                fontSize = size.sp,
                lineHeight = (size * 1.84).sp,
                fontWeight = FontWeight.Medium,
                color = Ink,
            )
        }
        if (!b.focus && i + 1 < e.lines.size) Body(e.lines[i + 1].t.take(110), 15, Sub)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightAction("上一句", Modifier.weight(1f), enabled = i > 0 && !action) { jump(i - 1) }
            LightAction("下一句", Modifier.weight(1f), enabled = i < e.lines.lastIndex && !action) {
                jump(i + 1)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Link(if (b.focus) "查看上下文" else "行聚焦") {
                vm.job { volume(b.id) { it.copy(focus = !it.focus) } }
            }
            Link("字号 $size") { size = if (size < 25) size + 3 else 16 }
        }
    }
    val terms = vm.lexicon.related(source)
    terms.take(6).forEach { t ->
        LightAction(t.name + " · " + t.en, enabled = !action) { prior(t.id) }
    }
    Link(if (lookup) "收起概念卡" else "找前置概念 · " + vm.lexicon.all.size) { lookup = !lookup }
    if (lookup) {
        Field(q, { q = it }, "按中文、英文或学科查词", max = 80)
        vm.lexicon.all
            .filter { (it.name + it.en + it.subject).contains(q.trim(), true) }
            .forEach { t -> Link(t.name + " · " + t.en + " · " + t.subject) { prior(t.id) } }
    }
    Field(m.ask, { edit(m.copy(ask = it)) }, "我的疑问", max = 480)
    Field(m.note, { edit(m.copy(note = it)) }, "句旁批注", lines = 3, max = 1800)
    Field(
        m.translation,
        { edit(m.copy(translation = it, provider = if (it.isNotBlank()) "本人校对" else "")) },
        "对照译文",
        lines = 2,
        max = 1600,
    )
    if (m.translation.isNotBlank()) Body("译文记录 · " + m.provider, 14, Sub)
    Action("保存本句", enabled = !action) { save { vm.notice("已保存本句") } }
    if (dirty) Body("正在保存…", 14, Sub) else if (stored != null) Body("本句已保存", 14, Pine)
    if (b.lock) Body("本书默认关闭外发。可在本书设置中核对权限。", 14, Sub)
    SaySelection(!b.lock, source)
    LightAction("翻译这句", enabled = !b.lock && !action) { save { show = true } }
    b.associated().forEach { n ->
        Panel(bg = Bud) {
            Body("关联的旧批注 · " + b.spot(n.source), 14, Sub)
            Body(n.note.ifBlank { n.ask.ifBlank { "有术语或译文" } })
            Link("回旧版原句") { save { vm.openLine(b, n.source) } }
        }
    }
    Section("版本与检查")
    LightAction("资料体检") { nav("audit") }
    LightAction("加入新版", enabled = b.editions.size < 6) { nav("add") }
    if (b.editions.size > 1) LightAction("换版核对") { nav("map") }
    if (show && !b.lock)
        TranslateLine(vm, b, profile, { show = false }) { translation, provider ->
            edit(m.copy(translation = translation, provider = provider))
            show = false
        }
    if (b.trail.isNotEmpty()) Concept(vm, b)
}

@Composable
private fun Concept(vm: StudyModel, b: Volume) {
    val lex = vm.lexicon
    val t = lex[b.trail.last()]
    val saved = b.original()?.terms?.contains(t.id) == true
    fun back(all: Boolean = false) = vm.job {
        volume(b.id) { v -> v.copy(trail = if (all) emptyList() else v.trail.dropLast(1)) }
    }
    Dialog(onDismissRequest = { back() }) {
        key(t.id) {
            var reveal by remember { mutableStateOf(false) }
            Panel(Modifier.verticalScroll(rememberScrollState())) {
                Body("原句 / " + b.trail.joinToString(" / ") { lex[it].name }, 14, Pine)
                Head(t.name, 22)
                Body(t.subject + " · " + t.en + " · 本机概念卡", 14, Sub)
                Body(t.explain)
                Panel(bg = Celery) { Body(t.example) }
                Link("试一题 · " + t.question) { reveal = !reveal }
                if (reveal) Body(t.answer)
                t.prior.forEach { next ->
                    LightAction("先弄懂" + lex[next].name) {
                        vm.job { volume(b.id) { it.descend(lex, next) } }
                    }
                }
                Link(if (saved) "从本句术语移除" else "收进本句术语表") {
                    vm.job {
                        volume(b.id) { v ->
                            val m = v.original() ?: MarginNote(v.current)
                            v.write(
                                m.copy(
                                    terms = if (t.id in m.terms) m.terms - t.id else m.terms + t.id,
                                ),
                            )
                        }
                    }
                }
                if (b.trail.size > 1) Action("返回" + lex[b.trail[b.trail.size - 2]].name) { back() }
                LightAction("回到这句原文") { back(true) }
            }
        }
    }
}

@Composable
private fun TranslateLine(
    vm: StudyModel,
    b: Volume,
    p: Profile,
    exit: () -> Unit,
    fill: (String, String) -> Unit,
) {
    val text = b.at().t
    val question = "将 S1 译成简体中文，保留否定、数值、单位和符号。只写译文。"
    var answer by remember { mutableStateOf<Reply?>(null) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val allow = runCatching {
        p.enabled && p.token.isNotBlank() && Tutor.endpoint(p.gateway).isNotBlank()
    }
        .getOrDefault(false)
    Dialog(onDismissRequest = exit) {
        Panel(Modifier.verticalScroll(rememberScrollState())) {
            Head("只翻译这句")
            Body(text)
            if (!allow) Body("需要先设置个人网关。也可查本机概念卡或手动填译文。")
            else {
                Body("发往 " + p.gateway + "，由网关选择模型。仅发送原句、编号 S1、翻译模式和以下要求。", 14, Sub)
                Body(question)
                if (answer == null && !busy) {
                    Caption(p.modelTarget.ifBlank { "模型未核对" } + " · 可能产生外部模型费用。")
                    ModelAllowance(p)
                }
                if (answer == null)
                    Action("同意发送这句", enabled = !busy) {
                        busy = true
                        msg = ""
                        scope.launch {
                            val at = now()
                            fun current() =
                                vm.store.shelf.value.let { s ->
                                    vm.tutorProfile(s.profile) == p &&
                                        s.volumes.any {
                                            it.id == b.id &&
                                                !it.lock &&
                                                it.current == b.current &&
                                                it.at().t == text
                                        }
                                }
                            var good = false
                            try {
                                require(current())
                                val r = TranslationLog(at, b.current, p.gateway, "待返回")
                                vm.store.volume(b.id) { v ->
                                    require(!v.lock && v.current == b.current)
                                    v.copy(receipts = (listOf(r) + v.receipts).take(2000))
                                }
                                ensureActive()
                                require(current())
                                val reply =
                                    Gateway.ask(
                                        p,
                                        Request(question, "translate", listOf(Passage("S1", text))),
                                    )
                                require(current() && reply.citations == listOf("S1"))
                                answer = reply
                                good = true
                            } catch (t: CancellationException) {
                                throw t
                            } catch (t: Exception) {
                                msg = (t as? GatewayError)?.messageForUser ?: "未取得带有对应引用的译文。"
                            } finally {
                                busy = false
                                vm.job {
                                    volume(b.id) { v ->
                                        v.copy(
                                            receipts =
                                                v.receipts.map {
                                                    if (it.at == at)
                                                        it.copy(
                                                            status = if (good) "已返回" else "未取得译文",
                                                        )
                                                    else it
                                                },
                                        )
                                    }
                                }
                            }
                        }
                    }
                answer?.let { a ->
                    Body(a.answer)
                    Body(a.provider + " · 请核对术语与公式。", 14, Sub)
                    Action("填入对照栏") { fill(a.answer, a.provider) }
                }
                if (msg.isNotBlank()) Body(msg, 14, Red)
            }
            Link("关闭") { exit() }
        }
    }
}
