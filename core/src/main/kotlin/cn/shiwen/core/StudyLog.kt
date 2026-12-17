package cn.shiwen.core

import java.math.BigDecimal
import java.math.RoundingMode

data class Record(val entry: Entry, val attempt: Attempt) {
    val pending
        get() =
            entry.reviewSource ||
                entry.invalid(attempt) ||
                attempt.objection.isNotBlank() ||
                attempt.reflection == Reflection.VERIFY ||
                entry.grade(attempt).result == Result.UNKNOWN

    val unaided
        get() = Practice.independent(entry, attempt)

    val crossDay
        get() =
            attempt.variant == 1 &&
                entry.attempts.any { previous ->
                    previous.onDay < attempt.onDay &&
                        previous.variant == 0 &&
                        !entry.invalid(previous)
                }

    val outcome
        get() =
            when {
                pending -> "待核实"
                unaided -> "独立答对"
                entry.grade(attempt).result == Result.OPEN ->
                    attempt.reflection?.let { "自评 · " + it.label } ?: "待自评"
                entry.grade(attempt).reason == Reason.MISSING -> "依据待确认"
                entry.grade(attempt).reason == Reason.WRONG -> "比较对象有误"
                else -> entry.grade(attempt).result.label
            }
}

enum class ViewBy(val title: String) {
    ALL("全部"),
    SOLO("独立答对"),
    HELP("使用帮助"),
    TRANSFER("隔日换题"),
    VERIFY("待核实"),
    SELF("自评");

    fun accepts(row: Record) =
        when (this) {
            ALL -> true
            SOLO -> row.unaided
            HELP -> row.attempt.submitted.help != Aid.NONE
            TRANSFER -> row.crossDay
            VERIFY -> row.pending
            SELF -> row.attempt.reflection != null
        }
}

object StudyLog {
    fun collect(s: Shelf) =
        s.real
            .flatMap { e -> e.attempts.map { Record(e, it) } }
            .sortedByDescending { it.attempt.at }

    fun week(rows: List<Record>, today: Long) =
        (today - 6..today).map { d ->
            val answers = rows.filter { it.attempt.onDay == d }
            DayCount(d, answers.size, answers.count { it.unaided })
        }
}

data class DayCount(val date: Long, val volume: Int, val correct: Int)

/**
 * A small counterfactual exercise. Editing last year's value must never change the month-on-month
 * result.
 */
data class Trend(val lastYear: Int, val previous: Int, val current: Int) {
    init {
        require(minOf(lastYear, previous, current) >= 0)
    }

    private fun rate(base: Int) =
        if (base == 0) "无定义"
        else
            BigDecimal.valueOf(current.toLong() - base)
                .movePointRight(2)
                .divide(BigDecimal.valueOf(base.toLong()), 2, RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString() + "%"

    val monthly
        get() = rate(previous)

    val yearly
        get() = rate(lastYear)

    companion object {
        fun example(variant: Int) = if (variant == 0) Trend(120, 120, 132) else Trend(500, 400, 460)
    }
}
