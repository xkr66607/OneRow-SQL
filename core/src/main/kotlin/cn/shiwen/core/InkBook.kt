package cn.shiwen.core

import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

@Serializable
data class Perspective(val name: String, val look: String, val limit: String, val next: String)

@Serializable
data class SubjectView(
    @kotlinx.serialization.SerialName("object") val objectName: String,
    val lenses: List<Perspective>,
)

@Serializable
data class SiteNote(
    val target: String,
    val lens: String,
    val fact: String = "",
    val guess: String = "",
    val check: String = "",
)

@Serializable
data class InkArea(val x: Int, val y: Int, val w: Int, val h: Int) {
    fun valid() = x >= 0 && y >= 0 && w >= 22 && h >= 22 && x + w <= 1000 && y + h <= 1000

    fun touches(b: InkArea) = x <= b.x + b.w && x + w >= b.x && y <= b.y + b.h && y + h >= b.y

    fun crop() = Box(x / 1000f, y / 1000f, w / 1000f, h / 1000f)

    companion object {
        fun row(i: Int) = InkArea(22, i * 200 + 8, 956, 184)

        fun point(x: Float, y: Float) =
            (x * 1000).roundToInt().coerceIn(0, 1000) * 1001 +
                (y * 1000).roundToInt().coerceIn(0, 1000)

        fun surround(dots: List<Int>): InkArea {
            val x = dots.minOf { it / 1001 }
            val y = dots.minOf { it % 1001 }
            return InkArea(x, y, dots.maxOf { it / 1001 } - x, dots.maxOf { it % 1001 } - y)
        }
    }
}

@Serializable
data class InkLine(
    val page: Int,
    val color: String,
    val dots: List<Int>,
    val start: Int = 0,
    val stop: Int = 0,
)

@Serializable data class CorrectedLine(val text: String, val version: Int)

@Serializable
data class InkStep(
    val page: Int,
    val box: InkArea,
    val id: String = uid(),
    val tag: String = "疑问",
    val text: String = "",
    val ask: String = "",
    val checked: Boolean = false,
    val locked: Boolean = false,
    val version: Int = 1,
    val target: String = "其他",
    val lens: String = "事实记录",
    val notes: List<SiteNote> = emptyList(),
    val prior: List<CorrectedLine> = emptyList(),
) {
    fun transcribe(value: String): InkStep {
        require(value.length <= 360)
        if (!checked || value == text) return copy(text = value)
        return copy(
            text = value,
            version = version + 1,
            checked = false,
            prior = (listOf(CorrectedLine(text, version)) + prior).take(4),
        )
    }

    fun fact() = notes.find { it.target == target && it.lens == lens } ?: SiteNote(target, lens)

    fun observation(fn: (SiteNote) -> SiteNote): InkStep {
        val current = fn(fact())
        val next = notes.filterNot { it.target == target && it.lens == lens } + current
        require(
            next.size <= 12 &&
                listOf(current.fact, current.guess, current.check).all { it.length <= 360 },
        )
        return copy(notes = next)
    }
}

@Serializable
data class InkBook(
    val mode: String = "静默记录",
    val paused: Boolean = false,
    val history: Boolean = false,
    val handed: Boolean = false,
    val page: Int = 0,
    val total: Int = 1,
    val tick: Int = 0,
    val strokes: List<InkLine> = emptyList(),
    val steps: List<InkStep> = emptyList(),
    val selected: String = "",
) {
    val active
        get() = steps.find { it.id == selected }

    val frozen
        get() = mode == "独立训练" && handed

    private fun editable() {
        require(!paused && !frozen)
    }

    private fun changed(line: InkLine): List<InkStep> {
        val area = InkArea.surround(line.dots)
        return steps.map {
            if (it.page == line.page && it.checked && it.box.touches(area)) it.copy(checked = false)
            else it
        }
    }

    fun add(color: String, points: List<Int>): InkBook {
        editable()
        require(
            points.size in 1..800 &&
                points.all { it in 0..1002000 } &&
                strokes.size < 600 &&
                strokes.sumOf { it.dots.size } + points.size <= 24000,
        )
        val at = if (history) tick + 1 else 0
        val line = InkLine(page, color, points.toList(), at)
        return copy(strokes = strokes + line, steps = changed(line), tick = at)
    }

    fun undo(): InkBook {
        editable()
        val i = strokes.indexOfLast { it.page == page && it.stop == 0 }
        if (i < 0) return this
        val line = strokes[i]
        val keep = history && line.start > 0
        val list = strokes.toMutableList()
        if (keep) list[i] = line.copy(stop = tick + 1) else list.removeAt(i)
        return copy(strokes = list, steps = changed(line), tick = if (keep) tick + 1 else tick)
    }

    fun retain(on: Boolean) =
        if (on) copy(history = true)
        else
            copy(
                history = false,
                tick = 0,
                strokes = strokes.filter { it.stop == 0 }.map { it.copy(start = 0) },
            )

    fun visible(instant: Int? = null) = strokes.filter {
        it.page == page &&
            if (instant == null) it.stop == 0
            else it.start in 1..instant && (it.stop == 0 || it.stop > instant)
    }

    fun overlaps(box: InkArea) = steps.filter { it.page == page && it.box.touches(box) }

    fun bind(box: InkArea, again: Boolean = false): InkBook {
        editable()
        require(box.valid())
        if (again) return mark { it.copy(box = box, checked = false) }
        require(steps.size < 48)
        val item = InkStep(page, box)
        return copy(steps = steps + item, selected = item.id)
    }

    fun mark(id: String = selected, op: (InkStep) -> InkStep): InkBook {
        editable()
        require(steps.any { it.id == id })
        return copy(steps = steps.map { if (it.id == id) op(it) else it })
    }

    fun flip(to: Int): InkBook {
        require(!paused && to in 0..minOf(7, total) && (!frozen || to < total))
        return copy(
            page = to,
            total = maxOf(total, to + 1),
            selected = steps.firstOrNull { it.page == to }?.id.orEmpty(),
        )
    }

    fun sequence() =
        steps
            .filter { it.tag == "推导" }
            .sortedWith(compareBy({ it.page }, { it.box.y }, { it.box.x }))

    fun inspect(s: InkStep): ProbeResult? {
        if (mode == "静默记录" || mode == "独立训练" && !handed || paused || s.tag != "推导") return null
        if (s.locked || !s.checked || s.text.isBlank())
            return ProbeResult("先核对这一行", "符号或分母不清时不试算。请补拍或改字，再确认。")
        fun equation(x: String) = '=' in x || '＝' in x
        if (equation(s.text)) return IdentityProbe.inspect(s.text)
        val list = sequence()
        val last =
            list.getOrNull(list.indexOfFirst { it.id == s.id } - 1)
                ?: return ProbeResult("推导起点", "下一步把变形后的表达式写在下一行，分别圈为推导。")
        if (last.locked || !last.checked || last.text.isBlank() || equation(last.text))
            return ProbeResult("先核对上一步", "相邻两行请各写一个确认过的表达式。单行等式单独试算。")
        val result = IdentityProbe.inspect(last.text + "=" + s.text)
        return result.copy(detail = "上一步　" + last.text + "\n" + result.detail)
    }
}
