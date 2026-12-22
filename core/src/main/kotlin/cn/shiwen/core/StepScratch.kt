package cn.shiwen.core

import kotlinx.serialization.Serializable

/** Unsubmitted work has no field in a Shelf, Entry, transfer or backup. */
@Serializable
data class StepScratch(
    val text: String = "",
    val first: String = "",
    val second: String = "",
    val help: Boolean? = null,
    val stamp: String = "",
) {
    init {
        require(
            text.length <= 1200 && first.length <= 20 && second.length <= 20 && stamp.length <= 64,
        )
    }

    val hasInput
        get() = text.isNotEmpty() || first.isNotEmpty() || second.isNotEmpty() || help != null

    companion object {
        fun key(e: Entry, a: Turn): String? {
            val p = a.probe ?: return null
            if (p.submitted != null || p.opened == null || !StepChecks.usable(e, a, true))
                return null
            return "step/${e.id}/${a.at}/${e.version}/${p.generation}/${p.opened}"
        }

        private fun keys(entries: List<Entry>) = buildSet {
            for (e in entries) for (a in e.chat) if (a.probe?.opened != null)
                key(e, a)?.let { add(it) }
        }

        fun retired(before: List<Entry>, after: List<Entry>): Set<String> {
            if (before === after) return emptySet()
            val pending = keys(before)
            return if (pending.isEmpty()) pending else pending - keys(after)
        }
    }
}
