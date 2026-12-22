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
    val seen = visits.filter { it.course == course }
    val part =
        incoming.copy(
            visits =
                incoming.visits.filterNot { v ->
                    seen.any { it.version == v.version && it.lesson == v.lesson }
                },
            drafts =
                incoming.drafts.map { d ->
                    if (seen.any { it.at >= d.started })
                        d.copy(items = d.items.map { it.copy(help = true) })
                    else d
                },
        )
    val ids = portableLessons().mapTo(hashSetOf()) { it.id.lowercase() }
    require(part.portableLessons().none { it.id.lowercase() in ids }) { "有相同编号的记录，已停止带入。" }
    fun <T : WorkbookRecord> merge(left: List<T>, right: List<T>): List<T> {
        require(left.size + right.size <= 40000) { "课程记录太多，未带入。" }
        return (left + right).sortedByDescending { it.at }
    }
    return copy(
        visits = merge(visits, part.visits),
        notes = merge(notes, part.notes),
        drafts = merge(drafts, part.drafts),
        sheets = merge(sheets, part.sheets),
        ratings = merge(ratings, part.ratings),
        dates = merge(dates, part.dates),
        issues = merge(issues, part.issues),
    )
}
