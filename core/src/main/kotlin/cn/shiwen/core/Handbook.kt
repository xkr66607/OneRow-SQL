package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable data class Strand(val title: String, val size: Int)

@Serializable
data class ReviewItem(val id: String, val prompt: String, val answer: String, val why: String)

@Serializable
data class ReviewChapter(
    val id: String,
    val topic: String,
    val idea: String,
    val rule: String,
    val example: String,
    val trap: String,
    val questions: List<ReviewItem>,
) {
    fun lines() = listOf(idea, rule, example, trap)
}

@Serializable
data class Subject(
    val id: String,
    val name: String,
    val keywords: String,
    val range: String,
    val sections: List<Strand>,
    val ref: List<CourseSource>,
    val chapters: List<ReviewChapter>,
)

@Serializable
data class PageNote(
    val unit: String,
    val at: Long = now(),
    val where: Int = 0,
    val text: String = "",
    val star: Boolean = false,
)

@Serializable
data class ReaderIndex(
    val query: String = "",
    val subject: String = "",
    val category: String = "讲义",
    val last: String = "",
)

enum class DeskMark(val label: String) {
    SKIP("未填写"),
    PASS("数值相符"),
    CHECK("待自评"),
    RETRY("再练一次"),
    SELF("自评已理解"),
}

@Serializable
data class AnswerSlip(
    val question: ReviewItem,
    val reply: String = "",
    val help: Boolean = false,
    val self: String = "",
) {
    val result: DeskMark
        get() {
            if (reply.isBlank()) return DeskMark.SKIP
            val a = Handbook.number(reply)
            val b = Handbook.number(question.answer)
            if (a == null || b == null)
                return when (self) {
                    "pass" -> DeskMark.SELF
                    "retry" -> DeskMark.RETRY
                    else -> DeskMark.CHECK
                }
            return if (kotlin.math.abs(a - b) <= 1e-9) DeskMark.PASS else DeskMark.RETRY
        }
}

@Serializable
data class Booklet(
    val id: String = uid(),
    val book: String,
    val name: String,
    val mode: String,
    val edition: String = Handbook.edition,
    val started: Long = now(),
    val updated: Long = started,
    val finished: Long = 0,
    val index: Int = 0,
    val rows: List<AnswerSlip>,
) {
    init {
        require(rows.isNotEmpty() && rows.size <= 100 && index in rows.indices)
    }

    val done
        get() = finished > 0

    val current
        get() = rows[index]

    val filled
        get() = rows.count { it.reply.isNotBlank() }

    fun edit(at: Int, change: (AnswerSlip) -> AnswerSlip): Booklet {
        val previous = rows[at]
        val next = change(previous)
        check(next.question == previous.question && next.reply.length <= 1600)
        if (done)
            check(
                next.copy(self = previous.self) == previous &&
                    previous.result in listOf(DeskMark.SELF, DeskMark.CHECK, DeskMark.RETRY),
            )
        else check(next.self == "")
        return copy(rows = rows.mapIndexed { i, r -> if (i == at) next else r })
    }

    fun finish(t: Long = now()) = if (done || filled == 0) this else copy(finished = t, index = 0)

    fun consult(chapter: String): Booklet {
        if (done) return this
        val rows = rows.map {
            if (it.question.id.substringBefore('-') == chapter) it.copy(help = true) else it
        }
        return if (rows == this.rows) this
        else copy(rows = rows, updated = maxOf(now(), updated + 1))
    }

    fun summary() = buildString {
        require(done)
        appendLine("$name　$edition")
        appendLine("拾问自编 / 本人答卷。简答由本人对照核验。")
        rows.forEachIndexed { i, r ->
            appendLine()
            appendLine("${i+1}. ${r.question.prompt}")
            appendLine("我的作答　" + r.reply.ifBlank { "未填" })
            appendLine("${r.result.label}　" + if (r.help) "借助讲义" else "未从卷中查阅")
            appendLine("参考　${r.question.answer}")
            appendLine("解析　${r.question.why}")
        }
    }
}

class Handbook(val subjects: List<Subject>) {
    val chapters = subjects.flatMap { it.chapters }.associateBy { it.id }
    val questions = subjects.flatMap { it.chapters }.flatMap { it.questions }.associateBy { it.id }

    init {
        require(subjects.distinctBy { it.id }.size == subjects.size)
        require(
            subjects.all { b ->
                b.sections.sumOf { it.size } == b.chapters.size &&
                    b.chapters.all { c ->
                        c.questions.size == 3 &&
                            c.questions.all { q -> q.id.substringBefore('-') == c.id }
                    }
            },
        )
        require(
            chapters.size == subjects.sumOf { it.chapters.size } &&
                questions.size == chapters.size * 3,
        )
    }

    fun parent(id: String) = subjects.find { b -> b.chapters.any { it.id == id } }

    fun matching(text: String, subject: String = ""): List<Pair<Subject, List<ReviewChapter>>> {
        val word = clean(text)
        val q =
            if (word.matches(Regex("微积分基本公式|牛顿[-—]?莱布尼茨公式?"))) "定积分"
            else word.replace(Regex("期中|期末|模拟|试卷|公式表|公式与方法|公式|讲义|提纲|复习|解析|习题|资料|练习|考试|题库|卷"), "")
        return subjects
            .filter { subject.isEmpty() || it.id == subject }
            .mapNotNull { b ->
                val common = q.isBlank() || clean(b.name + b.keywords).contains(q)
                val found =
                    b.chapters.filter { c ->
                        common ||
                            (c.lines() + c.topic + c.questions.map { it.prompt }).any {
                                q in (if (q == "定积分") clean(it).replace("不定积分", "") else clean(it))
                            }
                    }
                if (found.isEmpty()) null
                else
                    b to
                        found.sortedByDescending {
                            val title = clean(it.topic)
                            when {
                                title == q -> 3
                                title.startsWith(q) -> 2
                                q in title -> 1
                                else -> 0
                            }
                        }
            }
    }

    fun make(
        subject: Subject,
        mode: String,
        ids: Collection<String>,
        retry: Set<String> = emptySet(),
    ): Booklet {
        val selected = subject.chapters.filter { it.id in ids }
        val list =
            when (mode) {
                "章节练习" -> selected.flatMap { it.questions }
                "期中模拟" -> selected.map { it.questions.first() }
                "期末模拟" ->
                    selected.flatMapIndexed { i, c ->
                        if (i % 3 == 2 || i == selected.lastIndex) c.questions.drop(1)
                        else listOf(c.questions[1])
                    }
                "薄弱点重练" -> selected.flatMap { it.questions }.filter { it.id in retry }
                else -> error("没有这样的题组")
            }
        val title = if (mode == "章节练习") selected.first().topic else subject.name
        return Booklet(
            book = subject.id,
            name = "$title · $mode",
            mode = mode,
            rows = list.map { AnswerSlip(it) },
        )
    }

    fun wrong(all: List<Booklet>, id: String): Set<String> {
        val chosen = mutableMapOf<String, DeskMark>()
        for (p in
            all.filter { it.book == id && it.done && it.edition == edition }
                .sortedByDescending { it.finished }) {
            for (r in p.rows) if (
                r.reply.isNotBlank() && r.question.id in questions && r.question.id !in chosen
            )
                chosen[r.question.id] = r.result
        }
        return chosen.filterValues { it == DeskMark.RETRY }.keys
    }

    companion object {
        const val edition = "2026.12-r1"
        val tabs = listOf("讲义", "公式与方法", "复习提纲", "期中模拟", "期末模拟", "我的标注")

        fun category(q: String, previous: String = "讲义") =
            when {
                "期末" in q -> "期末模拟"
                "期中" in q -> "期中模拟"
                "提纲" in q -> "复习提纲"
                "公式" in q -> "公式与方法"
                "讲义" in q -> "讲义"
                else -> previous
            }

        val guide = listOf("要点", "公式与成立条件", "例题推演", "常见误区")
        private val digits =
            Regex("""[+-]?(?:\d{1,10}(?:\.\d{1,10})?|\.\d{1,10})(?:/[+-]?\d{1,10})?""")

        fun nfkc(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).replace('−', '-')

        private fun clean(s: String) = nfkc(s).lowercase().replace(Regex("""[\s、:·,.。]"""), "")

        fun number(s: String): Double? {
            val t = nfkc(s.trim())
            if (!digits.matches(t)) return null
            val d = t.substringAfter('/', "1").toDouble()
            return if (d == 0.0) null else t.substringBefore('/').toDouble() / d
        }
    }
}
