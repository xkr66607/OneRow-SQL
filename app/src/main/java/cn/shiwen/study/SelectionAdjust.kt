package cn.shiwen.study

import android.graphics.Bitmap
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.*
import cn.shiwen.core.*
import cn.shiwen.core.Box as Region
import kotlin.math.roundToInt
import kotlinx.coroutines.*

@Composable
fun AdjustRegion(bitmap: Bitmap, last: Region?, disabled: Boolean, onAccept: (Region) -> Unit) {
    var open by remember(bitmap) { mutableStateOf(false) }
    TextButton(enabled = !disabled, onClick = { open = true }) {
        Label(if (last == null) "不用拖动，框选一行" else "精调选区", 14, Pine)
    }
    if (!open) return
    val orig = last ?: Region(.05f, .42f, .90f, .16f)
    var box by remember(orig) { mutableStateOf(orig) }
    AlertDialog(
        onDismissRequest = { open = false },
        containerColor = Milk,
        title = { Head("精调选区", 20) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Caption("拖动边界，或点加减移动 0.2%。确认后再识别。")
                val image = remember(bitmap) { bitmap.asImageBitmap() }
                Canvas(
                    Modifier.fillMaxWidth().height(134.dp).background(Mist, Mini).semantics {
                        contentDescription = "原页与选区位置"
                    },
                ) {
                    val k = minOf(size.width / bitmap.width, size.height / bitmap.height)
                    val w = bitmap.width * k
                    val h = bitmap.height * k
                    val x = (size.width - w) / 2
                    val y = (size.height - h) / 2
                    drawImage(
                        image,
                        srcSize = IntSize(image.width, image.height),
                        dstOffset = IntOffset(x.toInt(), y.toInt()),
                        dstSize =
                            IntSize(
                                w.roundToInt().coerceAtLeast(1),
                                h.roundToInt().coerceAtLeast(1),
                            ),
                    )
                    val start = androidx.compose.ui.geometry.Offset(x + w * box.x, y + h * box.y)
                    val span = androidx.compose.ui.geometry.Size(box.w * w, box.h * h)
                    drawRect(Lime.copy(alpha = .35f), start, span)
                    drawRect(
                        Pine,
                        start,
                        span,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(1.7.dp.toPx()),
                    )
                }
                Canvas(
                    Modifier.fillMaxWidth().height(92.dp).background(PaperWhite, Mini).semantics {
                        contentDescription = "当前选中内容的放大预览"
                    },
                ) {
                    val x = (bitmap.width * box.x).toInt().coerceIn(0, bitmap.width - 1)
                    val y = (bitmap.height * box.y).toInt().coerceIn(0, bitmap.height - 1)
                    val w = (bitmap.width * box.w).roundToInt().coerceIn(1, bitmap.width - x)
                    val h = (bitmap.height * box.h).roundToInt().coerceIn(1, bitmap.height - y)
                    val k = minOf(size.width / w, size.height / h)
                    drawImage(
                        image,
                        srcOffset = IntOffset(x, y),
                        srcSize = IntSize(w, h),
                        dstOffset =
                            IntOffset(
                                ((size.width - w * k) / 2).toInt(),
                                ((size.height - h * k) / 2).toInt(),
                            ),
                        dstSize =
                            IntSize(
                                (w * k).roundToInt().coerceAtLeast(1),
                                (h * k).roundToInt().coerceAtLeast(1),
                            ),
                    )
                }
                val edges =
                    listOf(box.x, box.y, box.x + box.w, box.y + box.h).map {
                        (1000 * it).roundToInt().coerceIn(0, 1000)
                    }
                val ranges =
                    listOf(
                        0..edges[2] - 12,
                        0..edges[3] - 6,
                        edges[0] + 12..1000,
                        edges[1] + 6..1000,
                    )
                listOf("左边", "上边", "右边", "下边").forEachIndexed { i, label ->
                    val range = ranges[i]
                    val n = edges[i]
                    fun adjust(value: Int) {
                        val (l, t, r, b) =
                            edges.mapIndexed { j, v -> if (j == i) value.coerceIn(range) else v }
                        box = Region(l / 1000f, t / 1000f, (r - l) / 1000f, (b - t) / 1000f)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.width(46.dp)) {
                            Label(label, 13)
                            Body(shortNum(n / 10.0) + "%", 12, Sub)
                        }
                        IconTouch(Icons.Outlined.Remove, "减小" + label, Bud, Pine) { adjust(n - 2) }
                        if (range.first < range.last)
                            Slider(
                                n.toFloat(),
                                { adjust(it.roundToInt()) },
                                Modifier.weight(1f).semantics {
                                    contentDescription = label
                                    stateDescription = shortNum(n / 10.0) + "%"
                                },
                                valueRange = range.first.toFloat()..range.last.toFloat(),
                            )
                        else Spacer(Modifier.weight(1f))
                        IconTouch(Icons.Outlined.Add, "增大" + label, Bud, Pine) { adjust(n + 2) }
                    }
                }
                Link("还原") { box = orig }
            }
        },
        confirmButton = {
            Link("使用此选区") {
                if (box.valid()) {
                    onAccept(box)
                    open = false
                }
            }
        },
        dismissButton = { Link("取消") { open = false } },
    )
}
