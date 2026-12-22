package cn.shiwen.core

/** Local candidate pairs only. A shared substring cannot establish that two sources agree. */
object NearMaterials {
    data class Part(val original: String, val index: Int, val key: String)

    data class Side(val entry: Entry, val only: List<Part>, val short: Boolean)

    data class Candidate(val shared: Int, val total: Int, val both: Part?, val pair: List<Side>)

    data class Matches(val count: Int, val pairs: List<Candidate>)

    private val spaces = Regex("""\s""")
    private val parts = Regex("""[^。！？!?\n]+[。！？!?]?""")
    private val letters = Regex("""[\p{L}\p{N}]""")

    private fun key(raw: String) = Recall.identical(raw).replace(spaces, "")

    private class Doc(val entry: Entry) {
        val text = entry.source.take(3000)
        val pieces =
            parts
                .findAll(text)
                .mapIndexed { i, m -> Part(m.value.trim(), i + 1, key(m.value)) }
                .filter { it.key.isNotEmpty() }
                .toList()
        val keys = pieces.mapTo(mutableSetOf()) { it.key }
        val windows = key(text).windowedSequence(4).filter(letters::containsMatchIn).toSet()

        fun compare(other: Doc) =
            Side(
                entry,
                pieces.filterNot { it.key in other.keys },
                text.length < entry.source.length,
            )
    }

    fun near(entries: List<Entry>, filter: String = ""): Matches {
        val query = key(filter)
        val all =
            entries
                .filter { e ->
                    Recall.visible(e) &&
                        e.ownerIds().isEmpty() &&
                        e.source.trim().length >= 8 &&
                        (query.isEmpty() ||
                            key(
                                    e.question +
                                        " " +
                                        e.courseNames.joinToString(" ") +
                                        " " +
                                        e.anchor.fileLabel,
                                )
                                .contains(query, true))
                }
                .sortedByDescending { it.touched }
        val rows = all.take(48).distinctBy { Recall.identical(it.source.take(3000)) }.map(::Doc)
        val out = mutableListOf<Candidate>()
        for (i in rows.indices) for (j in (i + 1) until rows.size) {
            val a = rows[i]
            val b = rows[j]
            val shorter = if (a.windows.size < b.windows.size) a else b
            val longer = if (shorter === a) b else a
            val count = shorter.windows.size
            val common = shorter.windows.count { it in longer.windows }
            if (common < 6 || common * 100 < count * 36) continue
            val left = a.compare(b)
            val right = b.compare(a)
            if (left.only.isEmpty() && right.only.isEmpty()) continue
            val both = a.pieces.firstOrNull { it.key.length >= 6 && it.key in b.keys }
            out += Candidate(common, count, both, listOf(left, right))
        }
        return Matches(
            all.size,
            out.sortedWith(
                compareByDescending<Candidate> { it.shared.toDouble() / it.total }
                    .thenByDescending { it.shared },
            ),
        )
    }
}
