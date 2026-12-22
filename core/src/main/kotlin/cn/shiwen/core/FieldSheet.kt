package cn.shiwen.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import java.time.Instant
import kotlinx.serialization.Serializable

@Serializable
data class FieldReading(
    val cell: Int,
    val seconds: Int,
    val events: Int,
    val condition: String,
    val reason: String = "",
    val at: Long = now(),
) {
    init {
        require(
            cell in 0..3 &&
                seconds in 0..3600 &&
                events in 0..9999 &&
                reason.length <= 160 &&
                condition.length <= 160 &&
                (reason.isNotBlank() || seconds >= 10 && condition.isNotBlank()),
        )
    }

    val rate
        get() = events * 60.0 / seconds
}

@Serializable
data class FieldSnapshot(
    val n: Int,
    val guess: String,
    val weight: Int,
    val explanation: String,
    val at: Long = now(),
) {
    init {
        require(
            n in 4..80 &&
                guess in FieldSheet.outcomes &&
                weight in 0..100 &&
                explanation.isNotBlank() &&
                explanation.length <= 600,
        )
    }
}

data class Rates(
    val pairs: List<List<Double>>,
    val early: String,
    val late: String,
    val result: String,
    val fixed: String,
    val share: List<Double>,
    val totals: List<Pair<Int, Int>>,
) {
    val reversal
        get() = early == late && early != "相同" && result != "相同" && result != early

    val verdict
        get() = if (reversal) "分开看和合起来看，方向相反" else "两段的比较没有同时反转"
}

@Serializable
data class FieldSheet(
    val demo: Boolean = false,
    val a: String = "北门",
    val b: String = "南门",
    val early: String = "平峰",
    val late: String = "高峰",
    val unit: String = "人次",
    val aim: String = "同向越过入口线算一次，两处按相同口径记录",
    val cell: Int = 0,
    val events: String = "",
    val seconds: String = "",
    val condition: String = "",
    val skip: Boolean = false,
    val reason: String = "",
    val history: List<FieldReading> = emptyList(),
    val snapshots: List<FieldSnapshot> = emptyList(),
    val guess: String = "",
    val revealed: Boolean = false,
    val weight: Int = 50,
    val why: String = "",
) {
    init {
        require(
            listOf(a, b, early, late, unit).all { it.length <= 40 } &&
                aim.length <= 160 &&
                cell in 0..3 &&
                events.length <= 4 &&
                seconds.length <= 4,
        )
        require(
            history.size <= 80 &&
                snapshots.size <= 80 &&
                why.length <= 600 &&
                weight in 0..100 &&
                condition.length <= 160 &&
                reason.length <= 160,
        )
    }

    val names
        get() = listOf("$a · $early", "$a · $late", "$b · $early", "$b · $late")

    private fun key(t: String) = Normalizer.normalize(t, Normalizer.Form.NFKC).lowercase().trim()

    val validPlan
        get() =
            listOf(a, b, early, late, unit, aim).none { it.isBlank() } &&
                key(a) != key(b) &&
                key(early) != key(late)

    val dirty
        get() = condition.isNotEmpty() || seconds.isNotEmpty() || events.isNotEmpty() || skip

    val frozen
        get() =
            snapshots.lastOrNull()?.let {
                it.n == history.size && it.weight == weight && it.explanation == why.trim()
            } == true

    val validReading
        get() =
            !demo &&
                validPlan &&
                history.size < 80 &&
                (!revealed || frozen) &&
                listOf(events, seconds).all { t -> t.all { it in '0'..'9' } } &&
                (seconds.toIntOrNull() ?: 0) <= 3600 &&
                (if (skip) reason.isNotBlank()
                else
                    condition.isNotBlank() &&
                        events.isNotEmpty() &&
                        (seconds.toIntOrNull() ?: 0) >= 10)

    fun active(n: Int = history.size) = List(4) { i -> history.take(n).lastOrNull { it.cell == i } }

    fun record(): FieldSheet {
        require(validReading)
        val r =
            FieldReading(
                cell,
                seconds.toIntOrNull() ?: 0,
                events.toIntOrNull() ?: 0,
                condition.trim(),
                if (skip) reason.trim() else "",
            )
        val next =
            copy(
                history = history + r,
                skip = false,
                reason = "",
                condition = "",
                events = "",
                seconds = "",
                revealed = false,
                weight = 50,
                guess = "",
                why = "",
            )
        val target = next.active().indexOfFirst { it == null || it.reason.isNotBlank() }
        return if (skip || target < 0) next else next.copy(cell = target)
    }

    fun checkGuess(): FieldSheet {
        require(!dirty && guess in outcomes && measure() != null && !revealed)
        return copy(revealed = true)
    }

    fun save(): FieldSheet {
        require(
            revealed &&
                measure() != null &&
                guess in outcomes &&
                why.isNotBlank() &&
                snapshots.size < 80,
        )
        if (frozen) return this
        return copy(snapshots = snapshots + FieldSnapshot(history.size, guess, weight, why.trim()))
    }

    fun measure(n: Int = history.size, w: Int = weight): Rates? {
        if (n !in 4..history.size || w !in 0..100 || !validPlan) return null
        val list = active(n).filterNotNull()
        if (list.size != 4 || list.any { it.reason.isNotBlank() || it.seconds < 10 }) return null
        val (x, y, z, t) = list
        val one = x.events + y.events to x.seconds + y.seconds
        val two = z.events + t.events to z.seconds + t.seconds
        fun sign(d: Long) =
            when {
                d > 0 -> "更高"
                d < 0 -> "更低"
                else -> "相同"
            }
        fun mix(u: FieldReading, v: FieldReading) = u.rate * w / 100 + v.rate * (100 - w) / 100
        // Bounds of 9999 events and 3600 seconds keep these products in Long.
        fun weighted(u: FieldReading, v: FieldReading) =
            w.toLong() * u.events * v.seconds + (100L - w) * v.events * u.seconds
        val fixed =
            sign(weighted(z, t) * x.seconds * y.seconds - weighted(x, y) * z.seconds * t.seconds)
        val result = sign(two.first.toLong() * one.second - one.first.toLong() * two.second)
        val rows =
            listOf(
                listOf(x.rate, z.rate),
                listOf(y.rate, t.rate),
                listOf(one.first * 60.0 / one.second, two.first * 60.0 / two.second),
                listOf(mix(x, y), mix(z, t)),
            )
        return Rates(
            rows,
            sign(z.events.toLong() * x.seconds - x.events.toLong() * z.seconds),
            sign(t.events.toLong() * y.seconds - y.events.toLong() * t.seconds),
            result,
            fixed,
            listOf(x.seconds * 100.0 / one.second, z.seconds * 100.0 / two.second),
            listOf(one, two),
        )
    }

    /** Keep the old weight fixed before showing the impact of a changed assumption. */
    fun changes(index: Int): String {
        val before = snapshots.getOrNull(index - 1) ?: return ""
        val after = snapshots.getOrNull(index) ?: return ""
        if (before.n > after.n) return ""
        val previous = measure(before.n, before.weight) ?: return ""
        val held = measure(after.n, before.weight) ?: return ""
        val current = measure(after.n, after.weight) ?: return ""
        val extra = history.subList(before.n, after.n)
        val changed = cells.filterIndexed { cell, _ ->
            extra.any { it.cell == cell && it.reason.isBlank() }
        }
        val failures = extra.count { it.reason.isNotBlank() }
        return listOf(
                "与第 $index 次相比",
                if (changed.isEmpty()) "没有新增有效观察，调整假设或文字不算一次实测。"
                else "补测了" + changed.joinToString("、") + "，另有 $failures 次失败未当零计。",
                "按实际时长合并，每分钟甲 / 乙从 " +
                    paired(previous.pairs[2]) +
                    " 变为 " +
                    paired(current.pairs[2]) +
                    "。",
                "固定时段一占比 ${before.weight}%，上次 " +
                    paired(previous.pairs[3]) +
                    "，本次 " +
                    paired(held.pairs[3]) +
                    "。",
                if (before.weight == after.weight) "两次采用相同的假设占比。"
                else "只把本次假设占比改到 ${after.weight}%，得到 " + paired(current.pairs[3]) + "。",
                "还需核对现场条件，速率变化不能单独说明原因。",
            )
            .joinToString("\n")
    }

    /** Only fixed labels and computed numbers. No names, times, free text or file links. */
    fun summary(index: Int): String {
        val row = snapshots[index]
        val m = requireNotNull(measure(row.n, row.weight))
        return buildString {
            appendLine("双时段 · 匿名计数摘要 / " + if (demo) "练习数据" else "本人录入，未核实现场")
            active(row.n).filterNotNull().forEachIndexed { i, v ->
                appendLine(cells[i] + "　${v.events} 次 / ${v.seconds} 秒")
            }
            appendLine("已排除失败记录 " + history.take(row.n).count { it.reason.isNotBlank() } + " 次。")
            appendLine("按实际时长合并，每分钟甲 / 乙　" + paired(m.pairs[2]))
            appendLine("假设时段一均占 ${row.weight}%，每分钟甲 / 乙　" + paired(m.pairs[3]))
            append(changes(index).ifBlank { "只比较观测速率，不能单独说明原因。" })
        }
    }

    fun output(index: Int): String {
        val row = snapshots[index]
        val m = requireNotNull(measure(row.n, row.weight))
        return buildString {
            appendLine("拾问 · 双时段观察 / " + if (demo) "练习数据" else "本人录入，未核实现场")
            appendLine("记录规则　" + aim)
            val rows = history.take(row.n)
            rows.forEachIndexed { i, v ->
                val status =
                    when {
                        v.reason.isNotBlank() -> "失败 · " + v.reason
                        rows.drop(i + 1).any { it.cell == v.cell } -> "已补测替代"
                        else -> "本次采用"
                    }
                appendLine(
                    listOf(
                            (i + 1).toString(),
                            names[v.cell],
                            Instant.ofEpochMilli(v.at).toString(),
                            v.events.toString() + unit,
                            v.seconds.toString() + " 秒",
                            v.condition,
                            status,
                        )
                        .joinToString("　"),
                )
            }
            appendLine("合并前的预测　乙比甲" + row.guess)
            appendLine("每分钟" + unit + "　甲 " + a + " / 乙 " + b)
            m.pairs.forEachIndexed { i, p ->
                appendLine(
                    listOf(early, late, "按实际时长合并", "假设两处 " + early + " 均占 " + row.weight + "%")[i] +
                        "　" +
                        p.joinToString(" / ") { show(it) },
                )
            }
            appendLine("按实际时长，乙比甲" + m.result + "。用相同时段占比，乙比甲" + m.fixed + "。")
            appendLine(m.verdict)
            appendLine("自述　" + row.explanation)
            appendLine("仅比较观测速率，无法单独判断原因。")
        }
    }

    companion object {
        private val cells = listOf("甲时段一", "甲时段二", "乙时段一", "乙时段二")

        private fun paired(values: List<Double>) = values.joinToString(" / ") { show(it) }

        val outcomes = listOf("更高", "更低", "相同")

        fun example() =
            FieldSheet(
                demo = true,
                history =
                    listOf(6 to 180, 54 to 360, 18 to 360, 30 to 180).mapIndexed { i, p ->
                        FieldReading(i, p.second, p.first, "教学数据")
                    },
            )

        fun show(value: Double) =
            BigDecimal.valueOf(value)
                .setScale(3, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
    }
}
