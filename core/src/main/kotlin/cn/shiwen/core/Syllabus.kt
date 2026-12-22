package cn.shiwen.core

import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class CourseQuestion(
    val question: String,
    val options: List<String>? = null,
    val correct: Int? = null,
    val explain: String,
    val feedback: List<String>? = null,
    val points: Int = 1,
    val rubric: List<String> = emptyList(),
    val lesson: String = "",
    val hint: String = "",
    val listen: String = "",
    val speak: Boolean = false,
)

@Serializable
data class CourseLesson(
    val id: String,
    val title: String,
    val elective: Boolean,
    val prereq: List<String>,
    val question: String,
    val concept: String,
    val conditions: String,
    val example: String,
    val trap: String,
    val sources: List<String> = emptyList(),
    val steps: List<CourseQuestion> = emptyList(),
    val training: CourseQuestion,
    val transfer: CourseQuestion,
    val tasks: List<CourseQuestion> = emptyList(),
    val electivePart: String = "",
)

@Serializable
data class CourseUnit(
    val id: String,
    val title: String,
    val book: String,
    val lessons: List<CourseLesson>,
    val summary: String,
    val challenge: CourseQuestion,
    val tasks: List<CourseQuestion> = emptyList(),
)

@Serializable
data class SyllabusSource(
    val id: String,
    val title: String,
    val url: String,
    val proof: String,
    val rights: String,
    val checked: String = "",
    val access: String = "",
)

@Serializable
data class BookEdition(
    val id: String = "",
    val title: String,
    val authors: String,
    val publisher: String,
    val edition: String,
    val isbn: String,
    val source: String = "",
)

@Serializable
data class CourseExam(
    val title: String,
    val scope: String,
    val review: String,
    val tasks: List<CourseQuestion>,
    val minutes: Int = 0,
)

@Serializable
data class SectionHeading(
    val id: String,
    val title: String,
    val elective: Boolean,
    val electivePart: String = "",
)

@Serializable
data class UnitHeading(
    val id: String,
    val title: String,
    val book: String,
    val lessons: List<SectionHeading>,
)

@Serializable data class ExamHeading(val title: String, val count: Int)

@Serializable
data class CourseInfo(
    val id: String,
    val title: String,
    val aliases: List<String>,
    val group: String,
    val scope: String,
    val version: String,
    val editions: List<BookEdition>,
    val chapters: List<UnitHeading>,
    val exams: List<ExamHeading>,
    val elective: Int,
    val training: Int,
    val examItems: Int,
    val objective: Int,
    val open: Int,
    val bytes: Int,
    val sha256: String,
    val access: Map<String, String> = emptyMap(),
) {
    val size
        get() = chapters.sumOf { it.lessons.size }

    fun read(bytes: ByteArray): Syllabus {
        val digest =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                (it.toInt() and 255).toString(16).padStart(2, '0')
            }
        require(bytes.size == this.bytes && sha256 == digest) { "课程内容有变动，请先更新资料。" }
        val course = codec.decodeFromString<Syllabus>(bytes.decodeToString())
        require(course.id == id && course.version == version)
        return course.copy(
            sources = course.sources.map { it.copy(access = access[it.id].orEmpty()) },
        )
    }
}

@Serializable
data class Syllabus(
    val id: String,
    val title: String,
    val aliases: List<String>,
    val group: String,
    val scope: String,
    val version: String,
    val sources: List<SyllabusSource>,
    val books: List<BookEdition>,
    val chapters: List<CourseUnit>,
    val exams: List<CourseExam>,
    val objectives: String = "",
    val prerequisite: String = "",
    val hours: Int? = null,
) {
    val lessons
        get() = chapters.flatMap { it.lessons }

    fun bank(): Map<String, CourseItem> = buildMap {
        fun add(key: String, defaultLesson: String, task: CourseQuestion, name: String) {
            check(
                put(key, CourseItem(key, task.lesson.ifBlank { defaultLesson }, task, name)) ==
                    null,
            )
        }
        for (ch in chapters) {
            for (l in ch.lessons) {
                l.steps.forEachIndexed { i, t ->
                    add("s:" + l.id + ":" + i, l.id, t, "推演 · 第 " + (i + 1) + " 步")
                }
                add("t:" + l.id, l.id, l.training, "随堂训练")
                add("v:" + l.id, l.id, l.transfer, "换情境")
                l.tasks.forEachIndexed { i, t -> add("l:" + l.id + ":" + i, l.id, t, "专项训练") }
            }
            add("c:" + ch.id, ch.lessons.last().id, ch.challenge, "章末综合")
            ch.tasks.forEachIndexed { i, t ->
                add("b:" + ch.id + ":" + i, ch.lessons.first().id, t, "章节练习")
            }
        }
        exams.forEachIndexed { i, e ->
            e.tasks.forEachIndexed { j, t ->
                add("e:$i:$j", chapters.first().lessons.first().id, t, e.title)
            }
        }
    }
}

data class CourseItem(
    val key: String,
    val lesson: String,
    val task: CourseQuestion,
    val name: String,
)

private fun String.normalizedCourse() =
    Normalizer.normalize(this, Normalizer.Form.NFKC).lowercase().replace(Regex("[\\s！?？：，。]"), "")

data class CourseHit(
    val label: String,
    val detail: String,
    val course: String,
    val target: String = "",
    val exam: Boolean = false,
    val sheet: String = "",
)

fun List<CourseInfo>.coursesMatching(w: Workbook, search: String): List<CourseHit> = buildList {
    val q = search.normalizedCourse()
    if (q.isEmpty()) return@buildList
    val exams = Regex("期中|期末|考前|模拟卷|模拟题|试卷|卷子|考不考|考核|练习|测验|考试")
    val looking = exams.find(q)?.value
    val query = q.replace(exams, "").replace(Regex("在第几章|在哪|怎么学|复习|要不要|要学|会不会|范围|有吗|必考|考吗"), "")
    for (c in this@coursesMatching) {
        val names =
            (listOf(c.title) +
                    c.aliases +
                    w.joins
                        .filter { it.course == c.id }
                        .map { it.alias }
                        .filter { it.isNotBlank() })
                .map { it.normalizedCourse() }
                .sortedByDescending { it.length }
        val prefix = names.firstOrNull { query.startsWith(it) }
        val token = if (prefix != null) query.removePrefix(prefix) else query
        fun matches(s: String) = token in s.normalizedCourse()
        val edition =
            token.isNotEmpty() &&
                c.editions.any {
                    matches(
                        listOf(it.title, it.authors, it.publisher, it.edition, it.isbn)
                            .joinToString(" "),
                    )
                }
        val whole = names.any { query in it } || edition || (prefix != null && token.isBlank())
        if (whole && looking == null)
            add(CourseHit(c.title, "目录与版本 · " + c.chapters.size + " 章 · " + c.size + " 节", c.id))
        if (looking != null && (token.isBlank() || whole))
            add(
                CourseHit(
                    c.title + " · " + looking,
                    c.exams.joinToString(" / ") { it.title },
                    c.id,
                    exam = true,
                ),
            )
        if (token.isNotBlank())
            for (ch in c.chapters) {
                val picks =
                    ch.lessons.filter {
                        it.id == token ||
                            "第" + it.id + "节" == token ||
                            matches(it.title) ||
                            matches(it.electivePart)
                    }
                if (matches(ch.title) && picks.isEmpty())
                    add(
                        CourseHit(
                            ch.title,
                            c.title + " · " + ch.lessons.size + " 节",
                            c.id,
                            "@" + ch.id,
                        ),
                    )
                picks.forEach {
                    add(
                        CourseHit(
                            it.title,
                            c.title +
                                " · " +
                                it.id +
                                if (it.elective) " 选学"
                                else if (it.electivePart.isNotBlank()) " 选读 · " + it.electivePart
                                else "",
                            c.id,
                            it.id,
                        ),
                    )
                }
            }
    }
    w.notes
        .filter { q in it.body.normalizedCourse() }
        .forEach {
            add(
                CourseHit(
                    it.body.take(70),
                    "我的批注 · " + it.lesson + " · " + it.version,
                    it.course,
                    it.lesson,
                ),
            )
        }
    w.sheets
        .filter {
            q in it.name.normalizedCourse() ||
                it.results.any { a -> q in a.question.normalizedCourse() }
        }
        .forEach {
            add(
                CourseHit(
                    it.name,
                    "我的答卷 · " + day(it.at).date() + " · " + it.results.size + " 题",
                    it.course,
                    sheet = it.id,
                ),
            )
        }
}
