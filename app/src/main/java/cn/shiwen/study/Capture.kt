package cn.shiwen.study

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import cn.shiwen.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlinx.coroutines.*

@Composable
fun Markable(
    bitmap: Bitmap,
    box: Box?,
    covered: Boolean = false,
    other: List<Box> = emptyList(),
    onSelect: ((Box) -> Unit)? = null,
) {
    var moving by remember(bitmap) { mutableStateOf<Box?>(null) }
    val r = moving ?: box
    val update by rememberUpdatedState(onSelect)
    Box(
        Modifier.fillMaxWidth()
            .clip(Mini)
            .background(Mist)
            .aspectRatio(bitmap.width.toFloat() / bitmap.height)
            .then(
                if (onSelect == null) Modifier
                else
                    Modifier.pointerInput(bitmap) {
                        var from = Offset.Zero
                        detectDragGestures(
                            onDragStart = { from = it },
                            onDragCancel = { moving = null },
                            onDragEnd = {
                                moving
                                    ?.takeIf { it.w > .02f && it.h > .008f }
                                    ?.let { update?.invoke(it) }
                                moving = null
                            },
                        ) { change, _ ->
                            change.consume()
                            if (
                                change.position.x !in 0f..size.width.toFloat() ||
                                    change.position.y !in 0f..size.height.toFloat()
                            ) {
                                moving = null
                                return@detectDragGestures
                            }
                            val x1 = (from.x / size.width).coerceIn(0f, 1f)
                            val y1 = (from.y / size.height).coerceIn(0f, 1f)
                            val x2 = (change.position.x / size.width).coerceIn(0f, 1f)
                            val y2 = (change.position.y / size.height).coerceIn(0f, 1f)
                            moving = Box(minOf(x1, x2), minOf(y1, y2), abs(x2 - x1), abs(y2 - y1))
                        }
                    },
            )
            .semantics {
                contentDescription =
                    if (covered) "已遮挡选区的材料" else if (r == null) "材料原页" else "材料原页与标记选区"
            },
    ) {
        Image(
            bitmap.asImageBitmap(),
            null,
            Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
        )
        if (r != null || other.isNotEmpty())
            Canvas(Modifier.matchParentSize()) {
                for (rect in other + listOfNotNull(r)) {
                    val tl = Offset(size.width * rect.x, size.height * rect.y)
                    val wh = Size(size.width * rect.w, size.height * rect.h)
                    drawRect(if (covered) Night else Color(0x55FFC74D), tl, wh)
                    drawRect(
                        if (covered) Night else Color(0xFFD76321),
                        tl,
                        wh,
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
    }
}

@Composable
fun StoredPage(vm: StudyModel, e: Entry, covered: Boolean = false, open: (() -> Unit)? = null) {
    if (!e.accessible || e.anchor.image.isBlank()) return
    var failure by remember(e.id) { mutableStateOf(false) }
    val bm by
        produceState<Bitmap?>(null, e.anchor.image) {
            value =
                runCatching {
                    withContext(Dispatchers.IO) {
                        val bytes = vm.store.db.read(e.anchor.image)
                        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                }
                    .getOrElse {
                        failure = true
                        null
                    }
        }
    if (failure) Notice("图片原件无法打开。已保留文字记录。", tone = Sand)
    else
        bm?.let { image ->
            Column(if (open != null) Modifier.clickable(onClick = open) else Modifier) {
                Markable(image, e.anchor.box, covered, e.anchor.masks)
            }
        } ?: LinearProgressIndicator(Modifier.fillMaxWidth())
}

@Composable
fun Handwriting(done: (Bitmap) -> Unit, close: () -> Unit, answer: Boolean = false) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var path by remember { mutableStateOf(emptyList<Offset>()) }
    AlertDialog(
        onDismissRequest = close,
        containerColor = PaperWhite,
        title = { Head("手写一页", 20) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Caption(if (answer) "在下方画图或写推导，图片将随这次作答保存在本机。" else "在下方写下公式或画图。保存后可以圈出想问的位置。")
                Canvas(
                    Modifier.fillMaxWidth()
                        .aspectRatio(.94f)
                        .clip(Mini)
                        .background(Milk)
                        .semantics { contentDescription = "手写区域" }
                        .pointerInput(Unit) {
                            fun norm(o: Offset) = Offset(o.x / size.width, o.y / size.height)
                            detectDragGestures(
                                onDragStart = { path = listOf(norm(it)) },
                                onDragEnd = {
                                    if (path.size > 1) strokes.add(path)
                                    path = emptyList()
                                },
                                onDragCancel = { path = emptyList() },
                            ) { change, _ ->
                                change.consume()
                                path = path + norm(change.position)
                            }
                        },
                ) {
                    for (i in 1..12) drawLine(
                        Mist,
                        Offset(0f, i * size.height / 13),
                        Offset(size.width, i * size.height / 13),
                        1f,
                    )
                    for (segment in strokes + listOf(path)) segment.zipWithNext { a, b ->
                        drawLine(
                            Ink,
                            Offset(a.x * size.width, a.y * size.height),
                            Offset(b.x * size.width, b.y * size.height),
                            2.dp.toPx(),
                            StrokeCap.Round,
                        )
                    }
                }
                Link("撤回一笔") { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
            }
        },
        confirmButton = {
            Action("用这页", enabled = strokes.isNotEmpty()) {
                val b = createBitmap(1128, 1200)
                val c = android.graphics.Canvas(b)
                c.drawColor(android.graphics.Color.WHITE)
                val p =
                    android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.BLACK
                        strokeWidth = 7f
                        strokeCap = android.graphics.Paint.Cap.ROUND
                    }
                strokes.forEach { seq ->
                    seq.zipWithNext { a, d ->
                        c.drawLine(a.x * 1128, a.y * 1200, d.x * 1128, d.y * 1200, p)
                    }
                }
                done(b)
            }
        },
        dismissButton = { Link("取消", onClick = close) },
    )
}

@SuppressLint("MissingPermission")
private suspend fun say(ctx: Context, finish: AtomicBoolean): String =
    withContext(Dispatchers.IO) {
        require(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
        if (LectureService.state.value.busy) error("请先结束课堂录音")
        val min =
            AudioRecord.getMinBufferSize(
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
        val mic =
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                16000,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(min, 16000),
            )
        val out = ByteArrayOutputStream()
        try {
            mic.startRecording()
            val buffer = ByteArray(3200)
            while (isActive && !finish.get() && out.size() < 640000) {
                val n = mic.read(buffer, 0, buffer.size)
                require(n > 0)
                out.write(buffer, 0, n)
            }
        } finally {
            runCatching { mic.stop() }
            mic.release()
        }
        ensureActive()
        LocalMedia.transcribe(ctx, out.toByteArray())
    }

@Composable
fun Dictate(vm: StudyModel, add: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val stop = remember { AtomicBoolean(false) }
    var listening by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    val paste by rememberUpdatedState(add)
    fun start() {
        if (LectureService.state.value.busy) {
            vm.notice("录课时请用文字标记，避免中断录音。")
            return
        }
        stop.set(false)
        listening = true
        job = scope.launch {
            try {
                val result = say(ctx, stop)
                if (result.isBlank()) vm.notice("没听清，请换个安静的位置或输入文字。") else paste(result)
            } catch (_: CancellationException) {} catch (_: Exception) {
                vm.notice("麦克风或本机识别不可用，请输入文字。")
            } finally {
                listening = false
                job = null
            }
        }
    }
    val permission =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (it) start() else vm.notice("未录音，仍可手输或手写。")
        }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        stop.set(true)
        job?.cancel()
    }
    if (listening)
        Link("停止并识别", color = Red) {
            stop.set(true)
            listening = false
        }
    else if (job != null) Caption("本机识别中")
    else Link("语音输入") { permission.launch(Manifest.permission.RECORD_AUDIO) }
}

@Composable
fun Capture(vm: StudyModel, r: Route, shelf: Shelf) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Page?>(null) }
    var pdf by remember { mutableStateOf<ByteArray?>(null) }
    var fileLabel by rememberSaveable { mutableStateOf("") }
    var box by remember { mutableStateOf<Box?>(null) }
    var masks by remember { mutableStateOf<List<Box>>(emptyList()) }
    var append by rememberSaveable { mutableStateOf(false) }
    val linked = if (r.opt == "mark") shelf.recording(r.id) else null
    if (r.opt == "mark" && linked == null) {
        FailurePane("找不到这节课", "原始录音已被移除，不能再关联到该时间点。", "返回") { vm.back() }
        return
    }
    var drawing by rememberSaveable { mutableStateOf(false) }
    var retain by rememberSaveable { mutableStateOf(true) }
    var keepPdf by rememberSaveable { mutableStateOf(false) }
    var course by rememberSaveable { mutableStateOf(linked?.title.orEmpty()) }
    var prompt by rememberSaveable { mutableStateOf(if (linked != null) r.incoming else "") }
    var text by rememberSaveable {
        mutableStateOf(if (linked == null) r.incoming.take(16000) else "")
    }
    var answer by rememberSaveable { mutableStateOf("") }
    var tip by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(if (r.opt == "cloze") Kind.CLOZE else Kind.NOTE) }
    var more by rememberSaveable { mutableStateOf(false) }
    var excerpt by rememberSaveable { mutableStateOf(false) }
    var localOnly by rememberSaveable { mutableStateOf(false) }
    var mode by rememberSaveable { mutableStateOf("现在解决") }
    var busy by remember { mutableStateOf("") }
    var warning by remember { mutableStateOf("") }
    var tmp by rememberSaveable { mutableStateOf("") }
    var started by rememberSaveable { mutableStateOf(false) }
    fun runHere(label: String, job: suspend () -> Unit) {
        if (busy.isNotBlank()) return
        warning = ""
        busy = label
        scope.launch {
            try {
                job()
            } catch (ex: CancellationException) {
                throw ex
            } catch (_: Exception) {
                warning = "未完成操作。请检查是否是可读的图片、PDF 或文字文件，大小不超过 24 MB。"
            } finally {
                busy = ""
            }
        }
    }
    fun clearSelection() {
        box = null
        masks = emptyList()
        append = false
    }
    fun replacePage(p: Page?, file: ByteArray? = null) {
        page = p
        fileLabel = ""
        pdf = file
        clearSelection()
        retain = true
        keepPdf = false
    }
    fun load(uri: Uri, mime: String? = null) =
        runHere("正在读取") {
            val bytes = withContext(Dispatchers.IO) { Paper.import(ctx, uri) }
            val displayName =
                withContext(Dispatchers.IO) {
                    runCatching {
                            ctx.contentResolver
                                .query(
                                    uri,
                                    arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
                                    null,
                                    null,
                                    null,
                                )
                                ?.use {
                                    if (it.moveToFirst()) it.getString(0) else ""
                                }
                        }
                        .getOrNull()
                        .orEmpty()
                        .filterNot { it.isISOControl() }
                        .takeLast(120)
                }
            if (
                (mime ?: ctx.contentResolver.getType(uri)).orEmpty().startsWith("text/") ||
                    displayName.substringAfterLast('.').lowercase() in setOf("md", "txt")
            ) {
                replacePage(null)
                text = bytes.decodeToString().take(16000)
                if (bytes.size > 16000) warning = "长文本最多导入前 16000 个字符，请检查内容。"
            } else {
                val result = withContext(Dispatchers.IO) { Paper.decode(ctx, bytes) }
                replacePage(result, bytes.takeIf { Paper.isPdf(it) })
            }
            fileLabel = displayName
        }
    val docs =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) load(uri) else warning = "已取消选择，当前输入仍保留。"
        }
    val album =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) load(uri) else warning = "已取消选择，仍可以手输材料。"
        }
    fun selectAlbum() {
        runCatching { album.launch("image/*") }.onFailure { warning = "未找到相册，可从文件导入。" }
    }
    fun choose() {
        runCatching {
            docs.launch(arrayOf("image/*", "application/pdf", "text/plain", "text/markdown"))
        }
            .onFailure { warning = "文件选择暂不可用，可直接粘贴文字。" }
    }
    val camera =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
            val f = File(tmp)
            if (
                f.parentFile?.canonicalFile == File(ctx.cacheDir, "capture").canonicalFile &&
                    f.name.startsWith("page-")
            ) {
                if (!ok) {
                    f.delete()
                    warning = "未拍照，你可以从相册导入或输入文字。"
                } else
                    runHere("正在读图") {
                        val result =
                            withContext(Dispatchers.IO) {
                                try {
                                    Paper.decode(
                                        ctx,
                                        f.inputStream().use { it.limited(24 * 1024 * 1024) },
                                    )
                                } finally {
                                    f.delete()
                                }
                            }
                        replacePage(result)
                    }
            }
        }
    fun openPhotoCamera() {
        runCatching {
            val f =
                File.createTempFile(
                    "page-",
                    ".jpg",
                    File(ctx.cacheDir, "capture").apply { mkdirs() },
                )
            tmp = f.absolutePath
            camera.launch(FileProvider.getUriForFile(ctx, ctx.packageName + ".camera", f))
        }
            .onFailure { warning = "设备没有可用相机。可以从相册导入，或手写一页。" }
    }
    // Declaring CAMERA for direct classroom recording also gates ACTION_IMAGE_CAPTURE.
    val cameraPermission =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            if (granted) openPhotoCamera() else warning = "相机未授权。可以从相册导入，或只写文字。"
        }
    fun photo() {
        if (
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
            openPhotoCamera()
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }
    LaunchedEffect(r.nonce) {
        if (!started) {
            started = true
            when {
                r.uri != null -> load(r.uri)
                r.opt == "file" -> choose()
                r.opt == "photo" -> photo()
            }
        }
    }
    val effectiveKind = if (kind == Kind.COVER && (page == null || !retain)) Kind.NOTE else kind
    val valid =
        if (excerpt) text.isNotBlank() || (page != null && retain)
        else
            when (effectiveKind) {
                Kind.CLOZE ->
                    answer.isNotBlank() &&
                        text.contains(answer.trim()) &&
                        text.trim() != answer.trim()
                Kind.COVER -> page != null && box != null
                else -> prompt.isNotBlank() || text.isNotBlank() || (page != null && retain)
            }
    fun save() {
        val bm = page
        val usePhoto = retain && bm != null
        val chosen = if (usePhoto && keepPdf) pdf else null
        val anchor =
            Anchor(
                image = if (usePhoto) uid() else "",
                fileLabel = if (usePhoto || page == null) fileLabel else "",
                document = if (chosen != null) uid() else "",
                box = if (usePhoto) box else null,
                page = bm?.number ?: 1,
                pageCount = bm?.total ?: 1,
                masks = if (usePhoto) masks else emptyList(),
                recording = linked?.id.orEmpty(),
                markMs = if (linked == null) 0 else r.n.toLong(),
                classroom =
                    linked?.let {
                        ClassMarker(
                            if (usePhoto) "板书" else "疑问",
                            part = it.gaps.count { g -> g < r.n },
                        )
                    },
            )
        val q =
            if (excerpt) text.trim().take(60).ifBlank { "第 ${anchor.page} 页摘录" }
            else
                when (effectiveKind) {
                    Kind.CLOZE -> text.trim().replace(answer.trim(), "［　　　］")
                    Kind.COVER -> prompt.trim().ifBlank { "被遮住的部分写了什么？" }
                    else ->
                        prompt.trim().ifBlank {
                            if (page != null) "第 ${anchor.page} 页，刚刚没听懂" else text.trim().take(60)
                        }
                }
        val item =
            Entry(
                    kind = effectiveKind,
                    course = course.trim().ifBlank { "我的学习" },
                    source = text.trim(),
                    answer = if (excerpt) "" else answer.trim(),
                    question = q,
                    hint = if (excerpt) "" else tip.trim(),
                    anchor = anchor,
                    hidden = mode == "只存档",
                    protected = localOnly,
                )
                .let {
                    if (mode == "明天复测") it.plan(Origin.PERSONAL, vm.today + 1) else it
                }
        busy = "正在加密保存"
        vm.job {
            try {
                val bytes =
                    if (usePhoto) withContext(Dispatchers.Default) { Paper.jpg(bm!!.bitmap) }
                    else null
                insert(item, bytes, chosen)
                if (vm.route.nonce == r.nonce) {
                    if (linked != null) {
                        vm.back()
                        vm.notice("已保留同一刻的课堂标记和材料")
                    } else if (mode == "现在解决") {
                        vm.replace(Place.ITEM, item.id)
                        vm.notice(
                            "已存到资料库 · " +
                                (if (localOnly) "仅本机" else item.course) +
                                if (usePhoto) " · 第 ${anchor.page} 页" else "",
                        )
                    } else vm.back()
                }
                if (mode != "现在解决") vm.notice(if (mode == "只存档") "已保存到资料库的已存档分组" else "已加入明天的复习")
            } finally {
                busy = ""
            }
        }
    }
    val hasInput = page != null || pdf != null || busy.isNotEmpty() || drawing || prompt.isNotEmpty() ||
        text.isNotEmpty() || answer.isNotEmpty() || tip.isNotEmpty() || course.isNotEmpty() ||
        r.opt.isNotBlank() || linked != null || r.incoming.isNotEmpty() || r.uri != null
    DisposableEffect(r.nonce, hasInput) {
        if (hasInput) vm.captureDraft = r.nonce
        onDispose { if (vm.captureDraft == r.nonce) vm.captureDraft = null }
    }
    var leave by remember { mutableStateOf(false) }
    fun leaveCapture() {
        if (busy.isNotBlank()) vm.notice("正在处理，请稍后再返回。")
        else if (hasInput) leave = true
        else vm.back()
    }
    androidx.activity.compose.BackHandler(hasInput) { leaveCapture() }
    if (leave) AlertDialog(
        onDismissRequest = { leave = false },
        title = { Head("离开学习眼？", 21) },
        text = { Body("未保存的内容将丢失。") },
        confirmButton = { Link("放弃输入", color = Red) { vm.back() } },
        dismissButton = { Link("继续编辑") { leave = false } },
    )
    FlowPage(
        vm,
        if (r.opt == "cloze") "制一张学习卡" else "学习眼",
        onBack = { leaveCapture() },
        footer = {
            Foot {
                Action(
                    if (busy.isNotEmpty()) busy
                    else if (excerpt) "保存摘录到资料库"
                    else
                        when (mode) {
                            "只存档" -> "保存到资料库"
                            "明天复测" -> "保存并安排明天复测"
                            else -> "保存并继续学习"
                        },
                    Modifier.fillMaxWidth(),
                    enabled = valid && busy.isEmpty(),
                ) {
                    save()
                }
            }
        },
    ) {
        if (!hasInput) {
            val owner = shelf.desk.pages.firstOrNull()?.id
            val active = remember(shelf) { owner?.let { StudyTasks(shelf).entry(it) } }
            if (active != null) Link("回到学习任务") { vm.enterTask(active) }
        }
        Head(if (page == null) "哪一行没听懂？" else "圈出想问的那一行", 21)
        if (linked != null)
            Notice(
                "${linked.title}  ·  ${stamp(r.n.toLong())}\n本页将关联到此时的录音。离开应用拍照时，按你选择的锁屏规则决定是否暂停。",
                "课堂标记",
            )
        else Caption("选一份材料，或直接在下方输入。保存后可从资料库找回。")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightAction(
                "相册",
                Modifier.weight(1f),
                Icons.Outlined.PhotoLibrary,
                enabled = busy.isEmpty(),
            ) {
                selectAlbum()
            }
            LightAction(
                "拍照",
                Modifier.weight(1f),
                Icons.Outlined.CameraAlt,
                enabled = busy.isEmpty(),
            ) {
                photo()
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LightAction(
                "文件 / PDF",
                Modifier.weight(1f),
                Icons.Outlined.FileOpen,
                enabled = busy.isEmpty(),
            ) {
                choose()
            }
            LightAction("手写", Modifier.weight(1f), Icons.Outlined.Draw, enabled = busy.isEmpty()) {
                drawing = true
            }
        }
        if (
            linked == null &&
                page == null &&
                prompt.isBlank() &&
                text.isBlank() &&
                answer.isBlank() &&
                tip.isBlank() &&
                busy.isBlank() &&
                (r.opt.isBlank() || r.opt == "ink")
        )
            BlankDraft(vm, course, r.opt == "ink")
        if (fileLabel.isNotBlank()) Caption("已选 · " + fileLabel)
        if (warning.isNotBlank()) Notice(warning, tone = Sand)
        if (busy.isNotBlank()) LinearProgressIndicator(Modifier.fillMaxWidth())
        page?.let { p ->
            Panel(gap = 9, pad = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Label("第 ${p.number} / ${p.total} 页", 15, modifier = Modifier.weight(1f))
                    if (p.total > 1 && busy.isEmpty()) {
                        fun show(n: Int) =
                            runHere("正在翻页") {
                                page = withContext(Dispatchers.IO) { Paper.decode(ctx, pdf!!, n) }
                                clearSelection()
                            }
                        if (p.number > 1) Link("上一页") { show(p.number - 1) }
                        if (p.number < p.total) Link("下一页") { show(p.number + 1) }
                    }
                    if (busy.isEmpty()) {
                        if (pdf == null)
                            IconTouch(Icons.Outlined.RotateRight, "向右旋转照片") {
                                val rotated =
                                    Bitmap.createBitmap(
                                        p.bitmap,
                                        0,
                                        0,
                                        p.bitmap.width,
                                        p.bitmap.height,
                                        android.graphics.Matrix().apply { postRotate(90f) },
                                        true,
                                    )
                                page = p.copy(bitmap = rotated)
                                clearSelection()
                                warning = "图片已旋转，请重新圈选。"
                            }
                        IconTouch(Icons.Outlined.Close, "移除原图") { replacePage(null) }
                    }
                }
                var browse by remember(p.bitmap) { mutableStateOf(false) }
                Caption(if (browse) "上下滑动浏览原页。" else "拖动框选一行，滑出图片松手可取消。")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Link(if (browse) "切回圈选" else "滑动浏览") { browse = !browse }
                    AdjustRegion(p.bitmap, if (append) null else box, busy.isNotBlank()) { rect ->
                        if (append && masks.size < 11) box?.let { masks = masks + it }
                        box = rect
                        append = false
                    }
                }
                Markable(
                    p.bitmap,
                    box,
                    other = masks,
                    onSelect =
                        if (browse || busy.isNotBlank()) null
                        else
                            { rect ->
                                if (append && masks.size < 11) box?.let { masks = masks + it }
                                box = rect
                                append = false
                            },
                )
                if (box != null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Caption("${masks.size+1} 处标记")
                        if (masks.size < 11)
                            Link(if (append) "拖动添加中" else "再框一处") { append = !append }
                        if (masks.isNotEmpty())
                            Link("撤回一处") {
                                box = masks.last()
                                masks = masks.dropLast(1)
                                append = false
                            }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (box != null) Link("重选") { clearSelection() }
                    LightAction(
                        if (masks.isNotEmpty()) "识别最后一处" else if (box != null) "识别选区" else "识别本页",
                        Modifier.weight(1f),
                        Icons.Outlined.DocumentScanner,
                        enabled = busy.isBlank(),
                    ) {
                        val area = box
                        runHere("本机识别中") {
                            val result =
                                withContext(Dispatchers.Default) {
                                    LocalMedia.readText(ctx, p.bitmap, area)
                                }
                            if (result.isBlank()) warning = "没有识别到印刷文字，仍可手动补充。"
                            else {
                                text = (text.trimEnd() + "\n" + result).trim().take(16000)
                                warning = "识别结果已填入材料栏，请校对公式、数字和专有名词。"
                            }
                        }
                    }
                }
                Toggle("保留这页图片", retain, "关闭后只保留你选定的文字，不能跳回原图。") {
                    retain = it
                    if (!it) keepPdf = false
                }
                if (pdf != null && retain)
                    Toggle("同时保存整份 PDF", keepPdf, "默认仅保存当前页。") { keepPdf = it }
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Choose("提问", kind == Kind.NOTE && !excerpt) {
                if (kind != Kind.NOTE) answer = ""
                kind = Kind.NOTE
                if (excerpt) mode = "现在解决"
                excerpt = false
            }
            if (linked == null)
                Choose("摘录", excerpt) {
                    kind = Kind.NOTE
                    excerpt = true
                    mode = "只存档"
                }
            Choose("文字挖空", kind == Kind.CLOZE) {
                if (excerpt) mode = "现在解决"
                excerpt = false
                if (kind != Kind.CLOZE) answer = ""
                kind = Kind.CLOZE
            }
            if (page != null && retain)
                Choose("图片遮挡", kind == Kind.COVER) {
                    if (excerpt) mode = "现在解决"
                    excerpt = false
                    if (kind != Kind.COVER) answer = ""
                    kind = Kind.COVER
                }
        }
        Field(course, { course = it }, "课程或主题 · 选填", "例如 近代史", max = 36)
        if (effectiveKind != Kind.CLOZE && !excerpt) {
            Field(prompt, { prompt = it }, "我的疑问", "例如 为什么用上月的数据作分母？", lines = 2, max = 500)
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Caption("录音仅用于本机识别，最长 20 秒。", Modifier.weight(1f))
                Dictate(vm) { prompt = (prompt + it).take(500) }
            }
        }
        Field(text, { text = it }, "材料原文", "粘贴一段原文，或校对刚识别的文字", lines = 3, max = 16000)
        if (excerpt) Caption("只存到资料库的「已存档」，不会自动安排练习。")
        if (effectiveKind == Kind.CLOZE) {
            Field(answer, { answer = it }, "想遮住的原词", "请填写原文中确实出现的词", max = 80)
            if (valid) Notice(text.replace(answer.trim(), "［　　　］").take(500), "遮挡预览")
            else Caption("请先写下一段话，再选其中一个词。同名词会一并隐藏。")
        } else if (!excerpt) {
            if (effectiveKind == Kind.COVER && box == null)
                Notice("在图片上拖动框出答案，复习时会先遮住这个位置。", tone = Sand)
            Link(if (more) "收起参考和提示" else "补充参考答案和提示（选填）") { more = !more }
            if (more)
                Field(answer, { answer = it }, "参考答案 · 选填", "没有可靠答案时保持为空", lines = 2, max = 1500)
        }
        if (!excerpt && (more || effectiveKind == Kind.CLOZE))
            Field(tip, { tip = it }, "给自己的一步提示 · 选填", "例如 先找比较对象", max = 300)
        Toggle("只在本机学习", localOnly, "开启后该条材料不能发给外部 AI。") { localOnly = it }
        val scanned = page
        val region = box
        if (
            !localOnly && !excerpt && linked == null && r.incoming.isBlank() &&
                mode == "现在解决" && kind == Kind.NOTE && masks.isEmpty() &&
                region != null && scanned != null && busy.isEmpty()
        ) CaptureRelay(vm, scanned, region, course, prompt)
        if (!excerpt) {
            Label("保存之后")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("现在解决", "明天复测", "只存档").forEach { Choose(it, it == mode) { mode = it } }
            }
        }
    }
    if (drawing)
        Handwriting(
            {
                replacePage(Page(it))
                drawing = false
            },
            { drawing = false },
        )
}
