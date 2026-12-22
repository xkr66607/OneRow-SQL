package cn.shiwen.core

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

// Wire format shared with web/src/workbook.ts. A submitted sheet always keeps its original
// evidence.
interface WorkbookRecord {
    val id: String
    val at: Long
}

fun <T : WorkbookRecord> List<T>.withNewest(row: T) = listOf(row) + filterNot { it.id == row.id }

@Serializable
data class BookFocus(val pinned: String = "", val skip: String = "", val until: String = "")

@Serializable
data class ChosenItem(
    val key: String,
    val pick: Int = -1,
    val answer: String = "",
    val help: Boolean = false,
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val pickedText: String = "",
) {
    val done
        get() = pick != -1 || answer.isNotBlank()
}

// This is presentation only. Answers retain their original indices even when the student changes
// devices.
fun displayOrder(id: String, key: String, count: Int): List<Int> {
    var state = (key + "/" + id).hashCode()
    val order = (0 until count).toMutableList()
    for (end in count - 1 downTo 1) {
        state = state * 1664525 + 1013904223
        val dest = ((state.toLong() and 0xffffffffL) * (end + 1) / 4294967296L).toInt()
        val last = order[end]
        order[end] = order[dest]
        order[dest] = last
    }
    return order
}

@Serializable
data class CourseResult(
    val key: String,
    val pick: Int,
    val answer: String,
    val help: Boolean,
    val lesson: String,
    val status: String,
    val question: String,
    val points: Int,
    val chosen: String,
    val right: String,
    val explain: String,
    val why: String,
    val rubric: List<String> = emptyList(),
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val correction: CourseCorrection? = null,
)

@Serializable
data class CourseJoin(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val active: Boolean = true,
    val cohort: String = "",
    val chapters: List<String> = emptyList(),
    val notice: String = "",
    val source: String = "",
    val school: String = "",
    val major: String = "",
    val term: String = "",
    val alias: String = "",
    val edition: String = "",
    val outline: String = "",
    val outlineVersion: String = "",
) : WorkbookRecord

@Serializable
data class CourseVisit(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val section: String = "",
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val opened: Map<String, String> = emptyMap(),
) : WorkbookRecord

@Serializable
data class LessonMemo(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val body: String = "",
    val star: Boolean = false,
) : WorkbookRecord

@Serializable
data class CourseDraft(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val name: String,
    val form: String,
    val started: Long = at,
    val minutes: Int = 0,
    val spent: Int = 0,
    val index: Int = 0,
    val items: List<ChosenItem>,
) : WorkbookRecord

@Serializable
data class CourseSheet(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val name: String,
    val form: String,
    val started: Long = at,
    val minutes: Int = 0,
    val spent: Int = 0,
    val index: Int = 0,
    val results: List<CourseResult>,
) : WorkbookRecord

@Serializable
data class CourseMark(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val sheet: String,
    val key: String,
    val rating: String,
    val reason: String = "",
) : WorkbookRecord

@Serializable
data class CourseDate(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val due: String,
    val paused: Boolean = false,
) : WorkbookRecord

@Serializable
data class CourseIssue(
    override val id: String = uid(),
    override val at: Long = now(),
    val course: String,
    val version: String,
    val lesson: String,
    val key: String = "",
    val note: String,
    val closed: Boolean = false,
) : WorkbookRecord

@Serializable
data class Workbook(
    val joins: List<CourseJoin> = emptyList(),
    val visits: List<CourseVisit> = emptyList(),
    val notes: List<LessonMemo> = emptyList(),
    val drafts: List<CourseDraft> = emptyList(),
    val sheets: List<CourseSheet> = emptyList(),
    val ratings: List<CourseMark> = emptyList(),
    val dates: List<CourseDate> = emptyList(),
    val issues: List<CourseIssue> = emptyList(),
    val focus: BookFocus = BookFocus(),
) {
    fun joinFor(course: String) = joins.filter { it.course == course }.maxByOrNull { it.at }

    fun readCount(c: CourseInfo): Int {
        val seen =
            visits.filter { it.course == c.id && it.version == c.version }.map { it.lesson }.toSet()
        return c.chapters.sumOf { ch -> ch.lessons.count { it.id in seen } }
    }

    fun saveDraft(x: CourseDraft): Workbook {
        require(
            x.items.size in 1..100 &&
                x.index in x.items.indices &&
                x.items.map { it.key }.distinct().size == x.items.size,
        )
        if (sheets.any { it.id == x.id }) return this
        return copy(drafts = drafts.withNewest(x))
    }

    fun handIn(c: Syllabus, x: CourseDraft, at: Long = now()): Workbook {
        if (sheets.any { it.id == x.id }) return this
        val draft = drafts.single { it.id == x.id }
        require(
            x.version == c.version &&
                x.course == c.id &&
                draft.course == x.course &&
                draft.version == x.version &&
                draft.items.map { it.key } == x.items.map { it.key },
        )
        val bank = c.bank()
        val results =
            x.items.mapIndexed { i, a ->
                val item = bank.getValue(a.key)
                val t = item.task
                require(a.pick == -1 || t.options?.indices?.contains(a.pick) == true)
                require(a.pickedText.isEmpty() || a.pickedText == t.options?.getOrNull(a.pick)) {
                    "选项内容有变化，原答案仍在草稿中。"
                }
                val state =
                    when {
                        t.options != null && a.pick < 0 -> "skip"
                        t.options == null && a.answer.isBlank() -> "skip"
                        t.options == null -> "self"
                        t.correct == a.pick -> "yes"
                        else -> "no"
                    }
                CourseResult(
                    a.key,
                    a.pick,
                    a.answer,
                    a.help || draft.items[i].help,
                    item.lesson,
                    state,
                    t.question,
                    t.points,
                    t.options?.getOrNull(a.pick) ?: a.answer,
                    t.options?.getOrNull(t.correct ?: -1).orEmpty(),
                    t.explain,
                    t.feedback?.getOrNull(a.pick).orEmpty(),
                    t.rubric,
                )
            }
        val sheet =
            CourseSheet(
                x.id,
                at,
                x.course,
                x.version,
                x.lesson,
                x.name,
                x.form,
                x.started,
                x.minutes,
                x.spent,
                x.index,
                results,
            )
        return copy(drafts = drafts.filterNot { it.id == x.id }, sheets = listOf(sheet) + sheets)
    }

    fun markFor(s: CourseSheet, r: CourseResult) =
        ratings.filter { it.sheet == s.id && it.key == r.key }.maxByOrNull { it.at }

    fun marked(s: CourseSheet, r: CourseResult, rating: String, reason: String = ""): Workbook {
        require(rating in setOf("", "sure", "partial", "again", "hold", "exclude"))
        val old = markFor(s, r)
        val mark =
            CourseMark(
                old?.id ?: uid(),
                now(),
                s.course,
                s.version,
                r.lesson,
                s.id,
                r.key,
                rating,
                reason.take(400),
            )
        return copy(ratings = ratings.withNewest(mark))
    }

    fun grading(s: CourseSheet): CourseGrade {
        val list = s.results.filterNot { markFor(s, it).frozen }
        val closed = list.filter { it.right.isNotEmpty() }
        return CourseGrade(
            closed.filter { it.status == "yes" }.sumOf { it.points },
            closed.sumOf { it.points },
            list.filter { it.right.isEmpty() }.sumOf { it.points },
            list.count { it.status == "skip" },
            s.results.size - list.size,
        )
    }

    fun follow(): List<CourseFollow> {
        val per = mutableMapOf<String, CourseFollow>()
        val marks = ratings.sortedBy { it.at }.associateBy { it.sheet + "/" + it.key }
        val schedule =
            dates.sortedBy { it.at }.associateBy { it.course + "/" + it.version + "/" + it.lesson }
        for (s in sheets.sortedByDescending { it.at }) for (r in s.results.asReversed()) {
            val key = s.course + "/" + s.version + "/" + r.lesson
            val m = marks[s.id + "/" + r.key]
            if (key in per || m.frozen || r.status == "skip" || r.key.startsWith("s:")) continue
            val manual = schedule[key]?.takeIf { it.at >= s.at }
            val wrong = r.status == "no" || m?.rating == "again"
            val why =
                when {
                    !manual?.due.isNullOrEmpty() -> "按你的安排"
                    wrong -> "上次有疑点，先复盘再重做"
                    r.help -> "上次借助了帮助"
                    r.status == "self" -> "上次为本人自评"
                    else -> "上次独立答对，再换个情境"
                }
            val delay =
                when {
                    wrong -> 0L
                    r.status == "yes" && !r.help -> 3L
                    else -> 1L
                }
            val due =
                manual?.due?.takeIf { it.isNotBlank() } ?: (day(s.at) + delay).date().toString()
            per[key] = CourseFollow(s, r, m, due, why, manual?.paused == true)
        }
        return per.values.sortedWith(
            compareBy<CourseFollow> { it.due }.thenByDescending { it.sheet.at },
        )
    }
}

data class CourseGrade(val score: Int, val max: Int, val open: Int, val skipped: Int, val held: Int)

data class CourseFollow(
    val sheet: CourseSheet,
    val r: CourseResult,
    val rating: CourseMark?,
    val due: String,
    val reason: String,
    val paused: Boolean,
)

val CourseMark?.frozen: Boolean
    get() = this?.rating == "hold" || this?.rating == "exclude"

fun CourseResult.feedback(m: CourseMark?): String {
    if (m?.rating == "exclude") return "本人撤销计分"
    if (m?.rating == "hold") return "待核实"
    return (if (help) "借助帮助 · " else "") +
        when (status) {
            "yes" -> "选择正确"
            "no" -> "选择有误"
            "self" ->
                when (m?.rating) {
                    "sure" -> "自评 · 符合要点"
                    "partial" -> "自评 · 还不完整"
                    "again" -> "自评 · 需要重做"
                    else -> "对照要点自评"
                }
            else -> "未作答"
        }
}

fun Syllabus.beginCourse(
    items: List<CourseItem>,
    name: String,
    form: String,
    minutes: Int = 0,
    help: Boolean = false,
): CourseDraft {
    require(items.size in 1..100 && minutes in 0..1440)
    return CourseDraft(
        course = id,
        version = version,
        lesson = items.first().lesson,
        name = name.take(400),
        form = form,
        minutes = minutes,
        items = items.map { ChosenItem(it.key, help = help) },
    )
}
