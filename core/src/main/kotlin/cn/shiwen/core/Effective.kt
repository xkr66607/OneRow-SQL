package cn.shiwen.core

import java.time.LocalDate
import kotlinx.serialization.Serializable

private val ruleId = Regex("[a-f0-9-]{36}")
private val ruleRevision = Regex("[0-9]{1,17}(?:\\.[0-9]{1,17}){0,4}")
private const val lastRuleInstant = 8640000000000000L

// Only local pointers and dates go into Term. Consent checks run before displaying any content.
@Serializable
data class RuleEdition(
    val source: String,
    val kind: String,
    val version: String,
    val line: Int,
    val published: String,
    val since: String,
) {
    init {
        require(
            ruleId.matches(source) &&
                kind in listOf("card", "notice") &&
                ruleRevision.matches(version) &&
                line in 0..120000 &&
                Agenda.validDay(published) &&
                Agenda.validDay(since),
        )
    }

    val key
        get() = "$kind/$source/$version"
}

@Serializable
data class RuleChoice(
    val task: String,
    val revision: Long,
    val day: String,
    val at: Long,
    val action: String,
    val until: Long,
) {
    init {
        require(
            ruleId.matches(task) &&
                Agenda.validDay(day) &&
                action in listOf("old", "new", "later") &&
                listOf(revision, at, until).all { it in 0L..lastRuleInstant },
        )
    }
}

fun ruleDateError(
    oldPosted: String,
    oldStarts: String,
    newPosted: String,
    newStarts: String,
    through: String,
): String =
    when {
        !(listOf(oldPosted, oldStarts, newPosted, newStarts) +
                listOf(through).filter { it.isNotEmpty() })
            .all { Agenda.validDay(it) } -> "请按 YYYY-MM-DD 填写发布日期和生效日。"
        oldPosted > oldStarts || newPosted > newStarts -> "生效日不能早于本版发布日期。"
        oldPosted > newPosted || oldStarts >= newStarts -> "请按先后顺序核对两个版本的日期。"
        through.isNotEmpty() && through < newStarts -> "适用截止日不能早于新版生效日。"
        else -> ""
    }

@Serializable
data class EffectiveRule(
    val before: RuleEdition,
    val after: RuleEdition,
    val through: String,
    val anchor: String,
    val whole: Boolean,
    val targets: List<String>,
    val scopeTag: Long = 0,
    val id: String = uid(),
    val enabled: Boolean = true,
    val paused: Boolean = false,
    val verified: Long = now(),
    val updated: Long = verified,
    val decisions: List<RuleChoice> = emptyList(),
) {
    init {
        require(
            ruleId.matches(id) &&
                ruleId.matches(anchor) &&
                scopeTag in 0..4294967296L &&
                ruleDateError(before.published, before.since, after.published, after.since, through)
                    .isEmpty(),
        )
        require(
            targets.size <= 2400 &&
                targets.all { ruleId.matches(it) } &&
                targets.distinct().size == targets.size &&
                (whole || targets.isNotEmpty()) &&
                decisions.size <= 2400 &&
                decisions.distinctBy { it.task }.size == decisions.size,
        )
        require(verified in 0L..lastRuleInstant && updated in 0L..lastRuleInstant)
    }

    fun editionOn(day: String): String? =
        when {
            !Agenda.validDay(day) ||
                day < before.since ||
                (through.isNotEmpty() && day > through) -> null
            day < after.since -> "old"
            else -> "new"
        }
}

data class RuleSource(
    val source: String,
    val kind: String,
    val version: String,
    val title: String,
    val text: String,
    val at: Long,
) {
    val key
        get() = "$kind/$source/$version"

    fun edition(line: Int, published: String, since: String) =
        RuleEdition(source, kind, version, line, published, since)
}

// Local change hints only, never an access or identity check.
private fun changeTag(vararg parts: String) =
    (parts.joinToString("\n").hashCode().toLong() and 0xffffffffL) + 1

fun Todo.scopeTag() = changeTag(id, course.trim(), kind)

fun Shelf.ruleSources(): List<RuleSource> {
    val allowed = usableSources { it.sourceOpen() && !it.waitingForCheck }
    val out = mutableListOf<RuleSource>()
    for (e in items) {
        if (e.id !in allowed || !ruleId.matches(e.id)) continue
        val text = e.source.ifBlank { e.question }
        if (text.isBlank()) continue
        val version =
            listOf(
                    e.created,
                    e.version,
                    e.edits.size,
                    e.privacyEpoch,
                    changeTag(e.id, e.question, e.source),
                )
                .joinToString(".")
        out += RuleSource(e.id, "card", version, "资料 · " + e.question, text, e.created)
    }
    for (t in term.tasks) {
        if (!ruleId.matches(t.id)) continue
        for (n in t.basis) {
            if (n.type != "文字" || n.from != "" || n.version != "" || n.body.isBlank()) continue
            out +=
                RuleSource(
                    t.id,
                    "notice",
                    n.at.toString() + "." + changeTag(t.id, n.body),
                    "通知 · " + t.title,
                    n.body,
                    n.at,
                )
        }
    }
    val count = out.groupingBy { it.key }.eachCount()
    return out.filter { count[it.key] == 1 }
}

private val ruleBreaks = Regex("[\\r\\n]+|(?<=[。！？；])")

fun RuleSource.linesOf(): List<String> = buildList {
    for (part in text.split(ruleBreaks)) {
        val line = part.trim()
        var start = 0
        while (start < line.length) {
            val end =
                if (line.length - start <= 320) line.length
                else
                    line.offsetByCodePoints(
                        start,
                        minOf(320, line.codePointCount(start, minOf(start + 640, line.length))),
                    )
            val value = line.substring(start, end).trim()
            if (value.isNotEmpty()) add(value)
            start = end
        }
    }
}

data class RulePiece(val source: RuleSource, val text: String)

fun RuleEdition.resolveRule(sources: List<RuleSource>): RulePiece? {
    val doc = sources.singleOrNull { it.key == key } ?: return null
    val sentence = doc.linesOf().getOrNull(line) ?: return null
    return RulePiece(doc, sentence)
}

data class RuleDifference(
    val prefix: String,
    val suffix: String,
    val old: String,
    val fresh: String,
)

fun changedPhrases(a: String, b: String): RuleDifference {
    var start = 0
    var end = 0
    val limit = minOf(a.length, b.length)
    while (start < limit && a[start] == b[start]) start++
    if (start > 0 && Character.isHighSurrogate(a[start - 1])) start--
    while (end < limit - start && a[a.length - end - 1] == b[b.length - end - 1]) end++
    if (end > 0 && Character.isLowSurrogate(a[a.length - end])) end--
    return RuleDifference(
        a.take(start),
        a.takeLast(end),
        a.substring(start, a.length - end),
        b.substring(start, b.length - end),
    )
}

fun Todo.sameRuleScope(t: Todo) = course.trim() == t.course.trim() && kind == t.kind

data class RuleJob(
    val task: Todo,
    val edition: String,
    val live: RuleChoice?,
    val candidate: Boolean,
    val notify: Boolean,
)

data class RuleState(
    val rule: EffectiveRule,
    val anchor: Todo?,
    val before: RulePiece?,
    val after: RulePiece?,
    val error: String,
    val inactive: String,
    val jobs: List<RuleJob>,
) {
    val pending
        get() = jobs.filter { it.notify }

    val affected
        get() = jobs.filter { it.candidate }

    fun applyChoice(t: Todo, action: String, time: Long = now()): EffectiveRule {
        require(affected.any { it.task == t } && t.due() > time) { "任务或来源已变化，请重看范围。" }
        val rest = rule.decisions.filterNot { it.task == t.id }
        val latest =
            if (action == "undo") rest
            else {
                val until = if (action == "later") minOf(time + 86400000L, t.due() - 60000L) else 0L
                require(action != "later" || until > time) { "任务临近截止，不能再推迟提醒。" }
                rest + RuleChoice(t.id, t.updated, t.date, time, action, until)
            }
        return rule.copy(decisions = latest, updated = time)
    }
}

fun EffectiveRule.ruleState(
    term: Term,
    sources: List<RuleSource>,
    today: String = LocalDate.now().toString(),
    time: Long = now(),
): RuleState {
    val scope = term.tasks.find { it.id == anchor && it.scopeTag() == scopeTag }
    val a = before.resolveRule(sources)
    val b = after.resolveRule(sources)
    val problem =
        when {
            a == null || b == null -> "来源已更正、删除或受限"
            scope == null -> "基准任务已移除或范围已变，请重新选择"
            a.text == b.text -> "两条原句相同，请核对版本"
            else -> ""
        }
    val inactive =
        when {
            problem.isNotEmpty() -> problem
            !enabled -> "已退订"
            paused -> "来源暂停"
            today < after.published -> "新版尚未发布"
            else -> ""
        }
    val selection = targets.toSet()
    val byTask = decisions.associateBy { it.task }
    val jobs =
        term.tasks
            .mapNotNull { t ->
                if (scope == null || !scope.sameRuleScope(t) || (!whole && t.id !in selection))
                    return@mapNotNull null
                val edition = editionOn(t.date) ?: return@mapNotNull null
                val live =
                    byTask[t.id]?.takeIf {
                        it.day == t.date &&
                            it.revision == t.updated &&
                            (it.action != "later" || it.until > time)
                    }
                val candidate =
                    inactive == "" &&
                        edition == "new" &&
                        !t.closed &&
                        t.done == 0L &&
                        t.due() > time
                RuleJob(
                    t,
                    edition,
                    live,
                    candidate,
                    candidate &&
                        live == null &&
                        term.alarms &&
                        term.hush != today &&
                        t.alert &&
                        time >= t.quiet,
                )
            }
            .sortedBy { it.task.due() }
    return RuleState(this, scope, a, b, problem, inactive, jobs)
}

fun EffectiveRule.editError(
    term: Term,
    sources: List<RuleSource>,
    today: String = LocalDate.now().toString(),
): String {
    if (after.published > today) return "尚未发布的要求不能登记为已核验。"
    val state = ruleState(term, sources, today)
    if (state.error.isNotBlank()) return state.error
    if (
        !whole &&
            targets.any { id ->
                term.tasks.none { it.id == id && state.anchor?.sameRuleScope(it) == true }
            }
    )
        return "请勾选同课程、同类型的相关任务。"
    val selected = targets.toSet()
    val repeated =
        term.effective.any { other ->
            other.id != id &&
                other.before.key == before.key &&
                other.before.line == before.line &&
                other.after.key == after.key &&
                other.after.line == after.line &&
                (other.whole || whole || other.targets.any { it in selected }) &&
                term.tasks.any {
                    it.id == other.anchor &&
                        it.scopeTag() == other.scopeTag &&
                        state.anchor?.sameRuleScope(it) == true
                }
        }
    if (repeated) return "该范围已登记同一对版本，请打开已有记录更正或重新订阅。"
    return ""
}

fun Term.recordRule(prior: EffectiveRule?, next: EffectiveRule?): Term {
    val id = requireNotNull(prior?.id ?: next?.id)
    require(effective.find { it.id == id } == prior && (next == null || next.id == id)) {
        "规则记录已变，请重新核对。"
    }
    return copy(effective = listOfNotNull(next) + effective.filterNot { it.id == id })
}
