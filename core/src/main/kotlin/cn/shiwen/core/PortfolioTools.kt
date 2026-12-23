package cn.shiwen.core

import java.security.MessageDigest

// Local evidence is derived on demand. Nothing here extends the portable file format.
data class QuizFacts(
    val total: Int,
    val correct: Int,
    val helped: Int,
    val self: Int,
    val retry: Int,
    val skipped: Int,
    val uncertain: Int = 0,
) {
    fun text() =
        listOfNotNull(
                "未用提示答对 $correct / $total",
                if (helped > 0) "有帮助或重做记录 $helped" else null,
                if (uncertain > 0) "查阅待确认 $uncertain" else null,
                if (self > 0) "自评题 $self" else null,
                if (retry > 0) "待重练 $retry" else null,
                if (skipped > 0) "未作答 $skipped" else null,
            )
            .joinToString(" · ")
}

fun Workbook.courseProofs(): List<OriginLink> {
    val marks = mutableMapOf<String, CourseMark>()
    for (m in ratings) {
        val key = m.sheet + "/" + m.key
        if ((marks[key]?.at ?: -1L) < m.at) marks[key] = m
    }
    return sheets.mapNotNull { s ->
        var total = s.results.size
        var uncertain = 0
        var correct = 0
        var helped = 0
        var self = 0
        var retry = 0
        var skipped = 0
        var revision = 0L
        var correction = 0L
        for (r in s.results) {
            val mark = marks[s.id + "/" + r.key]
            if (mark.frozen) return@mapNotNull null
            if (s.advisory(r)?.exempt == true) {
                total--
                continue
            }
            revision = maxOf(revision, mark?.at ?: 0L)
            correction = maxOf(correction, r.correction?.at ?: 0L)
            if (r.status == "skip") {
                skipped++
                continue
            }
            if (r.uncertainEvidence()) uncertain++
            if (r.help) helped++
            if (r.status == "self") self++
            if (r.status == "no" || mark?.rating == "again" || mark?.rating == "partial") retry++
            else if (!r.help && !r.uncertainEvidence() && r.status == "yes" && r.right.isNotEmpty())
                correct++
        }
        if (total == skipped) return@mapNotNull null
        val q = QuizFacts(total, correct, helped, self, retry, skipped, uncertain)
        val version =
            listOf(
                    "course",
                    s.at,
                    revision,
                    correction,
                    q.total,
                    q.correct,
                    q.helped,
                    q.self,
                    q.retry,
                    q.skipped,
                    s.course,
                    s.version,
                )
                .joinToString("/") + if (uncertain > 0) "/u/$uncertain" else ""
        if (version.length > 140) return@mapNotNull null
        OriginLink(
            Pointer("答卷", s.id, version),
            "课程 · " + s.name + " · " + s.lesson,
            s.id,
            s.course + " · " + s.lesson + " · " + q.text(),
            q,
        )
    }
}

val participationLanes = listOf("独立记录", "有辅助", "团队贡献", "自评记录", "仅观摩", "待核实")

fun participation(w: Artifact, link: OriginLink?) =
    when {
        w.report.help == "仅观摩" -> "仅观摩"
        w.report.help == "同伴协作" -> "团队贡献"
        (link?.quiz?.uncertain ?: 0) > 0 -> "待核实"
        w.report.help != "独立完成" || (link?.quiz?.helped ?: 0) > 0 -> "有辅助"
        link == null ||
            link.practice != null ||
            link.ref.kind in listOf("日程", "练习对照") ||
            (link.quiz?.self ?: 0) > 0 -> "自评记录"
        else -> "独立记录"
    }

private val independent =
    Regex("独立(?:完成|分析|解释|复现|成组|验证|解答|作答|撰写|演示|推导|编写|操作|设计|求解)|无提示|不借助|不看示例|闭卷|脱稿")

fun proofGap(t: LearningRoute, s: LearningStep, w: Artifact, link: OriginLink?): String {
    if (link?.practice != null) return "录音对照只记本人练习，不作能力达标证明。"
    val q = link?.quiz
    if ((q?.uncertain ?: 0) > 0) return "作答时查阅过相关讲义，是否参考尚未确认。可重新独立作答。"
    if ((q?.retry ?: 0) > 0) return "仍有错题或未达要点，请重练后再核对。"
    if ((q?.skipped ?: 0) > 0) return "答卷有留空，先补齐练习。"
    if (
        independent.containsMatchIn(listOf(t.goal, s.label, s.task, s.check).joinToString(" ")) &&
            (participation(w, link) != "独立记录" || (q != null && q.correct != q.total))
    )
        return "这一步要求独立完成，当前只记录参与，还缺独立复测。"
    return ""
}

fun Artifact.matchesWork(link: OriginLink?, query: String) =
    with(report) {
        listOfNotNull(title, term, skill, role, help, link?.title, link?.info)
            .joinToString(" ")
            .contains(query.trim(), true)
    }

fun Artifact.rankWork(step: LearningStep, link: OriginLink?): Int {
    val label = step.label.trim()
    val skill = report.skill.trim()
    if (label.equals(skill, true)) return 0
    if (
        skill.length > 1 &&
            listOf(step.label, step.task, step.check).joinToString(" ").contains(skill, true)
    )
        return 1
    return if (label.length > 1 && matchesWork(link, label)) 2 else 3
}

private val publicRolesByKind =
    mapOf(
        "答卷" to listOf("完成课程练习", "整理错题", "复核作答依据"),
        "研究段" to listOf("梳理引用关系", "核对上游出处", "整理实测数据", "撰写研究段落", "复核段落局限"),
        "实验" to listOf("设计实验", "执行操作", "记录观测", "复核数据"),
        "资料" to listOf("整理学习资料", "比对资料", "设计复习问题"),
        "练习对照" to listOf("对照两次练习", "记录改进点"),
        "项目" to listOf("提出问题", "设计方案", "实现功能", "分析数据", "验证结果", "整理报告"),
        "日程" to listOf("执行学习任务", "负责协调"),
        "线下" to listOf("完成练习", "设计方案", "实现功能", "分析数据", "验证结果", "整理报告"),
    )

private const val withheld = "本人参与，具体分工未公开"

fun publicRoles(link: OriginLink?) =
    listOf(withheld) +
        publicRolesByKind.getValue(if (link?.practice != null) "练习对照" else link?.ref?.kind ?: "线下")

// Free text and identifiers stay on the original device. The export only accepts fixed labels.
fun publicPortfolio(
    rows: List<Artifact>,
    links: List<OriginLink>,
    chosen: Map<String, String>,
): String {
    require(rows.isNotEmpty())
    val text = rows.mapIndexed { i, w ->
        val state = w.inspect(links)
        require(state.ok && w.report.help in Portfolio.levels)
        val link = state.link
        val role = chosen[w.id] ?: withheld
        require(role in publicRoles(link))
        listOfNotNull(
                "作品 " + (i + 1) + " · " + (link?.ref?.kind ?: "线下证明"),
                "参与方式　" + w.report.help + " · " + participation(w, link),
                "本人贡献　" + role,
                link?.quiz?.text(),
                link?.practice?.publicText(),
            )
            .joinToString("\n")
    }
    return (listOf("个人作品选录 · 自述，未经第三方认证") + text).joinToString("\n\n")
}

fun Artifact.canNotify(ok: Boolean) =
    !imported && (revoked || (ref != null && !ok && report.help != "仅观摩"))

// An offline cross-check for a single imported report, never an authentication method.
fun Artifact.withdrawalCode(): String {
    val revision = report.updated.toString(36)
    val body =
        listOf("shiwen-growth-withdraw-v1", id.lowercase(), report.at, report.by, revision)
            .joinToString("\n")
    val digest = MessageDigest.getInstance("SHA-256").digest(body.encodeToByteArray())
    val marker =
        digest.take(10).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    return "SW1-$revision-$marker"
}

fun Artifact.matchesWithdrawal(code: String): Boolean {
    if (!imported || ref != null || retained) return false
    val raw = code.trim()
    val match = Regex("SW1-([0-9a-z]{1,11})-[a-f0-9]{20}").matchEntire(raw) ?: return false
    val updated = match.groupValues[1].toLongOrNull(36) ?: return false
    return updated in report.updated..8640000000000000L &&
        copy(report = report.copy(updated = updated)).withdrawalCode() == raw
}

fun Growth.retireImported(original: Artifact, code: String, confirmed: Boolean): Growth {
    require(confirmed && original.matchesWithdrawal(code))
    require(
        works.singleOrNull { it.id == original.id } == original &&
            removed.size < 10000 &&
            routes.none { it.id == original.id },
    )
    return remove(original.id)
}
