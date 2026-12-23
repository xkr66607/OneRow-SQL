package cn.shiwen.core

private fun Workbook.portableLessons(): List<WorkbookRecord> =
    visits + notes + drafts + sheets + ratings + dates + issues

fun Workbook.carryChoices(): List<String> =
    (visits.map { it.course } +
            notes.map { it.course } +
            drafts.map { it.course } +
            sheets.map { it.course } +
            ratings.map { it.course } +
            dates.map { it.course } +
            issues.map { it.course })
        .distinct()

fun Workbook.pickCarry(course: String): Workbook {
    val papers = sheets.filter { it.course == course }
    val ids = papers.mapTo(hashSetOf()) { it.id }
    return Workbook(
        visits = visits.filter { it.course == course },
        notes = notes.filter { it.course == course },
        drafts = drafts.filter { it.course == course },
        sheets = papers,
        ratings = ratings.filter { it.course == course && it.sheet in ids },
        dates = dates.filter { it.course == course },
        issues = issues.filter { it.course == course },
    )
}

fun Workbook.occupied(source: Workbook): Set<String> {
    val substantive = source.copy(visits = emptyList()).carryChoices()
    return copy(visits = emptyList()).carryChoices().toSet() +
        visits.map { it.course }.filterNot { it in substantive }
}

fun Workbook.carryCourse(source: Workbook, course: String): Workbook {
    require(course.isNotBlank() && course in source.carryChoices()) { "本机进度已变化，请重新预览。" }
    require(course !in occupied(source)) { "账号库已有这门课的学习记录，未覆盖已有进度。" }
    val incoming = source.pickCarry(course)
    // Preserve the account's position and any later guest reading of the same section.
    // The question bank resolves the relevant lesson when the student resumes the draft.
    fun CourseVisit.scope() = version to lesson
    val recent =
        incoming.visits.groupBy { it.scope() }.mapValues { (_, rows) ->
            rows.maxOf { maxOf(it.at, it.alsoReadAt) }
        }
    val seen = mutableSetOf<Pair<String, String>>()
    val positions =
        visits.map { v ->
            if (v.course != course) return@map v
            seen.add(v.scope())
            val at = recent[v.scope()] ?: 0L
            if (at > maxOf(v.at, v.alsoReadAt)) v.copy(alsoReadAt = at) else v
        }
    val part = incoming.copy(visits = incoming.visits.filterNot { it.scope() in seen })
    val ids = portableLessons().mapTo(hashSetOf()) { it.id.lowercase() }
    require(part.portableLessons().none { it.id.lowercase() in ids }) { "有相同编号的记录，已停止带入。" }
    fun <T : WorkbookRecord> merge(left: List<T>, right: List<T>): List<T> {
        require(left.size + right.size <= 40000) { "课程记录太多，未带入。" }
        return (left + right).sortedByDescending { it.at }
    }
    return copy(
        visits = merge(positions, part.visits),
        notes = merge(notes, part.notes),
        drafts = merge(drafts, part.drafts),
        sheets = merge(sheets, part.sheets),
        ratings = merge(ratings, part.ratings),
        dates = merge(dates, part.dates),
        issues = merge(issues, part.issues),
    )
}
