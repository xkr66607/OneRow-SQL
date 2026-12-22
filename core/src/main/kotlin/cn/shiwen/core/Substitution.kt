package cn.shiwen.core

/** A pair is distinct from an equality. A pending check never counts as a wrong answer. */
data class SubstitutionCheck(
    val report: ProbeResult,
    val previous: InkStep? = null,
    val mismatch: Boolean = false,
    val canRevert: Boolean = false,
)

private data class Substitution(
    val symbol: String,
    val factor: Long,
    val square: Boolean,
    val offset: Long,
    val low: Long,
    val high: Long,
) {
    fun at(x: Long) = factor * (if (square) x * x else x) + offset

    fun expression(x: Long) =
        "$factor×($x)" + (if (square) "²" else "") +
            when {
                offset > 0 -> "+$offset"
                offset < 0 -> offset.toString()
                else -> ""
            }
}

private val definition = Regex(
    """([ut])=([+-]?)(?:([0-9]{1,3})\*?)?x(\^2)?([+-][0-9]{1,3})?,x:([+-]?[0-9]{1,3})→([+-]?[0-9]{1,3})""",
)
private val ends = Regex("""(换回(?:原变量)?x,)?([a-zA-Z]):([+-]?[0-9]{1,10})→([+-]?[0-9]{1,10})""")
private val decision = Regex("""我?(?:打算|会|准备|要)?先?换回(?:原变量x?|x)(?:再代入)?[。.]?""")
private val separatedDigits = Regex("""[0-9０-９][\s　]+[0-9０-９]""")
private val boundaryStart = Regex("""^(?:换回|[utx]:)""")

private fun normalizeStep(raw: String): String {
    if (raw.length > 360 || '\n' in raw || '\r' in raw || separatedDigits.containsMatchIn(raw)) return ""
    // Do not fold arbitrary Unicode numerals or read separated digits as one integer.
    return buildString {
        for (c in raw) when (c) {
            ' ', '\t', '　' -> Unit
            in '０'..'９' -> append('0' + (c - '０'))
            '²' -> append("^2")
            '−', '－' -> append('-')
            '＋' -> append('+')
            '×', '＊' -> append('*')
            '＝' -> append('=')
            '，', '；', ';' -> append(',')
            '：', '从' -> append(':')
            '到' -> append('→')
            else -> append(c)
        }
    }.replace("->", "→")
}

private fun changeOfVariable(raw: String): Substitution? {
    val m = definition.matchEntire(raw)?.groupValues ?: return null
    val a = m[3].ifEmpty { "1" }.toLong()
    if (a == 0L) return null
    return Substitution(
        m[1], if (m[2] == "-") -a else a, m[4].isNotEmpty(),
        m[5].ifEmpty { "0" }.toLong(), m[6].toLong(), m[7].toLong(),
    )
}

fun InkBook.substitution(s: InkStep): SubstitutionCheck? {
    if (s.tag != "推导" || paused || (mode != "边写边查" && !frozen) ||
        !s.checked || s.locked || s.text.isBlank()
    ) return null
    val text = normalizeStep(s.text)
    if (text.startsWith("u=") || text.startsWith("t=")) {
        val plan = changeOfVariable(text)
            ?: return SubstitutionCheck(ProbeResult("换元式还不能核对", "请在同一行写出换元式和 x 的原界，只支持非零整数倍的 x 或 x² 再加减整数。"))
        return SubstitutionCheck(
            ProbeResult("已读到换元式", "把 ${plan.symbol} 的上下限写在下一行，或说明会先换回 x。两行都确认后再核对。"),
        )
    }
    val next = ends.matchEntire(text)?.groupValues
    val back = decision.matches(text)
    if (!back && next == null && !boundaryStart.containsMatchIn(text)) return null
    val prior = adjacent(s)?.takeIf { it.checked && !it.locked && it.text.isNotBlank() }
        ?: return SubstitutionCheck(ProbeResult("先核对换元式", "请把换元式和 x 的端点写在同页紧邻的上一行，分开标记并分别确认。"))
    if (prior.box.y + prior.box.h > s.box.y)
        return SubstitutionCheck(ProbeResult("这两行有重叠", "请先重绑其中一行，分开后再核对。"))
    val plan = changeOfVariable(normalizeStep(prior.text))
        ?: return SubstitutionCheck(ProbeResult("先核对换元式", "上一行需要同时写明换元式和 x 的原界。"))
    fun pair(title: String, detail: String, wrong: Boolean = false, canRevert: Boolean = false) =
        SubstitutionCheck(ProbeResult(title, detail), prior, wrong, canRevert)

    val dismissed = s.ignored.isNotBlank() && s.ignored == pairKey(s)
    val stated = decision.matches(normalizeStep(s.ask))
    if (back || stated || dismissed)
        return pair(
            "换回原变量再代入",
            "先将原函数中的 ${plan.symbol} 完全换回 x，再按原顺序只代入 x 的原界。仍用 ${plan.symbol} 时要换界。这一步留待你核对。",
            canRevert = !back && !stated,
        )
    if (next == null || next[3].toLong() !in -1_000_000_000L..1_000_000_000L ||
        next[4].toLong() !in -1_000_000_000L..1_000_000_000L
    ) return pair("这行的界还不能核对", "请写出变量和两个绝对值不超过十亿的整数，用箭头表示代入顺序。")
    val left = next[3].toLong()
    val right = next[4].toLong()
    if (next[2] == "x") {
        if (next[1].isEmpty()) return pair("先确认用哪个变量代入", "如果准备换回 x，请明确写出“换回x，x:下限→上限”。")
        return if (left == plan.low && right == plan.high)
            pair("换回原变量再代入", "两个端点和原来的 x 对应。先确认原函数已完全换回 x，再代入原界。")
        else pair("换回后再查原界", "请核对上一行 x 原来的两个端点和先后顺序。", wrong = true)
    }
    if (next[2] != plan.symbol || next[1].isNotEmpty())
        return pair("两行变量不同", "上一步定义的是 ${plan.symbol}。请先确认两行使用同一个换元关系。")
    if (plan.square && plan.low * plan.high < 0)
        return pair("先核对单调区间", "原区间跨过零。先考虑要不要分段，不能只根据两端判定换元过程。")

    val from = plan.at(plan.low)
    val to = plan.at(plan.high)
    if (left == from && right == to)
        return pair("换元上下限相符", "x = ${plan.low} 对应 ${plan.symbol} = $left，x = ${plan.high} 对应 ${plan.symbol} = $right。")

    val reversed = left == to && right == from
    val title = when {
        left == plan.low && right == plan.high -> "换元后沿用了原上下限"
        reversed -> "先核对两端的顺序"
        else -> "换元端点需要复查"
    }
    val places = buildList {
        if (left != from) add("原下限 x = ${plan.low} 代入，算 ${plan.expression(plan.low)}")
        if (right != to) add("原上限 x = ${plan.high} 代入，算 ${plan.expression(plan.high)}")
    }
    val order = if (reversed) "如另加负号交换了上下限，请自行复核符号。" else "按原端点顺序对应，不能只按大小排序。"
    return pair(title, places.joinToString("。") + "。" + order, wrong = true, canRevert = true)
}
