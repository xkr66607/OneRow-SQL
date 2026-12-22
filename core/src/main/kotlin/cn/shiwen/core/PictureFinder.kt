package cn.shiwen.core

import kotlin.math.roundToInt

data class ShadeMatch(val area: Int, val border: Int, val ground: Boolean) {
    val score
        get() = (if (ground) 300 else 0) + area * 2 + border
}

object PictureFinder {
    val colors =
        listOf(
            "蓝色" to 0xFF4672cbL,
            "绿色" to 0xFF34935bL,
            "红色" to 0xFFda4f42L,
            "橙色" to 0xFFdc7a33L,
            "黄色" to 0xFFdec137L,
            "青色" to 0xFF22a6afL,
            "紫色" to 0xFF8e57bfL,
            "粉色" to 0xFFe3689fL,
            "黑色" to 0xFF31373dL,
            "灰色" to 0xFF8a8c8bL,
            "白色" to 0xFFfdfdfcL,
        )
    const val SIDE = 32

    fun shade(r: Int, g: Int, b: Int): Int {
        val hi = maxOf(r, g, b)
        val d = hi - minOf(r, g, b)
        if (hi <= 38) return 8
        if (d < 18 || d * 6 < hi) return if (hi >= 220) 10 else if (hi < 85) 8 else 9
        val angle =
            60.0 *
                when (hi) {
                    r -> (g - b).toDouble() / d
                    g -> 2.0 + (b - r).toDouble() / d
                    else -> 4.0 + (r - g).toDouble() / d
                }
        val h = if (angle < 0) angle + 360.0 else angle
        return when {
            h < 16 || h >= 345 -> 2
            h < 42 -> 3
            h < 70 -> 4
            h < 163 -> 1
            h < 194 -> 5
            h < 256 -> 0
            h < 298 -> 6
            else -> 7
        }
    }

    fun measure(argb: IntArray): List<ShadeMatch> {
        val n = SIDE * SIDE
        require(argb.size == n)
        val m = n - (SIDE - 6) * (SIDE - 6)
        val counts = IntArray(colors.size)
        val edges = IntArray(colors.size)
        argb.forEachIndexed { i, v ->
            val a = v ushr 24
            fun rgb(shift: Int) = 255 - ((255 - ((v ushr shift) and 255)) * a + 127) / 255
            val hue = shade(rgb(16), rgb(8), rgb(0))
            counts[hue]++
            val x = i % SIDE
            val y = i / SIDE
            if (x < 3 || y < 3 || x >= SIDE - 3 || y >= SIDE - 3) edges[hue]++
        }
        return counts.mapIndexed { i, v ->
            val area = (v * 100.0 / n).roundToInt()
            val border = (edges[i] * 100.0 / m).roundToInt()
            ShadeMatch(area, border, area >= 34 && border >= 55 && (v - edges[i]) * 5 >= n - m)
        }
    }
}

fun Entry.pictureIn(scope: RecallFilter) =
    Recall.visible(this) &&
        anchor.image.isNotEmpty() &&
        anchor.document.isEmpty() &&
        anchor.recording.isEmpty() &&
        courseNames.any { scope.accepts(created, "图片", it) }

fun Entry.linkCourse(name: String, remove: Boolean = false): Entry {
    val label = name.trim()
    val key = Recall.key(label)
    if (remove) return copy(courseLinks = courseLinks.filterNot { Recall.key(it) == key })
    require(
        Recall.visible(this) &&
            key.isNotBlank() &&
            label.length <= 48 &&
            courseLinks.size < 12 &&
            courseNames.none { Recall.key(it) == key },
    ) {
        "请换一个未关联的课程名，最多关联 12 门。"
    }
    return copy(courseLinks = courseLinks + label)
}
