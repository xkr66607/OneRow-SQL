package cn.shiwen.core

import java.text.Normalizer
import kotlinx.serialization.Serializable

@Serializable
data class RoomPack(
    val title: String,
    val cards: List<List<String>>,
    val scenario: String,
    val target: Int,
    val why: String,
)

@Serializable
data class ObjectCue(val name: String = "", val thing: String = "", val meaning: String = "")

enum class ActivityKind(val label: String) {
    MEMORY("帮我记住"),
    SKILL("对比两次尝试"),
    INQUIRY("对照原句"),
}

enum class Phase(val label: String) {
    SETUP("放入概念"),
    CLUE("藏起名称"),
    BLIND("只看位置"),
    APPLY("换个情境"),
}

@Serializable
data class Pinpoint(val id: String, val version: Int, val segment: Int, val generation: Long) {
    fun lookup(s: Shelf): Entry? =
        s.entry(id)?.takeIf {
            it.accessible &&
                !it.hidden &&
                !it.protected &&
                !it.sample &&
                !it.reviewSource &&
                it.version == version &&
                it.privacyEpoch == generation &&
                (it.ownerIds().isEmpty() || id in s.usableSources())
        }

    companion object {
        fun from(e: Entry, index: Int = 0): Pinpoint {
            require(e.accessible && !e.hidden && !e.protected && !e.sample && !e.reviewSource)
            return Pinpoint(e.id, e.version, index, e.privacyEpoch)
        }
    }
}

@Serializable
data class RoundNote(
    val id: String = uid(),
    val at: Long = 0,
    val condition: String = "",
    val body: String = "",
    val review: String = "",
    val uncertain: Boolean = false,
    val help: Boolean = false,
    val ref: Pinpoint? = null,
    val family: String = "",
    val method: String = "",
    val limit: String = "",
    val extent: String = "原句",
    val stance: String = "待判断",
    val edition: String = "",
    val citation: Citation? = null,
    val noise:List<Clip> = emptyList(),
){
init { require(noise.size<=12 && noise.all{it.length>0 && it.end<=86400000}) }
fun hasNoise(clip:Clip)=uncertain || noise.any{it.end>clip.start && it.start<clip.end}
fun flagNoise(clip:Clip,remove:Boolean=false)=copy(noise=if(remove) noise.filterNot{it==clip} else (noise+clip).distinct())
}

@Serializable
data class Finding(val action: String, val outcome: String, val state: String, val at: Long = now())

@Serializable
data class RecallTrial(
    val phase: Phase,
    val point: Int,
    val choice: Int,
    val version: Int,
    val right: Boolean,
    val reason: String,
    val card: Boolean,
    val at: Long = now(),
)

data class Contrast(val message: String, val rows: List<Triple<Int, String, String>>)

@Serializable
data class Project(
    val kind: ActivityKind,
    val id: String = uid(),
    val goal: String = "",
    val created: Long = now(),
    val updated: Long = created,
    val origin: Pinpoint? = null,
    val topic: String = "",
    val parent: String = "",
    val pair: List<String> = emptyList(),
    val needsCheck: Boolean = false,
    val archived: Boolean = false,
    val rounds: List<RoundNote> = emptyList(),
    val draft: RoundNote = RoundNote(),
    val insight: String = "",
    val alternative: String = "",
    val next: String = "",
    val question: String = "",
    val test: String = "",
    val status: String = "尚未验证",
    val checks: List<Finding> = emptyList(),
    val cards: List<ObjectCue> = List(3) { ObjectCue() },
    val scenario: String = "",
    val answer: Int = 0,
    val why: String = "",
    val phase: Phase = Phase.SETUP,
    val point: Int = 0,
    val asCards: Boolean = false,
    val version: Int = 1,
    val log: List<RecallTrial> = emptyList(),
    val locked: Boolean = false,
    val reason: String = "",
    val manuscript: Manuscript? = null,
    val focusId: String = "",
    val documents: List<Pinpoint> = emptyList(),
    val highlights: List<Pinpoint> = emptyList(),
    val upstream: String = "",
    val interview: Boolean = false,
    val preview: List<Pinpoint> = emptyList(),
    val comparisons: List<ComparisonNote> = emptyList(),
    val retrieval: KeywordReview? = null,
    val preference: String = "",
    val rehearsal: PracticeWindow? = null,
) {
    val activeEvidence
        get() = rounds.find { it.id == focusId } ?: rounds.lastOrNull()

    fun tag(pin: Pinpoint): Project {
        require(
            documents.any {
                it.id == pin.id && it.version == pin.version && it.generation == pin.generation
            },
        )
        val next =
            if (pin in highlights) highlights - pin
            else (highlights.filterNot { it.id == pin.id } + pin).takeLast(2)
        return copy(highlights = next)
    }

    fun cite(): Project {
        require(upstream.isNotBlank() && highlights.isNotEmpty())
        require(
            highlights.none { q -> rounds.any { it.ref == q } } &&
                rounds.size + highlights.size <= 150,
        )
        val items = highlights.map {
            RoundNote(
                at = now(),
                ref = it,
                family = upstream.trim(),
                extent = if (highlights.size == 2) "转述" else if (interview) "单独采访" else "原句",
            )
        }
        return copy(
            rounds = rounds + items,
            highlights = emptyList(),
            focusId = items.last().id,
            preview = highlights,
            upstream = "",
            interview = false,
        )
    }

    val ready
        get() =
            cards.size == 3 &&
                cards.all {
                    it.name.isNotBlank() && it.thing.isNotBlank() && it.meaning.isNotBlank()
                } &&
                cards.map { it.name.trim() }.distinct().size == 3

    val current
        get() = log.filter { it.version == version }

    val misses
        get() =
            cards.indices.filter { i ->
                current.firstOrNull { it.point == i && it.phase != Phase.APPLY }?.right == false
            }

    fun includes(id: String) =
        documents.any { it.id == id } ||
            preview.any { it.id == id } ||
            origin?.id == id ||
            draft.ref?.id == id ||
            rounds.any { it.ref?.id == id }

    fun turn(to: Phase, position: Int = 0) =
        copy(phase = to, point = position, locked = false, reason = "")

    fun revised() = copy(version = if (current.isNotEmpty()) version + 1 else version)

    fun relatedRows(parentProject: Project): List<RoundNote?> {
        if (parentProject.kind != ActivityKind.SKILL || parent != parentProject.id)
            return emptyList()
        return pair.map { id -> parentProject.rounds.firstOrNull { it.id == id } }
    }

    fun changeCue(index: Int, fn: (ObjectCue) -> ObjectCue): Project {
        val previous = cards[index]
        val next = fn(previous)
        val changed = previous.name != next.name || previous.meaning != next.meaning
        return revised()
            .copy(
                cards = cards.mapIndexed { i, c -> if (i == index) next else c },
                needsCheck = needsCheck || (changed && scenario.isNotBlank()),
            )
    }

    fun order(): List<Int> {
        val choices =
            listOf(
                listOf(0, 1, 2),
                listOf(2, 1, 0),
                listOf(1, 2, 0),
                listOf(0, 2, 1),
                listOf(2, 0, 1),
                listOf(1, 0, 2),
            )
        val salt = id.take(6).toIntOrNull(16) ?: 0
        return choices[
            (salt + log.size + (if (locked) 0 else 1) + point * 2 + version) % choices.size]
    }

    fun choose(index: Int): Project {
        val transfer = phase == Phase.APPLY
        if (
            !ready ||
                locked ||
                phase == Phase.SETUP ||
                index !in cards.indices ||
                (transfer && (needsCheck || scenario.isBlank() || reason.isBlank()))
        )
            return this
        val event =
            RecallTrial(
                phase,
                point,
                index,
                version,
                index == (if (transfer) answer else point),
                reason,
                asCards,
            )
        return copy(locked = true, log = listOf(event) + log)
    }

    val canAdd
        get() =
            (kind == ActivityKind.INQUIRY || goal.isNotBlank()) &&
                (draft.body.isNotBlank() || draft.ref != null) &&
                (kind != ActivityKind.SKILL ||
                    (draft.condition.isNotBlank() && draft.review.isNotBlank()))

    fun record(): Project {
        require(canAdd)
        val updating = rounds.any { it.id == draft.id }
        val next =
            if (updating)
                rounds.map {
                    if (it.id == draft.id)
                        draft.copy(
                            edition = uid(),
                            citation = if (it.ref == draft.ref) draft.citation else null,
                        )
                    else it
                }
            else rounds + draft.copy(at = now())
        return copy(
            rounds = next,
            preview = emptyList(),
            focusId = if (kind == ActivityKind.INQUIRY) draft.id else focusId,
            draft = RoundNote(condition = if (kind == ActivityKind.SKILL) draft.condition else ""),
        )
    }

    fun verify(): Project {
        if (question.isBlank() || test.isBlank()) return this
        return copy(
            checks = checks + Finding(question, test, status),
            question = "",
            test = "",
            status = "尚未验证",
        )
    }

    fun outline(): String = buildString {
        appendLine("拾问研究提纲　" + goal)
        appendLine("我的解释　" + insight)
        appendLine("其他可能　" + alternative)
        appendLine("依据索引（不含原件、原句或私人批注）")
        rounds.forEachIndexed { i, r ->
            appendLine("材料 " + (i + 1) + " · " + r.extent + " · " + r.stance)
        }
        appendLine("验证过程")
        checks.forEachIndexed { i, c ->
            appendLine(
                (i + 1).toString() + ". " + c.action + "  " + c.outcome + "（" + c.state + "）",
            )
        }
        appendLine("尚未解决　" + next)
        appendLine("分享前请核实原文、署名、版本和授权。")
    }

    companion object {
        val places = listOf("门口", "书桌", "窗边")

        fun create(
            kind: ActivityKind,
            packs: Map<String, RoomPack>,
            origin: Pinpoint? = null,
            topic: String = "",
        ): Project {
            val p =
                Project(
                    kind = kind,
                    topic = topic,
                    origin = origin,
                    draft = RoundNote(ref = if (kind == ActivityKind.MEMORY) null else origin),
                )
            val d = packs[topic.ifEmpty { "net" }] ?: return p
            if (kind != ActivityKind.MEMORY || origin != null) return p
            return p.copy(
                goal = d.title,
                cards = d.cards.map { ObjectCue(it[0], it[1], it[2]) },
                scenario = d.scenario,
                answer = d.target,
                why = d.why,
            )
        }

        private fun norm(str: String) =
            Normalizer.normalize(str.trim(), Normalizer.Form.NFKC)
                .lowercase()
                .replace(Regex("\\s+"), " ")

        fun relation(a: RoundNote, b: RoundNote) =
            when {
                a.ref != null && b.ref?.id == a.ref.id -> "同一份材料，需逐句核对上游来源"
                a.family.isBlank() || b.family.isBlank() -> "上游来源未核实"
                norm(a.family) == norm(b.family) -> "同源转述，不能直接当作两份独立证据"
                else -> "标注的来源不同，独立性仍需核对"
            }

        fun compare(a: RoundNote, b: RoundNote): Contrast {
            val x = a.body.lines()
            val y = b.body.lines()
            val rows =
                (0 until maxOf(x.size, y.size))
                    .map { Triple(it + 1, x.getOrNull(it).orEmpty(), y.getOrNull(it).orEmpty()) }
                    .filter { it.second != it.third }
            val message =
                when {
                    a.uncertain || b.uncertain || a.noise.isNotEmpty() || b.noise.isNotEmpty() -> "有噪声或缺失，无法判断差异是否来自练习。"
                    a.condition.isBlank() || norm(a.condition) != norm(b.condition) ->
                        "两次条件不同，请回到相同条件再试。"
                    a.help != b.help -> "两次帮助程度不同，不能当作同条件改进。"
                    else -> "条件记录一致。以下为本人自评与逐行差异，未做专业评分。"
                }
            return Contrast(message, rows)
        }
    }
}

@Serializable
data class SendNote(
    val entry: String,
    val version: Int,
    val target: String,
    val segments: List<String>,
    val mode: String,
    val state: String = "已确认 · 送达未知",
    val id: String = uid(),
    val at: Long = now(),
)
