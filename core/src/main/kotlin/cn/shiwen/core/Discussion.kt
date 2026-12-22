package cn.shiwen.core

// These fields are local references. Only body is sent as the student-approved publication.
data class DiscussionRef(
    val project: String,
    val para: String,
    val edition: Int,
    val at: Long,
    val ideaFields: Int = 0,
)

data class DiscussionOffer(val ref: DiscussionRef, val body: String)

fun Project.latestDiscussion(s: Shelf, part: ClaimNote): DiscussionOffer? {
    val versions = manuscript?.versions ?: return null
    val v = versions.lastOrNull() ?: return null
    return DiscussionRef(id, part.id, versions.size, v.at).offer(s)
}

fun DiscussionRef.offer(s: Shelf, latest: Boolean = true): DiscussionOffer? {
    val p =
        s.projects.find { it.id == project && !it.archived && it.kind == ActivityKind.INQUIRY }
            ?: return null
    val m = p.manuscript ?: return null
    if (ideaFields != 0) {
        val item = m.ideas.getOrNull(edition - 1) ?: return null
        if (
            p.needsCheck ||
                item.origin != para ||
                item.at != at ||
                item.status != "选为课题" ||
                item.issue().isNotEmpty() ||
                m.ideas.drop(edition).any { it.origin == item.origin } ||
                item.links.any { p.sourceProblem(s, it).isNotEmpty() }
        )
            return null
        val selected = item.selectedPrompt(ideaFields) ?: return null
        val body = selected.replace(Regex("[\\r\\n\\t\\u0085\\u2028\\u2029]+"), " ").trim()
        return if (body.length in 1..12000) DiscussionOffer(this, body) else null
    }
    val v = m.versions.getOrNull(edition - 1) ?: return null
    if (v.at != at) return null
    val part = v.draft.paragraphs.find { it.id == para } ?: return null
    if (latest && (edition != m.versions.size || m.draft.paragraphs.find { it.id == para } != part))
        return null
    if (!p.paperReview(s, v.draft.copy(paragraphs = listOf(part))).allow) return null
    val body = part.text.replace(Regex("[\\r\\n\\t\\u0085\\u2028\\u2029]+"), " ").trim()
    return if (body.isEmpty()) null else DiscussionOffer(this, body)
}
