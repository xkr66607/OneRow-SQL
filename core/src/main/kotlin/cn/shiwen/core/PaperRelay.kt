package cn.shiwen.core

import java.text.Normalizer

data class RelayForm(val quote: String, val question: String, val course: String, val page: String)

data class RelayHit(
    val book: Boolean,
    val id: String,
    val title: String,
    val location: String,
    val version: Int,
    val line: Int,
    val edited: Long,
    val excerpt: String,
    val stamp: String,
)

object PaperRelay {
    private val label = Regex("纸面接力 · 第 ([1-9][0-9]{0,4}) 页")
    private val pageNumber = Regex("[1-9][0-9]{0,4}")
    private val spaces = Regex("[\\s\\p{Z}\\uFEFF]+")

    private fun clean(x: String) =
        Normalizer.normalize(x, Normalizer.Form.NFC).replace(spaces, " ").trim()

    fun page(e: Entry) = label.matchEntire(e.anchor.fileLabel)?.groupValues?.get(1)?.toInt() ?: 0

    private fun caption(f: RelayForm) = "纸面接力 · 第 " + f.page + " 页"

    fun review(input: RelayForm): RelayForm {
        val f =
            RelayForm(
                clean(input.quote),
                clean(input.question),
                clean(input.course).ifEmpty { "我的学习" },
                input.page.trim(),
            )
        require(
            f.quote.length in 1..280 &&
                f.question.length in 1..160 &&
                f.course.length <= 36 &&
                pageNumber.matches(f.page),
        ) {
            "请填写 1 至 99999 的页码、一处原句和具体问题。"
        }
        return f
    }

    fun allowed(e: Entry) =
        page(e) > 0 &&
            e.kind == Kind.NOTE &&
            e.sourceOpen() &&
            !e.waitingForCheck &&
            e.draft == null &&
            e.anchor.image.isEmpty() &&
            e.anchor.document.isEmpty() &&
            e.anchor.recording.isEmpty() &&
            e.anchor.classroom == null &&
            e.anchor.inkReturn == null &&
            e.ink == null &&
            e.movie == null &&
            e.ownerIds().isEmpty() &&
            e.artIds.isEmpty()

    private fun same(e: Entry, f: RelayForm) =
        page(e) == f.page.toInt() && clean(e.course) == f.course && clean(e.question) == f.question

    fun prepare(s: Shelf, input: RelayForm): Entry {
        val f = review(input)
        val prior = s.items.firstOrNull { same(it, f) }
        if (prior != null) {
            check(allowed(prior)) { "同页的问题已有受限记录。请先核对原记录。" }
            check(clean(prior.source) == f.quote) { "同页的问题已有不同原句。请先在原记录核对，或给新问题换个名称。" }
            return prior
        }
        return Entry(
            question = f.question,
            course = f.course,
            source = f.quote,
            anchor = Anchor(fileLabel = caption(f)),
        )
    }

    fun canRevise(s: Shelf, e: Entry) =
        allowed(e) &&
            e.answer.isBlank() &&
            e.hint.isBlank() &&
            e.attempts.isEmpty() &&
            e.transfer == null &&
            e.chat.isEmpty() &&
            e.permit == null &&
            e.revisions.isEmpty() &&
            e.edits.isEmpty() &&
            s.items.none { e.id in it.ownerIds() }

    fun revise(s: Shelf, e: Entry, quote: String, page: String): Entry {
        val f = review(RelayForm(quote, e.question, e.course, page))
        check(s.entry(e.id) == e && canRevise(s, e)) { "原句已变更或用于练习，请先检查记录。" }
        check(s.items.none { it.id != e.id && same(it, f) }) { "这一页已有同名问题，请检查原记录。" }
        if (f.quote == e.source && e.anchor.fileLabel == caption(f)) return e
        return e.copy(
            source = f.quote,
            anchor = e.anchor.copy(fileLabel = caption(f)),
            version = e.version + 1,
        )
    }

    private fun unavailable(s: Shelf) =
        s.booklets
            .asSequence()
            .filterNot { it.done }
            .flatMap { it.rows.asSequence() }
            .map { it.question.id.substringBefore('-') }
            .toSet()

    fun search(
        s: Shelf,
        e: Entry,
        subjects: List<Subject>,
        query: String,
        byPage: Boolean = false,
    ): List<RelayHit> {
        if (!allowed(e)) return emptyList()
        val needle = clean(query)
        if (!byPage && needle.length !in 1..280) return emptyList()
        val hits = mutableListOf<RelayHit>()
        val target = page(e)
        if (!byPage) {
            val excluded = unavailable(s)
            val names = listOf("要点", "公式与方法", "例题", "常见误区")
            outer@ for (book in subjects) for (c in book.chapters) {
                if (c.id in excluded) continue
                val rows = c.lines()
                val index = rows.indexOfFirst { clean(it).contains(needle) }
                if (index < 0 && !clean(c.topic).contains(needle)) continue
                val i = maxOf(0, index)
                val part = names[i]
                hits.add(
                    RelayHit(
                        false,
                        c.id,
                        book.name,
                        c.topic + " · " + part,
                        0,
                        i,
                        0L,
                        rows[i],
                        "已核对讲义《" + c.topic + "》的" + part + "。",
                    ),
                )
                if (hits.size >= 4) break@outer
            }
        }
        for (book in s.volumes) {
            if (book.lock) continue
            for ((v, edition) in book.editions.withIndex()) {
                var count = 0
                for ((i, line) in edition.lines.withIndex()) {
                    val page = line.p + edition.meta.offset
                    if (byPage) {
                        if (
                            page != target ||
                                edition.lines.lastOrNull()?.p == 1 && edition.meta.offset == 0
                        )
                            continue
                    } else if (!clean(line.t).contains(needle)) continue
                    val position = if (page > 0) "第 " + page + " 页" else "前置页"
                    hits.add(
                        RelayHit(
                            true,
                            book.id,
                            book.title,
                            book.spot(LineSpot(v, i)),
                            v,
                            i,
                            book.updated,
                            line.t,
                            "已核对本机课件" + position + "的第 " + (i + 1) + " 句。",
                        ),
                    )
                    if (hits.size >= 12) return hits
                    if (byPage || ++count >= 3) break
                }
            }
        }
        return hits
    }

    fun current(s: Shelf, e: Entry, h: RelayHit): Boolean {
        val owner = s.entry(e.id) ?: return false
        if (
            !allowed(owner) ||
                owner.version != e.version ||
                owner.source != e.source ||
                owner.anchor.fileLabel != e.anchor.fileLabel
        )
            return false
        if (!h.book) return h.id !in unavailable(s)
        val b = s.volumes.firstOrNull { it.id == h.id } ?: return false
        return !b.lock &&
            b.updated == h.edited &&
            b.editions.getOrNull(h.version)?.lines?.getOrNull(h.line)?.t == h.excerpt
    }

    fun append(a: String, b: String): String {
        if (a == b || b.isBlank()) return a
        if (a.isBlank()) return b
        val known = a.split('\n').mapTo(mutableSetOf()) { it.trim() }
        val extra = b.split('\n').filter { it.isNotBlank() && it.trim() !in known }
        return if (extra.isEmpty()) a else (listOf(a) + extra).joinToString("\n")
    }

    fun other(e: Entry, c: LibraryClash): String? {
        if (!allowed(e) || c.id != "n/" + e.id || c.here.isEmpty() || c.there.isEmpty()) return null
        return runCatching {
            val a = codec.decodeFromString<Entry>(c.here)
            val b = codec.decodeFromString<Entry>(c.there)
            fun stripped(x: Entry) = x.copy(note = "", touched = 0L, privacyEpoch = 0L)
            if (
                a.id != e.id ||
                    !allowed(a) ||
                    !allowed(b) ||
                    a.note != e.note ||
                    stripped(a) != stripped(b) ||
                    stripped(e) != stripped(a) ||
                    a.note.isBlank() ||
                    b.note.isBlank() ||
                    a.note.length > 8000 ||
                    b.note.length > 8000
            )
                null
            else b.note
        }
            .getOrNull()
    }
}
