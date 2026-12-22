package cn.shiwen.core

import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.Serializable

@Serializable
data class RecallPermit(
    val id: String = uid(),
    val version: Int,
    val epoch: Long,
    val field: String,
    val selected: List<Int>,
    val at: Long = now(),
) {
    init {
        require(
            field in listOf("原文", "笔记") &&
                selected.size in 1..16 &&
                selected.distinct() == selected,
        )
    }
}

fun recallDate(t: Long) = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()

private fun LocalDate.start() = atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

data class RecallFilter(
    val course: String = "",
    val category: String = "",
    val from: Long = 0,
    val until: Long = Long.MAX_VALUE,
    val movies: Boolean = false,
) {
    fun accepts(at: Long, type: String, name: String) =
        at >= from &&
            at < until &&
            (category.isEmpty() || category == type) &&
            (course.isBlank() || Recall.key(name).contains(Recall.key(course)))

    fun withTime(q: String, d: LocalDate = LocalDate.now()): Pair<String, RecallFilter> {
        val monday = d.minusDays(d.dayOfWeek.value.toLong() - 1)
        val intervals =
            mapOf(
                "今天" to (d to d.plusDays(1)),
                "昨天" to (d.minusDays(1) to d),
                "前天" to (d.minusDays(2) to d.minusDays(1)),
                "上周" to (monday.minusWeeks(1) to monday),
                "本周" to (monday to d.plusDays(1)),
                "最近七天" to (d.minusDays(6) to d.plusDays(1)),
                "上个月" to (d.withDayOfMonth(1).minusMonths(1) to d.withDayOfMonth(1)),
                "去年" to (d.withDayOfYear(1).minusYears(1) to d.withDayOfYear(1)),
            )
        val term = intervals.keys.firstOrNull { it in q } ?: return q to this
        val (a, b) = intervals.getValue(term)
        return q.replaceFirst(term, " ") to
            copy(from = maxOf(from, a.start()), until = minOf(until, b.start()))
    }

    companion object {
        fun days(from: String, until: String) =
            RecallFilter(
                from = if (from.isEmpty()) 0 else LocalDate.parse(from).start(),
                until =
                    if (until.isEmpty()) Long.MAX_VALUE
                    else LocalDate.parse(until).plusDays(1).start(),
            )
    }
}

data class Recalled(
    val kind: String,
    val id: String,
    val title: String,
    val course: String,
    val at: Long,
    val where: String,
    val text: String,
    val rank: Int,
    val index: Int,
    val modified: Long,
    val field: String = "",
    val permit: String? = null,
    val edition: Int = 0,
    val time: Long = 0,
) {
    val key
        get() = listOf(kind, id, field, edition, index, permit).joinToString("/")

    val label
        get() =
            listOf(course, recallDate(at).toString(), where)
                .filter { it.isNotBlank() }
                .joinToString(" · ")
}

object Recall {
    private val spaces = Regex("\\s+")
    private val full = Regex("[！-～]")
    private val stop =
        Regex("当时|关于|这份|那份|我要|原文|笔记|曾经|写了|说过|记了|记的|哪些|提到|怎么|为什么|什么|帮我|找一下|里面|认为|看过|我对|还记得")
    private val pieces = Regex("[㐀-鿿]+|[a-z0-9]+")
    private val numbers = Regex("[+-]?\\d+(?:\\.\\d+)?")
    private val order =
        compareByDescending<Recalled> { it.rank }.thenByDescending { it.at }.thenBy { it.index }

    internal fun identical(raw: String) =
        Normalizer.normalize(raw, Normalizer.Form.NFC)
            .trim()
            .replace(full) { (it.value[0].code - 0xfee0).toChar().toString() }
            .replace(spaces, " ")

    fun key(raw: String) =
        Normalizer.normalize(raw, Normalizer.Form.NFKC).lowercase().replace(spaces, "")

    fun visible(e: Entry) =
        e.kind == Kind.NOTE &&
            !e.sample &&
            e.accessible &&
            !e.waitingForCheck &&
            !e.hidden &&
            !e.protected &&
            e.draft == null &&
            e.movie == null &&
            e.links.isEmpty()

    fun lines(e: Entry, k: String) =
        Tutor.lines(if (k == "笔记") e.copy(source = e.note) else e).map { it.text }

    fun active(e: Entry): RecallPermit? {
        val p = e.permit ?: return null
        if (!visible(e) || p.version != e.version || p.epoch != e.privacyEpoch) return null
        val parts = lines(e, p.field)
        return p.takeIf { it.selected.all { i -> i in parts.indices } }
    }

    fun grant(e: Entry, k: String, selected: List<Int>): Entry {
        val p =
            RecallPermit(
                version = e.version,
                epoch = e.privacyEpoch,
                field = k,
                selected = selected.sorted().distinct(),
            )
        val x = e.copy(permit = p)
        require(active(x) == p)
        return x
    }

    fun retire(old: Entry, next: Entry): Entry {
        if (next.privateRecall != null && !next.retainPrivate(old))
            return retire(old, next.copy(privateRecall = null))
        if (next.permit == null) return next
        val invalidate =
            old.source != next.source ||
                old.note != next.note ||
                old.question != next.question ||
                old.course != next.course ||
                old.courseLinks != next.courseLinks ||
                old.anchor != next.anchor ||
                !visible(old) ||
                old.version != next.version ||
                old.privacyEpoch != next.privacyEpoch
        return if (invalidate || active(next) == null) next.copy(permit = null) else next
    }

    fun duplicates(entries: List<Entry>) =
        entries
            .filter(::visible)
            .groupBy { identical(it.source) }
            .filter { it.key.length >= 8 && it.value.size > 1 }
            .values
            .toList()

    fun grouped(rows: List<Recalled>) = rows.groupBy { identical(it.text) }.values.toList()

    fun different(rows: List<Recalled>) =
        rows
            .distinctBy { identical(it.text) }
            .groupBy { identical(it.text).replace(numbers, "#") }
            .filter { it.value.size > 1 && "#" in it.key && it.key.replace("#", "").length >= 5 }
            .values
            .toList()

    private class Query(q: String, val strict: Boolean) {
        private val parts = pieces.findAll(key(q).replace(stop, " ")).map { it.value }.toList()
        private val literal = parts.joinToString("")
        val words =
            parts
                .flatMap { p -> if (p.length <= 2 || p[0].code < 128) listOf(p) else p.windowed(2) }
                .filterNot { it.length == 1 && it in "的么了呢吗我" }
                .distinct()
                .take(30)

        fun rank(raw: String): Int {
            val v = key(raw)
            if (literal.isNotBlank() && v.contains(literal)) return 1000
            val hits = words.count { v.contains(it) }
            if (hits == 0 || hits * 100 < words.size * (if (strict) 55 else 40)) return 0
            return (hits * 100 + words.size / 2) / words.size
        }
    }

    private fun time(at: Long) =
        ((at / 60000).toString().padStart(2, '0')) +
            ":" +
            ((at / 1000 % 60).toString().padStart(2, '0'))

    fun find(
        s: Shelf,
        q: String,
        mirror: Boolean = false,
        filter: RecallFilter = RecallFilter(),
        today: LocalDate = LocalDate.now(),
    ): List<Recalled> {
        val (raw, limit) = filter.withTime(q, today)
        val query = Query(raw, mirror)
        if (query.words.isEmpty()) return emptyList()
        val results = mutableListOf<Recalled>()
        for (e in s.items) {
            if (!visible(e)) continue
            val p = if (mirror) active(e) ?: continue else null
            val a = e.anchor
            val kind =
                when {
                    a.recording.isNotEmpty() -> "录音"
                    a.document.isNotEmpty() -> "PDF"
                    a.image.isNotEmpty() -> "图片"
                    else -> "文字"
                }
            if (
                !limit.accepts(e.created, kind, e.course) &&
                    (mirror || e.courseLinks.none { limit.accepts(e.created, kind, it) })
            )
                continue
            val loc =
                when (kind) {
                    "录音" -> "标记 " + time(a.markMs)
                    "PDF" -> "第 " + a.page + " 页"
                    "图片" -> "原图"
                    else -> ""
                }
            val hits = mutableListOf<Recalled>()
            for (field in if (p == null) listOf("原文", "笔记") else listOf(p.field)) {
                val parts = lines(e, field)
                for (i in p?.selected ?: parts.indices) {
                    val score = query.rank(parts[i])
                    if (score == 0) continue
                    val at =
                        listOf(loc, field + " S" + (i + 1), "v" + e.version)
                            .filter { it.isNotBlank() }
                            .joinToString(" · ")
                    hits +=
                        Recalled(
                            "资料",
                            e.id,
                            e.question,
                            e.course,
                            e.created,
                            at,
                            parts[i],
                            score,
                            i,
                            e.touched,
                            field,
                            p?.id,
                        )
                }
            }
            if (!mirror && hits.isEmpty()) {
                val score =
                    query.rank(
                        e.question +
                            e.courseNames.joinToString(" ") +
                            a.fileLabel +
                            a.classroom?.speaker.orEmpty() +
                            a.classroom?.chapter.orEmpty(),
                    )
                if (score > 0)
                    hits +=
                        Recalled(
                            "资料",
                            e.id,
                            e.question,
                            e.course,
                            e.created,
                            loc.ifBlank { "题名" },
                            a.fileLabel.ifBlank { e.question },
                            score,
                            -1,
                            e.touched,
                            "题名",
                        )
            }
            results.addAll(hits.sortedWith(order).take(if (mirror) 5 else 3))
        }
        if (!mirror) {
            for (book in s.volumes.filterNot { it.lock }) for ((v, ed) in
                book.editions.withIndex()) {
                if (!limit.accepts(ed.at, "长文", book.course)) continue
                val best = mutableListOf<Recalled>()
                for ((i, line) in ed.lines.withIndex()) {
                    val score = query.rank(line.t)
                    if (score > 0 && (best.size < 3 || score > best.last().rank)) {
                        best +=
                            Recalled(
                                "长文",
                                book.id,
                                book.title,
                                book.course,
                                ed.at,
                                book.spot(LineSpot(v, i)),
                                line.t,
                                score,
                                i,
                                book.updated,
                                edition = v,
                            )
                        best.sortWith(order)
                        if (best.size > 3) best.removeAt(3)
                    }
                }
                val m = ed.meta
                val score =
                    query.rank(book.title + book.course + m.label + m.author + m.publisher + m.code)
                if (best.isEmpty() && score > 0)
                    best +=
                        Recalled(
                            "长文",
                            book.id,
                            book.title,
                            book.course,
                            ed.at,
                            m.label,
                            m.author.ifBlank { book.title },
                            score,
                            0,
                            book.updated,
                            edition = v,
                        )
                results += best
            }
            if (limit.movies)
                for (f in s.films) {
                    if (!limit.accepts(f.updated, "视频", "")) continue
                    val list =
                        f.timeline().mapNotNull { (i, line) ->
                            val rank = query.rank(line.text)
                            if (rank == 0) null
                            else
                                Recalled(
                                    "视频",
                                    f.id,
                                    f.title,
                                    "",
                                    f.updated,
                                    time(line.range.start),
                                    line.text,
                                    rank,
                                    i,
                                    f.updated,
                                    time = line.range.start,
                                )
                        }
                    results.addAll(list.sortedWith(order).take(3))
                }
        }
        return results.sortedWith(order).take(80)
    }

    fun digest(s: Shelf, items: List<Recalled>): String {
        require(items.size in 1..16)
        return "拾问 · 本人授权的笔记摘录\n本机按原句摘录，只代表当时选取的材料。\n" +
            items
                .mapIndexed { i, r ->
                    val e = requireNotNull(s.entry(r.id))
                    val p = requireNotNull(active(e))
                    require(
                        p.id == r.permit &&
                            e.touched == r.modified &&
                            p.field == r.field &&
                            r.index in p.selected &&
                            lines(e, r.field)[r.index] == r.text,
                    )
                    "\n[" +
                        (i + 1) +
                        "] " +
                        e.question +
                        " / " +
                        e.course +
                        " / " +
                        recallDate(e.created) +
                        "\n" +
                        r.where +
                        "\n" +
                        r.text
                }
                .joinToString("\n")
    }
}
