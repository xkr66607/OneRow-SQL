package cn.shiwen.core

import java.text.Normalizer

enum class CourseExposure {
    SAME,
    UNKNOWN,
    RELATED,
    NEW,
}

private val gaps = Regex("[\\s\\p{Z}]+")

private fun signature(q: String) =
    Normalizer.normalize(q, Normalizer.Form.NFKC).trim().replace(gaps, " ")

// Old versions may have reordered a question. Unsubmitted old drafts have no
// immutable question text; never advertise the same key as a new challenge.
class QuestionHistory(w: Workbook, c: Syllabus, bank: Map<String, CourseItem>) {
    private val kinds: Map<String, CourseExposure>

    init {
        val exact = mutableSetOf<String>()
        val previous = mutableSetOf<String>()
        val pending = mutableSetOf<String>()
        val lessons = mutableSetOf<String>()
        w.sheets
            .filter { it.course == c.id }
            .forEach { s ->
                s.results.forEach { r ->
                    previous.add(signature(r.question))
                    if (s.version == c.version) {
                        exact.add(r.key)
                        if (r.status != "skip") lessons.add(r.lesson)
                    }
                }
            }
        w.drafts
            .filter { it.course == c.id }
            .forEach { d ->
                val index = if (d.version == c.version) exact else pending
                d.items.forEach { index.add(it.key) }
            }
        kinds = bank.mapValues { (key, item) ->
            when {
                key in exact || signature(item.task.question) in previous -> CourseExposure.SAME
                key in pending -> CourseExposure.UNKNOWN
                item.lesson in lessons -> CourseExposure.RELATED
                else -> CourseExposure.NEW
            }
        }
    }

    fun kind(key: String) = kinds[key] ?: CourseExposure.UNKNOWN

    fun fresh(key: String) = kind(key) == CourseExposure.RELATED || kind(key) == CourseExposure.NEW
}
