package cn.shiwen.study

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.media.MediaDataSource
import android.media.MediaPlayer
import android.view.Surface
import android.view.TextureView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import kotlinx.coroutines.*

private class ClassPlayer(private val archive: VideoArchive, private val part: VideoSegment) :
    TextureView.SurfaceTextureListener {
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    private var source: MediaDataSource? = null
    var duration by mutableLongStateOf(part.duration.coerceAtLeast(1))
    var position by mutableLongStateOf(0L)
    var ratio by mutableFloatStateOf(16f / 9f)
    var ready by mutableStateOf(false)
    var playing by mutableStateOf(false)
    var error by mutableStateOf(false)
    var stopAt: Long? = null
    var muted by mutableStateOf(false)

    fun toggleMute(mute: Boolean) {
        muted = mute
        val volume = if (mute) 0f else 1f
        if (ready) player?.setVolume(volume, volume)
    }

    fun seek(ms: Long) {
        position = ms.coerceIn(0, duration)
        if (ready) player?.seekTo(position, MediaPlayer.SEEK_CLOSEST)
    }

    fun play(from: Long, to: Long?) {
        if (!ready) return
        stopAt = to
        seek(from)
        player?.start()
        playing = true
    }

    fun pause() {
        if (ready && playing) runCatching { player?.pause() }
        playing = false
    }

    fun tick() {
        if (!playing || !ready) return
        position = player?.currentPosition?.toLong() ?: position
        if (stopAt?.let { position >= it } == true) pause()
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        runCatching {
            val input = archive.source(part)
            source = input
            val p = MediaPlayer()
            player = p
            surface = Surface(texture)
            p.setSurface(surface)
            p.setDataSource(input)
            p.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) ratio = w.toFloat() / h
            }
            p.setOnErrorListener { _, _, _ ->
                error = true
                ready = false
                playing = false
                true
            }
            p.setOnCompletionListener {
                playing = false
                position = duration
            }
            p.setOnPreparedListener { media ->
                if (media === player) {
                    duration = media.duration.toLong().coerceAtLeast(1)
                    ready = true
                    toggleMute(muted)
                    seek(position)
                }
            }
            p.prepareAsync()
        }
            .onFailure { error = true }
    }

    fun release() {
        ready = false
        playing = false
        runCatching { player?.release() }
        player = null
        surface?.release()
        surface = null
        source?.close()
        source = null
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        release()
        return true
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, w: Int, h: Int) = Unit

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}

@Composable
internal fun VideoReview(
    vm: StudyModel,
    s: Shelf,
    r: Route,
    archive: VideoArchive,
    initial: VideoLecture,
) {
    var video by remember { mutableStateOf(initial) }
    val first =
        video.marks.firstOrNull { it.id == r.incoming }
            ?: video.marks.firstOrNull { it.type == "疑问" }
            ?: video.marks.firstOrNull()
    var partId by remember {
        mutableStateOf(first?.part ?: video.parts.firstOrNull()?.id.orEmpty())
    }
    var pointId by remember { mutableStateOf(first?.id.orEmpty()) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    var more by remember { mutableIntStateOf(8) }
    var parts by remember { mutableStateOf(video.marks.isEmpty()) }
    val section = video.parts.firstOrNull { it.id == partId }
    val point = video.marks.firstOrNull { it.id == pointId }
    val actual = video.marks.count { it.type != "画面变化" }
    fun focus(id: String, b: String = "") {
        if (editing || busy) {
            vm.notice("请先保存或放弃本次校对。")
            return
        }
        partId = id
        pointId = b
    }
    FlowPage(
        vm,
        "课堂回看",
        actions = {
            if (!video.ended)
                Link("接着录") {
                    if (!editing && !busy) vm.replace(Place.LIVE, video.id, "video")
                }
        },
    ) {
        Head(video.title)
        Caption(formatTime(video.created) + " · 回放 " + stamp(video.duration) + " · 仅本机")
        if (video.timingWarning)
            Notice(
                "录制计时约 " + stamp(video.capturedMs) + "，与文件时间轴有差异。标记按所在段估算定位，请对照关键帧，必要时调整回看范围。",
                tone = Sand,
            )
        if (!video.ended) Notice("上次录制未完成。已保留写入的片段，末段可能不完整；接着录会另开一段。", tone = Sand)
        Label("这节课标了 $actual 处")
        if (actual != video.marks.size)
            Caption("另有 " + (video.marks.size - actual) + " 处画面变化候选，可能包括镜头晃动。")
        video.marks.take(more).forEach { b ->
            Row(
                Modifier.fillMaxWidth()
                    .clip(Mini)
                    .background(if (b.id == pointId) Bud else PaperWhite)
                    .clickable { focus(b.part, b.id) }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                key(b.id, video.rev) { BookmarkImage(archive, b) }
                Column(Modifier.weight(1f)) {
                    Label(
                        stamp(video.time(b)) +
                            " · " +
                            b.type +
                            if (b.page > 0) " · 第 " + b.page + " 页" else "",
                        15,
                    )
                    Caption(
                        b.note
                            .ifBlank { b.board.ifBlank { b.caption.ifBlank { "回到这一步" } } }
                            .take(46),
                    )
                }
            }
        }
        if (video.marks.size > more) Link("再看 8 处") { more += 8 }
        Link(if (parts) "收起分段" else "分段回看 · " + video.parts.size + " 段") { parts = !parts }
        if (parts)
            video.parts.forEachIndexed { i, p ->
                val at = video.offset(p.id)
                LineItem(
                    "第 " + (i + 1) + " 段 · " + stamp(at) + " 至 " + stamp(at + p.duration),
                    Icons.Outlined.PlayCircle,
                    p.reason +
                        " · " +
                        (if (p.audio) "含声音" else "无声") +
                        if (p.timingDifference >= 1000)
                            " · 录制约 " + stamp(p.capturedMs ?: p.duration)
                        else "",
                ) {
                    focus(p.id)
                }
            }
        if (section != null)
            key(section.id) {
                val player = remember { ClassPlayer(archive, section) }
                val mark = remember(point?.id) { mutableStateOf(point) }
                val selected = mark.value
                val range = selected?.window(player.duration)
                val start = video.offset(section.id)
                LaunchedEffect(point?.id) {
                    player.pause()
                    player.toggleMute(selected?.muted ?: false)
                    player.seek(range?.start ?: 0)
                }
                DisposableEffect(player) { onDispose { player.release() } }
                LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { player.pause() }
                LaunchedEffect(player.playing) {
                    while (player.playing) {
                        delay(100)
                        player.tick()
                    }
                }
                if (section.bytes <= 0 || player.error) Notice("本段无法播放。仍可整理已存关键帧和文字。", tone = Sand)
                else {
                    AndroidView(
                        factory = { TextureView(it).apply { surfaceTextureListener = player } },
                        modifier =
                            Modifier.align(Alignment.CenterHorizontally)
                                .heightIn(max = 320.dp)
                                .aspectRatio(player.ratio)
                                .clip(Mini)
                                .background(Night)
                                .semantics { contentDescription = "课堂录像回放" },
                    )
                    Caption(
                        "课堂位置 " +
                            stamp(start + player.position) +
                            " · " +
                            if (section.audio) "含声音" else "无声录像",
                    )
                    Slider(
                        value = player.position.toFloat(),
                        onValueChange = {
                            player.pause()
                            player.seek(it.toLong())
                        },
                        valueRange = 0f..player.duration.toFloat(),
                        enabled = player.ready,
                        modifier = Modifier.semantics { contentDescription = "录像位置" },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Action(
                            if (player.playing) "暂停回看"
                            else if (selected != null) "回放选段" else "从头播放",
                            Modifier.weight(1f),
                            enabled = player.ready,
                        ) {
                            if (player.playing) player.pause()
                            else player.play(range?.start ?: 0, range?.end)
                        }
                        LightAction(
                            "此处补记",
                            Modifier.weight(1f),
                            enabled = player.ready && !busy && !editing,
                        ) {
                            if (video.marks.size >= 500) {
                                vm.notice("标记已达上限")
                                return@LightAction
                            }
                            player.pause()
                            val b = VideoBookmark(section.id, player.position, "补记", 0, "")
                            busy = true
                            vm.job {
                                try {
                                    val image = runCatching {
                                        archive.retrieve(section, b.at)
                                    }
                                        .getOrNull()
                                    val bytes = image?.let {
                                        withContext(Dispatchers.Default) { Paper.jpg(it) }
                                    }
                                    video =
                                        archive.update(video.withMark(b), bytes?.let { b.id to it })
                                    pointId = b.id
                                } finally {
                                    busy = false
                                }
                            }
                        }
                    }
                    if (selected != null && range != null) {
                        if (selected.at - range.start > 3000 && selected.at < range.end)
                            Link("从标记前 3 秒播放") {
                                if (player.ready) player.play(selected.at - 3000, range.end)
                            }
                        Caption("默认从标记前 60 秒到后 30 秒，遇到暂停自动截断。")
                        Label(
                            "调整回看范围 · " +
                                stamp(start + range.start) +
                                " 至 " +
                                stamp(start + range.end),
                            15,
                        )
                        RangeSlider(
                            value = range.start.toFloat()..range.end.toFloat(),
                            onValueChange = {
                                val lo = it.start.toLong().coerceIn(0, player.duration - 1)
                                val hi = it.endInclusive.toLong().coerceIn(lo + 1, player.duration)
                                mark.value = selected.copy(range = Clip(lo, hi), caption = "")
                                editing = true
                            },
                            valueRange = 0f..player.duration.toFloat(),
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "录像回看范围" },
                        )
                        Caption("改变范围会清空本处字幕草稿，保存前可放弃修改。")
                        if (section.audio)
                            Toggle("此处回放静音", selected.muted) {
                                if (!busy) {
                                    mark.value = selected.copy(muted = it)
                                    player.toggleMute(it)
                                    editing = true
                                }
                            }
                    }
                    ExportVideo(vm, archive, section)
                }
                if (selected != null && point != null)
                    key(point.id) {
                        VideoEvidence(
                            vm,
                            s,
                            r,
                            archive,
                            video,
                            section,
                            point,
                            mark,
                            position = {
                                player.pause()
                                player.position
                            },
                            editing = editing,
                            setEdit = { editing = it },
                            busy = busy,
                            setBusy = { busy = it },
                            save = { next ->
                                video = next
                                editing = false
                                if (next.marks.none { it.id == point.id }) pointId = ""
                            },
                        )
                    }
            }
        Link("删除这节录像", color = Red) { if (!busy) delete = true }
    }
    if (delete)
        DeleteVideos(vm, s, archive, listOf(video), false, { delete = false }) {
            if (vm.route.nonce == r.nonce) {
                if (r.incoming.isNotBlank()) vm.home(Place.LIBRARY) else vm.back()
            }
        }
}

@Composable
private fun ExportVideo(vm: StudyModel, archive: VideoArchive, part: VideoSegment) {
    val context = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    val destination =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("video/mp4")) { uri
            ->
            if (uri != null)
                vm.job {
                    withContext(Dispatchers.IO) {
                        checkNotNull(context.contentResolver.openOutputStream(uri)).use { stream ->
                            archive.export(part, stream)
                        }
                    }
                    vm.notice("已导出原始录像")
                }
        }
    Link("导出本段原始录像") { confirm = true }
    if (confirm)
        Confirm(
            "导出未经处理的原片？",
            "会导出这一整段。选段、静音和关键帧遮挡不会改变原片。请确认有权另存此文件。",
            "已确认，导出原片",
            close = { confirm = false },
        ) {
            destination.launch("课堂-" + part.id.take(8) + ".mp4")
        }
}

@Composable
private fun VideoEvidence(
    vm: StudyModel,
    s: Shelf,
    r: Route,
    archive: VideoArchive,
    v: VideoLecture,
    part: VideoSegment,
    point: VideoBookmark,
    mark: MutableState<VideoBookmark?>,
    position: () -> Long,
    editing: Boolean,
    setEdit: (Boolean) -> Unit,
    busy: Boolean,
    setBusy: (Boolean) -> Unit,
    save: (VideoLecture) -> Unit,
) {
    val ctx = LocalContext.current
    val b = mark.value ?: return
    // Removing a generated note must not leave its source mark undeletable.
    val linked = b.entries.filter { s.entry(it) != null }
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    val area = b.box
    var changed by remember { mutableStateOf(false) }
    var checked by remember(b.board, b.caption, b.frame, b.note, b.range) { mutableStateOf(false) }
    var permit by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    var candidate by remember { mutableStateOf("") }
    var fromAudio by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    val words =
        listOf(b.board.trim(), b.caption.trim()).filter { it.isNotBlank() }.joinToString("\n")
    val prompt = b.note.trim().ifBlank { "请只解释这一步，再给我一道不同的练习。" }
    LaunchedEffect(point.id) {
        val original = archive.image(point)
        if (!changed) frame = original
    }
    fun patch(fresh: VideoBookmark) {
        mark.value = fresh
        setEdit(true)
        checked = false
    }
    fun select(box: cn.shiwen.core.Box?) {
        if (busy) return
        patch(b.copy(box = box))
        if (!fromAudio) candidate = ""
    }
    LaunchedEffect(b.range, b.muted) {
        if (fromAudio) candidate = ""
        checked = false
    }
    fun changeFrame(image: Bitmap, ms: Long = b.frame) {
        frame = image
        changed = true
        candidate = ""
        patch(b.copy(frame = ms, board = "", box = null))
        status = "已更新关键帧。请对照画面重新校对板书。"
    }
    fun task(message: String, action: suspend () -> Unit) {
        if (busy) return
        setBusy(true)
        status = message
        vm.job {
            try {
                action()
                if (status == message) status = ""
            } catch (_: Exception) {
                status = "未能完成。请检查本机空间、换一帧或手工校对。"
            } finally {
                setBusy(false)
            }
        }
    }
    suspend fun commit(next: VideoBookmark, bytes: ByteArray?) {
        val saved =
            archive.update(v.withMark(next), if (changed && bytes != null) b.id to bytes else null)
        mark.value = next
        changed = false
        save(saved)
    }
    val image = frame
    Label("关键帧 · " + stamp(v.offset(b.part) + b.frame))
    if (image != null) {
        Markable(
            image,
            area,
            onSelect = ::select,
        )
        Caption("框出变量或推导。裁剪、遮挡和换帧只影响关键帧，会清空本处板书草稿。原片不变。")
        area?.let { box ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LightAction("只保留框内", Modifier.weight(1f), enabled = !busy) {
                    changeFrame(Paper.crop(image, box))
                }
                LightAction("遮挡框内", Modifier.weight(1f), enabled = !busy) {
                    val copy = image.copy(Bitmap.Config.ARGB_8888, true)
                    android.graphics
                        .Canvas(copy)
                        .drawRect(
                            box.x * copy.width - 1,
                            box.y * copy.height - 1,
                            (box.x + box.w) * copy.width + 1,
                            (box.y + box.h) * copy.height + 1,
                            android.graphics.Paint(),
                        )
                    changeFrame(copy)
                }
            }
            Link("取消选区") { select(null) }
        }
    } else Caption("没有可用的画面，可从回放重选或手工补记。")
    if (part.bytes > 0)
        LightAction("用回放当前帧", Modifier.fillMaxWidth(), enabled = !busy) {
            val at = position()
            task("正在读取画面…") { changeFrame(archive.retrieve(part, at), at) }
        }
    if (image != null)
        LightAction(
            if (area == null) "本机识别板书" else "识别选区",
            Modifier.fillMaxWidth(),
            enabled = !busy,
        ) {
            task("正在本机识别…") {
                val text =
                    withContext(Dispatchers.Default) {
                        readVideoBoard(ctx, image, area)
                    }
                if (text.isBlank())
                    status = if (area == null) "这帧看不清，请重选或手工抄写。" else "选区看不清，请重新框选或手工抄写。"
                else {
                    candidate = text.take(3000)
                    fromAudio = false
                }
            }
        }
    if (part.audio && !b.muted && part.bytes > 0)
        LightAction("本机转写选段", Modifier.fillMaxWidth(), enabled = !busy) {
            val range = b.window(part.duration)
            if (range.length > 600000) status = "请将转写范围缩短至十分钟以内。"
            else
                task("本机转写中…") {
                    val lines =
                        archive.source(part).use { data ->
                            LocalVideo.captions(ctx, data, SectionTime(range.start, range.end))
                        }
                    candidate = lines.joinToString("。") { it.text }.take(5000)
                    fromAudio = true
                }
        }
    Caption("手写公式识别可能有误，请逐个核对符号。读不清时请重新取帧。")
    if (status.isNotBlank()) Caption(status)
    if (candidate.isNotBlank())
        Panel(bg = Bud) {
            Label((if (fromAudio) "字幕" else "板书") + "候选 · 尚未校对", 15)
            Body(candidate)
            Link("放入校对框") {
                patch(if (fromAudio) b.copy(caption = candidate) else b.copy(board = candidate))
                candidate = ""
            }
            Link("不用这次识别") { candidate = "" }
        }
    Field(
        b.board,
        { if (!busy) patch(b.copy(board = it)) },
        "板书原文",
        "写下前后两行，保留符号和条件",
        lines = 2,
        max = 3000,
    )
    Field(
        b.caption,
        { if (!busy) patch(b.copy(caption = it)) },
        "本段字幕",
        "按听见的内容修改",
        lines = 2,
        max = 5000,
    )
    Field(
        b.note,
        { if (!busy) patch(b.copy(note = it)) },
        "这一刻的疑问或笔记",
        "两行之间省了哪一步？",
        lines = 2,
        max = 600,
    )
    Field(
        if (b.page == 0) "" else b.page.toString(),
        { if (!busy) patch(b.copy(page = it.toIntOrNull()?.coerceIn(0, 9999) ?: 0)) },
        "对应课件页",
        "未设",
        max = 4,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LightAction("保存校对", Modifier.weight(1f), enabled = !busy && editing) {
            task("正在保存…") {
                val bytes =
                    if (changed && image != null)
                        withContext(Dispatchers.Default) { Paper.jpg(image) }
                    else null
                commit(b, bytes)
                status = "已保存本处校对"
            }
        }
        if (editing)
            Link("放弃修改") {
                task("正在还原…") {
                    frame = archive.image(point)
                    changed = false
                    checked = false
                    candidate = ""
                    mark.value = point
                    setEdit(false)
                }
            }
    }
    if (b.type == "作业") key(b.id) { ClassReminder(vm, s, v, b, busy || editing) }
    Toggle("我已核对上述原文", checked, "对照画面或声音，确认文字和符号。") {
        if (!busy && words.isNotBlank()) checked = it
    }
    Action(
        "用这一步提问和练习",
        Modifier.fillMaxWidth(),
        enabled = !busy && checked && words.isNotBlank() && linked.size < 80,
    ) {
        permit = false
        dialog = "send"
    }
    linked.forEachIndexed { i, id ->
        Link("回到第 " + (i + 1) + " 次提问与练习") { if (!editing && !busy) vm.item(id) }
    }
    if (linked.isEmpty()) Link("删除这处标记", color = Red) { if (!busy) dialog = "delete" }
    if (dialog == "delete")
        Confirm(
            "删除这处标记？",
            "删除此处关键帧、笔记和校对，保留原始录像。",
            "确认删除标记",
            danger = true,
            close = { dialog = "" },
        ) {
            task("正在删除…") {
                save(
                    archive.update(
                        v.copy(marks = v.marks.filterNot { it.id == b.id }),
                        remove = b.id,
                    ),
                )
            }
        }
    if (dialog == "send")
        AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Head("核对要带入的内容", 20) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Label(prompt)
                    Body(words)
                    if (!permit && image != null)
                        Image(
                            image.asImageBitmap(),
                            "已核对的画面",
                            Modifier.fillMaxWidth().heightIn(max = 180.dp),
                        )
                    Toggle(
                        "已获许可，只另存可联网提问的文字",
                        permit,
                        if (permit) "不附带图片、声音或视频。实际发送前仍需单独预览并同意。普通资料可能进入备份。"
                        else "默认保密，画面和校对文字仅用于本机学习。",
                    ) {
                        permit = it
                    }
                }
            },
            confirmButton = {
                Link(if (permit) "只存文字并继续" else "仅本机保存并继续") {
                    dialog = ""
                    task("正在加入资料库…") {
                        val bytes = image?.let {
                            withContext(Dispatchers.Default) { Paper.jpg(it) }
                        }
                        val entry =
                            Entry(
                                course = v.title,
                                question = prompt,
                                source = words,
                                protected = !permit,
                                anchor =
                                    Anchor(
                                        image = if (!permit && bytes != null) uid() else "",
                                        box = if (!permit && bytes != null) area else null,
                                        fileLabel =
                                            "课堂视频 · " +
                                                stamp(v.time(b)) +
                                                if (b.page > 0) " · 第 " + b.page + " 页" else "",
                                    ),
                            )
                        commit(b.copy(entries = linked + entry.id), bytes)
                        vm.store.insert(entry, if (permit) null else bytes)
                        if (vm.route.nonce == r.nonce) vm.item(entry.id)
                    }
                }
            },
            dismissButton = { Link("返回校对") { dialog = "" } },
        )
}
