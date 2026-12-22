package cn.shiwen.study

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.core.graphics.createBitmap
import cn.shiwen.core.*
import cn.shiwen.core.Box as CropArea
import kotlin.math.roundToInt
import kotlinx.coroutines.*

val inkColors =
    mapOf("墨色" to Color(0xff143e37), "朱红" to Color(0xffb53c1b), "蓝色" to Color(0xff1b5f9e))

private fun tracePen(canvas: android.graphics.Canvas, width: Float, height: Float, line: InkLine) {
    val ink =
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            style = android.graphics.Paint.Style.STROKE
            strokeCap = android.graphics.Paint.Cap.ROUND
            strokeJoin = android.graphics.Paint.Join.ROUND
            strokeWidth = maxOf(1.5f, minOf(width, height) * 0.005f)
            color = (inkColors[line.color] ?: Pine).toArgb()
        }
    val trail = android.graphics.Path()
    line.dots.forEachIndexed { i, v ->
        val x = (v / 1001) * width / 1000
        val y = (v % 1001) * height / 1000
        if (line.dots.size == 1) canvas.drawPoint(x, y, ink)
        else if (i == 0) trail.moveTo(x, y) else trail.lineTo(x, y)
    }
    canvas.drawPath(trail, ink)
}

@Composable
fun DraftBoard(
    a: InkBook,
    original: Bitmap?,
    tool: String,
    color: String,
    time: Int?,
    lock: Boolean,
    alert: (String) -> Unit,
    draw: (List<Int>) -> Unit,
    mark: (InkArea) -> Unit,
) {
    val aspect = original?.let { it.width.toFloat() / it.height } ?: 0.96f
    val choose by rememberUpdatedState(mark)
    val append by rememberUpdatedState(draw)
    var fragment by remember(a.page, lock, tool, color) { mutableStateOf(emptyList<Int>()) }
    val strokes = remember(a, time) { a.visible(time) }
    val dots =
        Modifier.pointerInput(a.page, lock, tool, color, original) {
            if (lock) return@pointerInput
            awaitEachGesture {
                val first = awaitFirstDown()
                first.consume()
                val samples = mutableListOf<Int>()
                fun sample(pos: Offset) {
                    val v = InkArea.point(pos.x / size.width, pos.y / size.height)
                    if (samples.lastOrNull() != v) {
                        samples.add(v)
                        fragment = samples.toList()
                    }
                }
                sample(first.position)
                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val one = event.changes.singleOrNull() ?: break
                        if (one.id != first.id || one.isConsumed) break
                        one.consume()
                        val pos = one.position
                        if (
                            pos.x !in 0f..size.width.toFloat() ||
                                pos.y !in 0f..size.height.toFloat()
                        )
                            break
                        sample(pos)
                        if (samples.size > 800) {
                            alert("这一笔太长，分成两笔试试")
                            break
                        }
                        if (!one.pressed) {
                            if (tool == "写字") append(samples.toList())
                            else choose(InkArea.surround(samples))
                            break
                        }
                    }
                } finally {
                    fragment = emptyList()
                }
            }
        }
    // Leave the margin available for scrolling. An interrupted pointer never commits a stroke.
    Canvas(
        Modifier.fillMaxWidth()
            .heightIn(min = 60.dp, max = 520.dp)
            .aspectRatio(aspect)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White)
            .border(1.dp, Color(0xffd7ddd7), RoundedCornerShape(10.dp))
            .then(dots)
            .semantics { contentDescription = "连续书写画布" },
    ) {
        val w = size.width
        val h = size.height
        if (original != null)
            drawImage(original.asImageBitmap(), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
        else
            for (i in 1..10) drawLine(
                Color(0xffdeebe4),
                Offset(0f, h * i / 10),
                Offset(w, h * i / 10),
                1.dp.toPx(),
            )
        val native = drawContext.canvas.nativeCanvas
        strokes.forEach { tracePen(native, w, h, it) }
        fun showRect(box: InkArea, tint: Color, active: Boolean) {
            val area = Size(w * box.w / 1000, h * box.h / 1000)
            val pos = Offset(w * box.x / 1000, h * box.y / 1000)
            if (active) drawRect(tint.copy(alpha = 0.11f), pos, area)
            drawRect(tint, pos, area, style = Stroke(if (active) 2.dp.toPx() else 1.dp.toPx()))
        }
        if (time == null)
            a.steps
                .filter { it.page == a.page }
                .forEach {
                    showRect(
                        it.box,
                        if (it.id == a.selected) Color(0xffb25116) else Pine,
                        it.id == a.selected,
                    )
                }
        if (fragment.isNotEmpty()) {
            if (tool == "写字") tracePen(native, w, h, InkLine(a.page, color, fragment))
            else showRect(InkArea.surround(fragment), Color(0xffb25116), true)
        }
    }
}

private fun excerpt(bitmap: Bitmap?, a: InkBook, box: InkArea): Bitmap {
    val scale = if (bitmap == null) 1f else minOf(1f, 2150f / maxOf(bitmap.width, bitmap.height))
    val w = if (bitmap == null) 1200 else (bitmap.width * scale).roundToInt().coerceAtLeast(1)
    val h = if (bitmap == null) 1250 else (bitmap.height * scale).roundToInt().coerceAtLeast(1)
    val out = createBitmap(w, h)
    val native = android.graphics.Canvas(out)
    native.drawColor(android.graphics.Color.WHITE)
    if (bitmap != null) native.drawBitmap(bitmap, null, android.graphics.Rect(0, 0, w, h), null)
    a.visible().forEach { tracePen(native, w.toFloat(), h.toFloat(), it) }
    return Paper.crop(out, box.crop())
}

@Composable
fun LocalInkCheck(
    a: InkBook,
    s: InkStep,
    image: Bitmap?,
    dismiss: () -> Unit,
    divided: (String) -> Unit,
    verified: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var replacement by remember { mutableStateOf<Bitmap?>(null) }
    var part by remember { mutableStateOf<CropArea?>(null) }
    var issue by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf(s.text) }
    LaunchedEffect(s.id) { preview = withContext(Dispatchers.Default) { excerpt(image, a, s.box) } }
    fun run(op: suspend () -> Unit) {
        if (busy) return
        busy = true
        issue = ""
        scope.launch {
            try {
                op()
            } catch (x: CancellationException) {
                throw x
            } catch (_: Exception) {
                issue = "无法读取局部，请换一张照片或手动校正。"
            } finally {
                busy = false
            }
        }
    }
    val pick =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null)
                run {
                    replacement =
                        withContext(Dispatchers.IO) {
                            Paper.decode(ctx, Paper.import(ctx, uri)).bitmap
                        }
                    part = null
                }
        }
    Dialog(onDismissRequest = dismiss) {
        Panel {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Head("核对局部", 19)
                Caption("补拍的图只用于本次校正。识别文字可能漏掉上下标和分母，请对照原稿逐字确认。")
                preview?.let {
                    Image(
                        it.asImageBitmap(),
                        "原稿选区",
                        Modifier.fillMaxWidth().heightIn(max = 146.dp),
                    )
                }
                replacement?.let {
                    Caption("补拍照片 · 拖动可以缩小范围")
                    Markable(it, part, onSelect = { area -> if (!busy) part = area })
                    Link("移除补拍照片") {
                        if (!busy) {
                            replacement = null
                            part = null
                        }
                    }
                }
                LightAction("选取补拍照片", enabled = !busy) { pick.launch(arrayOf("image/*")) }
                val target = replacement ?: preview
                if (target != null)
                    LightAction("本机识别局部", enabled = !busy) {
                        run {
                            val text =
                                withContext(Dispatchers.Default) {
                                    LocalMedia.readText(ctx, target, part)
                                }
                            when {
                                text.isBlank() -> issue = "没有读清文字，请补拍或直接校正。"
                                text.length > 360 -> issue = "局部超过 360 字，请缩小选区。"
                                else -> result = text
                            }
                        }
                    }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (issue.isNotBlank()) Notice(issue, tone = Sand)
                Field(result, { result = it }, "校正后文字", lines = 2, max = 360)
                DivideInk(a, s, result, busy) { divided(result) }
                Action(
                    "确认并替换这行",
                    enabled =
                        !busy &&
                            result.isNotBlank() &&
                            (s.tag !in listOf("推导", "分录") || sheetLines(result).size == 1),
                ) {
                    verified(result.trim())
                }
                Link("取消") { dismiss() }
            }
        }
    }
}
