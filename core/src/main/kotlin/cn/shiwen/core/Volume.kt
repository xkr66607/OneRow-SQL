package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class TermCard(
    val id: String,
    val name: String,
    val en: String,
    val subject: String,
    val prior: List<String>,
    val explain: String,
    val example: String,
    val question: String,
    val answer: String,
)

class Lexicon(val all: List<TermCard>) {
    private val map = all.associateBy { it.id }
    private val names = all.associateWith {
        Regex("\\b" + Regex.escape(it.en) + "s?\\b", RegexOption.IGNORE_CASE)
    }

    init {
        require(all.size == map.size && all.all { v -> v.prior.all { it in map && it != v.id } })
    }

    operator fun get(id: String) = map.getValue(id)

    fun related(raw: String): List<TermCard> {
        val t = raw.replace(Regex("\\s+"), " ")
        return all.filter { t.contains(it.name) || names.getValue(it).containsMatchIn(t) }
            .sortedByDescending { it.name.length }
    }
}

private val spaces = Regex("\\s+")

private fun canon(t: String) =
    Normalizer.normalize(t, Normalizer.Form.NFC).trim().replace(spaces, " ")

@Serializable data class LineSpot(val v: Int = 0, val i: Int = 0)

@Serializable data class BookLine(val p: Int, val t: String)

@Serializable data class Subhead(val i: Int, val h: String)

@Serializable
data class MarginNote(
    val source: LineSpot,
    val id: String = uid(),
    val to: List<LineSpot> = emptyList(),
    val note: String = "",
    val ask: String = "",
    val translation: String = "",
    val provider: String = "",
    val terms: List<String> = emptyList(),
    val updated: Long = now(),
) {
    val empty
        get() = note.isBlank() && ask.isBlank() && translation.isBlank() && terms.isEmpty()
}

@Serializable
data class TranslationLog(val at: Long, val from: LineSpot, val service: String, val status: String)

@Serializable
data class PaperMeta(
    val label: String = "",
    val author: String = "",
    val publisher: String = "",
    val code: String = "",
    val offset: Int = 0,
)

data class BookCheck(
    val repeats: List<Pair<Int, Int>>,
    val examples: List<Int>,
    val marks: List<Int>,
)

@Serializable
data class Edition(
    val meta: PaperMeta,
    val at: Long,
    val kind: String,
    val lines: List<BookLine>,
    val heads: List<Subhead>,
    val gaps: List<Int>,
) {
    fun heading(i: Int): Subhead {
        val found = heads.binarySearchBy(i) { it.i }
        return heads[if (found >= 0) found else -found - 2]
    }

    fun checkEdition(): BookCheck {
        val seen = mutableMapOf<String, Int>()
        val repeats = mutableListOf<Pair<Int, Int>>()
        val examples = mutableListOf<Int>()
        val marks = mutableListOf<Int>()
        val pattern = Regex("例题|例\\s*\\d|示例|example\\s*\\d", RegexOption.IGNORE_CASE)
        for ((i, l) in lines.withIndex()) {
            val k = canon(l.t)
            if (k.length >= 8) seen.putIfAbsent(k, i)?.let { repeats.add(it to i) }
            if (pattern.containsMatchIn(l.t)) examples.add(i)
            if ('�' in l.t || '□' in l.t) marks.add(i)
        }
        return BookCheck(repeats, examples, marks)
    }

    fun uniqueExamples(other: Edition): List<Int> {
        val set = other.lines.map { canon(it.t) }.toSet()
        return checkEdition().examples.filterNot { canon(lines[it].t) in set }
    }

    companion object {
        private val title =
            Regex(
                """^(?:#{1,5}\s+|第[一二三四五六七八九十百千〇零0-9]+[章节篇部]|chapter\s+\d+\b)""",
                RegexOption.IGNORE_CASE,
            )
        private val hash = Regex("""^#{1,5}\s+""")
        private val separator = Regex("""(?<=[。！？!?；;])|(?<=\.)\s+(?=[A-Z])""")

        fun sections(raw: String, meta: PaperMeta, kind: String = "文本"): Edition {
            require(
                raw.length <= 800000 &&
                    '\u0000' !in raw &&
                    meta.label.isNotBlank() &&
                    meta.offset in -2999..9999,
            )
            require(
                listOf(meta.label, meta.author, meta.publisher, meta.code).all { it.length <= 160 },
            )
            val lines = mutableListOf<BookLine>()
            val heads = mutableListOf<Subhead>()
            val gaps = mutableListOf<Int>()
            val pages = raw.split('\u000c')
            require(pages.size <= 3000)
            var h = ""
            fun emit(value: String, p: Int) {
                var t = value.trim()
                if (t.isBlank()) return
                if (lines.isEmpty() || h.isNotEmpty()) {
                    heads.add(Subhead(lines.size, h.ifBlank { "正文" }))
                    h = ""
                } else if (lines.size - heads.last().i >= 72)
                    heads.add(Subhead(lines.size, "续读 · 第 " + (lines.size + 1) + " 句"))
                var from = 0
                while (t.length - from > 320) {
                    val candidate = t.substring(from, from + 320)
                    val split =
                        maxOf(
                            candidate.lastIndexOf(' '),
                            candidate.lastIndexOf('，'),
                            candidate.lastIndexOf(','),
                        )
                    val delta =
                        when {
                            split >= 190 -> split + 1
                            candidate[319].isHighSurrogate() -> 319
                            else -> 320
                        }
                    val piece = t.substring(from, from + delta).trim()
                    if (piece.isNotEmpty()) lines.add(BookLine(p, piece))
                    from += delta
                    while (from < t.length && t[from].isWhitespace()) from++
                }
                t = t.substring(from).trim()
                if (t.isNotEmpty()) lines.add(BookLine(p, t))
                require(lines.size <= 20000 && heads.size <= 3000)
            }
            for ((index, page) in pages.withIndex()) {
                if (page.isBlank()) gaps.add(index + 1)
                for (line in page.lineSequence()) {
                    val t = line.trim()
                    if (t.isBlank()) continue
                    if (t.length <= 150 && title.containsMatchIn(t)) {
                        h = t.replaceFirst(hash, "")
                        emit(h, index + 1)
                    } else separator.splitToSequence(t).forEach { emit(it, index + 1) }
                }
            }
            require(lines.isNotEmpty())
            return Edition(meta, now(), kind, lines, heads, gaps)
        }
    }
}

data class PrintedPage(val i: Int, val file: Int, val print: Int)

data class PageJump(val left: PrintedPage, val right: PrintedPage, val shortBy: Int)

data class PageClues(val labels: Int, val gaps: List<PageJump>)

data class SectionDiff(
    val section: Subhead,
    val end: Int,
    val same: List<Pair<Int, Int>>,
    val examples: List<Int>,
)

private val printedPage =
    Regex(
        """^(?:第\s*(\d{1,5})\s*页(?:\s*[/，,]?\s*共\s*\d{1,5}\s*页)?|page\s*(\d{1,5})(?:\s*(?:of|/)\s*\d{1,5})?)$""",
        RegexOption.IGNORE_CASE,
    )

private fun pageLabel(text: String): Int? {
    val match = printedPage.matchEntire(text.trim()) ?: return null
    return match.groupValues[1].ifBlank { match.groupValues[2] }.toIntOrNull()?.takeIf { it > 0 }
}

// Explicit page labels only. An OCR gap, a date or a formula number is not
// evidence of a missing physical page.
fun Edition.pageClues(): PageClues {
    var previous: PrintedPage? = null
    val gaps = mutableListOf<PageJump>()
    var count = 0
    var i = 0
    while (i < lines.size) {
        val file = lines[i].p
        val first = i++
        while (i < lines.size && lines[i].p == file) i++
        val a = pageLabel(lines[first].t)
        val b = pageLabel(lines[i - 1].t)
        if (a != null && b != null && a != b) {
            previous = null
            continue
        }
        val page = a ?: b ?: continue
        val next = PrintedPage(if (a != null) first else i - 1, file, page)
        count++
        previous?.let { prior ->
            val diff = page - prior.print - (file - prior.file)
            if (file > prior.file && diff > 0) gaps.add(PageJump(prior, next, diff))
        }
        previous = next
    }
    return PageClues(count, gaps)
}

fun Edition.chapterDifferences(other: Edition?): List<SectionDiff> {
    val matches = mutableMapOf<String, Int>()
    other?.lines?.forEachIndexed { i, x -> matches.putIfAbsent(canon(x.t), i) }
    val samples = checkEdition().examples.toSet()
    return heads.mapIndexed { n, h ->
        val end = heads.getOrNull(n + 1)?.i ?: lines.size
        val common = mutableListOf<Pair<Int, Int>>()
        val examples = mutableListOf<Int>()
        for (i in h.i until end) {
            val text = canon(lines[i].t)
            val match = matches[text]
            if (i in samples) {
                if (other != null && match == null) examples.add(i)
            } else if (match != null && text.length >= 8 && text != h.h) common.add(i to match)
        }
        SectionDiff(h, end, common, examples)
    }
}

data class MatchLine(val i: Int, val reason: String, val score: Double)

private fun pairs(s: String): Set<String> {
    if (s.length < 2) return setOfNotNull(s.takeIf { it.isNotBlank() })
    val chars = mutableListOf<String>()
    var i = 0
    while (i < s.length) {
        val n = i + Character.charCount(s.codePointAt(i))
        chars.add(s.substring(i, n))
        i = n
    }
    return if (chars.size == 1) chars.toSet() else chars.zipWithNext { a, b -> a + b }.toSet()
}

private fun similarity(a: Set<String>, b: Set<String>): Double {
    if (a.isEmpty() || b.isEmpty()) return 0.0
    return 2.0 * a.count { it in b } / (a.size + b.size)
}

@Serializable
data class Volume(
    val title: String,
    val course: String,
    val editions: List<Edition>,
    val id: String = uid(),
    val updated: Long = now(),
    val current: LineSpot = LineSpot(),
    val trail: List<String> = emptyList(),
    val marks: List<MarginNote> = emptyList(),
    val lock: Boolean = true,
    val focus: Boolean = false,
    val receipts: List<TranslationLog> = emptyList(),
    val readSections: List<LineSpot> = emptyList(),
    val readingList: List<LineSpot> = emptyList(),
) {
    private fun startsChapter(s: LineSpot) = valid(s) && editions[s.v].heading(s.i).i == s.i

    fun validReading() =
        readSections.size <= 18000 &&
            readingList.size <= 200 &&
            listOf(readSections, readingList).all {
                it.size == it.toSet().size && it.all(::startsChapter)
            }

    private fun alterSelection(
        list: List<LineSpot>,
        s: LineSpot,
        on: Boolean,
        max: Int,
    ): List<LineSpot> {
        require(startsChapter(s))
        if ((s in list) == on) return list
        require(!on || list.size < max)
        return if (on) list + s else list - s
    }

    fun markRead(s: LineSpot, on: Boolean) =
        copy(readSections = alterSelection(readSections, s, on, 18000))

    fun pickSection(s: LineSpot, on: Boolean) =
        copy(readingList = alterSelection(readingList, s, on, 200))

    fun valid(s: LineSpot) = editions.getOrNull(s.v)?.lines?.getOrNull(s.i) != null

    fun at(s: LineSpot = current) = editions[s.v].lines[s.i]

    fun spot(s: LineSpot = current): String {
        val e = editions[s.v]
        val page = at(s).p
        val actual = page + e.meta.offset
        val info =
            if (page == 1 && e.lines.last().p == 1) ""
            else
                "文件页 $page" +
                    (if (e.meta.offset == 0) "" else " / 书页 " + if (actual > 0) actual else "前置页") +
                    " · "
        return e.meta.label + " · " + e.heading(s.i).h + " · " + info + "第 " + (s.i + 1) + " 句"
    }

    fun original(s: LineSpot = current) = marks.find { it.source == s }

    fun associated(s: LineSpot = current) = marks.filter { s in it.to }

    fun add(e: Edition): Volume {
        require(editions.size < 6 && editions.none { canon(it.meta.label) == canon(e.meta.label) })
        return copy(editions = editions + e, trail = emptyList())
    }

    fun go(s: LineSpot): Volume {
        require(valid(s))
        return copy(current = s, trail = emptyList())
    }

    fun descend(lex: Lexicon, k: String): Volume {
        require(trail.size < 10 && k !in trail)
        return copy(trail = trail + lex[k].id)
    }

    fun write(m: MarginNote): Volume {
        require(valid(m.source) && marks.none { it.id == m.id && it.source != m.source })
        require(
            m.terms.size <= 42 &&
                m.ask.length <= 480 &&
                m.translation.length <= 1600 &&
                m.note.length <= 1800 &&
                m.provider.length <= 160,
        )
        val other = marks.filterNot { it.source == m.source }
        if (m.empty) return copy(marks = other)
        require(other.size < 3000)
        return copy(marks = listOf(m.copy(updated = now())) + other)
    }

    fun mapTo(key: String, v: Int, chosen: List<Int>): Volume {
        val m = marks.first { it.id == key }
        require(
            m.source.v != v &&
                chosen.size <= 2 &&
                chosen.distinct().size == chosen.size &&
                chosen.all { valid(LineSpot(v, it)) },
        )
        return write(m.copy(to = m.to.filterNot { it.v == v } + chosen.map { LineSpot(v, it) }))
    }

    fun suggest(s: LineSpot, v: Int): List<MatchLine> {
        if (s.v == v) return emptyList()
        val from = editions[s.v]
        val target = editions[v]
        val a = canon(at(s).t)
        val left = pairs(a)
        val offsets = listOf(-1, 1)
        val around = offsets.map { k -> pairs(canon(from.lines.getOrNull(s.i + k)?.t.orEmpty())) }
        return target.lines
            .mapIndexedNotNull { i, row ->
                val t = canon(row.t)
                val same = a == t
                val partial = !same && minOf(a.length, t.length) >= 6 && (t in a || a in t)
                val sim = if (same) 1.0 else similarity(left, pairs(t))
                if (!partial && sim < 0.24) return@mapIndexedNotNull null
                val context =
                    offsets
                        .mapIndexed { j, k ->
                            similarity(
                                around[j],
                                pairs(canon(target.lines.getOrNull(i + k)?.t.orEmpty())),
                            )
                        }
                        .sum()
                MatchLine(
                    i,
                    if (same) "同句" else if (partial) "可能拆分或合并" else "用词接近",
                    (if (same) 2.0 else if (partial) 1.05 else sim) + context * 0.13,
                )
            }
            .sortedWith(compareByDescending<MatchLine> { it.score }.thenBy { it.i })
            .take(6)
    }

    fun output(lex: Lexicon, quotes: Boolean): String {
        check(!lock)
        return (listOf(title, course, "本人批注 · 仅含所选内容") +
                marks.flatMap { m ->
                    listOf(
                        spot(m.source),
                        if (quotes) at(m.source).t else "",
                        m.note,
                        if (m.ask.isNotBlank()) "待解　" + m.ask else "",
                        if (m.translation.isNotBlank()) "对照　" + m.translation + " · " + m.provider
                        else "",
                        m.terms.joinToString("、") { lex[it].name },
                    ) + m.to.map { "换版定位　" + spot(it) }
                })
            .filter { it.isNotBlank() }
            .joinToString("\n\n")
    }
}

@Serializable data class EditionChunks(val lines: Int, val heads: Int)

@Serializable
data class VolumeIndex(
    val header: Volume,
    val parts: List<EditionChunks>,
    val notes: Int,
    val logs: Int,
) {
    private inline fun <reified T> part(rows: MutableMap<String, String>, key: String, count: Int) =
        (0 until count).flatMap { i ->
            codec.decodeFromString<List<T>>(
                checkNotNull(rows.remove("volume/" + header.id + "/" + key + "/" + i)),
            )
        }

    fun restore(rows: MutableMap<String, String>): Volume {
        val editions =
            header.editions.mapIndexed { i, e ->
                e.copy(
                    lines = part(rows, "line-$i", parts[i].lines),
                    heads = part(rows, "head-$i", parts[i].heads),
                )
            }
        val b =
            header.copy(
                editions = editions,
                marks = part(rows, "note", notes),
                receipts = part(rows, "log", logs),
            )
        require(
            b.valid(b.current) &&
                b.validReading() &&
                b.marks.all { b.valid(it.source) && it.to.all(b::valid) },
        )
        return b
    }
}
