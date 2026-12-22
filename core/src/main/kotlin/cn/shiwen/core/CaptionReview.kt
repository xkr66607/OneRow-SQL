package cn.shiwen.core

data class CaptionReview(
    val cues: List<CaptionLine>,
    val kept: Int,
    val pending: Int,
    val detached: Int,
) {
    val note
        get() =
            if (kept + pending + detached == 0) ""
            else "跟读保留 $kept 处，待回听核对 $pending 处，未能唯一对齐 $detached 处。未对齐的入口将断开，本人录音仍在原练习中。"
}

private val blankLines = Regex("\n+")

private fun wording(c: CaptionLine) = c.body.replace(blankLines, "\n").trim()

// Only links originating on this film count. Ambiguous matches never silently bind a recording.
fun Footage.reviewCaptions(proposed: List<CaptionLine>): CaptionReview {
    val old = timeline().map { it.second }
    fun <T> match(key: (CaptionLine) -> T): (CaptionLine) -> CaptionLine? {
        val previous = old.groupBy(key)
        val next = proposed.groupingBy(key).eachCount()
        return { c ->
            val k = key(c)
            if (next[k] == 1) previous[k]?.singleOrNull() else null
        }
    }
    val exact = match { it.range to wording(it) }
    val words = match(::wording)
    val times = match { it.range }
    val links = cues.mapNotNull { it.shadow?.project }.toMutableSet()
    val prior = proposed.map { c ->
        val same = exact(c)
        val a = words(c)
        val b = times(c)
        same ?: if (a != null && b != null && a !== b) null else a ?: b
    }
    val used = prior.filterNotNull().groupingBy { it }.eachCount()
    var kept = 0
    var pending = 0
    val rows = proposed.mapIndexed { i, next ->
        val previous = prior[i]
        var clean = next.copy(shadow = null)
        if (previous == null || used[previous] != 1) return@mapIndexed clean
        val same = wording(previous) == wording(next)
        if (same && previous.checked)
            clean =
                clean.copy(text = previous.text, translation = previous.translation, checked = true)
        val shadow = previous.shadow
        if (shadow == null || !links.remove(shadow.project)) return@mapIndexed clean
        clean =
            clean.copy(
                shadow =
                    shadow.copy(pending = shadow.pending || !same || previous.range != next.range),
            )
        if (clean.outdated) pending++ else kept++
        clean
    }
    return CaptionReview(rows, kept, pending, links.size)
}
