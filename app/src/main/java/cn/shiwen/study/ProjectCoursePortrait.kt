package cn.shiwen.study

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.shiwen.core.*
import kotlin.math.roundToInt
import kotlinx.coroutines.*

internal class PortraitDraft(c: ProjectCourse?) {
    var a by mutableStateOf(c?.a)
    var b by mutableStateOf(c?.b)
    private val saved = c?.photoDraft?.takeIf { it.stage == c.stage }
    var comparable by mutableStateOf(saved?.comparable ?: false)
    var reverse by mutableStateOf(c?.reverse ?: false)
    var title by mutableStateOf(saved?.title.orEmpty())
    var note by mutableStateOf(saved?.note.orEmpty())

    // This draft may outlive multiple saves on one lesson. Compare with the
    // current persisted snapshot, without discarding edits made during a save.
    fun changed(current: ProjectCourse): Boolean {
        val reference = current.photoDraft?.takeIf { it.stage == current.stage }
        return title != reference?.title.orEmpty() ||
            note != reference?.note.orEmpty() ||
            comparable != (reference?.comparable ?: false)
    }

    var issue by mutableStateOf("")

    fun update(first: Boolean, f: ProjectFrame) {
        if (first) a = f else b = f
        comparable = false
        issue = ""
    }
}

@Composable
internal fun ProjectPortraitDesk(ui: ProjectUi, c: ProjectCourse) {
    val d = ui.portraitDraft
    val final = c.stage == 2
    val order =
        when {
            c.stage == 0 -> listOf(true)
            final && d.reverse -> listOf(false, true)
            else -> listOf(true, false)
        }
    val modified = d.a != c.a || d.b != c.b || d.reverse != c.reverse || d.changed(c)
    Panel {
        Head(if (final) "把两张照片排成一组" else "给自己的照片定位", 19)
        Body("只用本人拍摄并获同意的照片。保存的是去除定位和文件信息的本机预览，最长边 1024 像素。没有人脸识别。", 15)
        Caption("请选择 16 MB 以内的照片。照片草稿包含当前选点和说明，交作业后保留缩略图供回查。")
        if (final) Toggle("让第二版排在前面", d.reverse) { d.reverse = it }
        order.forEachIndexed { i, first -> key(first) { PicturePanel(ui, d, first, final, i) } }
        LightAction("保存照片草稿", enabled = modified && !ui.busy) {
            ui.save(
                c.copy(
                    a = d.a,
                    b = d.b,
                    reverse = d.reverse,
                    photoDraft = PhotoDraft(c.stage, d.title, d.note, d.comparable),
                ),
            ) {
                d.issue = ""
                ui.vm.notice("照片草稿已保存在本机。")
            }
        }
        if (modified) Link("恢复上次保存") { ui.portraitDraft = PortraitDraft(c) }
        Caption(
            (if (modified) "改动尚未保存。" else "照片已与本机草稿一致。") +
                "局部亮度取标记附近最多 5 × 5 格，整图缩为 24 × 24 格。数值 0 至 255，受曝光和背景影响。",
        )
    }
    val a = d.a
    val b = d.b
    if (a != null && b != null && a.x >= 0 && b.x >= 0 && c.stage > 0) {
        Panel(bg = Bud) {
            Head("第二版改变了什么？", 19)
            Toggle("机位、主体位置与曝光已核对，两处标记可比", d.comparable) { d.comparable = it }
            Body(a.compare(b, d.comparable), 15)
        }
    }
    Panel {
        if (final) Field(d.title, { d.title = it }, "组照名字", max = 80)
        Field(
            d.note,
            { d.note = it },
            "我的取舍",
            if (c.stage == 0) "主体放在哪里？为什么？" else "控制了哪些条件？这次保留哪种光线？",
            3,
        )
        if (d.issue.isNotBlank()) Body(d.issue, 15, Red)
        Action(if (final) "保存组照与说明" else "提交本节作品", enabled = !ui.busy) {
            try {
                val next =
                    c.copy(a = d.a, b = d.b, reverse = d.reverse)
                        .photoWork(d.note, ui.date, d.comparable, d.title)
                ui.save(next) {
                    d.issue = ""
                    d.note = ""
                    d.title = ""
                    d.comparable = false
                    ui.submitted = true
                }
            } catch (e: IllegalArgumentException) {
                d.issue = e.message ?: "请先核对照片。"
            }
        }
    }
}

@Composable
private fun PicturePanel(
    ui: ProjectUi,
    d: PortraitDraft,
    first: Boolean,
    final: Boolean,
    index: Int,
) {
    val title = if (first) "第一版" else "第二版"
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val value = if (first) d.a else d.b
    var pending by remember { mutableStateOf<ProjectFrame?>(null) }
    var loading by remember { mutableStateOf(false) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null)
                scope.launch {
                    loading = true
                    try {
                        val frame = withContext(Dispatchers.IO) { projectFrame(ctx, uri) }
                        require((if (first) d.b else d.a)?.jpeg != frame.jpeg) {
                            "这两版相同。请重新拍摄并换一张。"
                        }
                        if (value == null) d.update(first, frame) else pending = frame
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        d.issue = "请用另一张可读取的照片，单张不超过 16 MB，两版不能相同。"
                        ui.vm.notice(d.issue)
                    } finally {
                        loading = false
                    }
                }
        }
    Label((if (first) "A / " else "B / ") + title)
    if (value != null) {
        val bmp =
            remember(value.jpeg) {
                val bytes = Base64.decode(value.jpeg, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap()
            }
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(bmp.width.toFloat() / bmp.height)
                .clip(Mini)
                .pointerInput(value.jpeg) {
                    detectTapGestures { pt ->
                        val x = (100 * pt.x / size.width).roundToInt().coerceIn(0, 100)
                        val y = (100 * pt.y / size.height).roundToInt().coerceIn(0, 100)
                        d.update(first, value.copy(x = x, y = y))
                    }
                },
        ) {
            Image(
                bmp,
                title + "，点击标记主体",
                Modifier.matchParentSize(),
                contentScale = ContentScale.FillBounds,
            )
            Canvas(Modifier.matchParentSize()) {
                for (i in 1..2) {
                    val x = size.width * i / 3
                    val y = size.height * i / 3
                    drawLine(
                        PaperWhite.copy(alpha = .75f),
                        Offset(x, 0f),
                        Offset(x, size.height),
                        1.dp.toPx(),
                    )
                    drawLine(
                        PaperWhite.copy(alpha = .75f),
                        Offset(0f, y),
                        Offset(size.width, y),
                        1.dp.toPx(),
                    )
                }
                if (value.x >= 0) {
                    val pt = Offset(value.x * size.width / 100, value.y * size.height / 100)
                    drawCircle(Night, 12.dp.toPx(), pt, style = Stroke(4.dp.toPx()))
                    drawCircle(Lime, 12.dp.toPx(), pt, style = Stroke(2.dp.toPx()))
                }
            }
        }
        if (value.x >= 0) Body(value.light().description, 15)
        else Caption("点按照片标出双眼之间或主体中心，也可用下面的滑杆。")
        Caption(title + "横向位置")
        Slider(
            value.x.takeIf { it >= 0 }?.toFloat() ?: 50f,
            {
                d.update(
                    first,
                    value.copy(x = it.roundToInt(), y = value.y.takeIf { y -> y >= 0 } ?: 50),
                )
            },
            valueRange = 0f..100f,
        )
        Caption(title + "纵向位置")
        Slider(
            value.y.takeIf { it >= 0 }?.toFloat() ?: 50f,
            {
                d.update(
                    first,
                    value.copy(y = it.roundToInt(), x = value.x.takeIf { x -> x >= 0 } ?: 50),
                )
            },
            valueRange = 0f..100f,
        )
        if (final)
            ProjectExport(ui.vm, "另存本张预览", "组照-" + (index + 1) + ".jpg", "image/jpeg") {
                Base64.decode(value.jpeg, Base64.NO_WRAP)
            }
    }
    LightAction((if (value == null) "选择" else "更换") + title, enabled = !loading) {
        picker.launch("image/*")
    }
    pending?.let { f ->
        Confirm(
            "更换这张照片？",
            "保存后旧预览被替代，已交作品的缩略图、文字与测量记录保留。原文件不受影响。",
            "确认更换",
            close = { pending = null },
        ) {
            d.update(first, f)
        }
    }
}
