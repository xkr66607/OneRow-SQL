package cn.shiwen.core

import java.text.BreakIterator
import java.util.Locale
import kotlinx.serialization.Serializable

data class CourseOrigin(val course: String, val lesson: String) {
    companion object {
        private val pattern =
            Regex("""course:([a-z0-9][a-z0-9.-]{0,60})~([a-z0-9][a-z0-9.-]{0,60})""")

        fun parse(topic: String): CourseOrigin? =
            pattern.matchEntire(topic)?.let {
                CourseOrigin(it.groupValues[1], it.groupValues[2])
            }

        fun sameTopic(a: String, b: String): Boolean {
            val source = parse(a) ?: return a == b
            return source.course == parse(b)?.course
        }
    }
}

data class LineFocus(val segment: Int, val word: WordGap?, val spansLines: Boolean)

@Serializable data class WordGap(val begin: Int, val end: Int, val due: Long? = null)

@Serializable
data class WordCheck(
    val index: Int,
    val help: Boolean,
    val right: Boolean,
    val mode: String,
    val at: Long,
)

@Serializable
data class KeywordReview(
    val cues: List<WordGap>,
    val active: Int = 0,
    val mode: String = "cloze",
    val hint: Boolean = false,
    val typed: String = "",
    val revealed: Boolean = false,
    val log: List<WordCheck> = emptyList(),
) {
    init {
        require(
            cues.size in 1..3 &&
                active in cues.indices &&
                cues.all { it.begin in 0 until it.end && it.end <= 640 },
        )
        require(
            mode in listOf("route", "cloze", "card") &&
                log.size <= 600 &&
                log.all { it.index in cues.indices },
        )
        require(!revealed || log.firstOrNull()?.index == active)
    }

    val missing
        get() =
            cues.indices.filter { i ->
                log.firstOrNull { it.index == i }?.let { it.help || !it.right } == true
            }

    fun dueIndex(today: Long = day()) =
        cues.indices
            .filter { i -> cues[i].due?.let { it <= today } == true }
            .minByOrNull { cues[it].due!! } ?: -1

    fun onOpen(review: Boolean = false, today: Long = day()): KeywordReview {
        val i = dueIndex(today)
        if (!revealed || i < 0 || !review && day(log.first().at) >= today) return this
        return retry(i)
    }

    fun answer(text: String): String {
        val t = cues[active]
        return if (t.end <= text.length) text.substring(t.begin, t.end) else ""
    }

    fun mask(text: String): String {
        val value = answer(text)
        if (value.isBlank()) return ""
        val tip =
            if (hint && value.codePointCount(0, value.length) > 1)
                value.substring(0, value.offsetByCodePoints(0, 1)) + "…"
            else "______"
        return text.replace(value, "〔$tip〕")
    }

    fun repeatSummary(): String {
        val last = mutableMapOf<Int, Long>()
        var same = 0
        var later = 0
        for (event in log.asReversed()) {
            val date = day(event.at)
            val previous = last.put(event.index, date) ?: continue
            if (event.help || !event.right) continue
            if (date == previous) same++ else if (date > previous) later++
        }
        return if (same == 0 && later == 0) "" else "未用提示写对的记录中，同日重答 $same 次，跨日首答 $later 次。"
    }

    fun retry(index: Int = active): KeywordReview {
        if (index !in cues.indices) return this
        return copy(active = index, hint = false, typed = "", revealed = false)
    }

    fun reschedule(due: Long?) =
        copy(cues = cues.mapIndexed { i, c -> if (i == active) c.copy(due = due) else c })

    fun evaluate(text: String, at: Long = now()): KeywordReview {
        val expected = answer(text)
        if (revealed || expected.isBlank()) return this
        val right = typed.isNotBlank() && sameRecallText(expected, typed)
        val current = day(at)
        val previous = log.firstOrNull { it.index == active }
        val old = cues[active].due
        val due =
            when {
                !right || hint -> if (old != null && old <= current) old else current
                old != null && old > current -> old
                previous != null && day(previous.at) < current -> current + 3
                else -> current + 1
            }
        val event = WordCheck(active, hint, right, mode, at)
        return reschedule(due)
            .copy(typed = "", revealed = true, log = listOf(event) + log.take(599))
    }

    companion object {
        fun project(pin: Pinpoint, topic: String, words: List<WordGap>, mode: String = "cloze") =
            Project(
                ActivityKind.MEMORY,
                goal = "主动回忆 · 第 " + (pin.segment + 1) + " 句",
                origin = pin,
                topic = topic,
                retrieval = KeywordReview(words, mode = mode),
            )

        private val filler =
            Regex(
                "因为|因此|就是|而且|如果|以下|只有|例如|一下|需要|能够|可以|表示|称为|定义|the|are|of|and|that|with|when|for|this|from|to|is|in|an|or|it|as|by",
                RegexOption.IGNORE_CASE,
            )
        private val exponent = Regex("""\^\(([−+\-]?[A-Za-z0-9][A-Za-z0-9.+₀πβθ−/\-]{1,15})\)""")
        private val factor =
            Regex(
                """(?:[eA-Za-z]|\([−+\-]?[0-9]{1,3}\))\^\([−+\-]?[A-Za-z0-9][A-Za-z0-9.+₀πβθ−/\-]{0,15}\)|√(?:[A-Za-z0-9]+|\([A-Za-z0-9+−\-]{1,16}\))|[A-Za-z0-9]+[⁰¹²³⁴⁵⁶⁷⁸⁹]+|[A-Za-z]+[₀-₉]+[A-Za-z0-9₀-₉]*""",
            )
        private val fragment = Regex("""考察|考虑|根据|已知|求|计算|记|Σ[₀-₉ₙₖ]*|[a-zA-Z0-9]""")
        private val subject =
            Regex(
                """(?:^|[，,；;。]\s*)[“《「‘]?([\p{L}\d·-]{2,20}?)[”》」’]?\s*(?:是指|就是|是|指的是|指|定义为|称为|等于|[：:＝=])""",
            )
        private val operand =
            Regex(
                """(?:等于|加上|减去|乘以|除以|[＝=×÷＋﹢+－−*/-])\s*([\p{L}\d·]{1,20}?)(?=\s*(?:$|加上|减去|乘以|除以|[，,；;。!！？?＝=×÷＋﹢+－−*/-]))""",
            )

        fun selectedWord(text: String, start: Int, end: Int): WordGap? {
            if (start < 0 || end > text.length || start >= end) return null
            val slice = text.substring(start, end)
            val value = slice.trim()
            if (
                value.isEmpty() ||
                    value.length > 120 ||
                    value.length >= text.trim().length ||
                    value.first().isLowSurrogate() ||
                    value.last().isHighSurrogate() ||
                    !Regex("""[\p{L}\p{N}\p{S}]""").containsMatchIn(value)
            )
                return null
            val begin = start + slice.length - slice.trimStart().length
            return WordGap(begin, begin + value.length)
        }

        fun pinpoint(e: Entry, start: Int, end: Int): LineFocus? {
            val source = e.source
            if (start < 0 || end > source.length || start >= end) return null
            val raw = source.substring(start, end)
            val begin = start + raw.length - raw.trimStart().length
            val finish = start + raw.trimEnd().length
            if (begin >= finish) return null
            var cursor = 0
            for ((i, line) in Tutor.lines(e).withIndex()) {
                val base = source.indexOf(line.text, cursor)
                if (base < 0) return null
                cursor = base + line.text.length
                if (begin in base until cursor)
                    return LineFocus(
                        i,
                        selectedWord(line.text, begin - base, finish - base),
                        finish > cursor,
                    )
            }
            return null
        }

        fun terms(text: String): List<WordGap> {
            val out = linkedMapOf<String, WordGap>()
            var structured = false
            fun add(offset: Int, value: String) {
                if (
                    value.isNotEmpty() &&
                        !filler.matches(value) &&
                        (!structured || !fragment.matches(value)) &&
                        value.length < text.trim().length &&
                        value.length <= 120 &&
                        out.size < 16
                )
                    out.putIfAbsent(value, WordGap(offset, offset + value.length))
            }
            exponent.findAll(text).forEach { add(it.range.first + 2, it.groupValues[1]) }
            factor.findAll(text).forEach { add(it.range.first, it.value) }
            structured = out.isNotEmpty()
            for (phrase in listOf(subject, operand)) phrase.findAll(text).forEach { result ->
                result.groups[1]?.let { add(it.range.first, it.value) }
            }
            val iter = BreakIterator.getWordInstance(Locale.CHINA)
            iter.setText(text)
            var from = iter.first()
            var to = iter.next()
            while (to != BreakIterator.DONE) {
                val value = text.substring(from, to)
                if (
                    value.all { it.isLetterOrDigit() } &&
                        (value.length > 1 || value.any { it.isDigit() })
                )
                    add(from, value)
                from = to
                to = iter.next()
            }
            Regex("""[a-zA-Z0-9]+|[\u3400-\u9fff]{1,3}""").findAll(text).forEach {
                add(it.range.first, it.value)
            }
            return out.values.toList()
        }

        fun ordered(text: String): List<WordGap> {
            val raw = Regex("""[^、,，→；;。!！?？\n]+""").findAll(text).toList()
            if (raw.size != 3) return emptyList()
            val prefix = Regex("""^.*?(?:依次(?:为|是|经过|包括)?|(?:顺序|步骤|流程|次序)\s*[为是:：])[：:\s]*""")
            val numbered = Regex("""^(?:第[一二三123](?:步|项)?|[①②③])[\s:：.．]*""")
            if (
                !prefix.containsMatchIn(raw.first().value) &&
                    text.count { it == '→' } != 2 &&
                    !raw.indices.all { i ->
                        val tag = numbered.find(raw[i].value.trim())?.value.orEmpty()
                        listOf("一二三", "123", "①②③").any { it[i] in tag }
                    }
            )
                return emptyList()
            val words = raw.mapIndexed { i, m ->
                var label = m.value.trim()
                if (i == 0) label = label.replace(prefix, "")
                label = label.replace(numbered, "").trim()
                val start = m.range.first + m.value.lastIndexOf(label)
                WordGap(start, start + label.length)
            }
            return words
                .takeIf { list ->
                    list.all { it.end - it.begin in 1..24 } &&
                        list.distinctBy { text.substring(it.begin, it.end) }.size == 3
                }
                .orEmpty()
        }
    }
}

@Serializable
data class PracticeWindow(
    val a: String,
    val b: String,
    val fromA: Long = 0,
    val fromB: Long = 0,
    val target: String = "停顿",
    val duration: Int = 8,
    val stage: String = "align",
    val slow: Boolean = false,
) {
    init {
        require(duration in 1..30 && fromA >= 0 && fromB >= 0)
    }

    fun next(p: Project, whole: Boolean): Project {
        val first = p.rounds.first { it.id == a }
        val original =
            first.condition
                .replace(
                    Regex("^(?:(?:慢练 0\\.75× · )?片段 · [0-9]{1,2} 秒 · (?:停顿|语速|节奏) · )+"),
                    "",
                )
                .trim()
        val condition =
            if (whole) original
            else
                ((if (slow) "慢练 0.75× · " else "") + "片段 · $duration 秒 · $target · " + original)
                    .take(240)
        return p.copy(
            draft = p.draft.copy(condition = condition),
            rehearsal = copy(slow = slow && !whole, stage = if (whole) "whole" else "repeat"),
        )
    }

    companion object {
        // PCM 16 kHz, 16-bit mono. Only count enclosed quiet windows of at least 300 ms.
        fun pauses(pcm: ByteArray): Int? {
            if (pcm.size < 19200) return null
            var blocks = 0
            var quiet = 0
            var pauses = 0
            for (start in 0..pcm.size - 1600 step 1600) {
                var sum = 0.0
                for (i in start until start + 1600 step 2) {
                    val sample = ((pcm[i].toInt() and 255) or (pcm[i + 1].toInt() shl 8)) / 32768.0
                    sum += sample * sample
                }
                if (sum / 800 > 0.0004) {
                    if (blocks > 0 && quiet >= 6) pauses++
                    quiet = 0
                    blocks++
                } else quiet++
            }
            return pauses.takeIf { blocks >= 6 }
        }
    }
}
