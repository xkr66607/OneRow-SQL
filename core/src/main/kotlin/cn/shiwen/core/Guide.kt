package cn.shiwen.core

import kotlin.math.ln
import kotlin.math.sqrt
import kotlinx.serialization.Serializable

@Serializable
data class Approach(
    val label: String,
    val unit: String,
    val examples: List<String>,
    val first: String,
    val second: String,
    val method: String,
    val contrast: String,
    val next: String,
    val analogy: String,
    val criteria: List<String>,
)

@Serializable
data class GuideParams(
    val basic: Approach,
    val stop: Set<String>,
    val topics: Map<String, List<String>> = emptyMap(),
)

data class Suggestion(val method: Approach, val score: Double, val cues: List<String>)

@Serializable
data class Guidance(
    val question: String,
    val version: Int,
    val generation: Long,
    val id: String = uid(),
    val at: Long = now(),
    val tried: String = "",
    val pick: String = "",
    val step: Int = 0,
    val segment: Int = -1,
    val checked: Boolean = false,
    val contrast: Boolean = false,
    val compare: Boolean = false,
    val test: String = "",
    val verify: Boolean = false,
    val own: String = "",
    val next: String = "",
    val shared: Boolean = false,
    val done: Boolean = false,
) {
    fun current(e: Entry) =
        e.accessible &&
            !e.hidden &&
            !e.reviewSource &&
            e.version == version &&
            generation == e.privacyEpoch

    fun attach(e: Entry, aid: Aid = Aid.NONE): Entry {
        require(current(e))
        require(e.guidance.size < 40 || e.guidance.any { it.id == id })
        require(
            question.length <= 600 &&
                tried.length <= 900 &&
                own.length <= 1800 &&
                next.length <= 600 &&
                test.length <= 100 &&
                step in 0..3,
        )
        val draft =
            if (aid == Aid.NONE) e.draft
            else (e.draft ?: Work()).let { it.copy(help = it.help.plus(aid)) }
        return e.copy(
            guidance = listOf(this) + e.guidance.filterNot { it.id == id },
            draft = draft,
            draftVariant = if (e.draft == null) 0 else e.draftVariant,
        )
    }

    companion object {
        fun new(e: Entry, q: String = e.question) = Guidance(q.take(600), e.version, e.privacyEpoch)
    }
}

/** Local TF-IDF nearest neighbours. All platforms use the same public examples. */
class Guide(val methods: List<Approach>, val settings: GuideParams) {
    val basic
        get() = settings.basic

    private val filler =
        Regex("为什么|怎么办|怎么|可以|应该|怎样|什么|请问|是否|理解|解释|如果|根据|材料|请帮我|问题|说明|如何|这个|一下|这里|请教|告诉我")
    private val token = Regex("[a-z][a-z0-9_]+|[\u3400-\u9fff]+")
    private val code = Regex("循环|代码|执行|python|[:(]|遍历|输出")
    private val symbol = Regex("""[a-z][ ²³]*[+\-*/=×÷^]|[a-z]\)[²³^]""", RegexOption.IGNORE_CASE)

    private fun terms(s: String) = buildSet {
        val source = Handbook.nfkc(s).lowercase().replace(filler, " ")
        token.findAll(source).forEach { t ->
            val a = t.value
            if (a[0] in 'a'..'z') add(a)
            else
                for (i in 1..a.lastIndex) {
                    a.substring(i - 1, i + 1).takeUnless { it in settings.stop }?.let { add(it) }
                    if (i >= 2)
                        a.substring(i - 2, i + 1)
                            .takeUnless { it in settings.stop }
                            ?.let { add(it) }
                }
        }
    }

    private data class Row(val method: Approach, val words: Set<String>, val norm: Double = 0.0)

    private val corpus = methods.flatMap { m ->
        (m.examples + m.label + m.method).map { Row(m, terms(it)) }
    }
    private val count = corpus.flatMap { it.words }.groupingBy { it }.eachCount()

    private fun norm(s: Set<String>) = s.sumOf {
        val w = 1 + ln((corpus.size + 1.0) / (1 + (count[it] ?: 0)))
        w * w
    }

    private val rows = corpus.map { it.copy(norm = norm(it.words)) }

    private data class Vote(val method: Approach, val cues: Set<String>, val weight: Double)

    fun scope(q: String) = classroomScope.containsMatchIn(q)

    fun classify(q: String): List<Suggestion> {
        if (scope(q)) return emptyList()
        val sample = Handbook.nfkc(q.take(1400)).lowercase()
        val simultaneous =
            sample.count { it == '=' } >= 2 &&
                'x' in sample &&
                'y' in sample &&
                !Regex("化简|恒等式|证明").containsMatchIn(sample)
        val math =
            when {
                simultaneous -> " 方程组 "
                symbol.containsMatchIn(q) -> " 代数式 化简等式 "
                else -> ""
            }
        val words =
            terms(q.take(1400) + math).filterTo(
                linkedSetOf(),
            ) {
                it in count
            }
        if (!code.containsMatchIn(sample))
            words.removeAll(setOf("for", "while", "break", "continue", "range"))
        val n = norm(words)
        val parts = token.findAll(sample).map { it.value }.toSet()
        val nearest =
            rows
                .mapNotNull { row ->
                    val joint = row.words.intersect(words)
                    if (joint.isEmpty()) null
                    else Vote(row.method, joint, norm(joint) / sqrt(n * row.norm))
                }
                .sortedByDescending { it.weight }
                .take(10)
        return methods
            .mapNotNull { m ->
                val votes = nearest.filter { it.method == m }
                val keys =
                    settings.topics[m.unit]
                        .orEmpty()
                        .filter { if (it.first() in 'a'..'z') it in parts else it in sample }
                        .toMutableList()
                if (simultaneous && m.unit == "rlin4") keys.add(0, "两个未知量、多条等式")
                val bonus =
                    if (
                        keys.isNotEmpty() &&
                            (keys.any { it.first() !in 'a'..'z' } || code.containsMatchIn(sample))
                    )
                        0.24
                    else 0.0
                val score = bonus + votes.sumOf { it.weight * it.weight }
                if (score < .065) null
                else Suggestion(m, score, (keys + votes.flatMap { it.cues }).distinct().take(4))
            }
            .sortedByDescending { it.score }
            .take(3)
    }

    fun askDirection(rows: List<Suggestion>) =
        rows.isNotEmpty() &&
            (rows.first().score < .2 ||
                rows.first().score - (rows.getOrNull(1)?.score ?: 0.0) < .08)

    fun evidence(lines: List<Passage>, q: String): List<Int> {
        val query = terms(q.take(600))
        if (query.isEmpty()) return emptyList()
        return lines
            .mapIndexedNotNull { i, l ->
                val count = terms(l.text).count { it in query }
                if (count == 0) null else i to count / sqrt(32.0 + l.text.length)
            }
            .sortedByDescending { it.second }
            .take(4)
            .map { it.first }
    }

    fun suggested(s: Guidance, line: Passage?): List<Suggestion> {
        val question = s.question + " " + s.tried
        if (scope(question)) return emptyList()
        return classify(question).ifEmpty { line?.let { classify(it.text) } ?: emptyList() }
    }
}
