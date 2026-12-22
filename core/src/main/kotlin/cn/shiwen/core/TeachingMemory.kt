package cn.shiwen.core

/**
 * The learner's words live on this device. Only a short public style can be attached to a request.
 */
enum class TeachingStyle(val label: String, val cue: String) {
    STEPS("一步一步", "一次只带我核对一个动作，先说明从哪里开始。"),
    CONTRAST("对照两种情况", "请用两个只改变一个条件的情况引导我比较。"),
    ANALOGY("生活类比", "请用日常类比引导我，提醒类比适用的范围。");

    companion object {
        fun suggest(value: String) =
            when {
                Regex("类比|比喻|生活(中|里|例)|打比方").containsMatchIn(value) -> ANALOGY
                Regex("反例|对照|比较|两种情况|对比").containsMatchIn(value) -> CONTRAST
                else -> STEPS
            }
    }
}

object TeachingMemory {
    fun eligible(e: Entry) =
        e.accessible &&
            !e.protected &&
            !e.hidden &&
            !e.sample &&
            !e.waitingForCheck &&
            e.ownerIds().isEmpty() &&
            e.anchor.inkReturn == null &&
            e.kind != Kind.COVER &&
            e.kind != Kind.CLOZE

    fun valid(source: Entry, current: Entry) =
        eligible(source) &&
            eligible(current) &&
            source.id == current.id &&
            source.created == current.created &&
            source.version == current.version &&
            source.source == current.source &&
            source.note == current.note &&
            source.question == current.question &&
            source.course == current.course &&
            source.courseLinks == current.courseLinks &&
            source.privacyEpoch == current.privacyEpoch

    fun keep(before: Shelf, updated: Shelf, save: (Entry) -> Unit): Shelf {
        if (before.items === updated.items || updated.items.none { it.memo.isNotEmpty() })
            return updated
        val index = before.items.associateBy { it.id }
        var changed = false
        val items =
            updated.items.map { e ->
                val old = index[e.id]
                if (e.memo.isEmpty() || (old != null && valid(old, e))) e
                else {
                    changed = true
                    e.copy(memo = "").also(save)
                }
            }
        return if (changed) updated.copy(items = items) else updated
    }

    fun candidates(s: Shelf, target: Entry): List<Entry> {
        if (!s.profile.memoryAllowed || !eligible(target)) return emptyList()
        // Stay within the learner's own course. Never infer a preference from grades.
        return s.real
            .filter {
                it.id != target.id &&
                    it.memo.isNotBlank() &&
                    eligible(it) &&
                    it.courseNames.any(target.courseNames::contains)
            }
            .sortedByDescending { it.touched }
    }

    fun current(s: Shelf, target: Entry, source: Entry) =
        candidates(s, target).any {
            it.id == source.id && it.memo == source.memo && valid(source, it)
        }

    fun phrase(question: String, source: Entry?) =
        if (source == null) question.trim()
        else question.trim() + "\n讲解方式 · " + TeachingStyle.suggest(source.memo).cue
}
