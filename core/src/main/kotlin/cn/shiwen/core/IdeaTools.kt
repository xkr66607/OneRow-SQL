package cn.shiwen.core

// Stable bit values are stored in private withdrawal receipts. No text is stored there.
enum class IdeaSlot(val label: String, val bit: Int) {
    Angle("候选方向", 1),
    Difference("差异假设", 2),
    Counter("可能的反例", 4),
    Measure("最小验证", 8),
    Omit("暂不采用", 0),
}

data class IdeaLine(val text: String, val slot: IdeaSlot)

private val splitIdea = Regex("(?<=[。！？!?；;])|[\\r\\n]+")
private val opposing = Regex("反例|除非|即使|不成立|没有变化|未改善|推翻")
private val testing = Regex("对照|记录|比较|观察|测量|统计|测试|验证|收集")
private val topic = Regex("题目|方向|我想做|打算做")

fun ideaLines(value: String): List<IdeaLine> {
    if (value.length > 420) return emptyList()
    return splitIdea
        .split(value)
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .map { text ->
            val slot =
                when {
                    opposing.containsMatchIn(text) -> IdeaSlot.Counter
                    testing.containsMatchIn(text) -> IdeaSlot.Measure
                    topic.containsMatchIn(text) -> IdeaSlot.Angle
                    else -> IdeaSlot.Difference
                }
            IdeaLine(text, slot)
        }
}

// No guessing an author, no fabricated conclusions, and no silent clipping.
fun IdeaRecord.appendIdea(lines: List<IdeaLine>): IdeaRecord? {
    if (
        lines.size !in 1..8 ||
            lines.all { it.slot == IdeaSlot.Omit } ||
            lines.any { it.text.isBlank() }
    )
        return null
    fun join(old: String, slot: IdeaSlot) =
        (listOf(old) + lines.filter { it.slot == slot }.map { it.text })
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    return copy(
            angle = join(angle, IdeaSlot.Angle),
            difference = join(difference, IdeaSlot.Difference),
            counter = join(counter, IdeaSlot.Counter),
            measure = join(measure, IdeaSlot.Measure),
        )
        .takeIf {
            it.angle.length <= 180 &&
                it.difference.length <= 1200 &&
                it.counter.length <= 1200 &&
                it.measure.length <= 1200
        }
}

fun IdeaRecord.selectedPrompt(fields: Int): String? {
    if (fields !in 1..15) return null
    val selected =
        listOf(
                IdeaSlot.Angle to angle,
                IdeaSlot.Difference to difference,
                IdeaSlot.Counter to counter,
                IdeaSlot.Measure to measure,
            )
            .filter { (slot, _) -> (fields and slot.bit) != 0 }
    if (selected.any { (_, text) -> text.isBlank() }) return null
    return selected.joinToString(" / ") { (slot, text) -> slot.label + "　" + text.trim() }
}
