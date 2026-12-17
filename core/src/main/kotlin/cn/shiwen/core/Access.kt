package cn.shiwen.core

/** Local suspension is deliberately separate from deletion and remote authorization. */
object Access {
    fun canPause(e: Entry) = e.links.isEmpty() && !e.sample && e.anchor.recording.isBlank()

    fun apply(s: Shelf, ownerId: String, suspendUse: Boolean): List<Entry> {
        val parent = requireNotNull(s.entry(ownerId))
        require(canPause(parent))
        // Several sources can block one report. Lifting one block must not lift the others.
        return s.items.mapNotNull { item ->
            when {
                item.id == ownerId ->
                    item.copy(status = if (suspendUse) SourceStatus.REVOKED else SourceStatus.LOCAL)
                item.links.any { it.ownerId == ownerId } ->
                    item.copy(
                        blockedBy =
                            if (suspendUse) item.blockedBy + ownerId else item.blockedBy - ownerId,
                    )
                else -> null
            }
        }
    }

    fun exportable(s: Shelf) =
        s.real
            .filter { it.accessible && !it.protected }
            .map {
                it.copy(
                    anchor =
                        Anchor(
                            page = it.anchor.page,
                            pageCount = it.anchor.pageCount,
                            markMs = it.anchor.markMs,
                        ),
                    chat = emptyList(),
                    memo = "",
                    draft = null,
                    attempts =
                        it.attempts.map { a -> a.copy(submitted = a.submitted.copy(artwork = "")) },
                )
            }
}
