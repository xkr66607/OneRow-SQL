package cn.shiwen.study

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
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
import cn.shiwen.core.*
import kotlinx.coroutines.*

/** The picker can return content with unknown or misleading size. Stop at the boundary. */
suspend fun readUtf8(ctx: Context, uri: Uri, max: Int, bytes: Int = max * 3 + 3): String =
    withContext(Dispatchers.IO) {
        require(uri.scheme == "content")
        checkNotNull(ctx.contentResolver.openInputStream(uri)).buffered().use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val part = ByteArray(8192)
            while (true) {
                ensureActive()
                val n = stream.read(part)
                if (n < 0) break
                require(n > 0 && out.size() + n <= bytes)
                out.write(part, 0, n)
            }
            val value =
                out.toByteArray()
                    .decodeToString(throwOnInvalidSequence = true)
                    .removePrefix("\uFEFF")
                    .replace("\r\n", "\n")
                    .replace('\r', '\n')
            require(value.length <= max && value.isNotBlank() && '\u0000' !in value)
            value
        }
    }

private data class NewTrack(
    val cues: List<CaptionLine>,
    val start: Long,
    val cause: String,
    val dropped: Int,
    val from: SectionTime? = null,
    val before: List<CaptionLine> = emptyList(),
    val review: CaptionReview? = null,
)

@Composable
private fun FollowVoice(
    vm: StudyModel,
    f: Footage,
    d: VideoDeck,
    index: Int,
    c: CaptionLine,
    enabled: Boolean,
) {
    var busy by remember { mutableStateOf(false) }
    var renew by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    fun open() {
        if (!enabled || busy || !c.checked) return
        busy = true
        val from = vm.route.nonce
        d.play(c.range, run = false)
        vm.job {
            try {
                val p =
                    shelf.value.projects.firstOrNull { it.id == c.shadow?.project }
                        ?: Project(
                            ActivityKind.SKILL,
                            goal = "练清这一句的停顿",
                            topic = "精听跟读",
                            draft = RoundNote(condition = "原速 · 同一句"),
                        )
                require(!p.archived && p.kind == ActivityKind.SKILL)
                bindVoice(f.id, index, c, p)
                if (vm.route.nonce == from) vm.go(Place.PROJECT, p.id)
            } finally {
                busy = false
            }
        }
    }
    if (c.outdated) Caption("原句或时间已变，跟读待更新。先回听核对。")
    Link(if (c.shadow == null) "录两版跟读" else if (c.outdated) "核对后继续跟读" else "继续两版跟读") {
        focus.clearFocus(force = true)
        if (c.outdated) renew = true else open()
    }
    if (renew)
        AlertDialog(
            onDismissRequest = { renew = false },
            title = { Label("关联校对后的原句？") },
            text = { Body("原句或时间已更改。确认已回听后再继续，旧录音原样保留，需按新条件重录。") },
            confirmButton = {
                Link("已回听，继续") {
                    renew = false
                    open()
                }
            },
            dismissButton = { Link("先不关联") { renew = false } },
        )
}

@Composable
fun SubtitleTools(
    vm: StudyModel,
    f: Footage,
    d: VideoDeck,
    rows: List<Pair<Int, CaptionLine>>,
    mark: () -> Unit,
    export: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    var track by remember { mutableStateOf<NewTrack?>(null) }
    val focus = LocalFocusManager.current
    var job by remember { mutableStateOf<Job?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var edit by remember { mutableIntStateOf(-1) }
    var text by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    fun load(title: String, block: suspend () -> NewTrack) {
        if (busy != "" || track != null) return
        d.pause()
        busy = title
        error = ""
        job = scope.launch {
            try {
                val proposed = block()
                track =
                    withContext(Dispatchers.Default) {
                        val keep =
                            proposed.from
                                ?.let { range ->
                                    rows.map { it.second }.filterNot { it.range.overlaps(range) }
                                }
                                .orEmpty()
                        val preview =
                            f.reviewCaptions((keep + proposed.cues).sortedBy { it.range.start })
                        proposed.copy(before = f.cues, review = preview)
                    }
            } catch (t: CancellationException) {
                throw t
            } catch (_: Exception) {
                error =
                    if (title == "解析字幕") "请选 UTF-8 的 SRT 或 VTT 字幕，最多 4500 句、200 万字。原字幕未动。"
                    else "没有识别出清晰的中文。请确认声音、音轨格式或调整区间，仍可导入字幕。"
            } finally {
                busy = ""
            }
        }
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                load("解析字幕") {
                    val body = readUtf8(ctx, uri, 2_000_000)
                    val parsed =
                        withContext(Dispatchers.Default) { Footage.parse(body, f.duration) }
                    NewTrack(parsed.first, f.shift, "文件", parsed.second)
                }
        }
    val enabled = busy == "" && track == null
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LightAction("导入字幕", Modifier.weight(1f), enabled = enabled) { pick.launch(arrayOf("*/*")) }
        Action(
            "本机转写",
            Modifier.weight(1f),
            enabled = d.ready && enabled && d.interval.length <= 600000,
        ) {
            val uri = d.uri ?: return@Action
            val range = d.interval
            load("准备转写…") {
                val raw = LocalVideo.captions(ctx, uri, range) { busy = "转写 $it%" }
                NewTrack(raw, f.shift, "转写", 0, range)
            }
        }
    }
    Caption("先选起止点，一次可转写 10 分钟中文。请回听核对，离开此页会停止本次转写。")
    if (busy != "") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label(busy, modifier = Modifier.weight(1f))
            Link("停止处理") { job?.cancel() }
        }
    }
    if (error != "") Notice(error, tone = Sand)
    track?.let { t ->
        val range = t.from
        val reviewed = checkNotNull(t.review)
        val count = t.before.size - (reviewed.cues.size - t.cues.size)
        Confirm(
            t.cause + " · " + t.cues.size + " 句",
            "预览　" +
                t.cues.take(2).joinToString(" / ") { it.text.take(58) } +
                (if (t.dropped > 0) "\n跳过 " + t.dropped + " 段无效内容。" else "") +
                "\n" +
                (if (range == null) "更新全部字幕" else "更新 " + range.range + "，保留其他有效时段") +
                "。将替换 " +
                count +
                " 句旧字幕，重新对齐偏移。已存题目、笔记和清单不变。" +
                reviewed.note,
            "使用新字幕",
            count > 0,
            { track = null },
        ) {
            track = null
            if (t.before != f.cues || t.start != f.shift) error = "当前字幕或偏移已变化，请重新导入或转写。"
            else if (reviewed.cues.size > 4500) error = "合计超过 4500 句，请缩短转写区间。"
            else
                vm.job {
                    movie(f.id) { v ->
                        require(v.shift == t.start && v.cues == t.before)
                        v.copy(cues = reviewed.cues, shift = 0)
                    }
                    edit = -1
                    page = 0
                    search = ""
                    vm.notice("字幕已存入本机，请回听校对。")
                }
        }
    }
    if (f.cues.isEmpty()) {
        LightAction("先记下这段疑问") {
            d.pause()
            d.save(vm)
            mark()
        }
        return
    }
    Section("字幕 · " + rows.size, "导出 VTT", export)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Link("提早 0.5 秒") {
            if (enabled) vm.job { movie(f.id) { it.copy(shift = maxOf(-120000, it.shift - 500)) } }
        }
        Link("偏移 " + (f.shift / 1000.0) + " 秒 · 复位", Modifier.weight(1f)) {
            if (enabled) vm.job { movie(f.id) { it.copy(shift = 0) } }
        }
        Link("推迟 0.5 秒") {
            if (enabled) vm.job { movie(f.id) { it.copy(shift = minOf(120000, it.shift + 500)) } }
        }
    }
    if (rows.size < f.cues.size)
        Caption("偏移后有 " + (f.cues.size - rows.size) + " 句在片外。复位可找回，导出只含片内时间。")
    Field(
        search,
        {
            search = it
            page = 0
        },
        "查字幕",
        max = 100,
    )
    val list =
        remember(rows, search) { rows.filter { it.second.body.contains(search.trim(), true) } }
    val at = page.coerceIn(0, maxOf(0, (list.size - 1) / 9))
    if (list.isEmpty()) Caption("没有这句，试试短一点的关键词。")
    else {
        if (search.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Caption("匹配 ${list.size} 句", Modifier.weight(1f))
                Link("定位第一句") {
                    focus.clearFocus(force = true)
                    page = 0
                    d.play(list.first().second.range, run = false)
                    d.save(vm)
                }
            }
        }
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Link("上一页") { page = maxOf(0, at - 1) }
            Caption((at + 1).toString() + " / " + ((list.size + 8) / 9))
            Link("下一页") { page = minOf((list.size - 1) / 9, at + 1) }
            Link("当前句") {
                search = ""
                page =
                    (rows.indexOfLast { it.second.range.start <= d.position }.coerceAtLeast(0)) / 9
            }
        }
        list.drop(at * 9).take(9).forEach { (i, c) ->
            key(i) {
                val now by remember(c) { derivedStateOf { c.range.matches(d.position) } }
                Column(
                    Modifier.fillMaxWidth()
                        .background(if (now) Celery else Color.Transparent)
                        .padding(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Link(c.range.range, Modifier.weight(1f)) {
                            d.play(c.range, run = false)
                            d.save(vm)
                        }
                        Link("回听这句") { d.play(c.range) }
                        Link("循环听") { d.play(c.range, true) }
                    }
                    Caption(c.source + if (c.checked) " · 已校对" else " · 待核对")
                    if (edit == i) {
                        Field(text, { text = it }, "校对字幕", lines = 2, max = 1200)
                        Field(translation, { translation = it }, "对照译文", lines = 2, max = 1200)
                        Caption("请对照原声核对两栏。译文可选，保存后可录两版跟读，练习不会复制视频或字幕。")
                        Row {
                            Link("取消修改") {
                                focus.clearFocus(force = true)
                                edit = -1
                            }
                            Link("保存校对") {
                                if (text.isBlank()) vm.notice("请留下一句文字。")
                                else if (enabled) {
                                    focus.clearFocus(force = true)
                                    val current = text.trim()
                                    val second = translation.trim()
                                    vm.job {
                                        movie(f.id) { v ->
                                            require(v.cues[i] == f.cues[i])
                                            v.copy(
                                                cues =
                                                    v.cues.toMutableList().apply {
                                                        set(
                                                            i,
                                                            get(i).correct(current, second),
                                                        )
                                                    },
                                            )
                                        }
                                        edit = -1
                                    }
                                }
                            }
                        }
                    } else {
                        Body(
                            c.body,
                            17,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .clickable {
                                        d.play(c.range, run = false)
                                        d.save(vm)
                                    }
                                    .padding(vertical = 8.dp),
                        )
                        Row {
                            Link("校对") {
                                edit = i
                                text = c.text
                                translation = c.translation
                            }
                            Link("在此标疑") {
                                d.play(c.range, run = false)
                                d.save(vm)
                                mark()
                            }
                        }
                        if (!c.checked && c.outdated) Caption("跟读原句有变化，先回听，再校对字幕。")
                        if (c.checked) FollowVoice(vm, f, d, i, c, enabled)
                    }
                }
                HorizontalDivider(color = Mist)
            }
        }
    }
}

@Composable
fun PlanSections(vm: StudyModel, f: Footage, d: VideoDeck) {
    val scenes = remember(f.cues, f.shift) { f.chapters() }
    var kind by rememberSaveable { mutableStateOf("全部") }
    var budget by rememberSaveable { mutableStateOf("10") }
    var name by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var list by remember(scenes) { mutableStateOf<List<Int>>(emptyList()) }
    val actual = list.sorted().map { scenes[it] }
    val limit = budget.toIntOrNull()?.takeIf { it in 1..1440 }?.times(60000L)
    val length = actual.sumOf { it.span.length }
    var pending by remember { mutableStateOf(false) }
    val selected =
        remember(kind, scenes) { scenes.indices.filter { kind == "全部" || scenes[it].kind == kind } }
    Section("我有多久？")
    Field(budget, { budget = it }, "可用分钟", max = 4)
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        listOf("全部", "讲解", "例题", "推导", "时间").forEach { k ->
            Choose(k, kind == k) {
                kind = k
                page = 0
            }
        }
    }
    Action("只排能看完的完整段", enabled = limit != null && selected.isNotEmpty()) {
        list = Footage.select(scenes, kind, limit ?: 0)
        if (list.isEmpty()) vm.notice("这次放不下完整段。可以加长时间或自己精听一小段。")
    }
    Caption("按字幕的例题、推导等词和停顿分章，没有字幕时按时间拆。顺序选取，不截断例题。以原速计算。")
    if (actual.isNotEmpty()) {
        Label(
            "已选 " +
                actual.size +
                " 段　" +
                Footage.time(length) +
                if (limit != null && length > limit) "　超出预算" else "",
        )
        Field(name, { name = it }, "给清单起名", max = 56)
        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Action("连播所选", Modifier.weight(1f), enabled = d.ready) {
                d.playlist(actual.map { it.span })
            }
            LightAction(
                "存下清单",
                Modifier.weight(1f),
                enabled = !pending && f.lists.size < 50 && actual.size <= 300,
            ) {
                pending = true
                val save =
                    WatchList(name.trim().ifEmpty { kind + " · " + Footage.time(length) }, actual)
                vm.job {
                    try {
                        movie(f.id) { it.copy(lists = listOf(save) + it.lists) }
                        name = ""
                        list = emptyList()
                        vm.notice("清单已存入本机")
                    } finally {
                        pending = false
                    }
                }
            }
        }
        if (actual.size > 300) Caption("每张清单最多 300 段。")
    }
    f.lists.forEach { item ->
        LineItem(
            item.name,
            Icons.Outlined.PlayArrow,
            item.rows.size.toString() +
                " 段 · " +
                Footage.time(item.rows.sumOf { it.span.length }) +
                " · 按保存时的位置播放",
        ) {
            d.playlist(item.rows.map { it.span })
        }
    }
    Section("章节 · " + selected.size)
    if (selected.isEmpty()) Caption("没有匹配的章节，可以在精听里校对字幕。")
    if (selected.size > 18) {
        Row {
            Link("前 18 段") { page = maxOf(0, page - 1) }
            Caption((page + 1).toString() + " / " + (selected.size + 17) / 18)
            Link("后 18 段") { page = minOf((selected.size - 1) / 18, page + 1) }
        }
    }
    selected.drop(page.coerceIn(0, maxOf(0, (selected.size - 1) / 18)) * 18).take(18).forEach { i ->
        val c = scenes[i]
        Toggle(c.name, i in list, c.kind + " · " + c.why) { list = if (it) list + i else list - i }
        Link("只看 " + c.span.range) { d.play(c.span) }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun ClipNotes(vm: StudyModel, f: Footage, d: VideoDeck, rows: List<Pair<Int, CaptionLine>>) {
    val focus = LocalFocusManager.current
    var draft by remember(f.id) { mutableStateOf(f.draft) }
    var busy by remember { mutableStateOf(false) }
    fun save(p: SegmentDraft) {
        draft = p
        vm.job { movie(f.id) { it.copy(draft = p) } }
    }
    val quote =
        remember(rows, d.interval) {
            rows
                .asSequence()
                .map { it.second }
                .filter { it.range.overlaps(d.interval) }
                .take(6)
                .joinToString(" ") { it.text }
                .take(1200)
        }
    Section("标记 " + d.interval.range)
    if (quote != "") Notice(quote.take(220))
    Field(draft.note, { save(draft.copy(note = it)) }, "哪里没懂，或想再练什么", lines = 2)
    Caption("只记疑问也可以。想考自己就补上题目和原词，播到结尾会停下等你。")
    Field(draft.question, { save(draft.copy(question = it)) }, "插题（可选）", lines = 2)
    Field(draft.answer, { save(draft.copy(answer = it)) }, "本人参考原词")
    Action("存下片段", enabled = draft.ready && !busy && f.notes.size < 500) {
        busy = true
        focus.clearFocus()
        d.pause()
        d.save(vm)
        val clip = Bookmark(d.interval, draft, quote)
        vm.job {
            try {
                movie(f.id) { it.copy(notes = listOf(clip) + it.notes, draft = SegmentDraft()) }
                draft = SegmentDraft()
                d.returnToNote = clip.id
                vm.notice("这段已保存")
            } finally {
                busy = false
            }
        }
    }
    var offset by remember { mutableIntStateOf(0) }
    val target = d.returnToNote
    LaunchedEffect(target, f.notes) {
        val index = f.notes.indexOfFirst { it.id == target }
        if (index >= 0) offset = index / 12 * 12
    }
    if (f.notes.isNotEmpty()) Section("我的标记 · " + f.notes.size)
    if (f.notes.size > 12)
        Row {
            Link("前 12 条") { offset = maxOf(0, offset - 12) }
            Link("后 12 条") { offset = minOf((f.notes.lastIndex / 12) * 12, offset + 12) }
        }
    f.notes.drop(offset).take(12).forEach { n ->
        val quiz = n.draft.question != ""
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Caption(n.span.range + if (quiz) " · 插题" else " · 笔记")
            if (n.draft.note != "") Body(n.draft.note, 17)
            if (
                n.caption.isNotEmpty() &&
                    rows
                        .asSequence()
                        .map { it.second }
                        .filter { it.range.overlaps(n.span) }
                        .take(6)
                        .joinToString(" ") { it.text }
                        .take(1200) != n.caption
            )
                Caption("原字幕或时间已变，旧摘录和插题待核对。回听后重新标记。")
            if (quiz) {
                Label(n.draft.question)
                n.tries.lastOrNull()?.let {
                    Caption("第 " + n.tries.size + " 次 · " + if (it.right) "和参考一致" else "与参考不同")
                }
            }
            val reveal = remember(n.id) { BringIntoViewRequester() }
            LaunchedEffect(target, n.id) {
                if (target == n.id) {
                    withFrameNanos {}
                    reveal.bringIntoView()
                    if (d.returnToNote == n.id) d.returnToNote = null
                }
            }
            FlowRow(Modifier.fillMaxWidth().bringIntoViewRequester(reveal)) {
                Link(if (quiz) "回放并自测" else "回看标记") {
                    d.visited -= n.id
                    d.play(n.span)
                }
                if (quiz)
                    Link("现在作答") {
                        d.pause()
                        d.item = n.id
                    }
                Link("存为疑问") {
                    if (!busy) {
                        busy = true
                        d.pause()
                        d.save(vm)
                        val entry =
                            Entry(
                                course = f.title.take(60),
                                question = n.draft.question.ifBlank { n.draft.note }.take(1200),
                                answer = n.draft.answer,
                                source = n.caption,
                                anchor = Anchor(fileLabel = f.title + " · " + n.span.range),
                                movie = MovieAnchor(f.id, f.digest, n.span),
                            )
                        vm.job {
                            try {
                                val old =
                                    shelf.value.real.find {
                                        it.movie == entry.movie &&
                                            it.question == entry.question &&
                                            it.answer == entry.answer &&
                                            it.source == entry.source &&
                                            !it.protected &&
                                            !it.hidden
                                    }
                                if (old == null) insert(entry)
                                vm.item(old?.id ?: entry.id)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider(color = Mist)
    }
}

@Composable
fun AnswerOverlay(vm: StudyModel, f: Footage, n: Bookmark, d: VideoDeck) {
    var input by rememberSaveable(n.id) { mutableStateOf("") }
    var shown by remember(n.id) { mutableStateOf<QuizCheck?>(null) }
    var busy by remember { mutableStateOf(false) }
    fun close() {
        d.item = null
        d.visited += n.id
        d.save(vm)
    }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Head("先自己想一下", 21) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Body(n.draft.question, 17)
                val last = shown
                if (last == null) {
                    Field(input, { input = it }, "我记得的原词", lines = 2)
                    if (n.tries.size >= 100) Caption("这题已保存 100 次尝试。")
                    Action("对照本人参考", enabled = !busy && input.isNotBlank() && n.tries.size < 100) {
                        busy = true
                        val guess = input
                        vm.job {
                            try {
                                var result: QuizCheck? = null
                                movie(f.id) {
                                    it.copy(
                                        notes =
                                            it.notes.map { row ->
                                                if (row.id == n.id)
                                                    row.mark(guess).also { v ->
                                                        result = v.tries.last()
                                                    }
                                                else row
                                            },
                                    )
                                }
                                shown = result
                            } finally {
                                busy = false
                            }
                        }
                    }
                } else {
                    Label(if (last.right) "符合参考原词" else "和参考原词不同")
                    Body("我写的　" + last.reply + "\n本人参考　" + n.draft.answer)
                    Caption("仅核对原词，不判断近义答案。")
                    Link("回听后再试") {
                        close()
                        d.visited -= n.id
                        d.play(n.span)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    close()
                    d.loop = false
                    d.pauseAtEnd = false
                    d.upcoming = emptyList()
                    d.go()
                },
                enabled = !busy,
            ) {
                Text("继续原课")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    close()
                    d.returnToNote = n.id
                },
                enabled = !busy,
            ) {
                Text("先停在这里")
            }
        },
    )
}

@Composable
fun ComparePractice(
    vm: StudyModel,
    f: Footage,
    d: VideoDeck,
    s: Shelf,
    other: VideoDeck?,
    select: (String) -> Unit,
) {
    val rest = s.films.filterNot { it.id == f.id }
    Section("同一动作，两次练习")
    Caption("为两次记录各自找一个共同起点。并排回放到较短的一段结束，设备解码可能有误差，不能用来判定帧级先后。")
    if (rest.isEmpty()) LightAction("再导入一次练习") { vm.go(Place.FILMS) }
    else
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            rest.forEach { v ->
                Choose(v.title.take(38), v.id == other?.f?.id) { if (!d.linked) select(v.id) }
            }
        }
    if (other != null)
        key(other) {
            var b by rememberSaveable { mutableLongStateOf(other.interval.start) }
            var end by rememberSaveable { mutableLongStateOf(other.interval.end) }
            var subject by rememberSaveable { mutableStateOf("") }
            var conditions by rememberSaveable { mutableStateOf("") }
            var seen by rememberSaveable { mutableStateOf("") }
            var next by rememberSaveable { mutableStateOf("") }
            var fits by rememberSaveable { mutableStateOf(true) }
            var busy by remember { mutableStateOf(false) }
            var repetitions by remember { mutableIntStateOf(0) }
            val range = SectionTime(b, end)
            fun stop() {
                d.pause()
                other.pause()
                d.linked = false
                other.linked = false
            }
            DisposableEffect(other) { onDispose { stop() } }
            LaunchedEffect(d.linked) {
                if (d.linked) {
                    val until = minOf(d.interval.length, other.interval.length)
                    while (d.playing && other.playing) {
                        delay(45)
                        other.beat(emptyList())
                        if (
                            d.position - d.interval.start >= until - 24 ||
                                other.position - other.interval.start >= until - 24
                        )
                            break
                    }
                    stop()
                }
            }
            Caption("左 · 本次 " + d.interval.range + "　右 · 对照 " + range.range)
            SeekStrip(other, !d.linked)
            Row {
                Link("右起点") {
                    if (!d.linked) {
                        b = minOf(other.position, other.f.duration - 200)
                        if (end - b < 200) end = minOf(b + 10000, other.f.duration)
                    }
                }
                Link("右终点") { if (!d.linked && other.position - b >= 200) end = other.position }
                Link("单看右段") {
                    if (!d.linked) {
                        d.pause()
                        other.volume(d.muted)
                        other.play(range)
                        other.linked = false
                    }
                }
            }
            LaunchedEffect(other.playing) {
                while (other.playing && !other.linked) {
                    delay(60)
                    other.beat(emptyList())
                }
            }
            Action(if (d.linked) "暂停两段" else "并排重练", enabled = other.ready && d.ready) {
                if (d.linked) stop()
                else {
                    other.speed = d.speed
                    other.volume(true)
                    d.linked = true
                    other.linked = true
                    d.play(d.interval)
                    other.play(range)
                    repetitions++
                }
            }
            if (repetitions > 0) Caption("本页启动了 $repetitions 次对照 · 右侧静音")
            Field(subject, { subject = it }, "要比较的动作或乐句")
            Field(conditions, { conditions = it }, "拍摄角度、节拍或条件")
            Toggle("条件可以比较", fits, "条件不同也可以留下失败记录") { fits = it }
            Field(seen, { seen = it }, "本人观察到的差别", lines = 2)
            Field(next, { next = it }, "下一次要怎么练", lines = 2)
            Action(
                "保存这次对照",
                enabled =
                    !busy &&
                        listOf(subject, conditions, seen, next).all { it.isNotBlank() } &&
                        f.comparisons.size < 200,
            ) {
                busy = true
                stop()
                val attempt =
                    ComparisonTake(
                        other.f.id,
                        d.interval,
                        range,
                        subject,
                        conditions,
                        seen,
                        next,
                        fits,
                    )
                vm.job {
                    try {
                        movie(f.id) { it.copy(comparisons = listOf(attempt) + it.comparisons) }
                        seen = ""
                        next = ""
                        vm.notice("已保存本人观察和重练目标")
                    } finally {
                        busy = false
                    }
                }
            }
            f.comparisons
                .filter { it.other == other.f.id }
                .take(20)
                .forEach { v ->
                    Label(v.subject)
                    Caption("本人自评　" + if (v.comparable) "条件可比" else "条件不同 · 需重录")
                    Body(v.conditions + "\n" + v.observed + "\n下次　" + v.next)
                    Link("找回两处标记") {
                        stop()
                        b = v.b.start
                        end = v.b.end
                        d.play(v.a, run = false)
                        other.play(v.b, run = false)
                    }
                }
        }
}
