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
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val support: CourseSupport? = null,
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
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val support: CourseSupport? = null,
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
    @OptIn(ExperimentalSerializationApi::class)
    @EncodeDefault(EncodeDefault.Mode.NEVER)
    val alsoReadAt: Long = 0,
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
        val old = drafts.find { it.id == x.id }
        val draft =
            if (old == null) x
            else
                x.copy(
                    items = x.items.mapIndexed { i, a -> a.keepCourseHelp(old.items.getOrNull(i)) },
                )
        return copy(drafts = drafts.withNewest(draft))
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
        val readings = courseReadings(draft)
        val shown =
            sheets
                .asSequence()
                .filter {
                    it.course == x.course && it.version == x.version && it.at >= draft.started
                }
                .flatMap { it.results }
                .map { it.key }
                .toSet()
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
                val evidence =
                    a.submittedEvidence(draft.items[i], readings[item.lesson] ?: 0, a.key in shown)
                CourseResult(
                    a.key,
                    a.pick,
                    a.answer,
                    evidence.help,
                    item.lesson,
                    state,
                    t.question,
                    t.points,
                    t.options?.getOrNull(a.pick) ?: a.answer,
                    t.options?.getOrNull(t.correct ?: -1).orEmpty(),
                    t.explain,
                    t.feedback?.getOrNull(a.pick).orEmpty(),
                    t.rubric,
                    support = evidence.support,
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
        val list = s.results.filterNot { markFor(s, it).frozen || s.advisory(it)?.exempt == true }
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
        val marks = ratings.sortedBy { it.at }.associateBy { it.sheet + "/" + it.key }
        val schedule =
            dates.sortedBy { it.at }.associateBy { it.course + "/" + it.version + "/" + it.lesson }
        val sections = mutableMapOf<String, MutableList<ReviewTarget>>()
        val latest = mutableMapOf<String, ReviewTarget>()
        val seen = mutableSetOf<String>()
        for (s in sheets.sortedByDescending { it.at }) for (r in s.results.asReversed()) {
            val m = marks[s.id + "/" + r.key]
            if (m.frozen || r.status == "skip") continue
            val section = s.course + "/" + s.version + "/" + r.lesson
            if (!seen.add(section + "/" + r.key)) continue
            val target = ReviewTarget(s, r, m)
            val date = schedule[section]
            val scheduled =
                date != null && date.at >= s.at && (date.paused || date.due.isNotEmpty())
            if (s.advisory(r)?.exempt == true && !scheduled) continue
            val key = s.course + "/" + r.lesson + "/" + r.key
            val later = latest[key]
            if (later == null) latest[key] = target
            else if (!scheduled && target.matchesRetry(later.sheet.version, later.r.question))
                continue
            // Completing a guided step doesn't settle a different question.
            if (r.key.startsWith("s:") && !r.needsPractice(m)) continue
            sections.getOrPut(section) { mutableListOf() }.add(target)
        }
        return sections
            .map { (section, rows) ->
                val pending =
                    rows
                        .filter {
                            it.r.needsPractice(it.rating) && it.sheet.advisory(it.r)?.exempt != true
                        }
                        .asReversed()
                val (s, r, m) = pending.firstOrNull() ?: rows.first()
                val manual = schedule[section]?.takeIf { it.at >= s.at }
                val wrong = pending.isNotEmpty()
                val unsure = r.uncertainEvidence()
                val why =
                    when {
                        !manual?.due.isNullOrEmpty() || manual?.paused == true -> "按你的安排"
                        wrong -> "上次有疑点，先复盘再重做"
                        unsure -> "阅读与本题的关联未确认"
                        r.repeatOnly() -> "已出过本题解析，换题再试"
                        r.help -> "上次借助了帮助"
                        r.status == "self" -> "上次为本人自评"
                        r.independentByReport() -> "自报未参考讲义，换题再试"
                        else -> "上次独立答对，再换个情境"
                    }
                val delay =
                    when {
                        wrong -> 0L
                        r.status == "yes" && !r.help && !unsure -> 3L
                        else -> 1L
                    }
                val due =
                    manual?.due?.takeIf { it.isNotBlank() } ?: (day(s.at) + delay).date().toString()
                CourseFollow(s, r, m, due, why, manual?.paused == true, pending)
            }
            .sortedWith(compareBy<CourseFollow> { it.due }.thenByDescending { it.sheet.at })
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
    val pending: List<ReviewTarget> = emptyList(),
)

val CourseMark?.frozen: Boolean
    get() = this?.rating == "hold" || this?.rating == "exclude"

fun CourseResult.feedback(m: CourseMark?): String {
    if (m?.rating == "exclude") return "本人撤销计分"
    if (m?.rating == "hold") return "待核实"
    val prefix =
        when {
            repeatOnly() -> "原题重做 · "
            help -> "借助帮助 · "
            uncertainEvidence() -> "查阅待确认 · "
            independentByReport() -> "自报未参考 · "
            else -> ""
        }
    return prefix +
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
        items =
            items.map {
                val item = ChosenItem(it.key)
                if (help) item.helpedBy("repeat") else item
            },
    )
}
