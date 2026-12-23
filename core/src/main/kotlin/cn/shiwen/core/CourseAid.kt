package cn.shiwen.core

import kotlinx.serialization.Serializable

private val labels =
    mapOf(
        "hint" to "点开本题提示",
        "lesson" to "从本题回看讲义",
        "transcript" to "展开听力文字稿",
        "repeat" to "同题已出解析，按重做记录",
        "legacy" to "早期记录未区分求助方式",
    )

@Serializable
data class CourseSupport(val sources: List<String>, val at: Long, val use: String) {
    init {
        require(sources.size <= labels.size && sources.all { it in labels })
        require(at in 0..8_640_000_000_000_000L && use in listOf("", "yes", "no"))
    }
}

private fun aids(help: Boolean, support: CourseSupport?): List<String> =
    when {
        support != null && support.sources.isNotEmpty() -> support.sources
        help && support?.use != "yes" -> listOf("legacy")
        else -> emptyList()
    }

fun ChosenItem.helpedBy(action: String): ChosenItem =
    copy(
        help = true,
        support =
            CourseSupport(
                (aids(help, support) + action).distinct(),
                support?.at ?: 0,
                support?.use.orEmpty(),
            ),
    )

// A stale save, pause or submission must not undo a previously recorded hint.
fun ChosenItem.keepCourseHelp(old: ChosenItem?): ChosenItem {
    if (old == null || !old.help || old.key != key) return this
    val sources = (aids(old.help, old.support) + aids(help, support)).distinct()
    if (sources == listOf("legacy") && support == null) return copy(help = true)
    return copy(
        help = true,
        support = CourseSupport(sources, support?.at ?: 0, support?.use.orEmpty()),
    )
}

fun Workbook.courseReadings(d: CourseDraft): Map<String, Long> {
    val byLesson = mutableMapOf<String, Long>()
    for (v in visits) {
        if (v.course != d.course || v.version != d.version) continue
        val at = maxOf(v.at, v.alsoReadAt)
        if (at >= d.started) byLesson[v.lesson] = maxOf(at, byLesson[v.lesson] ?: 0)
    }
    return byLesson
}

fun ChosenItem.readingChoice(at: Long): String = support?.takeIf { it.at == at }?.use.orEmpty()

fun ChosenItem.declareReading(at: Long, use: String): ChosenItem =
    if (at == 0L || help) this else copy(support = CourseSupport(emptyList(), at, use))

// Freeze the evidence only on submission. Opening the reader never touches a draft.
fun ChosenItem.submittedEvidence(old: ChosenItem, at: Long, shown: Boolean): ChosenItem {
    val draft = keepCourseHelp(old)
    val item = if (shown) draft.helpedBy("repeat") else draft
    if (at == 0L)
        return item.copy(
            support = item.support?.takeIf { it.sources.isNotEmpty() }?.copy(at = 0L, use = ""),
        )
    val use = item.readingChoice(at)
    return item.copy(
        help = item.help || use == "yes",
        support = CourseSupport(aids(item.help, item.support), at, use),
    )
}

fun CourseResult.repeatOnly(): Boolean =
    support != null && support.sources == listOf("repeat") && support.use != "yes"

fun CourseResult.uncertainEvidence(): Boolean =
    !help && support != null && support.at > 0 && support.use != "no"

fun CourseResult.independentByReport(): Boolean =
    !help && support != null && support.at > 0 && support.use == "no"

private fun evidenceNote(help: Boolean, support: CourseSupport?): String {
    val list = aids(help, support).map { labels.getValue(it) }.toMutableList()
    if (support != null && support.at > 0 && "lesson" !in support.sources) {
        val opinion =
            when (support.use) {
                "yes" -> "本人确认参考"
                "no" -> "本人说明未参考"
                else -> "关联未确认"
            }
        list.add("期间读过本节，" + opinion)
    }
    return list.joinToString(" · ")
}

fun CourseResult.evidenceNote() = evidenceNote(help, support)

fun ChosenItem.evidenceNote() = evidenceNote(help, support)
