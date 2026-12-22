package cn.shiwen.core

import kotlinx.serialization.Serializable

@Serializable
data class Citation(
    val title: String = "",
    val author: String = "",
    val year: String = "",
    val page: String = "",
    val sample: String = "",
    val scope: String = "原文片段",
    val conditions: String = "",
) {
    fun issue() =
        when {
            sample.isNotEmpty() && !sample.matches(Regex("0|[1-9][0-9]{0,11}")) ->
                "样本数请填非负整数，未披露请留空。"
            year.isNotEmpty() && !year.matches(Regex("[0-9]{4}")) -> "年份请填四位数字，未知请留空。"
            else -> ""
        }
}

@Serializable data class SourceUse(val row: String, val edition: String, val side: String)

fun RoundNote.link(side: String) = SourceUse(id, edition.ifBlank { id }, side)

fun RoundNote.meta() =
    citation
        ?: Citation(
            scope =
                if (extent in listOf("全文", "仅摘要", "实测记录")) extent.replace("实测记录", "本人实测")
                else "原文片段",
        )

fun RoundNote.quote(s: Shelf): String? =
    if (ref == null) body.takeIf { meta().scope == "本人实测" && it.isNotBlank() }
    else ref.lookup(s)?.let { Tutor.lines(it).getOrNull(ref.segment)?.text }

fun RoundNote.problem(s: Shelf, link: SourceUse? = null): String =
    when {
        ref != null && quote(s) == null -> "原件受限、变更或已撤回"
        link != null && (link.row != id || link.edition != edition.ifBlank { id }) -> "依据已编辑，请重新核对"
        meta().scope == "仅题录" -> "仅有题录，不能作为原文"
        ref == null && quote(s) == null -> "未定位原文"
        else -> meta().issue()
    }

fun RoundNote.sourceInfo(s: Shelf, index: Int): String {
    require(problem(s).isBlank())
    val m = meta()
    return listOf(
            "[$index]",
            m.title.ifBlank { ref?.lookup(s)?.question.orEmpty().ifBlank { "题名待补" } },
            m.author.ifBlank { "作者待补" },
            m.year.ifBlank { "年份待补" },
            m.page.ifBlank { "页码或位置待补" },
            m.scope,
            if (ref == null) "个人实测记录" else "v" + ref.version + " 第 " + (ref.segment + 1) + " 句",
            if (family.isBlank()) "上游待查" else "上游 $family",
            "样本 " + m.sample.ifBlank { "未披露" },
        )
        .joinToString(" · ")
}

@Serializable
data class ClaimNote(
    val heading: String = "",
    val id: String = uid(),
    val text: String = "",
    val speak: String = "",
    val links: List<SourceUse> = emptyList(),
    val run: String = "",
    val reason: String = "",
    val ignored: List<String> = emptyList(),
) {
    val suggestions
        get() = rules.filter { it.first in text && it.first !in ignored }

    fun revise(from: String, approve: Boolean): ClaimNote {
        val suggestion = suggestions.find { it.first == from } ?: return this
        return if (approve) copy(text = text.replaceFirst(from, suggestion.second))
        else copy(ignored = ignored + from)
    }

    fun question(role: String): String {
        val name = heading.ifBlank { "本段" }
        return when (role) {
            "方法评委" -> "“$name”的样本从哪里来？排除哪一组后结论会改变？"
            "跨专业同学" -> "不用专业术语，怎样用一个反例说清“$name”的边界？"
            else -> "“$name”中哪条证据最薄弱？拿不到这份资料时，下一步怎么验证？"
        }
    }

    companion object {
        private val rules =
            listOf(
                "的的" to "的",
                "通过通过" to "通过",
                "证明了" to "提示了",
                "一定会" to "可能会",
                "所以所以" to "所以",
                "。。" to "。",
            )
    }
}

@Serializable
data class PaperDraft(
    val title: String,
    val author: String = "",
    val audience: String = "",
    val limit: String = "",
    val rubric: String = "",
    val paragraphs: List<ClaimNote> = listOf(ClaimNote("发现")),
) {
    val chars
        get() = paragraphs.sumOf {
            val text = it.text.filterNot(Char::isWhitespace)
            text.codePointCount(0, text.length)
        }

    fun change(id: String, op: (ClaimNote) -> ClaimNote) =
        copy(paragraphs = paragraphs.map { if (it.id == id) op(it) else it })

    fun diff(other: PaperDraft) = buildList {
        fun delta(key: String, x: String, y: String) {
            if (x != y) add(Triple(key, x, y))
        }
        delta("标题", title, other.title)
        delta("署名", author, other.author)
        delta("要求", rubric, other.rubric)
        delta("听众", audience, other.audience)
        delta("上限", limit, other.limit)
        for (id in (paragraphs + other.paragraphs).map { it.id }.distinct()) {
            val x = paragraphs.find { it.id == id }
            val y = other.paragraphs.find { it.id == id }
            val name = (y?.heading ?: x?.heading ?: "段落") + " · "
            delta(name + "标题", x?.heading.orEmpty(), y?.heading.orEmpty())
            delta(name + "正文", x?.text.orEmpty(), y?.text.orEmpty())
            delta(name + "讲稿", x?.speak.orEmpty(), y?.speak.orEmpty())
            delta(name + "条件差异", x?.reason.orEmpty(), y?.reason.orEmpty())
            fun ClaimNote?.signature() =
                this?.let { c ->
                        c.links.joinToString("、") {
                            it.side + " · " + it.row.take(6) + " / " + it.edition.take(5)
                        } + if (c.run.isNotBlank()) " 数据 " + c.run.take(6) else ""
                    }
                    .orEmpty()
            delta(name + "引用", x.signature(), y.signature())
            delta(
                name + "位置",
                (paragraphs.indexOfFirst { it.id == id } + 1).toString(),
                (other.paragraphs.indexOfFirst { it.id == id } + 1).toString(),
            )
        }
    }
}

@Serializable
data class IdeaRecord(
    val origin: String = uid(),
    val author: String = "",
    val angle: String = "",
    val common: String = "",
    val difference: String = "",
    val counter: String = "",
    val measure: String = "",
    val cost: String = "",
    val status: String = "待验证",
    val reason: String = "",
    val at: Long = now(),
    val links: List<SourceUse> = emptyList(),
) {
    fun issue() =
        when {
            author.isBlank() || angle.isBlank() || reason.isBlank() -> "补上作者、方向和这次判断的理由。"
            status == "选为课题" && (difference.isBlank() || measure.isBlank() || counter.isBlank()) ->
                "先写下差异假设、反例和最小可观察结果。"
            else -> ""
        }
}

@Serializable
data class AuthorVersion(val reason: String, val draft: PaperDraft, val at: Long = now())

@Serializable
data class Rehearsal(
    val role: String,
    val question: String,
    val reply: String,
    val retry: Boolean,
    val para: String,
    val at: Long = now(),
    val pending: Boolean = false,
    val consulted: Boolean? = null,
)

val DefenseRoles = listOf("方法评委", "跨专业同学", "组会导师")

private fun Rehearsal.matches(part: ClaimNote, asRole: String) =
    pending && para == part.id && role == asRole && question == part.question(asRole)

fun Manuscript.replyFor(part: ClaimNote, role: String) = practice.lastOrNull {
    it.matches(part, role)
}

fun Manuscript.resumeReply() = practice.lastOrNull { item ->
    item.pending &&
        item.role in DefenseRoles &&
        draft.paragraphs.any { item.matches(it, item.role) }
}

// Keep a separate unfinished answer for each exact prompt. Never silently
// attach it to a revised prompt, even if the paragraph still has the same ID.
fun Manuscript.recordReply(
    para: String,
    role: String,
    question: String,
    done: Boolean = false,
    edit: (Rehearsal) -> Rehearsal,
): Manuscript {
    val part = draft.paragraphs.single { it.id == para }
    require(role in DefenseRoles && part.question(role) == question)
    val current = replyFor(part, role)
    val prior =
        current ?: Rehearsal(role, question, "", false, para, pending = true, consulted = false)
    val saved = edit(prior)
    require(saved.para == para && saved.role == role && saved.question == question)
    require(saved.reply.length <= 1200 && (!done || saved.reply.isNotBlank()))
    val remaining = practice.filterNot { it === current }
    val seen = prior.consulted == true || saved.consulted == true
    val next = saved.copy(pending = !done, consulted = seen, at = now())
    if (!done && next.reply.isEmpty() && !next.retry && !seen) return copy(practice = remaining)
    require(remaining.size < 80)
    return copy(practice = remaining + next)
}

@Serializable
data class Manuscript(
    val draft: PaperDraft,
    val versions: List<AuthorVersion> = emptyList(),
    val ideas: List<IdeaRecord> = emptyList(),
    val runs: List<DataRun> = emptyList(),
    val practice: List<Rehearsal> = emptyList(),
    val thought: IdeaRecord = IdeaRecord(),
    val recording: DataRun = DataRun(),
) {
    fun publish(reason: String, b: PaperDraft = draft): Manuscript {
        require(
            versions.size < 40 &&
                reason.isNotBlank() &&
                b.author.isNotBlank() &&
                b.title.isNotBlank(),
        )
        return copy(draft = b, versions = versions + AuthorVersion(reason, b))
    }

    fun restore(i: Int): Manuscript {
        val original = versions[i]
        val saved = if (draft == versions.last().draft) this else publish("恢复前的草稿")
        return saved.publish("恢复第 " + (i + 1) + " 版", original.draft)
    }

    fun retainIdea(): Manuscript {
        require(ideas.size < 100 && thought.issue().isBlank())
        val x = thought.copy(at = now())
        val a =
            if (x.status == "选为课题") {
                require(draft.paragraphs.size < 36)
                draft.copy(
                    paragraphs =
                        draft.paragraphs +
                            ClaimNote(
                                x.angle,
                                text = x.difference,
                                reason = x.counter,
                                speak = x.measure,
                                links = x.links,
                            ),
                )
            } else draft
        return copy(
            draft = a,
            ideas = ideas + x,
            thought = IdeaRecord(author = a.author.ifBlank { x.author }),
        )
    }

    fun retainRun(): Manuscript {
        require(runs.size < 60 && recording.issue().isBlank())
        return copy(runs = runs + recording.copy(at = now()), recording = DataRun())
    }

    fun links(part: ClaimNote) = part.links + runs.find { it.id == part.run }?.links.orEmpty()
}
