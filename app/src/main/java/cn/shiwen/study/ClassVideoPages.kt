package cn.shiwen.study

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.SystemClock
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import kotlinx.coroutines.*

@Composable
internal fun VideoEntrances(vm: StudyModel, title: String) {
    var photo by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LightAction("录视频", Modifier.weight(1f), Icons.Outlined.Videocam) {
            vm.go(Route(Place.LIVE, opt = "video", incoming = title))
        }
        LightAction("拍板书", Modifier.weight(1f), Icons.Outlined.AddAPhoto) { photo = true }
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Link("只按时间标记") { vm.go(Route(Place.LIVE, opt = "video-notes", incoming = title)) }
        Link("本机录像") { vm.go(Place.LIVE, opt = "video-list") }
    }
    if (photo)
        Confirm(
            "只拍板书？",
            "请确认课堂允许并已征得相关人员同意，取景避开旁人和姓名。",
            "已获许可，拍板书",
            close = { photo = false },
        ) {
            vm.go(Place.CAPTURE, opt = "photo")
        }
}

@Composable
internal fun VideoPage(vm: StudyModel, s: Shelf, r: Route) {
    val ctx = LocalContext.current
    val archive = remember(vm) { VideoArchive(vm.store.db, ctx) }
    if (r.opt == "video-notes") {
        TimedNotes(vm, r)
        return
    }
    val needsLoad = r.id.isNotBlank() || r.opt == "video-list"
    var rows by
        remember(r.nonce) {
            mutableStateOf<List<VideoLecture>?>(if (needsLoad) null else emptyList())
        }
    var error by remember(r.nonce) { mutableStateOf(false) }
    LaunchedEffect(r.nonce) {
        if (needsLoad)
            runCatching { archive.list() }.onSuccess { rows = it }.onFailure { error = true }
    }
    val row = rows?.firstOrNull { it.id == r.id }
    key(r.nonce) {
        when {
            error || rows != null && r.id.isNotBlank() && row == null ->
                FlowPage(vm, "本机录像") { Notice("录像暂时无法读取。请检查本机可用空间和原记录。", tone = Sand) }
            rows == null -> FlowPage(vm, "本机录像") { Caption("正在核对本机片段…") }
            r.opt == "video-list" -> VideoShelf(vm, s, archive, rows.orEmpty())
            r.opt == "video-review" && row != null -> VideoReview(vm, s, r, archive, row)
            else -> VideoCapture(vm, r, archive, row)
        }
    }
}

@Composable
private fun TimedNotes(vm: StudyModel, r: Route) {
    val title = r.incoming.trim().ifBlank { "课堂笔记" }
    var started by rememberSaveable { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    var base by rememberSaveable { mutableLongStateOf(0L) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var note by rememberSaveable { mutableStateOf("") }
    var count by rememberSaveable { mutableIntStateOf(0) }
    fun time() =
        base + if (started > 0) (SystemClock.elapsedRealtime() - started).coerceAtLeast(0) else 0L
    LaunchedEffect(started) {
        while (started > 0) {
            elapsed = time()
            delay(300)
        }
    }
    fun mark(topic: String) {
        val at = stamp(time())
        val item =
            Entry(
                course = title,
                question = note.trim().ifBlank { "$at · $topic" },
                note = "课堂 · $at · $topic",
                protected = true,
            )
        val original = note
        vm.job {
            insert(item)
            if (note == original) note = ""
            count++
            vm.notice("已保存 $at 的标记到资料库")
        }
    }
    FlowPage(
        vm,
        "只按时间标记",
        footer = {
            Foot {
                Action("这里没听懂", Modifier.weight(1.8f), enabled = started > 0) {
                    mark("疑问")
                }
                LightAction("重点", Modifier.weight(1f), enabled = started > 0) {
                    mark("重点")
                }
                LightAction("作业", Modifier.weight(1f), enabled = started > 0) { mark("作业") }
            }
        },
    ) {
        Head(title)
        Panel(bg = Night) {
            Caption("只计时 · 不使用相机或麦克风", color = Bud)
            Head(stamp(elapsed), 36, color = Lime)
            Label("已存 $count 处", 15, PaperWhite)
        }
        Field(note, { note = it }, "随手记", "随下一次标记保存", lines = 2, max = 600)
        Caption("每次点击立即写入保密资料。离开后可在资料库回到问题。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightAction(if (started > 0) "暂停计时" else "继续计时", Modifier.weight(1f)) {
                if (started > 0) {
                    base = time()
                    started = 0
                    elapsed = base
                } else started = SystemClock.elapsedRealtime()
            }
            Action("结束计时", Modifier.weight(1f)) {
                if (note.isNotBlank()) mark("补记")
                vm.back()
            }
        }
    }
}

@Composable
private fun VideoCapture(vm: StudyModel, r: Route, archive: VideoArchive, row: VideoLecture?) {
    val ctx = LocalContext.current
    val camera = remember { ClassCamera(ctx, archive, row) }
    var title by rememberSaveable { mutableStateOf(row?.title ?: r.incoming) }
    var consent by rememberSaveable { mutableStateOf(false) }
    var audio by rememberSaveable { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    var warning by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf(false) }
    val current = camera.lesson
    val stage = camera.stage
    val live = stage == CameraStage.LIVE
    val preview = stage == CameraStage.PREVIEW
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val audioPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            pending = false
            if (granted && consent && audio) camera.preview(true)
            else warning = "麦克风没有授权，相机未开启。取消同时录音后可录无声视频。"
        }
    fun approvedCamera() {
        if (
            audio &&
                ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                    PackageManager.PERMISSION_GRANTED
        )
            audioPermission.launch(Manifest.permission.RECORD_AUDIO)
        else {
            pending = false
            camera.preview(audio)
        }
    }
    val cameraPermission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted && consent) approvedCamera()
            else {
                pending = false
                warning = "相机没有授权，未申请麦克风。可返回只按时间标记。"
            }
        }
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { camera.interrupt("已离开前台，录制停止") }
    DisposableEffect(camera) { onDispose { camera.dispose() } }
    LaunchedEffect(stage) {
        if (stage == CameraStage.DONE && vm.route.nonce == r.nonce)
            current?.let { vm.replace(Place.LIVE, it.id, "video-review") }
        while (camera.stage == CameraStage.LIVE) {
            camera.tick()
            delay(250)
        }
    }
    @Composable
    fun Controls() {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (live) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Action("这里没听懂", Modifier.weight(1.8f)) {
                        if (camera.mark("疑问", note)) note = ""
                    }
                    LightAction("重点", Modifier.weight(1f)) {
                        if (camera.mark("重点", note)) note = ""
                    }
                    LightAction("作业", Modifier.weight(1f)) {
                        if (camera.mark("作业", note)) note = ""
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LightAction("暂停录像", Modifier.weight(1f)) { camera.stop(false, "主动暂停") }
                    Action("结束录像", Modifier.weight(1f), tint = Night) { camera.stop(true, "结束") }
                }
            } else if (preview) {
                Action(
                    if (current != null) "继续录像" else "开始录像",
                    Modifier.fillMaxWidth(),
                    Icons.Outlined.Videocam,
                ) {
                    camera.start(title)
                }
                Link("关闭取景") { camera.interrupt("已关闭相机") }
            }
        }
    }

    FlowPage(
        vm,
        if (live) "课堂录像 · " + stamp(camera.elapsed) else "录课堂视频",
        footer = {
            if ((live || preview) && !landscape) Foot { Controls() }
        },
    ) {
        if (camera.showing) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    if (landscape) Modifier.weight(1f) else Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.heightIn(max = if (landscape) 196.dp else 330.dp)
                            .aspectRatio(camera.ratio)
                            .clip(Mini)
                            .background(Night),
                    ) {
                        AndroidView(
                            factory = {
                                TextureView(it).apply {
                                    keepScreenOn = true
                                    camera.attach(this)
                                }
                            },
                            modifier =
                                Modifier.fillMaxSize().semantics { contentDescription = "取景画面" },
                        )
                        Row(
                            Modifier.fillMaxWidth()
                                .background(Night.copy(alpha = .7f))
                                .padding(8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Label(
                                when (stage) {
                                    CameraStage.LIVE -> "● 正在录像"
                                    CameraStage.PREVIEW -> "仅预览"
                                    else -> "准备中…"
                                },
                                14,
                                if (live) Lime else PaperWhite,
                            )
                            Label(if (audio) "含声音" else "无声", 14, PaperWhite)
                        }
                    }
                    Caption(
                        "已记 " +
                            (current?.marks?.size ?: 0) +
                            " 处 · 预计可录 " +
                            stamp(videoRemaining(camera.available, camera.elapsed, audio)),
                    )
                }
                if (landscape) Column(Modifier.weight(1f)) { Controls() }
            }
            if (camera.message.isNotBlank()) Caption(camera.message)
            if (preview) Caption("取景只框板书或讲台，避开姓名和旁人。开始后请保持握持方向。")
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Link("上一页") { camera.page = (camera.page - 1).coerceAtLeast(0) }
                Box(Modifier.weight(1f)) {
                    Field(
                        if (camera.page == 0) "" else camera.page.toString(),
                        { camera.page = it.toIntOrNull()?.coerceIn(0, 9999) ?: 0 },
                        "课件页",
                        "未设",
                        max = 4,
                    )
                }
                Link("下一页") { camera.page = (camera.page + 1).coerceAtMost(9999) }
            }
            Field(note, { note = it }, "随手记", "随疑问、重点或作业保存", max = 600)
            current?.marks?.takeLast(3)?.reversed()?.forEach { m ->
                Caption(
                    stamp(current.time(m)) +
                        " · " +
                        m.type +
                        if (m.page > 0) " · 第 " + m.page + " 页" else "",
                )
            }
        } else if (stage == CameraStage.SAVING || stage == CameraStage.DONE) {
            Caption("正在保存片段…")
        } else {
            if (current == null) Field(title, { title = it }, "课程名称 · 选填", max = 60)
            else Head(current.title + " · " + stamp(current.duration))
            if (warning.isNotBlank() || camera.message.isNotBlank())
                Notice(warning.ifBlank { camera.message }, tone = Sand)
            Panel {
                Toggle("同时录音", audio, "默认无声，仅请求相机。") {
                    audio = it
                    consent = false
                }
                Separation()
                Toggle(
                    "课堂允许且相关人员已同意",
                    consent,
                    if (audio) "确认录像和录音均获许可。" else "本次只拍摄画面。",
                ) {
                    consent = it
                }
            }
            Caption(
                "本机剩余 " +
                    camera.available / 1048576 +
                    " MiB · 预计可录 " +
                    stamp(videoRemaining(camera.available, camera.elapsed, audio)),
            )
            Action(
                if (current == null) "预览取景" else "重新预览，准备继续",
                Modifier.fillMaxWidth(),
                Icons.Outlined.Videocam,
                enabled = consent && !pending,
            ) {
                warning = ""
                pending = true
                if (
                    ctx.checkSelfPermission(Manifest.permission.CAMERA) ==
                        PackageManager.PERMISSION_GRANTED
                )
                    approvedCamera()
                else cameraPermission.launch(Manifest.permission.CAMERA)
            }
            if (current != null) {
                if (stage == CameraStage.PAUSED)
                    LightAction("结束并回看", Modifier.fillMaxWidth()) { camera.stop(true, "结束") }
                Link("回看已存部分") { vm.replace(Place.LIVE, current.id, "video-review") }
            }
            Caption("只在前台录像。切到后台、设备过热或空间不足时停止，保留可写入的部分。每节最多两小时。")
            Caption("录制过程使用应用私有临时文件。结束后在本机加密，不自动上传。")
            Link("不使用相机，只按时间标记") { vm.go(Route(Place.LIVE, opt = "video-notes", incoming = title)) }
        }
    }
}

@Composable
private fun VideoShelf(vm: StudyModel, s: Shelf, archive: VideoArchive, rows: List<VideoLecture>) {
    var clear by remember { mutableStateOf(false) }
    FlowPage(vm, "本机录像") {
        Head("回到当时的画面")
        Caption("仅保存在本机。卸载应用前，请单独导出获准保留的原片。")
        if (rows.isEmpty()) Caption("暂无录像。录制中断后也可在这里检查已保存的片段。")
        rows.forEach { v ->
            LineItem(
                v.title,
                Icons.Outlined.Videocam,
                formatTime(v.created) +
                    " · " +
                    stamp(v.duration) +
                    " · " +
                    v.marks.size +
                    " 处" +
                    if (!v.ended) " · 未完成" else "",
            ) {
                vm.go(Place.LIVE, v.id, "video-review")
            }
        }
        if (rows.isNotEmpty()) Link("清空本机录像", color = Red) { clear = true }
    }
    if (clear) DeleteVideos(vm, s, archive, rows, true, { clear = false }) { vm.back() }
}

@Composable
internal fun BookmarkImage(archive: VideoArchive, mark: VideoBookmark) {
    val preview by
        produceState<android.graphics.Bitmap?>(null, mark.id, mark.frame) {
            value = archive.image(mark, true)
        }
    preview?.let { image ->
        Image(
            image.asImageBitmap(),
            "关键帧缩略图",
            Modifier.size(78.dp, 54.dp).clip(Mini).background(Night),
        )
    } ?: Glyph(Icons.Outlined.Flag, Bud, Pine, 44, 21)
}

@Composable
internal fun DeleteVideos(
    vm: StudyModel,
    s: Shelf,
    archive: VideoArchive,
    rows: List<VideoLecture>,
    all: Boolean,
    dismiss: () -> Unit,
    done: () -> Unit,
) {
    val ids =
        rows
            .flatMap { v -> v.marks.flatMap { it.entries } }
            .filter { s.entry(it) != null }
            .distinct()
    var also by remember { mutableStateOf(false) }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!waiting) dismiss() },
        title = { Head(if (all) "清空全部本机录像？" else "删除这节录像？", 20) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Body("同时删除本机原件、标记、关键帧、字幕及板书校对。操作不能撤销，已导出的副本不受影响。")
                if (ids.isNotEmpty())
                    Toggle("同时删除关联的 " + ids.size + " 条资料及答卷", also) { if (!waiting) also = it }
                if (error) Caption("未能完整删除。请重新打开，检查录像有无修改、是否正在使用或资料仍被引用。")
            }
        },
        confirmButton = {
            Link(if (all) "确认清空录像" else "确认删除录像", color = Red) {
                if (!waiting) {
                    waiting = true
                    vm.job {
                        try {
                            archive.deleteReviewed(rows, all) {
                                if (also) ids.forEach { delete(it) }
                            }
                            dismiss()
                            done()
                        } catch (_: Exception) {
                            error = true
                        } finally {
                            waiting = false
                        }
                    }
                }
            }
        },
        dismissButton = { Link("取消") { if (!waiting) dismiss() } },
    )
}

@Composable
internal fun VideoOrigin(vm: StudyModel, entry: String) {
    val ctx = LocalContext.current
    val shelf by vm.store.shelf.collectAsState()
    val current = shelf.entry(entry)
    val origin by
        produceState<Triple<String, String, String>?>(null, entry) {
            value =
                runCatching {
                    val videos = VideoArchive(vm.store.db, ctx).list()
                    videos.firstNotNullOfOrNull { v ->
                        v.marks
                            .firstOrNull { entry in it.entries }
                            ?.let { m ->
                                Triple(
                                    v.id,
                                    m.id,
                                    listOf(m.board.trim(), m.caption.trim())
                                        .filter { it.isNotBlank() }
                                        .joinToString("\n"),
                                )
                            }
                    }
                }
                    .getOrNull() ?: Triple("", "", "")
        }
    origin?.let { (video, mark, source) ->
        if (video.isBlank()) Caption("原录像不在本机，仍可使用校对过的内容。")
        else {
            LightAction("回到课堂画面", Modifier.fillMaxWidth(), Icons.Outlined.Videocam) {
                vm.go(Route(Place.LIVE, video, opt = "video-review", incoming = mark))
            }
            if (
                current != null &&
                    current.accessible &&
                    !current.hidden &&
                    current.draft == null &&
                    !current.waitingForCheck &&
                    current.chat.none { it.pendingReview } &&
                    current.source == source &&
                    source.isNotBlank()
            ) {
                key(entry, current.course, source) {
                    VideoLessons(vm, current.course, source)
                }
            }
        }
    }
}

@Composable
private fun VideoLessons(vm: StudyModel, course: String, source: String) {
    val catalog = vm.semesters
    val picks by
        produceState<List<VideoMatch>>(emptyList(), catalog, course, source) {
            value = withContext(Dispatchers.Default) { videoMatches(catalog, course, source) }
        }
    val top = picks.firstOrNull() ?: return
    var open by remember { mutableStateOf(false) }
    Link("从「" + top.term + "」找讲义和练习") { open = !open }
    if (open) {
        Caption("按校对文字在本机找到了这些小节。可看讲义，也可直接做题。")
        for (p in picks) {
            Label(p.title + " " + p.lesson + " · " + p.topic + if (p.elective) "（选学）" else "", 16)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LightAction("看 " + p.lesson + " 讲义", Modifier.weight(1f)) {
                    vm.go(Place.SEMESTER, p.course, p.lesson)
                }
                LightAction("练 " + p.lesson, Modifier.weight(1f)) {
                    vm.go(Place.TRIAL, p.course, p.lesson)
                }
            }
        }
        Link("不相关，收起") { open = false }
    }
}
