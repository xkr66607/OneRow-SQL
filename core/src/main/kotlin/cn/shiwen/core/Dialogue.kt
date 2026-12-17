package cn.shiwen.core

/** A prompt and reply share one visibility decision, including quotes and generated drafts. */
data class Exchange(val question: Turn, val reply: Turn)

object Dialogue {
    // Earlier clients stored display labels only. Unknown origins stay restricted by default.
    fun usesGateway(reply: Turn): Boolean =
        reply.role == Role.COACH &&
            (reply.viaGateway || reply.attribution !in setOf("本机原文检索", "本机学习引导"))

    fun permitted(e: Entry, enabled: Boolean): Boolean =
        enabled && e.accessible && !e.protected && !e.reviewSource

    fun history(e: Entry, enabled: Boolean): List<Exchange> {
        if (!e.accessible) return emptyList()
        val allowed = permitted(e, enabled)
        return e.chat.chunked(2).mapNotNull { pair ->
            if (
                pair.size != 2 ||
                    pair[0].role != Role.STUDENT ||
                    pair[1].role != Role.COACH ||
                    (!allowed && usesGateway(pair[1]))
            )
                null
            else Exchange(pair[0], pair[1])
        }
    }

    fun pending(e: Entry, enabled: Boolean): Boolean =
        permitted(e, enabled) && history(e, enabled).any { it.reply.pendingReview }

    fun review(e: Entry, enabled: Boolean, reply: Turn, pending: Boolean, note: String): Entry {
        require(usesGateway(reply) && permitted(e, enabled))
        require(history(e, enabled).singleOrNull { it.reply.at == reply.at }?.reply == reply)
        return e.copy(
            chat =
                e.chat.map {
                    if (it == reply)
                        it.copy(pendingReview = pending, reviewNote = note.trim().take(400))
                    else it
                },
        )
    }

    /** A saved route carries only a timestamp. Check the current record again on adoption. */
    fun suggestion(e: Entry, enabled: Boolean, key: String): Turn? {
        if (e.reviewSource || key.isBlank()) return null
        return history(e, enabled)
            .singleOrNull { it.reply.at.toString() == key }
            ?.reply
            ?.takeIf { !it.pendingReview && it.version == e.version && it.next.isNotBlank() }
    }
}
