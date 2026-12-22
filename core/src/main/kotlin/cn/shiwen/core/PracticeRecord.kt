package cn.shiwen.core

/** Calculated from this device's two takes. No extra field is serialized or synced. */
data class PracticeFacts(
    val first: Int,
    val last: Int,
    val target: String,
    val aided: Boolean,
    val noise: Boolean,
    val outside: Boolean,
    val slow: Boolean,
    val local: Boolean,
    val mismatch: Boolean,
    val retake: Boolean,
    val noisyVersions: Int,
    val parts: Int,
) {
    fun summary() =
        listOfNotNull(
                "第 " + first + "、" + last + " 版 · " + target + " · 本人自评",
                when {
                    noise -> "所选片段有干扰，不可评"
                    outside -> "其他时段有干扰，不评整段"
                    else -> "所选片段未标噪声"
                },
                when {
                    slow -> "含慢练或慢放，不作原速评价"
                    local -> "只练局部，不代替整段"
                    mismatch -> "条件或帮助程度不同，不比较表现"
                    else -> "同条件记录，不推断进步"
                },
                if (retake) "按原速条件重录过整句，实际速度由本人核实" else null,
                "含干扰 " + noisyVersions + " 版，局部重录 " + parts + " 版",
            )
            .joinToString("。", postfix = "。")

    // Only fixed labels may reach a public preview, never the written goal, names or media.
    fun publicText() =
        listOfNotNull(
                "两版个人练习 · 仅自评",
                when {
                    noise -> "噪声段不可评"
                    outside -> "不评整段"
                    else -> null
                },
                when {
                    slow -> "慢练不计原速"
                    local -> "局部练习"
                    mismatch -> "条件不同"
                    else -> null
                },
                if (retake) "已按原速条件重录，速度未核验" else null,
            )
            .joinToString(" · ")
}

fun Project.practicePair(): Pair<Int, Int> {
    val r = rehearsal
    val i = rounds.indexOfFirst { it.id == r?.a }
    val j = rounds.indexOfFirst { it.id == r?.b }
    return if (i < 0 || j <= i) 0 to rounds.lastIndex
    else i to (if (r?.stage == "align") j else rounds.lastIndex)
}

private fun RoundNote.noisy() = uncertain || noise.isNotEmpty()

private fun RoundNote.part() =
    condition.trim().let { it.startsWith("片段 · ") || it.startsWith("慢练 0.75× · 片段 · ") }

private fun cleanCondition(s: String) = s.trim().replace(Regex("\\s+"), " ")

private fun RoundNote.ownTake(s: Shelf): Lecture? {
    val e = ref?.lookup(s) ?: return null
    val a = e.anchor
    if (
        e.course != "实践训练" ||
            e.kind != Kind.NOTE ||
            a.classroom != null ||
            a.markMs != 0L ||
            e.ink != null ||
            e.movie != null ||
            e.waitingForCheck ||
            e.ownerIds().isNotEmpty() ||
            a.image.isNotBlank() ||
            a.document.isNotBlank()
    )
        return null
    return s.recording(a.recording)?.takeIf {
        it.ended && it.duration > 0L && it.title == a.fileLabel && it.title.startsWith("练习 · 第 ")
    }
}

fun RoundNote.isOwnTake(s: Shelf) = ownTake(s) != null

fun Project.voiceProject(s: Shelf) =
    kind == ActivityKind.SKILL &&
        (topic == "精听跟读" ||
            rehearsal != null ||
            rounds.any { it.ref?.lookup(s)?.anchor?.recording?.isNotBlank() == true })

fun Project.practiceFacts(s: Shelf): PracticeFacts? {
    if (kind != ActivityKind.SKILL || archived || needsCheck) return null
    val (i, j) = practicePair()
    val a = rounds.getOrNull(i) ?: return null
    val b = rounds.getOrNull(j) ?: return null
    val left = a.ownTake(s) ?: return null
    val right = b.ownTake(s) ?: return null
    if (left.id == right.id || a.id == b.id) return null
    val r =
        rehearsal?.takeIf { it.a == a.id && it.b == b.id }
            ?: PracticeWindow(
                a.id,
                b.id,
                target = rehearsal?.target ?: "停顿",
                duration = rehearsal?.duration ?: 8,
            )
    val length = minOf(r.duration * 1000L, left.duration, right.duration)
    fun marked(row: RoundNote, from: Long, total: Long): Boolean {
        val at = from.coerceIn(0, total - length)
        return row.hasNoise(Clip(at, at + length))
    }
    val noise = marked(a, r.fromA, left.duration) || marked(b, r.fromB, right.duration)
    val local = a.part() || b.part()
    val slow = r.slow || listOf(a, b).any { it.condition.trim().startsWith("慢练") }
    val mismatch =
        a.condition.isBlank() ||
            cleanCondition(a.condition) != cleanCondition(b.condition) ||
            a.help != b.help
    val recorded = rounds.filter { it.ownTake(s) != null }
    val between = rounds.subList(i, j).any { it.part() && it.ownTake(s) != null }
    return PracticeFacts(
        i + 1,
        j + 1,
        r.target.takeIf { it in listOf("停顿", "节奏", "语速") } ?: "停顿",
        a.help || b.help,
        noise,
        !noise && (a.noisy() || b.noisy()),
        slow,
        local,
        mismatch,
        between && cleanCondition(b.condition) == "原速 · 同一句" && !b.noisy() && !b.part(),
        recorded.count { it.noisy() },
        recorded.count { it.part() },
    )
}

private const val practiceRole = "本人录制两版并分段对照。"
private const val practiceTitle = "两版个人练习"

fun Artifact.editablePractice() =
    !revoked &&
        !imported &&
        report.role == practiceRole &&
        report.title == practiceTitle &&
        Regex("[0-9]{4} [春秋]季").matches(report.term) &&
        Regex("表达训练 · (停顿|语速|节奏)").matches(report.skill) &&
        report.by.isEmpty() &&
        Regex("^第 [0-9]+、[0-9]+ 版 · (停顿|语速|节奏) · 本人自评。").containsMatchIn(report.review)

fun OriginLink.practiceWork(prior: Artifact?, help: String, at: Long = now()): Artifact {
    val f = checkNotNull(practice)
    check(
        ref.kind == "项目" && (prior == null || prior.editablePractice() && prior.ref?.id == ref.id),
    )
    require(help in listOf("独立完成", "有提示", "借助 AI", "同伴协作") && (!f.aided || help != "独立完成"))
    val old = prior?.report
    val report =
        Statement(
            old?.id ?: uid(),
            "表达训练 · " + f.target,
            old?.term ?: Portfolio.term(),
            practiceTitle,
            practiceRole,
            f.summary(),
            help,
            "",
            old?.at ?: at,
            maxOf(at, (old?.updated ?: 0L) + 1),
        )
    return Artifact(report, ref = ref)
}
