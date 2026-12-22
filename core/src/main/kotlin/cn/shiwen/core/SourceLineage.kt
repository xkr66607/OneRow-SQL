package cn.shiwen.core

// No source names or quoted text are added for cross-platform references.
fun Entry.ownerIds(): Set<String> = links.mapTo(upstream.toMutableSet()) { it.ownerId }

internal fun Entry.sourceOpen() = accessible && !hidden && !protected && !sample && !reviewSource

fun Shelf.descendantsOf(id: String): Set<String> {
    val children = mutableMapOf<String, MutableList<String>>()
    for (e in items) for (owner in e.ownerIds()) children
        .getOrPut(owner) { mutableListOf() }
        .add(e.id)
    val found = mutableSetOf(id)
    val queue = ArrayDeque(found)
    while (queue.isNotEmpty()) for (next in children[queue.removeFirst()].orEmpty()) if (
        found.add(next)
    )
        queue.addLast(next)
    found.remove(id)
    return found
}

// Missing parents and cycles have no path from permitted roots. No recursive graph traversal.
fun Shelf.usableSources(eligible: (Entry) -> Boolean = { it.sourceOpen() }): Set<String> {
    val children = mutableMapOf<String, MutableList<String>>()
    val pending = mutableMapOf<String, Int>()
    val ready = ArrayDeque<String>()
    val visible = mutableSetOf<String>()
    val owners = items.associateBy { it.id }
    val segments = mutableMapOf<String, Map<String, String>>()
    for (e in items) {
        if (!eligible(e)) continue
        // Preserve a reference after a correction elsewhere in the same source only
        // when its own segment still matches the recorded text.
        if (
            e.links.any { link ->
                val parent = owners[link.ownerId]
                parent == null ||
                    parent.version < link.version ||
                    segments
                        .getOrPut(link.ownerId) {
                            Tutor.lines(parent).associate { it.id to it.text }
                        }[link.segment] != link.quote
            }
        )
            continue
        val parents = e.ownerIds()
        if (parents.isEmpty()) ready.addLast(e.id) else pending[e.id] = parents.size
        for (parent in parents) children.getOrPut(parent) { mutableListOf() }.add(e.id)
    }
    while (ready.isNotEmpty()) {
        val id = ready.removeFirst()
        if (!visible.add(id)) continue
        for (child in children[id].orEmpty()) {
            val remaining = pending.getValue(child) - 1
            if (remaining == 0) ready.addLast(child) else pending[child] = remaining
        }
    }
    return visible
}

// A restored document may already be missing an owner. Keep the student's local
// draft, but require explicit release after the owners have been checked again.
fun Shelf.restrictOrphans(): Shelf {
    if (items.none { it.upstream.isNotEmpty() || it.links.isNotEmpty() }) return this
    val allowed = usableSources()
    var changed = false
    val revised = items.map { item ->
        if (!item.protected && item.accessible && item.ownerIds().any { it !in allowed }) {
            changed = true
            item.copy(
                protected = true,
                permit = null,
                privateRecall = null,
                privacyEpoch = item.privacyEpoch + 1,
            )
        } else item
    }
    return if (changed) copy(items = revised) else this
}
