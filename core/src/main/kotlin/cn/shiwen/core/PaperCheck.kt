package cn.shiwen.core

private fun family(x: String) = Handbook.nfkc(x).trim().lowercase().replace(Regex("\\s+"), " ")

data class EvidenceCheck(
    val number: Int,
    val part: ClaimNote,
    val issues: List<String>,
    val alerts: List<String>,
    val uses: List<SourceUse>,
    val count: Int,
    val run: DataRun?,
)

data class PaperCheck(
    val paragraphs: List<EvidenceCheck>,
    val errors: List<String>,
    val alerts: List<String>,
) {
    val blocked
        get() = paragraphs.filter { it.issues.isNotEmpty() }

    val allow
        get() = blocked.isEmpty() && errors.isEmpty()
}

data class Dependency(
    val number: Int,
    val note: String,
    val missingData: Boolean,
    val lostCounter: Boolean,
)

fun Project.sourceProblem(s: Shelf, l: SourceUse) =
    rounds.find { it.id == l.row }?.problem(s, l) ?: "记录不存在"

fun Project.withdrawalPreview(
    s: Shelf,
    r: RoundNote,
    doc: PaperDraft = checkNotNull(manuscript).draft,
): List<Dependency> {
    val m = checkNotNull(manuscript)
    val key = family(r.family)
    val affected =
        rounds
            .filter { q ->
                q.id == r.id ||
                    key.isNotEmpty() && family(q.family) == key ||
                    r.ref != null && r.ref.id == q.ref?.id
            }
            .map { it.id }
            .toSet()
    return doc.paragraphs.mapIndexedNotNull { i, part ->
        val run = m.runs.find { it.id == part.run }
        val links = m.links(part)
        val removed = links.filter { it.row in affected }
        if (removed.isEmpty()) return@mapIndexedNotNull null
        val missing = run?.links?.any { it.row in affected } == true
        val left =
            (if (missing) part.links else links).filter {
                it.row !in affected && sourceProblem(s, it) == ""
            }
        val lost = removed.any { it.side == "反例" } && left.none { it.side == "反例" }
        val data = run != null && !missing && run.issue().isBlank() && run.inspect().after.n > 0
        val status =
            when {
                !data && left.none { it.side == "支持" || it.side == "部分支持" } -> "没有其他支持依据"
                lost -> "反例将不再可见"
                else -> "还有其他依据，需重核"
            }
        Dependency(i + 1, status, missing, lost)
    }
}

fun Project.paperReview(s: Shelf, doc: PaperDraft = checkNotNull(manuscript).draft): PaperCheck {
    val m = checkNotNull(manuscript)
    val rows =
        doc.paragraphs.mapIndexed { i, part ->
            val errors = mutableListOf<String>()
            val alerts = mutableListOf<String>()
            val links = m.links(part)
            val families = mutableListOf<String>()
            if (part.text.isBlank()) errors += "正文还空着"
            if (part.heading.isBlank()) errors += "缺段落标题"
            for (l in links) {
                val j = rounds.indexOfFirst { it.id == l.row }
                val issue = sourceProblem(s, l)
                if (issue.isNotBlank()) {
                    errors += "依据 " + (if (j < 0) "?" else j + 1) + " · " + issue
                    continue
                }
                val r = rounds[j]
                val c = r.meta()
                if (
                    c.author.isBlank() ||
                        c.year.isBlank() ||
                        c.page.isBlank() ||
                        c.title.isBlank() && r.ref?.lookup(s)?.question.isNullOrBlank()
                )
                    alerts += "依据 " + (j + 1) + " 的作者、年份、题名或位置待补"
                if (c.scope == "仅摘要") alerts += "只有摘要，勿推断正文细节"
                if (r.limit.isBlank()) alerts += "补记材料局限"
                if (r.family.isBlank()) alerts += "上游待查，独立性未核实" else families += family(r.family)
            }
            val run = m.runs.find { it.id == part.run }
            if (part.run.isNotEmpty() && (run == null || run.issue().isNotBlank()))
                errors += "记录缺失或格式不完整"
            if (run != null && run.issue().isBlank() && run.inspect().after.n == 0)
                alerts += "实测没有有效值，只能讨论失败记录"
            if (links.isEmpty() && part.run.isEmpty()) alerts += "未附证据，作为本人待证判断列出"
            val n = families.distinct().size
            if (n < families.size) alerts += "有同源引用，不能重复计数"
            if (
                links.any { it.side == "反例" } &&
                    links.any { it.side == "支持" || it.side == "部分支持" } &&
                    part.reason.isBlank()
            )
                errors += "有反例，先说明条件差异或尚未解释之处"
            EvidenceCheck(i + 1, part, errors.distinct(), alerts.distinct(), links, n, run)
        }
    val errors = buildList {
        if (doc.title.isBlank()) add("补上作品标题")
        if (doc.author.isBlank()) add("补上本人署名")
        if (doc.paragraphs.isEmpty()) add("至少写一段")
    }
    val alerts = buildList {
        if (doc.limit.isNotBlank() && (doc.limit.toIntOrNull() ?: 0) < maxOf(doc.chars, 1))
            add("核对字数上限")
        if (doc.audience.isBlank()) add("未指定听众")
    }
    return PaperCheck(rows, errors, alerts)
}

data class PrintedPart(
    val title: String,
    val lines: List<String>,
    val speech: String,
    val number: Int,
    val references: List<Int>,
)

data class PrintablePaper(
    val title: String,
    val author: String,
    val audience: String,
    val notes: List<String>,
    val parts: List<PrintedPart>,
    val citations: List<String>,
) {
    private val footer = "引用索引（不含原件及原始数据行）"

    fun plain() = buildList {
        add(title)
        add("整理　" + author)
        add("面向　" + audience.ifBlank { "未指定" })
        addAll(notes)
        for (part in parts) {
            add("")
            add(part.title)
            addAll(part.lines)
            if (part.speech.isNotBlank()) add("口头讲解　" + part.speech)
        }
        add("")
        add(footer)
        addAll(citations)
    }
        .joinToString("\n")

    fun slides(): String = buildString {
        fun escape(x: String) =
            x.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;")
        fun para(x: String) {
            append("<p>" + escape(x) + "</p>")
        }
        append(
            """<!doctype html><html lang="zh-CN"><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1"><meta http-equiv="Content-Security-Policy" content="default-src 'none';style-src 'unsafe-inline';base-uri 'none';form-action 'none'">""",
        )
        append("<title>" + escape(title) + "</title>")
        append(
            """<style>*{box-sizing:border-box}body{margin:0;background:#f8f6ed;color:#123e31;font:clamp(18px,2.1vw,36px)/1.6 system-ui;overflow-wrap:anywhere}section{display:flex;flex-direction:column;justify-content:center;min-height:100vh;padding:7vw 9vw;break-after:page;border-top:8px solid #165d4d}section:first-of-type{background:#104d3d;color:white}section:last-of-type{break-after:auto}p{white-space:pre-wrap;margin:.4em 0}h1,h2{font-family:serif;line-height:1.3}section:not(:first-child) p:not(:nth-child(2)){font-size:.78em}@page{size:A4 landscape;margin:14mm}@media print{body{background:white;font-size:16pt}section{min-height:0;padding:4mm}section:first-of-type{color:#123e31;background:white}}</style><body><section><small>拾问　/　研究汇报</small>""",
        )
        append("<h1>" + escape(title) + "</h1>")
        para(author)
        para(audience)
        notes.forEach { para(it) }
        append("</section>")
        parts.forEach { part ->
            append("<section><h2>" + escape(part.title) + "</h2>")
            part.lines.forEach { para(it) }
            if (part.speech.isNotBlank())
                append("<details><summary>讲解提示</summary>" + escape(part.speech) + "</details>")
            append("</section>")
        }
        append("<section><h2>" + footer + "</h2>")
        citations.forEach { para(it) }
        append("</section></body></html>")
    }
}

fun Project.printable(s: Shelf, only: Set<String>? = null): PrintablePaper {
    val d = checkNotNull(manuscript).draft
    val chosen = d.paragraphs.filter { only == null || it.id in only }
    require(only == null || only.size == chosen.size)
    val result = paperReview(s, d.copy(paragraphs = chosen))
    check(!archived && kind == ActivityKind.INQUIRY && result.allow)
    val used = mutableSetOf<Int>()
    val parts =
        result.paragraphs.map { x ->
            val refs =
                x.uses
                    .map { l ->
                        val i = rounds.indexOfFirst { it.id == l.row }
                        used.add(i)
                        "[" + (i + 1) + "] " + l.side + " · " + rounds[i].meta().scope
                    }
                    .distinct()
            val lines = buildList {
                add(x.part.text)
                addAll(refs)
                x.run?.let { addAll(it.describe()) }
                if (x.part.reason.isNotBlank()) add("差异与局限　" + x.part.reason)
                addAll(x.alerts.map { "核对　" + it })
            }
            val number = d.paragraphs.indexOf(x.part) + 1
            PrintedPart(
                number.toString() + "　" + x.part.heading,
                lines,
                x.part.speak,
                number,
                x.uses.map { l -> rounds.indexOfFirst { it.id == l.row } + 1 }.distinct(),
            )
        }
    return PrintablePaper(
        d.title,
        d.author,
        d.audience,
        result.alerts,
        parts,
        used.sorted().map { rounds[it].sourceInfo(s, it + 1) },
    )
}
