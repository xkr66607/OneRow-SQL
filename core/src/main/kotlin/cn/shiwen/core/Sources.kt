package cn.shiwen.core

import kotlinx.serialization.Serializable

enum class Nature(val label: String) {
    FIRST("直接记录"),
    RELAY("转述"),
    COMMENT("观点"),
    UNKNOWN("未核实"),
}

enum class Relation(val label: String) {
    SUPPORT("支持"),
    DISPUTE("质疑"),
    BOUNDARY("限制"),
}

@Serializable
data class Reference(
    val ownerId: String,
    val version: Int,
    val segment: String,
    val quote: String,
    val origin: String = "",
    val nature: Nature = Nature.UNKNOWN,
    val relation: Relation = Relation.SUPPORT,
)

@Serializable
data class SourceEdit(
    val owner: String,
    val version: Int,
    val segment: String,
    val old: String,
    val replacement: String,
    val reason: String,
    val on: Long = now(),
    val affected: Int = 0,
)

data class Impact(val source: Entry, val changes: List<Entry>, val unaffected: Int) {
    val all
        get() = changes + source

    val fixed
        get() = changes.count { !it.reviewSource }

    val waiting
        get() = changes.size - fixed
}

object Evidence {
    fun eligible(e: Entry) =
        e.accessible &&
            !e.hidden &&
            !e.sample &&
            e.links.isEmpty() &&
            e.source.isNotBlank() &&
            !e.reviewSource

    fun cite(e: Entry, line: Passage): Reference {
        require(e.accessible && e.links.isEmpty() && line in Tutor.lines(e))
        return Reference(e.id, e.version, line.id, line.text)
    }

    fun describe(refs: List<Reference>): List<String> {
        val traceable = refs.filter {
            (it.nature == Nature.FIRST || it.nature == Nature.RELAY) && it.origin.isNotBlank()
        }
        val groups =
            traceable
                .groupBy { it.origin.lowercase().filter(Char::isLetterOrDigit) }
                .filterKeys { it.isNotBlank() }
        return buildList {
            add("你标记了 ${refs.size} 处引用，可按出处归为 ${groups.size} 组线索。分组不能证明它们彼此独立。")
            groups.values
                .filter { it.size > 1 }
                .forEach { add("“${it.first().origin}”被引用 ${it.size} 次。请检查是否只是同源转述。") }
            if (refs.any { it.nature == Nature.COMMENT }) add("观点可以帮助了解立场，不单独计入事实线索。")
            if (refs.any { it.nature == Nature.UNKNOWN || it.origin.isBlank() })
                add("仍有来源待核实，未纳入分组。")
            if (refs.any { it.relation == Relation.DISPUTE }) add("存在与主张相反的证据，请在结论中说明分歧。")
        }
    }

    fun material(refs: List<Reference>): String =
        refs
            .mapIndexed { i, r ->
                "〔${i+1} · ${r.nature.label} · ${r.relation.label}〕${r.quote}"
            }
            .joinToString("\n")

    fun compare(
        s: Shelf,
        refs: List<Reference>,
        question: String,
        conclusion: String,
        limit: String,
    ): Entry {
        require(question.isNotBlank() && conclusion.isNotBlank() && limit.isNotBlank())
        require(refs.map { it.ownerId }.distinct().size >= 2 && refs.size <= 12)
        require(refs.distinctBy { it.ownerId to it.segment }.size == refs.size)
        val owners = refs.map { r ->
            val parent = requireNotNull(s.entry(r.ownerId))
            require(
                eligible(parent) &&
                    parent.version == r.version &&
                    Passage(r.segment, r.quote) in Tutor.lines(parent),
            )
            parent
        }
        return Entry(
            course = "对读笔记",
            question = question,
            source = material(refs),
            answer = conclusion + "\n证据边界：" + limit,
            links = refs,
            compare = true,
            protected = owners.any { it.protected },
        )
    }
}

/**
 * A correction is deliberately scoped to one uniquely selected phrase in one numbered segment.
 * Plain text alone is never the identity of a citation. Reports need author review.
 */
object SourceChanges {
    fun preview(
        s: Shelf,
        id: String,
        v: Int,
        segment: String,
        before: String,
        after: String,
        why: String,
        at: Long = now(),
    ): Impact {
        val parent = requireNotNull(s.entry(id))
        require(Evidence.eligible(parent) && parent.version == v)
        require(before.isNotBlank() && after.isNotBlank() && before != after && why.isNotBlank())
        require(why.length <= 500 && before.length <= 300 && after.length <= 300)
        val parts = Tutor.lines(parent)
        val line = parts.first { it.id == segment }.text
        require(line.indexOf(before) >= 0 && line.indexOf(before) == line.lastIndexOf(before))
        var position = 0
        for (part in parts) {
            val i = parent.source.indexOf(part.text, position)
            require(i >= 0)
            if (part.id == segment) {
                position = i + part.text.indexOf(before)
                break
            }
            position = i + part.text.length
        }
        val updated = parent.source.replaceRange(position, position + before.length, after)
        val nextLines = Tutor.lines(parent.copy(source = updated))
        require(
            parts.size == nextLines.size &&
                parts.zip(nextLines).all { (a, b) ->
                    a.id == b.id &&
                        b.text == if (a.id == segment) line.replaceFirst(before, after) else a.text
                },
        ) {
            "本次只支持单句内的更正，请不要改变分句位置"
        }
        val edit = SourceEdit(parent.id, v, segment, before, after, why, at)
        val children = s.items.filter { e -> e.links.any { it.ownerId == id } }
        val changed = children.mapNotNull { child ->
            val link =
                child.links.firstOrNull {
                    it.ownerId == id && it.segment == segment && it.quote == line
                } ?: return@mapNotNull null
            val links =
                child.links.map {
                    if (it == link)
                        it.copy(quote = line.replaceFirst(before, after), version = v + 1)
                    else it
                }
            val precise =
                child.kind == Kind.CLOZE &&
                    child.answer == before &&
                    child.links.size == 1 &&
                    child.source == line &&
                    !child.reviewSource
            val candidate =
                if (precise) Corrections.apply(child, child.version, after, why, at = at)
                else child.copy(version = child.version + 1)
            candidate.copy(
                privateRecall = null,
                source = if (child.compare) Evidence.material(links) else links.first().quote,
                links = links,
                edits = child.edits + edit,
                touched = at,
                reviewSource = !precise,
            )
        }
        val ownerCandidate =
            if (
                parent.kind == Kind.CLOZE &&
                    parent.answer == before &&
                    parent.source.indexOf(before) == parent.source.lastIndexOf(before)
            )
                Corrections.apply(parent, v, after, why, at = at)
            else
                parent.copy(
                    version = v + 1,
                    reviewSource = parent.attempts.isNotEmpty() || parent.answer.isNotEmpty(),
                )
        val owner =
            ownerCandidate.copy(
                privateRecall = null,
                source = updated,
                edits = parent.edits + edit.copy(affected = changed.size),
                touched = at,
            )
        return Impact(owner, changed, children.size - changed.size)
    }
}
