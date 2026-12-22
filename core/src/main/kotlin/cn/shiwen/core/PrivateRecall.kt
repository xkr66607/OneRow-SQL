package cn.shiwen.core

import kotlinx.serialization.Serializable

// Only offsets and outcomes belong in the protected entry. Text and drafts stay out of these rows.
@Serializable
data class PrivateTarget(val segment: Int, val begin: Int, val end: Int) {
    init {
        require(segment in 0..50000 && begin >= 0 && end in 1..640 && end - begin in 1..120)
    }
}

@Serializable data class PrivateCheck(val at: Long, val help: Boolean, val right: Boolean)

@Serializable
data class PrivateCue(
    val target: PrivateTarget,
    val due: Long? = null,
    val hint: Boolean = false,
    val log: List<PrivateCheck> = emptyList(),
) {
    init {
        require(log.size <= 40)
    }

    fun practice() =
        KeywordReview(
            listOf(WordGap(target.begin, target.end, due)),
            hint = hint,
            log = log.map { WordCheck(0, it.help, it.right, "cloze", it.at) },
        )
}

@Serializable
data class PrivateRecall(val version: Int, val epoch: Long, val cues: List<PrivateCue>) {
    init {
        require(version > 0 && epoch >= 0 && cues.size in 1..64)
        require(cues.distinctBy { it.target }.size == cues.size)
    }
}

private val Entry.permitsCues
    get() = accessible && protected && !sample && !hidden && !reviewSource && source.isNotBlank()
val Entry.canRecallHere
    get() = permitsCues && draft == null && !waitingForCheck

fun Entry.retainPrivate(old: Entry): Boolean {
    val state = privateRecall ?: return false
    return permitsCues &&
        old.permitsCues &&
        id == old.id &&
        source == old.source &&
        version == old.version &&
        version == state.version &&
        privacyEpoch == old.privacyEpoch &&
        privacyEpoch == state.epoch
}

fun Entry.privateCues(): List<PrivateCue> =
    if (canRecallHere && retainPrivate(this)) privateRecall!!.cues else emptyList()

fun Entry.cueFor(target: PrivateTarget) =
    privateCues().firstOrNull { it.target == target } ?: PrivateCue(target)

fun Entry.privateLine(target: PrivateTarget): String {
    if (!canRecallHere) return ""
    val text = Tutor.lines(this).getOrNull(target.segment)?.text ?: return ""
    return text
        .takeIf { target.end <= it.length && it.substring(target.begin, target.end).isNotBlank() }
        .orEmpty()
}

sealed interface CueAction {
    data object Help : CueAction

    data object Remove : CueAction

    class Answer(val typed: String) : CueAction

    class Schedule(val due: Long?) : CueAction
}

fun Entry.recordCue(target: PrivateTarget, action: CueAction, at: Long = now()): Entry {
    val text = privateLine(target)
    require(text.isNotBlank())
    val current = cueFor(target)
    val remaining = privateCues().filterNot { it.target == target }
    val next =
        when (action) {
            is CueAction.Answer -> {
                val r = current.practice().copy(typed = action.typed).evaluate(text, at)
                val event = r.log.first()
                current.copy(
                    due = r.cues.first().due,
                    hint = false,
                    log = listOf(PrivateCheck(at, event.help, event.right)) + current.log.take(39),
                )
            }
            CueAction.Help ->
                current.copy(hint = true, due = minOf(day(at), current.due ?: day(at)))
            is CueAction.Schedule -> {
                require(current.log.isNotEmpty())
                current.copy(due = action.due)
            }
            CueAction.Remove -> null
        }
    val cues = listOfNotNull(next) + remaining
    return copy(
        privateRecall = if (cues.isEmpty()) null else PrivateRecall(version, privacyEpoch, cues),
    )
}

data class PrivateTask(val id: String, val cue: PrivateCue)

fun Shelf.privateQueue(today: Long = day()): List<PrivateTask> =
    items
        .asSequence()
        .filter { it.privateRecall != null }
        .flatMap { e ->
            e.privateCues()
                .asSequence()
                .filter { it.due != null && it.due <= today }
                .map { PrivateTask(e.id, it) }
        }
        .sortedWith(
            compareBy<PrivateTask> { it.cue.due }.thenBy { it.cue.log.firstOrNull()?.at ?: 0L },
        )
        .toList()
