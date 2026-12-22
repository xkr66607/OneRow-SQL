package cn.shiwen.core

/** Local suspension is deliberately separate from deletion and remote authorization. */
object Access {
    fun canPause(e: Entry) = e.ownerIds().isEmpty() && !e.sample && e.anchor.recording.isBlank()

    fun apply(s: Shelf, ownerId: String, suspendUse: Boolean): List<Entry> {
        val parent = requireNotNull(s.entry(ownerId))
        require(canPause(parent))
        val derived = s.descendantsOf(ownerId)
        // Several sources can block one report. Lifting one block must not lift the others.
        return s.items.mapNotNull { item ->
            when {
                item.id == ownerId ->
                    item.copy(
                        status = if (suspendUse) SourceStatus.REVOKED else SourceStatus.LOCAL,
                        privateRecall = null,
                    )
                item.id in derived ->
                    item.copy(
                        privateRecall = null,
                        blockedBy =
                            if (suspendUse) item.blockedBy + ownerId else item.blockedBy - ownerId,
                    )
                else -> null
            }
        }
    }

    fun exportable(s: Shelf): List<Entry> {
        val allowed = s.usableSources()
        return s.real
            .filter { it.id in allowed }
            .map {
                it.copy(
                    anchor =
                        Anchor(
                            page = it.anchor.page,
                            pageCount = it.anchor.pageCount,
                            markMs = it.anchor.markMs,
                        ),
                    privateRecall = null,
                    chat = emptyList(),
                    memo = "",
                    draft = null,
                    attempts =
                        it.attempts.map { a -> a.copy(submitted = a.submitted.copy(artwork = "")) },
                )
            }
    }
}
