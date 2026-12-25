package cn.shiwen.core

import kotlinx.serialization.Serializable

@Serializable
data class StudyAction(
    val id: String, val name: String, val minutes: Int, val short: String,
    val hint: String, val first: String, val second: String,
)
@Serializable
data class StudyRule(val `when`: List<String>, val action: String, val why: String)

data class StudyAdvice(val action: StudyAction, val minutes: Int, val label: String, val reason: String)

@Serializable
data class StudyPolicy(val actions: List<StudyAction>, val rules: List<StudyRule>) {
    init {
        require(actions.map { it.id }.distinct().size == actions.size)
        require(rules.last().`when`.isEmpty() && rules.all { rule -> actions.any { it.id == rule.action } })
    }

    fun plan(e: Entry, p: StudyPage, linked: Boolean, today: String): StudyAdvice? {
        if (!p.matches(e) || (p.chosen.isEmpty() && (p.paused || p.skip == today))) return null
        val rounds = p.rounds.filter { it.goal == p.goal && p.matches(it) }
        val last = rounds.firstOrNull()
        val recent = e.attempts.lastOrNull()?.takeIf {
            it.version == e.version && it.amended == null && it.objection.isBlank() &&
                e.revisions.none { r -> it.id in r.affected } && (last == null || it.at > last.at)
        }
        val signals = mutableSetOf(p.goal)
        if (linked) signals += "linked"
        if (recent == null && last?.gap == true) signals += "gap"
        if (recent?.let { it.submitted.help != Aid.NONE } ?: (last?.help == true)) signals += "helped"
        if (recent?.latest?.result == Result.BAD) signals += "error"
        if (recent == null && last != null) {
            when (last.method) {
                "explain", "rebuild" -> signals += "explained"
                "inquire" -> signals += "hypothesis"
                "compare" -> if (last.second.isNotBlank()) signals += "practised"
            }
        }
        if (rounds.size >= 2 && last?.method != "reflect") signals += "repeated"
        if (p.budget == 3) signals += "brief"
        if (p.budget == 25) signals += "long"
        if (e.source.isNotBlank()) signals += "read"
        val rule = rules.first { signals.containsAll(it.`when`) }
        val action = actions.first { it.id == p.chosen.ifBlank { rule.action } }
        val draft = p.draft(action.id)
        val brief = p.budget < action.minutes
        val why = when {
            draft != null && (draft.first.isNotEmpty() || draft.second.isNotEmpty()) -> "上次写到一半，已保留这一步。"
            p.chosen.isNotEmpty() -> "按你选择的学法继续。"
            else -> rule.why
        }
        return StudyAdvice(action, minOf(p.budget, action.minutes),
            if (brief) action.short else action.name,
            why + if (brief) " 先用 ${p.budget} 分钟完成第一小步。" else "")
    }
}

val studyTracks = linkedMapOf("study" to "学知识", "skill" to "练技能", "research" to "做研究")
val studyRelations = linkedMapOf("prior" to "先修", "example" to "应用", "contrast" to "对照", "citation" to "引用")

@Serializable
data class StudyPiece(
    val method: String, val goal: String, val segment: Int, val version: Int, val revision: Long,
    val first: String = "", val second: String = "", val help: Boolean = false,
    val at: Long = now(), val gap: Boolean = false,
) {
    init { require(first.length <= 2000 && second.length <= 2000 && goal in studyTracks) }
}

@Serializable
data class StudyPage(
    val id: String, val version: Int, val revision: Long, val at: Long,
    val segment: Int = 0, val goal: String = "study", val budget: Int = 10,
    val chosen: String = "", val paused: Boolean = false, val skip: String = "",
    val drafts: List<StudyPiece> = emptyList(), val rounds: List<StudyPiece> = emptyList(),
) {
    init {
        require(goal in studyTracks && budget in listOf(3,10,25) && segment in 0..50000)
        require(drafts.size <= 100 && rounds.size <= 300)
    }
    fun matches(e: Entry) = e.id == id && e.version == version && e.privacyEpoch == revision
    fun matches(x: StudyPiece) = x.version == version && x.revision == revision && x.segment == segment
    fun draft(method: String) = drafts.find { it.method == method && it.goal == goal && matches(it) }
    fun switchGoal(next: String): StudyPage {
        if (goal == next) return this
        val resume = drafts.find { it.goal == next && matches(it) && (it.first.isNotBlank() || it.second.isNotBlank()) }
        return copy(goal = next, chosen = if (paused || skip.isNotEmpty()) "" else resume?.method.orEmpty())
    }
    fun blank(method: String) = StudyPiece(method, goal, segment, version, revision)
    fun write(piece: StudyPiece, finish: Boolean? = null): StudyPage {
        require(goal == piece.goal && matches(piece))
        val keep = drafts.filterNot { it == draft(piece.method) }
        if (finish == null) return copy(chosen = piece.method, drafts = listOf(piece) + keep)
        require(piece.first.isNotBlank())
        return copy(chosen = "", drafts = keep, rounds = listOf(piece.copy(gap = finish)) + rounds)
    }
    fun evidence(e: Entry): String {
        if (!matches(e)) return "材料已更新，待核对"
        val a = e.attempts.lastOrNull()
        if (a != null && (a.objection.isNotEmpty() || a.amended != null ||
                e.revisions.any { a.id in it.affected } || a.version != e.version)) return "旧答需复核"
        val note = rounds.find { matches(it) }
        return when {
            note != null && (a == null || note.at > a.at) ->
                if (note.gap) "自己标记了疑问" else if (note.help) "有帮助的练习记录" else "自述记录，待验证"
            a == null -> if (e.source.isNotEmpty() || e.anchor != Anchor()) "已接触 · 有原件" else "暂无表现记录"
            a.submitted.help != Aid.NONE -> "作答时用过帮助"
            a.latest.result == Result.BAD -> "上次结果有误"
            a.variant != 0 && a.latest.result == Result.OK && a.submitted.reasoning.isNotBlank() -> "有换题作答和依据"
            else -> "有作答，待验证"
        }
    }
}

fun Entry.studyPage() = StudyPage(id, version, privacyEpoch, touched)

@Serializable
data class StudyEdge(val from: String, val to: String, val kind: String, val at: Long = now()) {
    init { require(from != to && kind in studyRelations) }
    fun other(id: String) = if (id == from) to else if (id == to) from else null
}

@Serializable
data class LearningDesk(val pages: List<StudyPage> = emptyList(), val edges: List<StudyEdge> = emptyList()) {
    init {
        require(pages.size <= 10000 && edges.size <= 20000 && pages.distinctBy { it.id }.size == pages.size)
    }
    fun page(e: Entry) = pages.find { it.id == e.id } ?: e.studyPage()
    fun prune(items: List<Entry>): LearningDesk {
        if (pages.isEmpty()) return this
        val byId = items.associateBy { it.id }
        val keep = pages.filter { it.id in byId }
        val valid = keep.filter { it.matches(byId.getValue(it.id)) }.mapTo(mutableSetOf()) { it.id }
        return LearningDesk(keep, edges.filter { it.from in valid && it.to in valid })
    }
}

class StudyTasks(val shelf: Shelf) {
    private val allowed = shelf.usableSources()
    val entries = shelf.items.filter { it.id in allowed && !it.sample && !it.waitingForCheck && it.draft?.help != Aid.NONE }
    private val byId = entries.associateBy { it.id }
    val desk = shelf.desk
    fun entry(id: String) = byId[id]
    fun current(): Entry? = desk.pages.firstNotNullOfOrNull { entry(it.id) } ?: entries.maxByOrNull { it.touched }
    fun neighbors(id: String): List<Pair<StudyEdge,Entry>> {
        if (id !in byId) return emptyList()
        return desk.edges.mapNotNull { edge -> edge.other(id)?.let { byId[it] }?.let { edge to it } }
    }
    fun returnAfterPrior(id: String): Entry? {
        val parents = neighbors(id).filter { (edge, _) -> edge.to == id && edge.kind == "prior" }
            .associate { (_, e) -> e.id to e }
        for (p in desk.pages) {
            val e = parents[p.id] ?: continue
            if (!p.matches(e)) continue
            val round = p.rounds.find { it.goal == p.goal && p.matches(it) }
            if (p.chosen == "prior" || round?.gap == true) return e
        }
        return null
    }
    fun edit(ref: Entry, rebind: Boolean = false, at: Long = now(), change: (StudyPage) -> StudyPage): LearningDesk {
        val e = checkNotNull(entry(ref.id))
        check(ref.studyPage().matches(e))
        val old = desk.page(e)
        val p = if (old.matches(e)) old else {
            check(rebind)
            e.studyPage().copy(budget = old.budget, goal = old.goal, paused = old.paused, drafts = old.drafts, rounds = old.rounds)
        }
        val result = change(p)
        require(result.matches(e))
        return desk.copy(pages = listOf(result.copy(at = at)) + desk.pages.filterNot { it.id == e.id })
    }

    fun connect(link: StudyEdge, remove: Boolean = false): LearningDesk {
        val edges = desk.edges.filterNot { it.from == link.from && it.to == link.to && it.kind == link.kind }
        if (remove) return desk.copy(edges = edges)
        val from = checkNotNull(entry(link.from))
        val to = checkNotNull(entry(link.to))
        check(desk.page(from).matches(from) && desk.page(to).matches(to))
        if (link.kind == "prior") {
            val next = edges.filter { it.kind == "prior" }.groupBy { it.from }
            val visited = mutableSetOf<String>()
            val queue = ArrayDeque<String>()
            queue.add(link.to)
            while (queue.isNotEmpty()) {
                val id = queue.removeFirst()
                require(id != link.from) { "循环先修" }
                if (visited.add(id)) next[id]?.forEach { queue.add(it.to) }
            }
        }
        val pages = listOf(desk.page(from).copy(at = link.at), desk.page(to).copy(at = link.at)) +
            desk.pages.filterNot { it.id == link.from || it.id == link.to }
        return LearningDesk(pages, listOf(link) + edges)
    }
}
