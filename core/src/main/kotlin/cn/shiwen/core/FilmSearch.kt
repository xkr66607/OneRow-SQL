package cn.shiwen.core

data class FilmHit(val kind: String, val span: SectionTime, val line: String)

fun Footage.findFilmHits(raw: String, limit: Int = 4): List<FilmHit> {
    val q = raw.trim()
    if (q.isBlank()) return emptyList()
    val hits = mutableListOf<FilmHit>()
    fun capture(text: String, kind: String, start: Long, end: Long) {
        if (start >= end || start < 0 || end > duration) return
        val i = text.indexOf(q, ignoreCase = true)
        if (i < 0) return
        val a = maxOf(0, i - 12)
        val b = minOf(text.length, i + q.length + 24)
        val line =
            (if (a > 0) "…" else "") +
                text.substring(a, b).replace('\n', ' ') +
                (if (b < text.length) "…" else "")
        hits += FilmHit(kind, SectionTime(start, end), line)
    }
    for (c in cues) {
        capture(
            c.body,
            if (c.checked) "已校对字幕" else "待核对字幕",
            maxOf(0L, c.range.start + shift),
            minOf(duration, c.range.end + shift),
        )
        if (hits.size >= limit) break
    }
    var matches = 0
    for (n in notes) {
        val before = hits.size
        capture(n.draft.note + " " + n.draft.question, "片段笔记", n.span.start, n.span.end)
        if (hits.size > before) {
            matches++
            if (matches >= limit) break
        }
    }
    return hits.sortedBy { it.span.start }.take(limit)
}

fun Footage.jumpToHit(hit: FilmHit): Footage {
    require(hit.span.end <= duration)
    return copy(position = hit.span.start, window = hit.span, stop = true, loop = false)
}
