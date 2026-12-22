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
    val submissions: List<CorrectedLine> = emptyList(),
    val group: String = "",
    val ignored: String = "",
) {
    fun transcribe(value: String): InkStep {
        require(value.length <= 360)
        if (!checked || value == text) return copy(text = value, ignored = "")
        return copy(
            text = value,
            ignored = "",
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
        val old = requireNotNull(steps.find { it.id == id })
        val next = op(old)
        // A stroke or “看不清” may unconfirm the first line before editing. Its version
        // then stays the same, so a dismissal on the next line must be removed explicitly.
        val invalidate = old.tag == "推导" && old.text != next.text && old.version == next.version
        return copy(steps = steps.map {
            when {
                it.id == id -> next
                invalidate && it.ignored.startsWith("$id/") -> it.copy(ignored = "")
                else -> it
            }
        })
    }

    fun flip(to: Int): InkBook {
        require(!paused && to in 0..minOf(7, total) && (!frozen || to < total))
        return copy(
            page = to,
            total = maxOf(total, to + 1),
            selected = steps.firstOrNull { it.page == to }?.id.orEmpty(),
        )
    }

    fun splitIssue(s: InkStep, raw: String): String {
        val n = sheetLines(raw).size
        return when {
            n !in 2..8 || raw.length > 360 -> "请一次框 2 到 8 行，合计不超过 360 字。"
            s.locked -> "先补拍或校正，再取消「看不清」。"
            s.submissions.isNotEmpty() || s.prior.isNotEmpty() || s.notes.isNotEmpty() ->
                "这处已有原稿记录，请另外圈选一个新位置。"
            s.tag !in listOf("推导", "分录") -> "先把位置标为推导或分录。"
            steps.size + n - 1 > 48 -> "一份草稿最多保存 48 处标记。"
            s.box.h < n * 22 -> "选区过矮，请重新框住全部行。"
            else -> ""
        }
    }

    // Boxes are provisional. Each row needs a separate confirmation.
    fun splitRows(id: String, raw: String): InkBook {
        editable()
        val s = requireNotNull(active)
        require(id == s.id && page == s.page && splitIssue(s, raw).isEmpty())
        val list = sheetLines(raw)
        fun start(i: Int) = s.box.h * i / list.size
        val pieces = list.mapIndexed { i, text ->
            s.copy(
                id = if (i == 0) s.id else uid(),
                text = text,
                checked = false,
                version = if (i == 0) s.version + 1 else 1,
                ask = if (i == 0) s.ask else "",
                group = s.id,
                ignored = "",
                box = s.box.copy(y = s.box.y + start(i), h = start(i + 1) - start(i)),
            )
        }
        return copy(steps = steps.flatMap { if (it.id == s.id) pieces else listOf(it) })
    }

    fun handPaper(): InkBook {
        require(!paused && mode == "独立训练")
        if (handed) return copy(handed = false)
        return copy(
            handed = true,
            steps =
                steps.map { s ->
                    if (!s.checked || s.locked || s.text.isBlank() || s.tag !in listOf("推导", "分录"))
                        s
                    else {
                        val snap = CorrectedLine(s.text, s.version)
                        val initial = s.submissions.firstOrNull()
                        s.copy(
                            submissions =
                                if (initial != null && initial.text != snap.text)
                                    listOf(initial, snap)
                                else listOf(initial ?: snap),
                        )
                    }
                },
        )
    }

    fun sequence() =
        steps
            .filter { it.tag == "推导" || it.tag == "分录" }
            .sortedWith(compareBy({ it.page }, { it.box.y }, { it.box.x }))

    fun adjacent(s: InkStep): InkStep? {
        val rows = sequence()
        return rows.getOrNull(rows.indexOfFirst { it.id == s.id } - 1)?.takeIf {
            it.page == s.page && it.tag == s.tag
        }
    }

    fun pairKey(s: InkStep) =
        adjacent(s)?.let { it.id + "/" + it.version + "/" + s.version }.orEmpty()

    private fun ledger(s: InkStep): ProbeResult {
        val rows = sequence().filter { it.tag == "分录" && it.page == s.page && it.group == s.group }
        if (rows.lastOrNull()?.id != s.id || rows.size < 2)
            return ProbeResult("分录核对", "一笔业务每行一条，例如「借 库存商品 300」「贷 银行存款 300」。在同组末行核对。")
        if (rows.size > 8) return ProbeResult("请把业务分开", "一次最多 8 行，请按一笔业务框选并按行拆分。")
        var debit = 0L
        var credit = 0L
        for (x in rows) {
            val m = entryLine.matchEntire(x.text.trim())
            if (!x.checked || x.locked || m == null)
                return ProbeResult("先核对分录行", "逐行核对借贷方向、科目和人民币金额，保留至多两位小数。含多笔业务、负数或混合币种请分开核实。")
            val cents =
                m.groupValues[3].filter { it.isDigit() }.toLong() * 100 +
                    m.groupValues[4].padEnd(2, '0').toLong()
            if (cents <= 0) return ProbeResult("先核对金额", "只对正数金额做加总。")
            if (m.groupValues[1] == "借") debit += cents else credit += cents
        }
        fun fmt(n: Long) = (n / 100).toString() + "." + (n % 100).toString().padStart(2, '0')
        val total = "借方 " + fmt(debit) + " 元，贷方 " + fmt(credit) + " 元。"
        return if (debit == credit) ProbeResult("借贷合计相等", total + "只核金额，业务、科目和方向需另核。")
        else
            ProbeResult(
                "借贷合计不相等",
                total + "相差 " + fmt(kotlin.math.abs(debit - credit)) + " 元。先查本笔业务有没有漏行、方向或小数点写错。",
            )
    }

    fun inspect(s: InkStep): ProbeResult? {
        if (mode == "静默记录" || mode == "独立训练" && !handed || paused || s.tag !in listOf("推导", "分录"))
            return null
        if (s.locked || !s.checked || s.text.isBlank())
            return ProbeResult("先核对这一行", "符号或分母不清时不试算。请补拍或改字，再确认。")
        if (s.tag == "分录") return ledger(s)
        substitution(s)?.let { return it.report }
        fun equation(x: String) = '=' in x || '＝' in x
        if (equation(s.text)) return IdentityProbe.inspect(s.text)
        val last = adjacent(s) ?: return ProbeResult("推导起点", "下一步把变形后的表达式写在下一行，分别圈为推导。")
        if (last.locked || !last.checked || last.text.isBlank() || equation(last.text))
            return ProbeResult("先核对上一步", "相邻两行请各写一个确认过的表达式。单行等式单独试算。")
        if (last.box.y + last.box.h > s.box.y) return ProbeResult("这两行有重叠", "请先重绑其中一行，分开后再核对。")
        if (s.ignored == pairKey(s)) return ProbeResult("这两行分开记录", "你已取消这次相邻试算。改字后将重新核对。")
        return IdentityProbe.inspect(last.text + "=" + s.text)
    }
}

private val entryLine =
    Regex(
        """(借|贷)\s*[:：]?\s*([\u3400-\u9fff（）()·—]{1,48})\s*[￥¥]?\s*((?:[1-9]\d{0,2}(?:[,，]\d{3}){1,2}|[1-9]\d{0,8}|0))(?:\.(\d{1,2}))?""",
    )

fun sheetLines(text: String) = text.lines().map { it.trim() }.filter { it.isNotEmpty() }

fun compareHint(p: InkStep?): String =
    when {
        p == null -> "先检查等号两侧的符号及括号。"
        Regex("""\([^()]+[+\-−][^()]+\)\s*(\^\s*2|²)""").containsMatchIn(p.text) ->
            "把平方写成两个括号相乘，只圈出交叉乘出来的项。"
        '/' in p.text || '÷' in p.text -> "先圈出整个分母，再写出分母不能为零的条件。"
        Regex("""[-−]\s*\(""").containsMatchIn(p.text) -> "只检查括号前的负号有没有作用到每一项。"
        else -> "对照这两行，只检查发生变化的项和正负号。"
    }
