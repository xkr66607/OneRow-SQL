package cn.shiwen.core

import java.time.LocalDate
import java.util.UUID
import kotlinx.serialization.Serializable

// The optional shared history is only for unchanged text cloze cards.
// Per-platform extensions still hold the authoritative detailed records.
@Serializable
internal data class SharedStart(val response: String, val why: String, val dictated: Boolean) {
    init {
        require(response.length <= 2000 && why.length <= 2000)
    }
}

@Serializable
internal data class SharedAttempt(
    val response: String,
    val why: String,
    val dictated: Boolean,
    val id: String,
    val at: Long,
    val help: String,
    val initial: SharedStart? = null,
) {
    init {
        require(response.isNotBlank() && response.length <= 2000 && why.length <= 2000)
        require(UUID.fromString(id).toString() == id && at in 0..8640000000000000L)
        require(help in listOf("none", "hint", "read") && (initial == null || help != "none"))
    }

    fun restore(e: Entry): Attempt {
        val w =
            Work(
                response = response,
                reasoning = why,
                dictated = dictated,
                help =
                    when (help) {
                        "none" -> Aid.NONE
                        "hint" -> Aid.HINT
                        else -> Aid.EXAMPLE
                    },
                initialAnswer = initial?.let { InitialAnswer(it.response, it.why, it.dictated) },
            )
        return Attempt(
            id = id,
            at = at,
            version = e.version,
            prompt = e.question,
            submitted = w,
            original = Grader.exact(e.answer, w.response),
        )
    }
}

@Serializable
internal data class SharedReview(
    val v: Int,
    val records: List<SharedAttempt>,
    val wrong: String,
    val follow: String,
) {
    init {
        require(
            v == 1 && records.size in 1..3000 && records.distinctBy { it.id }.size == records.size,
        )
        for (date in listOf(wrong, follow)) if (date.isNotEmpty()) {
            require(date.length == 10 && LocalDate.parse(date).toString() == date)
        }
    }
}

private fun Entry.literalCard() =
    kind == Kind.CLOZE &&
        answer.isNotBlank() &&
        answer in source &&
        version == 1 &&
        accessible &&
        !protected &&
        !hidden &&
        !reviewSource &&
        !sample &&
        upstream.isEmpty() &&
        links.isEmpty() &&
        revisions.isEmpty() &&
        edits.isEmpty() &&
        transfer == null &&
        draft == null &&
        movie == null &&
        ink == null &&
        artIds.isEmpty()

private fun Attempt.portable(e: Entry): SharedAttempt? {
    val w = submitted
    val first = w.initialAnswer
    if (
        variant != 0 ||
            version != e.version ||
            prompt != e.question ||
            amended != null ||
            original != Grader.exact(e.answer, w.response) ||
            alternate != null ||
            reflection != null ||
            objection.isNotBlank() ||
            follow.isNotBlank() ||
            mistake.isNotBlank() ||
            takeaway.isNotBlank() ||
            w.artwork.isNotBlank() ||
            w.detached ||
            w.lines.isNotEmpty() ||
            w.link.isNotBlank() ||
            w.limit.isNotBlank() ||
            first?.pictured == true
    )
        return null
    return SharedAttempt(
        w.response,
        w.reasoning,
        w.dictated,
        id,
        at,
        when (w.help) {
            Aid.NONE -> "none"
            Aid.HINT -> "hint"
            Aid.EXAMPLE -> "read"
        },
        first?.let { SharedStart(it.response, it.reasoning, it.dictated) },
    )
}

private fun Entry.pendingDate(o: Origin) =
    plans
        .filter { it.origin == o && it.done == null }
        .minOfOrNull { it.due }
        ?.date()
        ?.toString()
        .orEmpty()

internal fun Entry.exportReview(): SharedReview? {
    if (!literalCard() || attempts.isEmpty()) return null
    return try {
        SharedReview(
            1,
            attempts.map { it.portable(this) ?: return null },
            pendingDate(Origin.ERROR),
            pendingDate(Origin.RETEST),
        )
    } catch (_: IllegalArgumentException) {
        null
    }
}

private val answerOrder = compareBy<Attempt>({ it.at }, { it.id })

internal fun Entry.restoreReview(review: SharedReview?): Entry {
    if (review == null) return this
    // Keep a platform-specific draft or corrected grade in its own extension.
    if (!literalCard()) return this
    val existing = attempts.associateBy { it.id }
    val canonical = review.records.associateBy { it.id }
    if (attempts.isNotEmpty()) {
        val previous = exportReview() ?: return this
        require(previous.records.all { canonical[it.id] == it })
        if (previous == review) return this
    }
    // Replay one originating client in recorded order. Only a merge needs a tie-break.
    val all = review.records.map { existing[it.id] ?: it.restore(this) }
    val keep =
        plans
            .filter { it.done != null || it.origin == Origin.PERSONAL || it.origin == Origin.STAR }
            .toMutableList()
    if (review.wrong.isNotEmpty()) {
        val cause = requireNotNull(all.lastOrNull { it.original.result == Result.BAD })
        keep.add(Plan(Origin.ERROR, cause.id, LocalDate.parse(review.wrong).toEpochDay()))
    }
    if (review.follow.isNotEmpty()) {
        val cause = all.lastOrNull { it.submitted.help != Aid.NONE } ?: all.last()
        keep.add(Plan(Origin.RETEST, cause.id, LocalDate.parse(review.follow).toEpochDay()))
    }
    return copy(attempts = all, plans = keep)
}

private fun Entry.comparable() =
    copy(
        attempts = emptyList(),
        note = "",
        touched = 0,
        plans =
            plans.filter {
                it.done != null || it.origin == Origin.PERSONAL || it.origin == Origin.STAR
            },
    )

internal fun combineAnswers(first: Entry, second: Entry): Entry? {
    if (
        first.exportReview() == null ||
            second.exportReview() == null ||
            first.comparable() != second.comparable()
    )
        return null
    val byId = first.attempts.associateBy { it.id }.toMutableMap()
    for (a in second.attempts) {
        val old = byId.put(a.id, a)
        if (old != null && old != a) return null
    }
    if (byId.size <= maxOf(first.attempts.size, second.attempts.size) || byId.size > 3000)
        return null
    val note =
        if (first.note == second.note) first.note
        else "【笔记 A】\n${first.note}\n\n【笔记 B】\n${second.note}"
    if (note.length > 8000) return null
    val kept = first.comparable().plans.toMutableList()
    for (origin in listOf(Origin.ERROR, Origin.RETEST)) {
        val next =
            (first.plans + second.plans)
                .filter { it.origin == origin && it.done == null }
                .minWithOrNull(compareBy({ it.due }, { it.cause }))
        if (next != null) kept.add(next)
    }
    return first.copy(
        attempts = byId.values.sortedWith(answerOrder),
        touched = maxOf(first.touched, second.touched),
        note = note,
        plans = kept,
    )
}
