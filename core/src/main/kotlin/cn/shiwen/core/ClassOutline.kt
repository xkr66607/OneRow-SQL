package cn.shiwen.core

import java.text.Normalizer

data class Meeting(val name: String, val sections: List<String>, val missing: List<String>)

data class ClassPlan(
    val meetings: List<Meeting>,
    val sections: Set<String>,
    val missing: List<String>,
    val chapters: List<String>,
    val stale: Boolean,
    val active: Boolean,
) {
    val ready
        get() = !stale && sections.isNotEmpty()

    val label
        get() =
            when {
                !active -> "未指定 · 不推断本班考点"
                stale -> "课程已更新，请重新核对本班范围"
                else ->
                    "本班已匹配 " +
                        sections.size +
                        " 节" +
                        (if (missing.isEmpty()) "" else " · 待核 " + missing.size + " 项") +
                        " · 与通用目录分开"
            }
}

fun sameClassForm(a: String, b: String) =
    a == b || (!a.startsWith("class:") && !b.startsWith("class:"))

fun CourseJoin.classTitle() =
    listOf(alias, term, cohort)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
        .ifBlank { school.ifBlank { "我的班级范围" } }

private fun normalize(value: String) = Normalizer.normalize(value, Normalizer.Form.NFKC)

private val noticeLine =
    Regex("""^(?:第\s*[零一二三四五六七八九十百\d]+\s*[讲周课]|课次\s*\d+|范围|章节|专题[\d一二三四五六七八九十]+)\s*:""")
private val rangePattern = Regex("""(\d+(?:\.\d+)+)\s*[-~—–至到]\s*(\d+(?:\.\d+)+)""")
private val chPattern = Regex("""第\s*([a-z0-9.-]+)\s*章""")
private val unitPattern = Regex("""第?\s*([a-z0-9.-]+)\s*节""")

fun syllabusRows(value: String) =
    normalize(value)
        .lineSequence()
        .map { it.trim() }
        .filter { noticeLine.containsMatchIn(it) }
        .joinToString("\n")

fun Syllabus.classPlan(chosen: CourseJoin?) =
    classPlan(
        version,
        chapters.map { u ->
            UnitHeading(
                u.id,
                u.title,
                u.book,
                u.lessons.map { l -> SectionHeading(l.id, l.title, l.elective) },
            )
        },
        chosen,
    )

fun CourseInfo.classPlan(chosen: CourseJoin?) = classPlan(version, chapters, chosen)

// A student may have two lectures on the same section, or one lecture split across books.
// Keep ambiguous titles, invalid ranges and locally added topics in the pending list.
internal fun classPlan(
    version: String,
    chapters: List<UnitHeading>,
    choice: CourseJoin?,
): ClassPlan {
    val topics = chapters.flatMap { it.lessons }
    val ids = topics.map { it.id }
    val units = chapters.associate { it.id to it.lessons.map { l -> l.id } }
    val titles = topics.groupBy { it.title }
    val seen = linkedSetOf<String>()
    val missing = linkedSetOf<String>()
    fun match(token: String): List<String> {
        if (token in ids) return listOf(token)
        chPattern.matchEntire(token)?.let {
            return units[it.groupValues[1]].orEmpty()
        }
        unitPattern.matchEntire(token)?.let {
            if (it.groupValues[1] in ids) return listOf(it.groupValues[1])
        }
        rangePattern.matchEntire(token)?.let {
            val from = ids.indexOf(it.groupValues[1])
            val to = ids.indexOf(it.groupValues[2])
            return if (from >= 0 && to >= from) ids.subList(from, to + 1) else emptyList()
        }
        return listOfNotNull(titles[token]?.singleOrNull()?.id)
    }
    choice?.chapters.orEmpty().forEach { id ->
        units[id]?.let { seen.addAll(it) } ?: missing.add("第" + id + "章")
    }
    val meetings =
        normalize(choice?.outline.orEmpty())
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapIndexed { idx, line ->
                val name = line.substringBefore(':', "").trim().ifBlank { "课次 " + (idx + 1) }
                val refs =
                    line
                        .substringAfter(':')
                        .split(',', '、', ';')
                        .map { it.trim() }
                        .filter { it.isNotBlank() }
                val here = linkedSetOf<String>()
                val unknown = linkedSetOf<String>()
                if (refs.isEmpty()) unknown.add(name + " 未填范围")
                refs.forEach { token ->
                    val section = match(token)
                    if (section.isEmpty()) unknown.add(token) else here.addAll(section)
                }
                seen.addAll(here)
                missing.addAll(unknown)
                Meeting(name, here.toList(), unknown.toList())
            }
            .toList()
    val stale = !choice?.outlineVersion.isNullOrBlank() && version != choice?.outlineVersion
    return ClassPlan(
        meetings,
        seen,
        missing.toList(),
        chapters.filter { ch -> ch.lessons.any { l -> l.id in seen } }.map { it.id },
        stale,
        meetings.isNotEmpty() || !choice?.chapters.isNullOrEmpty(),
    )
}
