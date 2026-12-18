package cn.shiwen.study

import android.graphics.Canvas
import android.graphics.Paint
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
import androidx.core.graphics.withSave
import androidx.core.graphics.withScale
import cn.shiwen.core.*
import kotlin.math.*
import kotlinx.coroutines.*

/** A 320 x 194 coordinate system shared by the small preview and the lesson. */
private class Figure(val canvas: Canvas, val compact: Boolean) {
    private val paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            strokeCap = Paint.Cap.ROUND
            textAlign = Paint.Align.CENTER
        }
    val mint = 0xffc3f490.toInt()
    val gold = 0xffffce83.toInt()
    val light = 0xffd2e9df.toInt()

    fun line(
        x: Double,
        y: Double,
        u: Double,
        v: Double,
        c: Int = mint,
        w: Double = 2.8,
        dash: Boolean = false,
    ) {
        paint.color = c
        paint.strokeWidth = w.toFloat()
        paint.style = Paint.Style.STROKE
        paint.pathEffect =
            if (dash) android.graphics.DashPathEffect(floatArrayOf(7f, 6f), 0f) else null
        canvas.drawLine(x.toFloat(), y.toFloat(), u.toFloat(), v.toFloat(), paint)
        paint.pathEffect = null
    }

    fun point(x: Double, y: Double, c: Int = mint) {
        paint.color = c
        paint.style = Paint.Style.FILL
        paint.alpha = 50
        canvas.drawCircle(x.toFloat(), y.toFloat(), 11f, paint)
        paint.alpha = 255
        canvas.drawCircle(x.toFloat(), y.toFloat(), 4.6f, paint)
    }

    fun label(x: Int, y: Int, s: String, c: Int = light, sz: Int = 15) {
        paint.style = Paint.Style.FILL
        paint.color = c
        paint.textSize = sz.toFloat()
        canvas.drawText(s, x.toFloat(), y.toFloat(), paint)
    }

    fun axes(x: Double, y: Double) {
        line(6.0, y, 314.0, y, 0x88b4d9c8.toInt(), 1.2)
        line(x, 7.0, x, 186.0, 0x88b4d9c8.toInt(), 1.2)
        if (!compact) {
            label(309, y.toInt() + 15, "x")
            label(x.toInt() - 14, 17, "y")
        }
    }

    fun rect(x: Int, y: Int, w: Int, h: Int, c: Int) {
        paint.style = Paint.Style.FILL
        paint.color = c
        canvas.drawRoundRect(
            x.toFloat(),
            y.toFloat(),
            (x + w).toFloat(),
            (y + h).toFloat(),
            5f,
            5f,
            paint,
        )
    }

    fun block(x: Int, y: Int, s: String, c: Int = mint) {
        rect(x, y, 126, 33, c and 0x33ffffff)
        label(x + 63, y + 22, s, c)
    }

    fun show(id: String, v: List<Double>) {
        val a = v[0]
        val b = v.getOrNull(1) ?: 0.0
        val i = a.toInt()
        val j = b.toInt()
        if (id.startsWith("lin") || id.startsWith("cal") || id == "phy1") {
            for (k in 0..12) {
                val d = k * 25.0 + 1
                line(d, 0.0, d, 194.0, 0x18ffffff, 1.0)
                line(0.0, d, 320.0, d, 0x18ffffff, 1.0)
            }
        }
        when (id) {
            "lin1" -> {
                axes(126.0, 126.0)
                line(26.0, -24.0, 251.0, 201.0)
                line(
                    126 + 25 * (b - 6 * a),
                    -24.0,
                    126 + 25 * (b + 3 * a),
                    201.0,
                    gold,
                    2.8,
                    i == 1 && j == 2,
                )
                if (i != 1) {
                    val yy = (b - 2) / (a - 1)
                    val x = 126 + (2 - yy) * 25
                    val y = 126 - yy * 25
                    line(x, y, x, 126.0, light, 1.0, true)
                    line(x, y, 126.0, y, light, 1.0, true)
                    point(x, y, light)
                    label(
                        x.toInt() + (if (x > 208) -30 else 30),
                        y.toInt() + (if (y < 30) 22 else -10),
                        "(${shortNum(2-yy)}, ${shortNum(yy)})",
                    )
                }
                label(248, 28, "x + y = 2", mint, if (compact) 20 else 16)
                label(
                    64,
                    179,
                    when (i) {
                        0 -> "x"
                        1 -> "x + y"
                        else -> "x + ${i}y"
                    } + " = $j",
                    gold,
                    if (compact) 20 else 16,
                )
            }
            "lin2",
            "lin3",
            "lin4",
            "lin6" -> {
                val (x, y, r) =
                    when (id) {
                        "lin2" -> Triple(82.0, 156.0, 28.0)
                        "lin3" -> Triple(120.0, 141.0, 42.0)
                        "lin4" -> Triple(160.0, 98.0, 35.0)
                        else -> Triple(160.0, 142.0, 42.0)
                    }
                val (u, w, h, z) =
                    when (id) {
                        "lin2" -> listOf(2 * a, 1.0, 2.0, a)
                        "lin3" -> listOf(2.0, 1.0, 1.0, a)
                        "lin4" -> listOf(a, 0.0, b, b)
                        else -> listOf(b, 1.0, a * b, 1.0)
                    }
                axes(x, y)
                fun px(d: Double) = x + d * r
                fun py(d: Double) = y - d * r
                if (id == "lin3" || id == "lin4") {
                    line(px(u), py(w), px(u + h), py(w + z), gold, 1.6, true)
                    line(px(h), py(z), px(u + h), py(w + z), mint, 1.6, true)
                    point(px(u + h), py(w + z), light)
                }
                line(x, y, px(u), py(w))
                line(x, y, px(h), py(z), gold, 2.8, true)
                point(px(u), py(w))
                point(px(h), py(z), gold)
                label(
                    31,
                    24,
                    when (id) {
                        "lin2" -> "ABv"
                        "lin6" -> "v"
                        else -> "u"
                    },
                    mint,
                )
                label(
                    287,
                    24,
                    when (id) {
                        "lin2" -> "BAv"
                        "lin6" -> "Av"
                        else -> "v"
                    },
                    gold,
                )
            }
            "lin5" -> {
                for (k in 0..3) for (l in 0..3) {
                    val n =
                        if (l == 3) {
                            if (k == 3) j else if (k < i) 1 else 0
                        } else if (k == l && k < i) 1 else 0
                    label(
                        86 + l * 50,
                        47 + k * 37,
                        n.toString(),
                        if (k == 3 && j == 1) gold else if (k == l && k < i) mint else light,
                        19,
                    )
                }
                listOf(50.0, 209.0, 271.0).forEach { line(it, 22.0, it, 173.0, light, 1.4) }
            }
            "lin7" -> {
                axes(160.0, 130.0)
                for (k in listOf(-1, 1)) {
                    var last = 0.0
                    for (m in -32..32) {
                        val x = m / 16.0
                        val y = 130 - 16 * (2 + 2 * a * k) * x * x
                        if (m > -32)
                            line(
                                160 + 65 * (x - 1 / 16.0),
                                last,
                                160 + 65 * x,
                                y,
                                if (k == 1) gold else mint,
                                if (k == j * 2 - 1) 3.0 else 1.2,
                            )
                        last = y
                    }
                }
                label(70, 23, "y = −x", mint)
                label(247, 23, "y = x", gold)
                point(225.0, 130 - 16 * (2 + 2 * a * (j * 2 - 1)), if (j == 1) gold else mint)
            }
            "cal1",
            "cal2" -> {
                val cusp = id == "cal2"
                val n = if (cusp) 0.0 else 1.0
                fun f(d: Double) = if (cusp) abs(d) else d * d
                fun x(d: Double) = if (cusp) 160 + d * 94 else 91 + d * 78
                fun y(d: Double) = if (cusp) 163 - d * 83 else 163 - d * 33
                axes(x(0.0), 163.0)
                for (m in -59..60) {
                    val t = m / 20.0
                    line(x(t - .05), y(f(t - .05)), x(t), y(f(t)))
                }
                val k = if (cusp) a.sign else 2 + a
                if (!cusp || abs(a) > .0001)
                    line(
                        x(-2.0),
                        y(f(n) + (-2 - n) * k),
                        x(3.0),
                        y(f(n) + (3 - n) * k),
                        gold,
                        2.8,
                        true,
                    )
                point(x(n), y(f(n)))
                point(x(n + a), y(f(n + a)), gold)
                label(160, 21, if (cusp) "y = |x|" else "y = x²", mint, 19)
            }
            "phy1" -> {
                val h = 142 * a
                line(90.0, 166.0, 232.0, 166 - h)
                line(62.0, 166.0, 270.0, 166.0, light)
                canvas.withSave {
                    canvas.translate(161f, (166 - h / 2).toFloat())
                    canvas.rotate(-Math.toDegrees(atan(a)).toFloat())
                    rect(-19, -38, 38, 38, gold)
                    val sign = if (a > b + .00001) -1.0 else 1.0
                    val color = if (sign < 0) gold else mint
                    line(sign * 26, -15.0, sign * 66, -15.0, color)
                    for (y in listOf(-10.0, -20.0)) line(sign * 66, -15.0, sign * 57, y, color)
                }
                label(65, 23, "μₛ = " + shortNum(b), mint, 16)
            }
            "phy2" ->
                listOf(50, 50 - i, i).forEachIndexed { l, n ->
                    if (n > 0)
                        rect(36 + l * 96, 140 - 2 * n, 56, 2 * n, listOf(light, mint, gold)[l])
                    label(64 + l * 96, 130 - 2 * n, "$n J")
                    label(64 + l * 96, 167, listOf("势能减少", "末动能", "内能增加")[l])
                }
            "soc1",
            "soc2" -> {
                val pct = id == "soc1"
                label(160, 30, if (pct) "全国常住人口城镇化率" else "全国城镇常住人口 · 万人")
                block(20, 68, if (pct) "67.00%" else "94,350")
                block(174, 68, if (pct) "67.89%" else "95,380", gold)
                label(83, 131, "2024 年末")
                label(237, 131, "2025 年末")
                label(160, 173, "国家统计局 · 年度统计公报", light, 13)
            }
            "os1" -> {
                label(160, 25, "共享代码段 · f / g")
                block(24, 128, "线程 A", light)
                block(170, 128, "线程 B", light)
                if (i >= 1) block(24, 90, "f (2)")
                if (i in 2..3) block(170, 90, "f (9)", gold)
                if (i in 3..4) block(24, 52, "g ( )")
            }
            "os2" -> {
                val c = Experiments.counter(i, j == 1)
                block(97, 21, "共享值 " + c.shared, light)
                c.local.forEachIndexed { l, n ->
                    line(160.0, 55.0, 83.0 + 154 * l, 107.0, light, 1.5, true)
                    block(
                        20 + 154 * l,
                        108,
                        (if (l == 0) "A" else "B") + " 局部 " + (if (n < 0) "—" else n.toString()),
                        if (l == 0) mint else gold,
                    )
                }
                label(160, 174, "第 $i / 6 步")
            }
        }
    }
}

@Composable
fun Diagram(
    t: Topic,
    values: List<Double>,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val input = Experiments.values(t.id, values)
    val obs = Experiments.observe(t.id, input)
    Canvas(
        modifier.fillMaxWidth().aspectRatio(320f / 194f).semantics {
            contentDescription = obs.heading + "。" + obs.text
        },
    ) {
        val c = drawContext.canvas.nativeCanvas
        c.withScale(size.width / 320f, size.height / 194f) {
            c.clipRect(0f, 0f, 320f, 194f)
            Figure(c, compact).show(t.id, input)
        }
    }
}

@Composable
fun Workbench(vm: StudyModel, t: Topic, j: CourseNote) {
    val axes = Experiments.axes.getValue(t.id)
    var v by remember(t.id) { mutableStateOf(Experiments.values(t.id, j.values)) }
    val result = Experiments.observe(t.id, v)
    fun save() {
        val selected = v
        val seen =
            if (t.id == "lin1" && selected[0] == 1.0)
                when (selected[1]) {
                    2.0 -> 1
                    3.0 -> 2
                    else -> 0
                }
            else 0
        vm.job {
            campus { s ->
                vm.catalog.update(s, t) {
                    it.copy(values = selected, seenCases = it.seenCases or seen)
                }
            }
        }
    }
    fun adjust(i: Int, new: Double, store: Boolean = true) {
        v = v.mapIndexed { k, x -> if (k == i) axes[i].clamp(new) else x }
        if (store) save()
    }
    if (t.id == "lin1") {
        Panel(bg = Milk, pad = 14, gap = 7) {
            Label("如果 a = 1，就一定无解吗？")
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("never" to "一定无解", "compare" to "还得看 b").forEach { (id, label) ->
                    Choose(label, j.prediction == id, Modifier.weight(1f)) {
                        vm.job {
                            campus { s -> vm.catalog.update(s, t) { it.copy(prediction = id) } }
                        }
                    }
                }
            }
            if (j.prediction != "none") {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    listOf(2, 3).forEach { n ->
                        LightAction("试 a = 1，b = " + n, Modifier.weight(1f)) {
                            v = listOf(1.0, n.toDouble())
                            save()
                        }
                    }
                }
                if (j.seenCases == 3)
                    Body(
                        (if (j.prediction == "never") "b = 2 是反例。" else "两次结果都符合你的预测。") +
                            "同样是 a = 1，b = 2 时两式相同，b = 3 时两式矛盾。试着用相减说明原因。",
                        14,
                    )
                else Caption("保持 a 不变，分别试两次。这一步不计分。")
            }
        }
    }
    Panel(bg = Night, pad = 14, gap = 6) {
        Diagram(t, v)
        Label(
            result.heading,
            17,
            Lime,
            Modifier.align(Alignment.CenterHorizontally).semantics {
                liveRegion = LiveRegionMode.Polite
            },
        )
    }
    Panel(pad = 14, gap = 4) {
        Section("动手试一试", "重置") {
            v = Experiments.values(t.id)
            save()
        }
        axes.forEachIndexed { i, a ->
            Label(a.name + (if (a.options.isEmpty()) "　" + shortNum(v[i]) else ""), 15)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (a.options.isEmpty()) {
                    IconTouch(Icons.Outlined.Remove, "减小" + a.name, Bud, Pine) {
                        adjust(i, v[i] - a.inc)
                    }
                    Slider(
                        v[i].toFloat(),
                        { adjust(i, it.toDouble(), false) },
                        Modifier.weight(1f).semantics { contentDescription = a.name },
                        valueRange = a.min.toFloat()..a.max.toFloat(),
                        steps = a.stops - 1,
                        onValueChangeFinished = { save() },
                    )
                    IconTouch(Icons.Outlined.Add, "增大" + a.name, Bud, Pine) {
                        adjust(i, v[i] + a.inc)
                    }
                } else {
                    a.options.forEachIndexed { k, name ->
                        Choose(name, k == v[i].toInt(), Modifier.weight(1f)) {
                            adjust(i, k.toDouble())
                        }
                    }
                }
            }
        }
        Body(result.text, 14, Sub)
    }
}
