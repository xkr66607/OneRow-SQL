package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

// "期末考试成绩" can be a variable in an exercise. Only a question about course scope needs a notice.
internal val classroomScope =
    Regex(
        "考不考|考什么|考哪|考试范围|考试内容|考纲|会考|必考|期[中末].{0,12}(?:考(?!试成绩|试分数|试得分|核成绩|勤)|含哪|包含|范围|出题|考查)|上课地点|在哪里上课|在哪个教室上课",
    )

@Serializable
data class CourseSource(
    val title: String,
    val url: String,
    val id: String = "",
    val check: String = "",
    val date: String = "",
    val lang: String = "",
    val type: String = "",
    val price: String = "",
)

@Serializable
data class ReasonCheck(
    val prompt: String,
    val options: List<String>,
    val answer: Int,
    val why: String,
)

@Serializable
data class Proof(val prompt: String, val selected: String, val key: String, val why: String)

@Serializable
data class Problem(
    val basis: ReasonCheck? = null,
    val id: String,
    val type: String,
    val prompt: String,
    val options: List<String>,
    val answer: Int,
    val hint: String,
    val why: String,
)

@Serializable
data class Topic(
    val id: String,
    val title: String,
    val aliases: List<String>,
    val minutes: Int,
    val objective: String,
    val guide: String,
    val steps: List<String>,
    val examples: List<String>,
    val trap: String,
    val questions: List<Problem>,
)

@Serializable
data class Book(
    val id: String,
    val name: String,
    val level: String,
    val intro: String,
    val scope: String,
    val pre: String,
    val sources: List<CourseSource>,
    val lessons: List<Topic>,
    val edition: String,
    val checked: String,
) {
    val size
        get() = lessons.sumOf { it.questions.size }

    val minutes
        get() = lessons.sumOf { it.minutes }

    fun number(t: Topic) = (lessons.indexOf(t) + 1).toString().padStart(2, '0')
}

@Serializable
data class CourseNote(
    val prediction: String = "none",
    val seenCases: Int = 0,
    val topic: String,
    val edition: String,
    val step: Int = 0,
    val note: String = "",
    val values: List<Double> = emptyList(),
    val updated: Long = now(),
)

@Serializable data class ExamScope(val topics: List<String>, val source: String = "")

@Serializable
data class Objection(
    val question: String,
    val edition: String,
    val reason: String,
    val at: Long = now(),
)

@Serializable
data class TestSheet(
    val mode: String,
    val title: String,
    val ids: List<String>,
    val edition: String,
    val started: Long = now(),
    val until: Long = 0L,
    val id: String = uid(),
    val index: Int = 0,
    val answers: List<Int> = ids.map { -1 },
    val help: List<Boolean> = ids.map { false },
    val reasons: List<String> = ids.map { "" },
    val basis: Int = -1,
    val consulted: Boolean = false,
    val hinted: Boolean = false,
) {
    fun expired(at: Long = now()) = until > 0 && at >= until
}

@Serializable
data class AnswerRow(
    val batch: String,
    val topic: String,
    val question: String,
    val edition: String,
    val at: Long,
    val day: Long,
    val mode: String,
    val chosen: Int,
    val help: Boolean,
    val reason: String,
    val prompt: String,
    val selected: String,
    val key: String,
    val why: String,
    val number: Int,
    val id: String = uid(),
    val proof: Proof? = null,
    val consulted: Boolean = false,
    val hinted: Boolean = false,
) {
    val correct
        get() = chosen >= 0 && selected == key

    val verdict
        get() =
            when {
                chosen < 0 -> "未答"
                !correct -> "答错"
                consulted && !hinted -> "查阅后答对"
                help -> "提示后答对"
                else -> "未用提示答对"
            }
}

@Serializable
data class Campus(
    val joined: Set<String> = emptySet(),
    val left: Set<String> = emptySet(),
    val journals: List<CourseNote> = emptyList(),
    val cleared: Map<String, Long> = emptyMap(),
    val reminders: Map<String, Long> = emptyMap(),
    val readings: Map<String, Long> = emptyMap(),
    val flags: List<Objection> = emptyList(),
    val scopes: Map<String, ExamScope> = emptyMap(),
    val session: TestSheet? = null,
    val removed: Set<String> = emptySet(),
    val tasksFirst: Boolean = false,
    val returning: String = "",
    val focusPin: Pinpoint? = null,
    @Transient val records: List<AnswerRow> = emptyList(),
) {
    fun join(id: String, on: Boolean) =
        copy(joined = if (on) joined + id else joined - id, left = if (on) left - id else left + id)

    fun mark(t: Topic, edition: String) =
        journals.firstOrNull { it.topic == t.id }
            ?: CourseNote(topic = t.id, edition = edition, updated = 0L)

    fun update(t: Topic, edition: String, fn: (CourseNote) -> CourseNote): Campus {
        val old = mark(t, edition)
        val next = fn(old).copy(updated = maxOf(now(), old.updated + 1, (cleared[t.id] ?: -1L) + 1))
        check(
            next.topic == t.id &&
                next.note.length <= 1800 &&
                next.values.size <= 4 &&
                next.step in 0..2,
        )
        return copy(journals = listOf(next) + journals.filterNot { it.topic == t.id })
    }

    fun clearReading(id: String) =
        copy(
            journals = journals.filterNot { it.topic == id },
            cleared =
                cleared +
                    (id to
                        maxOf(
                            now(),
                            cleared[id] ?: 0L,
                            journals.firstOrNull { it.topic == id }?.updated ?: 0,
                        )),
        )

    fun remind(id: String, after: Long?) =
        copy(reminders = if (after == null) reminders - id else reminders + (id to after))

    fun flag(q: String, edition: String, reason: String): Campus {
        val rest = flags.filterNot { it.question == q && it.edition == edition }
        return copy(
            flags =
                if (reason.isBlank()) rest
                else listOf(Objection(q, edition, reason.take(500))) + rest,
        )
    }

    fun consult(ids: Set<String>, today: Long = day()): Campus {
        val found = ids.filter { t -> records.any { it.topic == t && it.chosen >= 0 } }
        if (found.isEmpty()) return this
        val x = session
        val next =
            if (x?.mode == "recall" && x.ids.any { it.substringBefore('-') in found })
                x.copy(
                    consulted = true,
                    help =
                        x.ids.mapIndexed { i, q -> x.help[i] || q.substringBefore('-') in found },
                )
            else x
        return copy(readings = readings + found.associateWith { today }, session = next)
    }

    fun forget(id: String): Campus {
        val keep = records.filterNot { it.batch == id }
        val rest = flags.filter { f ->
            keep.any { it.question == f.question && it.edition == f.edition }
        }
        val seen = readings.filterKeys { topic -> keep.any { it.topic == topic } }
        return copy(
            session = session?.takeUnless { it.id == id },
            records = keep,
            flags = rest,
            readings = seen,
            removed = removed + id,
        )
    }

    fun attach(x: TestSheet): Campus {
        check(session == null && x.id !in removed && !records.any { it.batch == x.id })
        return copy(session = x)
    }

    fun revise(id: String, at: Long = now(), fn: (TestSheet) -> TestSheet): Campus {
        val x = session ?: return this
        if (x.id != id || x.expired(at)) return this
        val y = fn(x)
        check(
            y.id == x.id &&
                y.ids == x.ids &&
                y.until == x.until &&
                y.index in x.ids.indices &&
                y.answers.size == x.ids.size &&
                y.help.size == x.ids.size &&
                y.reasons.size == x.ids.size,
        )
        check(
            y.mode == x.mode &&
                y.edition == x.edition &&
                y.started == x.started &&
                y.basis in -1..2 &&
                (!x.consulted || y.consulted) &&
                (!x.hinted || y.hinted),
        )
        check((!y.hinted && !y.consulted || y.help.first()) && (y.basis < 0 || y.mode == "recall"))
        check(
            y.answers.all { it in -1..2 } &&
                y.reasons.all { it.length <= 800 } &&
                y.help.indices.none { x.help[it] && !y.help[it] },
        )
        return copy(session = y)
    }
}

enum class PaperForm(val label: String) {
    CHAPTER("章节练习"),
    MIDDLE("期中模拟"),
    FINAL("期末模拟"),
    WRONG("只练错题"),
}

class Catalogue(val books: List<Book>) {
    val lessons = books.flatMap { it.lessons }
    private val owners = books.flatMap { b -> b.lessons.map { it.id to b } }.toMap()
    private val topics = lessons.associateBy { it.id }
    private val problems = lessons.flatMap { it.questions }.associateBy { it.id }
    private val shorthand =
        mapOf(
            "linear" to "线代",
            "calculus" to "高数 微积分",
            "physics" to "物理 大物",
            "policy" to "形政 时政 形势政策",
            "systems" to "OS 计算机",
        )

    init {
        require(
            books.isNotEmpty() &&
                books.map { it.id }.distinct().size == books.size &&
                topics.size == lessons.size &&
                problems.size == lessons.sumOf { it.questions.size },
        )
        require(
            problems.values.all { q ->
                if (q.type == "transfer")
                    q.basis?.let { b -> b.options.size == 3 && b.answer in b.options.indices } ==
                        true
                else q.basis == null
            },
        )
        require(
            lessons.all { t ->
                t.questions.count { it.type == "transfer" } >= 2 &&
                    t.questions.all {
                        it.options.size == 3 &&
                            it.answer in it.options.indices &&
                            it.id.substringBefore('-') == t.id
                    }
            },
        )
    }

    fun topic(id: String) = topics[id]

    fun book(id: String) = books.firstOrNull { it.id == id }

    fun owner(id: String) = owners.getValue(id)

    fun question(id: String) = problems[id]

    fun forQuestion(id: String) = topic(id.substringBefore('-'))

    fun isScope(s: String) = classroomScope.containsMatchIn(s)

    private fun norm(s: String) =
        Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().filterNot {
            it.isWhitespace() || it in "，。,.？?！!：:“”‘’"
        }

    private fun matches(query: String): List<Pair<Topic, Int>> {
        val key = norm(query)
        if (key.isEmpty()) return emptyList()
        val areaOutsideLinear =
            Regex("积分|曲面|横轴|几何面积|函数图").containsMatchIn(key) && !Regex("行列式|矩阵").containsMatchIn(key)
        val courseQuery =
            key.replace(Regex("^(?:我想学|想学|学习|复习|搜索|查找)|(?:期中|期末|考试|练习|课程|讲义|题库|模拟卷|复习)+$"), "")
        return lessons
            .map { t ->
                val b = owner(t.id)
                val words = shorthand[b.id].orEmpty().split(" ") + b.name
                val course =
                    if (
                        words.any {
                            it.isNotBlank() && (norm(it).contains(key) || courseQuery == norm(it))
                        }
                    )
                        1
                    else 0
                val score =
                    (listOf(t.title) + t.aliases)
                        .filterNot { it in words || (areaOutsideLinear && it == "面积") }
                        .maxOfOrNull {
                            val w = norm(it)
                            when {
                                w == key -> 100
                                w.length >= 2 && key.contains(w) -> 10 + minOf(w.length, 26)
                                w.contains(key) -> 5
                                else -> 0
                            }
                        } ?: 0
                t to maxOf(course, score)
            }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
    }

    fun search(query: String) = matches(query).map { it.first }

    fun match(q: String, source: String = ""): Topic? {
        for (s in listOf(q, source.take(640))) {
            val m = matches(s)
            if (
                m.isNotEmpty() &&
                    m.first().second >= 12 &&
                    m.first().second > (m.getOrNull(1)?.second ?: 0)
            )
                return m.first().first
        }
        return null
    }

    fun journal(s: Campus, t: Topic) = s.mark(t, owner(t.id).edition)

    fun update(s: Campus, t: Topic, fn: (CourseNote) -> CourseNote) =
        s.update(t, owner(t.id).edition, fn)

    private fun challenged(s: Campus, q: Problem) =
        s.flags.any {
            it.question == q.id && it.edition == owner(q.id.substringBefore('-')).edition
        }

    fun reliable(s: Campus, r: AnswerRow): Boolean {
        val q = question(r.question) ?: return false
        return r.topic == q.id.substringBefore('-') &&
            r.edition == owner(r.topic).edition &&
            r.key == q.options[q.answer] &&
            r.prompt == q.prompt &&
            r.selected == q.options.getOrNull(r.chosen).orEmpty() &&
            !challenged(s, q)
    }

    fun answered(s: Campus, t: Topic) =
        s.records.filter { it.topic == t.id && it.chosen >= 0 && reliable(s, it) }

    fun recent(s: Campus, t: Topic): AnswerRow? {
        val a = answered(s, t)
        val batch = a.takeWhile { it.batch == a.first().batch }
        return batch.firstOrNull { !it.correct }
            ?: batch.firstOrNull { it.help }
            ?: batch.firstOrNull()
    }

    fun reasoned(r: AnswerRow): Boolean {
        val p = r.proof ?: return false
        val b = question(r.question)?.basis ?: return false
        return p.prompt == b.prompt &&
            p.key == b.options[b.answer] &&
            p.selected == p.key &&
            p.why == b.why
    }

    fun independent(s: Campus, t: Topic): AnswerRow? {
        val a = answered(s, t)
        if (a.size < 2) return null
        val r = a.first()
        return r.takeIf {
            r.mode == "recall" &&
                r.correct &&
                reasoned(r) &&
                !r.help &&
                !r.consulted &&
                !r.hinted &&
                question(r.question)?.type == "transfer" &&
                a[1].day < r.day &&
                a[1].question != r.question
        }
    }

    fun evidence(s: Campus, t: Topic): String {
        val a = recent(s, t) ?: return if (s.journals.any { it.topic == t.id }) "学习中" else "未练习"
        return when {
            !a.correct -> "需要补练"
            a.help -> a.verdict
            a.mode == "recall" && !reasoned(a) -> "依据待补"
            independent(s, t)?.id == a.id -> "隔日独立答对"
            else -> "本次未用提示答对"
        }
    }

    fun due(s: Campus, today: Long = day()) = lessons.filter { t ->
        (s.reminders[t.id] ?: Long.MIN_VALUE) <= today &&
            owner(t.id).id !in s.left &&
            (recent(s, t)?.day ?: Long.MAX_VALUE) < today &&
            independent(s, t) == null &&
            t.questions.any { it.type == "transfer" && !challenged(s, it) }
    }

    fun wrong(s: Campus) =
        s.records
            .filter { it.chosen >= 0 && reliable(s, it) }
            .distinctBy { it.question }
            .filterNot { it.correct }

    fun open(
        ids: List<String>,
        mode: String,
        title: String,
        minutes: Int = 0,
        at: Long = now(),
    ): TestSheet {
        require(ids.isNotEmpty() && ids.size <= 120 && minutes in 0..180)
        val x =
            TestSheet(
                mode,
                title,
                ids,
                owner(ids.first().substringBefore('-')).edition,
                started = at,
                until = if (minutes == 0) 0 else at + 60000L * minutes,
            )
        require(compatible(x))
        return x
    }

    fun compatible(x: TestSheet): Boolean {
        val first = forQuestion(x.ids.firstOrNull() ?: return false) ?: return false
        val b = owner(first.id)
        return (x.mode != "recall" ||
            x.ids.size == 1 && question(x.ids.first())?.type == "transfer") &&
            b.edition == x.edition &&
            x.ids.toSet().size == x.ids.size &&
            x.ids.all { question(it) != null && owner(it.substringBefore('-')).id == b.id } &&
            x.index in x.ids.indices &&
            x.ids.size == x.answers.size &&
            x.answers.size == x.help.size &&
            x.answers.size == x.reasons.size
    }

    fun practice(s: Campus, t: Topic, transfer: Boolean = false, today: Long = day()): TestSheet? {
        val history = answered(s, t)
        val q =
            t.questions
                .filter { (it.type == "transfer") == transfer && !challenged(s, it) }
                .maxByOrNull { q ->
                    val n = history.indexOfFirst { it.question == q.id }
                    when (n) {
                        -1 -> Int.MAX_VALUE
                        0 -> -1
                        else -> n
                    }
                } ?: return null
        val x = open(listOf(q.id), if (transfer) "recall" else "practice", t.title)
        return if (transfer && s.readings[t.id] == today)
            x.copy(help = listOf(true), consulted = true)
        else x
    }

    fun paper(
        s: Campus,
        b: Book,
        form: PaperForm,
        included: Set<String>,
        alternate: Boolean = false,
        limit: Int = 120,
    ): List<String> {
        val units = b.lessons.filter { it.id in included }
        if (form == PaperForm.WRONG)
            return wrong(s)
                .filter { it.topic in units.map { t -> t.id } }
                .take(limit)
                .map { it.question }
        val queues = units.map { t ->
            val list = t.questions.filter { it.type != "transfer" }
            val (first, second) =
                list.withIndex().partition { it.index % 2 == (if (alternate) 1 else 0) }
            (if (form == PaperForm.CHAPTER) first + second else first).map { it.value }
        }
        return (0 until (queues.maxOfOrNull { it.size } ?: 0))
            .flatMap { i -> queues.mapNotNull { it.getOrNull(i) } }
            .filterNot { challenged(s, it) }
            .take(limit)
            .map { it.id }
    }

    fun finish(s: Campus, id: String, nowMs: Long = now()): Campus {
        val x = s.session ?: return s
        if (x.id != id || !compatible(x)) return s
        val at = if (x.expired(nowMs)) x.until else nowMs
        val rows =
            x.ids.mapIndexed { i, qid ->
                val q = problems.getValue(qid)
                val chosen = x.answers[i]
                val proof =
                    q.basis
                        ?.takeIf { x.mode == "recall" }
                        ?.let {
                            Proof(
                                it.prompt,
                                it.options.getOrNull(x.basis).orEmpty(),
                                it.options[it.answer],
                                it.why,
                            )
                        }
                AnswerRow(
                    x.id,
                    qid.substringBefore('-'),
                    qid,
                    x.edition,
                    at,
                    day(at),
                    x.mode,
                    chosen,
                    x.help[i],
                    x.reasons[i].trim(),
                    q.prompt,
                    q.options.getOrNull(chosen).orEmpty(),
                    q.options[q.answer],
                    q.why,
                    i,
                    proof = proof,
                    consulted = x.consulted,
                    hinted = x.hinted,
                )
            }
        return s.copy(session = null, records = rows + s.records)
    }
}
