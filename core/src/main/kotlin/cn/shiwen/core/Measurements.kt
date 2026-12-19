package cn.shiwen.core

import java.util.Locale
import kotlinx.serialization.Serializable

data class DataPoint(
    val row: Int,
    val name: String,
    val raw: String,
    val value: Double?,
    val issue: String,
    val duplicate: Boolean = false,
    val unusual: Boolean = false,
    val excluded: Boolean = false,
)

private fun quantile(nums: List<Double>, k: Double): Double {
    val n = (nums.size - 1) * k
    val lo = n.toInt()
    return nums[lo] + (nums[kotlin.math.ceil(n).toInt()] - nums[lo]) * (n - lo)
}

data class Measurements(val values: List<Double>) {
    val n
        get() = values.size

    val average
        get() = if (n == 0) null else values.average()

    val median
        get() = if (n == 0) null else quantile(values, .5)

    val display
        get() = "n=$n，均值 " + decimal(average) + "，中位数 " + decimal(median)

    companion object {
        fun decimal(v: Double?): String =
            when {
                v == null -> "无有效值"
                v != 0.0 && kotlin.math.abs(v) < 0.00005 -> String.format(Locale.ROOT, "%.3e", v)
                else ->
                    String.format(Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.').let {
                        if (it == "-0") "0" else it
                    }
            }
    }
}

data class ReadingStats(
    val rows: List<DataPoint>,
    val before: Measurements,
    val after: Measurements,
    val repeats: Int,
) {
    val missing
        get() = rows.count { it.issue == "缺失" }

    val invalid
        get() = rows.count { it.issue != "" && it.issue != "缺失" }

    val candidates
        get() = rows.count { it.unusual }

    val removed
        get() = before.n - after.n

    val summary
        get() =
            rows.size.toString() +
                " 行，缺失 $missing，格式待核 $invalid，重复编号 $repeats 组，离群候选 $candidates 行。"
}

@Serializable
data class DataRun(
    val id: String = uid(),
    val at: Long = now(),
    val name: String = "",
    val unit: String = "",
    val raw: String = "",
    val omitted: List<Int> = emptyList(),
    val why: String = "",
    val condition: String = "",
    val observed: String = "",
    val failure: String = "",
    val next: String = "",
    val links: List<SourceUse> = emptyList(),
) {
    fun inspect(): ReadingStats {
        require(raw.length <= 16000)
        val lines = raw.removePrefix("\uFEFF").lines()
        require(lines.size <= 1000)
        val rows = mutableListOf<DataPoint>()
        val counts = mutableMapOf<String, Int>()
        val excluded = omitted.toSet()
        lines.forEachIndexed { i, row ->
            if (row.isBlank()) return@forEachIndexed
            val pieces = row.split(',', '\t', '，').map { it.trim() }
            val key = pieces.first()
            val t = pieces.getOrNull(1).orEmpty()
            val value = t.toDoubleOrNull()
            val issue =
                when {
                    pieces.size != 2 || key.isBlank() || key.length > 80 -> "行格式有误"
                    t.lowercase(Locale.ROOT) in missingTokens -> "缺失"
                    !number.matches(t) ||
                        value == null ||
                        !value.isFinite() ||
                        kotlin.math.abs(value) > 1e9 -> "数值待查"
                    else -> ""
                }
            if (key.isNotBlank()) counts[key] = (counts[key] ?: 0) + 1
            rows +=
                DataPoint(
                    i,
                    key,
                    row,
                    if (issue.isEmpty()) value else null,
                    issue,
                    excluded = i in excluded,
                )
        }
        val nums = rows.mapNotNull { it.value }.sorted()
        val q1 = if (nums.size >= 4) quantile(nums, .25) else 0.0
        val q3 = if (nums.size >= 4) quantile(nums, .75) else 0.0
        val span = 1.5 * (q3 - q1)
        return ReadingStats(
            rows.map { r ->
                r.copy(
                    duplicate = (counts[r.name] ?: 0) > 1,
                    unusual =
                        r.value != null &&
                            nums.size >= 4 &&
                            (r.value < q1 - span || r.value > q3 + span),
                )
            },
            Measurements(nums),
            Measurements(rows.filterNot { it.excluded }.mapNotNull { it.value }.sorted()),
            counts.values.count { it > 1 },
        )
    }

    fun issue(): String {
        if (name.isBlank() || unit.isBlank() || condition.isBlank()) return "写明名称、单位和测量条件。"
        val s = runCatching { inspect() }.getOrNull() ?: return "一次最多 1000 行、16000 字。"
        return when {
            s.rows.isEmpty() -> "请录入原始数据，每行包含编号和测量值。"
            s.removed > 0 && why.isBlank() -> "给筛选副本写下排除原因。"
            s.after.n == 0 && failure.isBlank() -> "没有有效观测，请记录失败原因。"
            else -> ""
        }
    }

    fun describe(): List<String> {
        val s = inspect()
        return listOf(
                "$name（$unit） · $condition",
                s.summary,
                "原始有效值 " + s.before.display + " → 筛选副本 " + s.after.display,
                if (s.removed > 0) "人工排除 " + s.removed + " 行 · " + why else "未手动排除。",
                observed,
                if (failure.isNotBlank()) "失败记录　$failure" else "",
                if (next.isNotBlank()) "下次补测　$next" else "",
            )
            .filter { it.isNotBlank() }
    }

    companion object {
        private val number = Regex("""^[+-]?(?:\d+(?:\.\d{1,8})?|\.\d{1,8})$""")
        private val missingTokens = setOf("", "-", "—", "na", "n/a", "null", "缺失", "未披露")
    }
}
