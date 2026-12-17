package cn.shiwen.core

/**
 * Only examine explicitly dated classroom quantities. No grade or inference from arbitrary prose.
 */
object Comparison {
    private val measurement =
        Regex(
            """(去年|上年|今年|本年)?\s*(1[0-2]|[1-9])\s*月[^\d，。；！？\n]{0,14}?(\d+(?:\.\d+)?)\s*(万元|亿元|元|人次|人|件|册|份|次|台|个|株|本|千克|公斤|吨)""",
        )

    fun matchingBases(text: String, context: String = ""): Boolean {
        if (!text.contains("环比") && !context.contains("环比")) return false
        val found = measurement.findAll(text).map { it.groupValues }.toList()
        if (found.size != 3) return false
        val year = found.singleOrNull { it[1] == "去年" || it[1] == "上年" } ?: return false
        val month = year[2].toInt()
        val now = found.filterNot { it === year }
        if (month <= 1 || now.map { it[2].toInt() }.toSet() != setOf(month - 1, month)) return false
        val last = now.first { it[2].toInt() == month - 1 }
        return found.all { it[4] == year[4] } &&
            year[3].toDoubleOrNull()?.let {
                it.isFinite() && it > 0 && it == last[3].toDoubleOrNull()
            } == true
    }
}
