package cn.shiwen.study

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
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
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.shiwen.core.*
import kotlin.math.sin
import kotlinx.coroutines.*

@Composable
fun NowRecording(vm: StudyModel, mic: Mic) {
    Row(
        Modifier.fillMaxWidth()
            .background(Pine)
            .clickable { vm.go(Place.LIVE) }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Icon(Icons.Outlined.GraphicEq, null, Modifier.size(21.dp), Lime)
        Label(if (mic.paused) "课堂录音已暂停" else "课堂录音中", 15, PaperWhite, Modifier.weight(1f))
        Label(stamp(mic.elapsed), 15, Lime)
        Icon(Icons.Outlined.ChevronRight, "返回课堂", Modifier.size(20.dp), PaperWhite)
    }
}

@Composable
fun Live(vm: StudyModel, s: Shelf, r: Route) {
    val ctx = LocalContext.current
    val mic by LectureService.state.collectAsStateWithLifecycle()
    if (!mic.busy && r.opt.startsWith("video")) {
        VideoPage(vm, s, r)
        return
    }
    var title by rememberSaveable { mutableStateOf("") }
    var permission by rememberSaveable { mutableStateOf(false) }
    var background by rememberSaveable { mutableStateOf(false) }
    var did by rememberSaveable { mutableStateOf(mic.id) }
    var question by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf("") }
    var endConfirm by remember { mutableStateOf(false) }
    var undo by remember(mic.id) { mutableStateOf<Pair<Entry, String>?>(null) }
    var type by remember(mic.id) { mutableStateOf("疑问") }
    var marking by remember(mic.id) { mutableStateOf(false) }
    val l = s.recording(mic.id)
    fun start() {
        if (!permission || mic.busy) return
        runCatching {
            did =
                LectureService.start(
                    ctx,
                    title.trim().ifBlank { formatTime(now(), "M月d日") + " 课堂" },
                    background,
                    vm.store,
                )
        }
            .onFailure { error = "无法录制。仍可记下文字问题。" }
    }
    val permissions =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            granted ->
            if (
                granted[Manifest.permission.RECORD_AUDIO] == true ||
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                        PackageManager.PERMISSION_GRANTED
            )
                start()
            else error = "未获得麦克风权限。你仍可以手写、拍页或输入文字。"
        }
    LaunchedEffect(mic.id) {
        if (mic.id.isNotBlank()) did = mic.id
        if (!mic.busy && did.isNotBlank() && vm.route.nonce == r.nonce) {
            if (vm.store.shelf.value.recording(did) != null) vm.replace(Place.RECORDING, did)
            else {
                error = mic.problem
                did = ""
            }
        }
    }
    FlowPage(
        vm,
        if (mic.busy) "课堂录音" else "录课堂",
        footer = {
            Foot {
                if (!mic.busy)
                    Action(
                        "开始录课",
                        Modifier.fillMaxWidth(),
                        Icons.Outlined.MicNone,
                        enabled = permission,
                    ) {
                        error = ""
                        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= 33)
                            wanted += Manifest.permission.POST_NOTIFICATIONS
                        permissions.launch(wanted.toTypedArray())
                    }
                else {
                    Column(
                        Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Action(
                            if (type == "疑问") "刚刚没听懂" else "标记" + type,
                            Modifier.fillMaxWidth().heightIn(min = 54.dp),
                            Icons.Outlined.Flag,
                            enabled = l != null && !mic.paused && !marking,
                            tint = Lime,
                            fg = Night,
                        ) {
                            if (marking) return@Action
                            marking = true
                            val raw = question
                            val at = mic.elapsed
                            val q =
                                raw.trim().ifBlank {
                                    stamp(at) + if (type == "疑问") " 这里没听懂" else " " + type
                                }
                            val item =
                                Entry(
                                    question = q,
                                    course = l!!.title,
                                    protected = type == "私人想法",
                                    anchor =
                                        Anchor(
                                            recording = l.id,
                                            markMs = at,
                                            classroom = ClassMarker(type, part = l.gaps.size),
                                        ),
                                )
                            vm.job {
                                try {
                                    insert(item)
                                    if (question == raw) question = ""
                                    type = "疑问"
                                    undo = item to raw
                                    vm.notice("已记下 ${stamp(at)}，课后可以回听。")
                                } finally {
                                    marking = false
                                }
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LightAction(
                                if (mic.paused) "继续录制" else "暂停",
                                Modifier.weight(1f),
                                if (mic.paused) Icons.Outlined.PlayArrow else Icons.Outlined.Pause,
                            ) {
                                if (mic.paused) LectureService.resume() else LectureService.pause()
                            }
                            Action(
                                "结束并保存",
                                Modifier.weight(1.1f),
                                Icons.Outlined.Stop,
                                tint = Night,
                            ) {
                                endConfirm = true
                            }
                        }
                    }
                }
            }
        },
    ) {
        if (error.isNotBlank() || mic.problem.isNotBlank())
            Notice(error.ifBlank { mic.problem }, tone = Sand)
        if (!mic.busy) {
            Head("把疑问留在原话旁边")
            Field(title, { title = it }, "课程名称 · 选填", "例如 经济学导论", max = 60)
            VideoEntrances(vm, title)
            Label("只录音")
            Caption("录音和识别都在手机上完成。你可以只记下有疑问的时间点，课后再听。")
            Panel {
                Toggle("已确认允许录制", permission, "先确认老师、参与者和场所的要求，录制时请避开无关的私人对话。") { permission = it }
                Separation()
                Toggle(
                    "锁屏或离开应用后继续录制",
                    background,
                    "默认离开就暂停。开启后用前台服务，系统仍可能中断。通知可以随时结束录音。",
                ) {
                    background = it
                }
            }
            Notice("每次标记默认回看前 60 秒和后 30 秒。前后重叠的片段会合并，暂停处会留出缺口。", "实际录到多少，就保留多少")
            LightAction("不录音，只记问题", Modifier.fillMaxWidth(), Icons.Outlined.EditNote) {
                vm.replace(Place.CAPTURE)
            }
            if (s.lectures.any { it.ended }) Link("查看以前的录音") { vm.go(Place.SEARCH, opt = "录音") }
        } else {
            Panel(bg = Night, pad = 21, gap = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label(l?.title ?: "课堂", 16, PaperWhite, Modifier.weight(1f), lines = 1)
                    Chip(if (mic.paused) "已暂停" else "录音中", Lime, Night)
                }
                Head(stamp(mic.elapsed), 40, color = PaperWhite)
                Canvas(Modifier.fillMaxWidth().height(75.dp)) {
                    val step = size.width / 43
                    for (i in 0..42) {
                        val amplitude = if (mic.paused) 0f else mic.volume
                        val h = (.055f + amplitude * absWave(i, mic.elapsed)) * size.height * .46f
                        val x = (i + .5f) * step
                        drawLine(
                            Lime,
                            androidx.compose.ui.geometry.Offset(x, size.height / 2 - h),
                            androidx.compose.ui.geometry.Offset(x, size.height / 2 + h),
                            3.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
                Caption(if (mic.background) "锁屏会继续录音 · 仅本机保存" else "锁屏或离开应用将暂停", color = Bud)
            }
            Field(question, { question = it }, "自己的话 · 选填", "来不及写就先点下面的标记", max = 140)
            ClassTags(type) { type = it }
            val space = remember(mic.elapsed / 5000) { ctx.filesDir.usableSpace / 1048576 }
            Caption("已写入约 " + stamp(l?.duration ?: 0) + " · 本机剩余 " + space + " MiB")
            undo
                ?.takeIf { (item, _) -> !marking && s.entry(item.id) == item }
                ?.let { (item, raw) ->
                    Link("撤销 ${stamp(item.anchor.markMs)} 的标记") {
                        if (marking) return@Link
                        marking = true
                        vm.job {
                            try {
                                undoMarker(item)
                                if (question.isBlank()) {
                                    question = raw
                                    type = item.anchor.classroom?.type ?: "疑问"
                                }
                                undo = null
                                vm.notice("标记已撤销，录音保留。")
                            } finally {
                                marking = false
                            }
                        }
                    }
                }
            LightAction(
                "把讲义和此刻的录音记在一起",
                Modifier.fillMaxWidth(),
                Icons.Outlined.AddAPhoto,
                enabled = l != null && !mic.paused,
            ) {
                vm.go(
                    Route(
                        Place.CAPTURE,
                        mic.id,
                        opt = "mark",
                        n = mic.elapsed.toInt(),
                        incoming = question.trim(),
                    ),
                )
            }
            val marks = s.items.filter { it.anchor.recording == mic.id }
            Label("课堂标记 · ${marks.size}")
            if (marks.isEmpty()) Caption("标记会保留当时的录音位置，不会自动上传。")
            marks.forEach { m ->
                Panel(pad = 12, gap = 5) {
                    Caption(stamp(m.anchor.markMs))
                    Label(if (m.protected) "保密记录" else m.question, 15)
                }
            }
        }
    }
    if (endConfirm)
        Confirm(
            "结束本次录课？",
            "保存实际录制的内容。可以回听、扩展选段和离线转写。",
            "结束录课",
            close = { endConfirm = false },
        ) {
            LectureService.finishRecording()
        }
}

private fun absWave(i: Int, ms: Long) = kotlin.math.abs(sin(i * .63f + (ms % 2000) / 450f))

@Composable
fun Player(vm: StudyModel, l: Lecture, range: Clip, label: String = "试听片段", slow: Boolean = false) {
    var job by remember { mutableStateOf<Job?>(null) }
    var pos by remember(range) { mutableLongStateOf(range.start) }
    val scope = rememberCoroutineScope()
    DisposableEffect(l.id, range, slow) { onDispose { job?.cancel() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { job?.cancel() }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        IconTouch(
            if (job != null) Icons.Outlined.Stop else Icons.Outlined.PlayArrow,
            if (job != null) "停止播放" else label,
            Pine,
            PaperWhite,
        ) {
            if (job != null) job?.cancel()
            else if (range.length > 0) {
                job = scope.launch {
                    try {
                        playClip(vm.store.db, l.id, range, slow) { pos = it }
                    } catch (_: CancellationException) {} catch (_: Exception) {
                        vm.notice("这段音频无法播放，请核对已保存的时长。")
                    } finally {
                        job = null
                        pos = range.start
                    }
                }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(if (job != null) "正在播放" else label, 14)
            LinearProgressIndicator(
                progress = {
                    if (range.length == 0L) 0f
                    else ((pos - range.start).toFloat() / range.length).coerceIn(0f, 1f)
                },
                modifier = Modifier.fillMaxWidth(),
                trackColor = Mist,
                color = Pine,
            )
            Caption(stamp(pos) + " – " + stamp(range.end))
        }
    }
}

@Composable
fun AudioWindow(vm: StudyModel, e: Entry, l: Lecture) {
    val c = Cut.forEntry(e, l)
    var text by rememberSaveable { mutableStateOf("") }
    var task by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    if (c.length == 0L) {
        Notice("这个时间点没有录到声音。可回到课堂录音查看其他片段。")
        return
    }
    val prior = Cut.segment(e.anchor.markMs, l.duration, l.gaps, e.anchor.classroom?.part).start
    Panel(bg = Milk, pad = 13, gap = 8) {
        key(c) { Player(vm, l, c) }
        ClassClip(vm, e, l, c, task || text.isNotBlank()) { text = "" }
        Caption("标记 ${stamp(e.anchor.markMs)} · 实际选取 ${stamp(c.length)}")
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (
                !task &&
                    text.isBlank() &&
                    e.anchor.classroom?.selection == null &&
                    c.start > prior &&
                    c.length < 540000
            )
                Link("向前扩 30 秒") {
                    vm.edit(e) {
                        it.copy(anchor = it.anchor.copy(extendMs = it.anchor.extendMs + 30000))
                    }
                    text = ""
                }
            if (!task && text.isBlank() && e.anchor.extendMs > 0)
                Link("恢复默认") {
                    vm.edit(e) { it.copy(anchor = it.anchor.copy(extendMs = 0)) }
                    text = ""
                }
        }
        if (task) LinearProgressIndicator(Modifier.fillMaxWidth())
        LightAction(
            if (task) "识别中…" else "本机转写这段",
            Modifier.fillMaxWidth(),
            Icons.Outlined.GraphicEq,
            enabled = !task,
        ) {
            task = true
            scope.launch {
                try {
                    val draft =
                        withContext(Dispatchers.IO) {
                            LocalMedia.transcribe(ctx, vm.store.db.audio(l.id, c))
                        }
                    if (draft.isBlank()) vm.notice("本段没有识别出清晰语音。可以回听并手动补充。") else text = draft
                } catch (_: Exception) {
                    vm.notice("本机识别未完成，仍可使用原录音。")
                } finally {
                    task = false
                }
            }
        }
        if (text.isNotBlank()) {
            Field(text, { text = it }, "转写草稿 · 请校对", lines = 3, max = 16000)
            Link("放弃这次转写") { text = "" }
            Link("确认并附到材料") {
                val add = text.trim()
                if (e.source.contains(add)) {
                    vm.notice("这段已在原文中")
                    return@Link
                }
                if (e.source.length + add.length + 1 > 16000) {
                    vm.notice("合并后超过 16000 字。请先缩短选段文字。")
                    return@Link
                }
                vm.job {
                    edit(e.id) { old ->
                        check(
                            old.anchor == e.anchor &&
                                old.version == e.version &&
                                old.privacyEpoch == e.privacyEpoch &&
                                !old.hidden,
                        )
                        val m = old.anchor.classroom ?: ClassMarker()
                        val mark = m.copy(quotes = (m.quotes + Extract(c, add)).takeLast(16))
                        old.copy(
                            source = (old.source + "\n" + add).trim(),
                            anchor = old.anchor.copy(classroom = mark),
                        )
                    }
                    text = ""
                    vm.notice("已保存文字")
                }
            }
        }
    }
}

@Composable
fun RecordingPage(vm: StudyModel, s: Shelf, id: String) {
    val l = s.recording(id)
    if (l == null) {
        FailurePane("没有可用录音", "原音已删除，个人疑问仍可查看。", "返回") { vm.back() }
        return
    }
    val marks = s.items.filter { it.anchor.recording == l.id }.sortedBy { it.anchor.markMs }
    val clips = Cut.forLecture(marks, l)
    val raw = marks.sumOf { Cut.forEntry(it, l).length }
    val duration = clips.sumOf { it.length }
    var marker by rememberSaveable { mutableFloatStateOf(0f) }
    var confirm by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    var working by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    FlowPage(
        vm,
        "回到课堂",
        actions = {
            if (l.ended) IconTouch(Icons.Outlined.DeleteOutline, "删除录音") { confirm = true }
        },
    ) {
        Head(l.title)
        Caption(formatTime(l.at) + "   ·   " + stamp(l.duration) + "   ·   录音仅本机")
        if (l.problem.isNotEmpty()) Notice(l.problem, tone = Sand)
        if (l.gaps.isNotEmpty())
            Notice("${l.gaps.joinToString("、"){stamp(it)}} 处暂停过。选段不会跨过这些缺口。", tone = Sand)
        if (l.duration > 0) {
            Panel {
                val time = (marker * l.duration).toLong().coerceIn(0, l.duration - 1)
                Player(vm, l, Clip(time, l.duration), "从选中位置回听")
                Slider(
                    marker,
                    { marker = it },
                    modifier = Modifier.semantics { contentDescription = "选择回听起点" },
                )
                LightAction("在 ${stamp(time)} 补记疑问", Modifier.fillMaxWidth(), Icons.Outlined.Add) {
                    val e =
                        Entry(
                            course = l.title,
                            question = "回听 ${stamp(time)} 的疑问",
                            anchor = Anchor(recording = l.id, markMs = time),
                        )
                    vm.job {
                        insert(e)
                        vm.item(e.id)
                    }
                }
            }
        }
        Panel(bg = Bud) {
            Label("${marks.size} 个标记   ·   合并为 ${clips.size} 段", 17)
            Head("${stamp(duration)} 待回顾", 22)
            Caption("去掉了 ${stamp(raw-duration)} 的重叠时间。按实际录音时长计算，本机转写不扣云端额度。")
            clips.forEach { c -> Caption("${stamp(c.start)} — ${stamp(c.end)}") }
            if (clips.isNotEmpty() && duration <= 600000L && working.isBlank()) {
                Action("合并转写 · 保留时间点", Modifier.fillMaxWidth(), Icons.Outlined.GraphicEq) {
                    working = "准备本机模型"
                    scope.launch {
                        try {
                            val list = clips.mapIndexed { i, c ->
                                working = "本机转写 ${i+1} / ${clips.size}"
                                val text =
                                    withContext(Dispatchers.IO) {
                                        LocalMedia.transcribe(ctx, vm.store.db.audio(l.id, c))
                                    }
                                Extract(c, text)
                            }
                            vm.store.transcripts(l.id, list)
                            vm.notice("转写完成，请对照原音校正")
                        } catch (ex: CancellationException) {
                            throw ex
                        } catch (_: Exception) {
                            vm.notice("转写中断，未替换原有结果。")
                        } finally {
                            working = ""
                        }
                    }
                }
            } else if (duration > 600000L) Caption("一次合并转写上限为 10 分钟，可以打开单个疑问分段处理。")
            if (working.isNotBlank()) {
                Caption(working)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
        }
        if (l.extracts.isNotEmpty()) {
            Label("上次选段的转写草稿")
            l.extracts.forEach { excerpt ->
                Panel {
                    Player(vm, l, excerpt.clip)
                    Body(excerpt.text.ifBlank { "本段未识别出清晰语音。" })
                    if (excerpt.text.isNotBlank())
                        Link("校对并另存为卡片") {
                            vm.go(Route(Place.CAPTURE, incoming = excerpt.text))
                        }
                }
            }
        }
        Section("按时间查看疑问")
        var selected by remember(id) { mutableStateOf("") }
        val chapters =
            marks
                .filter { !it.protected && it.accessible && !it.hidden }
                .mapNotNull { it.anchor.classroom?.chapter?.takeIf { v -> v.isNotBlank() } }
                .distinct()
        if (chapters.isNotEmpty() || selected.isNotEmpty())
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Choose("全部章节", selected.isEmpty()) { selected = "" }
                chapters.forEach { v -> Choose(v, selected == v) { selected = v } }
            }
        marks
            .filter {
                it.accessible &&
                    !it.hidden &&
                    (selected.isEmpty() ||
                        !it.protected && it.anchor.classroom?.chapter == selected)
            }
            .forEach { e ->
                Panel(pad = 12) {
                    LineItem(
                        if (e.protected) "保密记录" else e.question,
                        Icons.Outlined.BookmarkBorder,
                        stamp(e.anchor.markMs) +
                            " · " +
                            (if (e.protected) "打开本人记录"
                            else
                                e.anchor.classroom?.let {
                                    listOf(it.type, it.speaker, it.chapter)
                                        .filter { v -> v.isNotBlank() }
                                        .joinToString(" · ")
                                } ?: "回听或向前扩展"),
                    ) {
                        vm.item(e.id)
                    }
                }
            }
        if (marks.isEmpty()) Caption("录音中没有标记。可以拖动上面的滑块，补记疑问。")
    }
    if (confirm)
        Confirm(
            "删除录音及转写？",
            "原音和由此关联的摘录、问答将移除。保留个人疑问、笔记、独立副本和作答。无法恢复。",
            "删除录音",
            true,
            { confirm = false },
        ) {
            vm.job {
                deleteLecture(l.id)
                vm.home(Place.LIBRARY)
            }
        }
}
