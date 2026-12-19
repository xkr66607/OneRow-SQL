package cn.shiwen.core

import kotlin.math.max
import kotlin.math.min

object Practice {
    fun prepare(e: Entry, next: Transfer, tomorrow: Long? = null): Entry {
        require(
            e.accessible && !e.hidden && !e.isDemo && !e.reviewSource && next.version == e.version,
        )
        require(e.draft == null || e.draftVariant != 1)
        require(
            next.prompt.isNotBlank() &&
                next.prompt.trim() != e.question.trim() &&
                next.prompt.length <= 1000,
        )
        require(next.reference.isNotBlank() && next.reference.length <= 2000)
        require(next.focus.isNotBlank() && next.focus.length <= 1600)
        val paired = e.copy(transfer = next)
        // The explicit plan and the user's existing dates have priority.
        return if (
            tomorrow != null && e.attempts.isNotEmpty() && e.dueFrom(Origin.PERSONAL) == null
        )
            paired.plan(Origin.PERSONAL, tomorrow)
        else paired
    }

    fun submit(e: Entry, w: Work, variant: Int, at: Long = now()): Entry {
        require(e.accessible && !e.reviewSource && variant in 0..1 && (variant == 0 || e.canVary))
        if (variant == 1 && !e.isDemo) require(e.attempts.isNotEmpty())
        val allowDrawingOnly = (!e.isRule && e.kind != Kind.HISTORY) || (variant == 1 && !e.isDemo)
        require(
            (w.response.isNotBlank() || (allowDrawingOnly && w.artwork.isNotBlank())) &&
                w.response.length <= 6000,
        )
        val submitted =
            w.copy(
                help = w.help.plus(e.draft?.takeIf { e.draftVariant == variant }?.help ?: Aid.NONE),
            )
        val a =
            Attempt(
                at = at,
                prompt = Lessons.prompt(e, variant),
                version = e.version,
                variant = variant,
                submitted = submitted,
                original = Grader.evaluate(e, submitted, variant),
                alternate = if (variant == 1) e.alternate else null,
            )
        return reschedule(
            e.copy(attempts = e.attempts + a, hidden = false, draft = null, touched = at),
            a,
        )
    }

    fun change(e: Entry, a: Attempt): Entry {
        require(e.attempts.lastOrNull()?.id == a.id && a.version == e.version)
        val changed = e.copy(attempts = e.attempts.dropLast(1) + a)
        val previous = e.attempts.last()
        return if (previous.copy(mistake = a.mistake, takeaway = a.takeaway) == a) changed
        else reschedule(changed, a)
    }

    private fun reschedule(e: Entry, a: Attempt): Entry {
        val g = e.grade(a)
        val keep =
            e.plans
                .filter { it.origin in setOf(Origin.PERSONAL, Origin.STAR) }
                .map { if (it.done == null && it.due <= a.onDay) it.copy(done = a.onDay) else it }
        val item = e.copy(plans = keep)
        val date = a.onDay
        return when {
            a.objection.isNotBlank() || a.reflection == Reflection.VERIFY -> item
            g.result == Result.BAD ||
                g.reason == Reason.WRONG ||
                a.reflection == Reflection.AGAIN -> item.plan(Origin.ERROR, date + 1, a.id)
            g.probe == Probe.SKIP || g.probe == Probe.OFFER || g.result == Result.UNKNOWN -> item
            a.reflection == Reflection.WEAK || a.submitted.help != Aid.NONE ->
                item.plan(Origin.RETEST, date + 1, a.id)
            a.variant == 0 &&
                e.canVary &&
                (g.result == Result.OK || a.reflection == Reflection.GOOD) ->
                item.plan(Origin.RETEST, date + 1, a.id)
            g.result == Result.OK || a.reflection == Reflection.GOOD ->
                item.plan(Origin.RETEST, date + 3, a.id)
            else -> item
        }
    }

    fun independent(e: Entry, a: Attempt) =
        e.accessible &&
            !e.reviewSource &&
            a.submitted.help == Aid.NONE &&
            !e.invalid(a) &&
            a.objection.isEmpty() &&
            a.reflection !in listOf(Reflection.WEAK, Reflection.AGAIN, Reflection.VERIFY) &&
            e.grade(a).let {
                it.result == Result.OK && it.reason !in listOf(Reason.WRONG, Reason.MISSING)
            }

    fun level(e: Entry): String {
        if (!e.accessible) return "材料已撤回"
        if (e.reviewSource) return "来源待复核"
        val valid = e.attempts.filterNot { e.invalid(it) }
        val latest = valid.lastOrNull() ?: return "尚未验证"
        val g = e.grade(latest)
        if (
            latest.objection.isNotBlank() ||
                latest.reflection == Reflection.VERIFY ||
                g.result == Result.UNKNOWN
        )
            return "待核实"
        if (g.result == Result.OPEN) return latest.reflection?.let { "自评 · " + it.label } ?: "等待自评"
        if (g.reason == Reason.WRONG) return "比较对象待复核"
        if (g.result == Result.BAD) return "需要巩固"
        if (g.reason == Reason.MISSING) return "依据待确认"
        if (latest.submitted.help != Aid.NONE) return "借助帮助完成"
        if (!independent(e, latest)) return "需要巩固"
        val prior = valid.filter {
            independent(e, it) && it.onDay < latest.onDay && it.variant != latest.variant
        }
        // 只对能验证关键条件的题给出建议。分开保存自评与规则证据。
        return if (e.kind == Kind.RATIO && prior.isNotEmpty()) "建议稳定掌握" else "独立完成"
    }
}

object Corrections {
    const val starMessage = "已撤销因误判生成的复习提醒。你收藏过这道题，复习任务已保留，原定日期不变。"

    fun apply(
        e: Entry,
        oldVersion: Int,
        newKey: String,
        reason: String,
        changedQuestion: Boolean = false,
        at: Long = now(),
        ratioExample: Boolean = false,
    ): Entry {
        require(newKey.isNotBlank() && reason.isNotBlank())
        if (!e.accessible || oldVersion != e.version || newKey == e.answer) return e
        val relevant = e.attempts.filter { it.version == oldVersion && it.variant == 0 }
        val updated = mutableMapOf<String, Grade>()
        val wronglyFailed = mutableSetOf<String>()
        for (a in relevant) {
            val recalculated =
                when {
                    changedQuestion -> Grade(Result.UNKNOWN, detail = "题面变更，旧作答不再用于当前判断。")
                    ratioExample -> Grader.ratio(a.submitted, 0)
                    e.kind == Kind.CLOZE -> Grader.exact(newKey, a.submitted.response)
                    else -> Grade(Result.UNKNOWN, detail = "参考解答已更正，请对照原答重新核实。")
                }
            updated[a.id] = recalculated
            if (e.grade(a).result == Result.BAD && recalculated.result != Result.BAD)
                wronglyFailed += a.id
        }
        val stale =
            e.plans.filter {
                it.done == null &&
                    ((it.origin == Origin.ERROR && it.cause in wronglyFailed) ||
                        (changedQuestion && it.origin == Origin.RETEST && it.cause in updated))
            }
        val message =
            when {
                stale.isNotEmpty() && e.starred -> starMessage
                stale.isNotEmpty() && e.dueFrom(Origin.PERSONAL) != null -> "误判提醒已撤销。你的手动计划和日期保持不变。"
                stale.isNotEmpty() -> "原作答已重新检查，撤销了由旧判定产生的提醒。"
                relevant.isEmpty() && oldVersion in e.seenKeys -> "你看过旧版解析。暂无作答依据，掌握状态不变。可自选一次复练。"
                relevant.isEmpty() -> "参考资料已更新，现有记录没有受到影响。"
                else -> "保留你的原答与更正记录。其他练习和个人计划不变。"
            }
        val rev =
            Revision(
                oldVersion,
                e.answer,
                newKey,
                reason,
                at,
                updated.keys.toSet(),
                updated,
                changedQuestion,
                message,
                withdrawn = stale,
                preserved = e.plans.filter { it.done == null && it !in stale },
            )
        return e.copy(
            answer = newKey,
            version = oldVersion + 1,
            plans = e.plans - stale.toSet(),
            revisions = e.revisions + rev,
            draft = null,
            touched = at,
        )
    }

    data class Scenario(val name: String, val before: Entry, val after: Entry, val notice: String)

    fun demonstration(today: Long): List<Scenario> {
        val a =
            Attempt(
                id = "sales-1",
                at =
                    today
                        .date()
                        .minusDays(3)
                        .atStartOfDay(java.time.ZoneId.systemDefault())
                        .toInstant()
                        .toEpochMilli(),
                prompt = "今年 3 月销量的环比增长率是多少？",
                submitted = Work("10%", "今年 2 月作分母。(132-120) ÷ 120 = 10%"),
                original = Grade(Result.BAD, detail = "旧版要求 32%，判定错误。"),
            )
        val later =
            a.copy(
                id = "library-2",
                onDay = today - 1,
                at = a.at + 2 * 86400000L,
                variant = 1,
                prompt = "今年 5 月图书馆的借阅量环比增长了多少？",
                submitted = Work("15%", "以今年 4 月的 400 册为基期。"),
                original = Grade(Result.OK, Reason.CLEAR, "独立复测通过。"),
            )
        val base =
            Entry(
                id = "sales",
                kind = Kind.RATIO,
                sample = true,
                course = "统计学基础",
                source = Lessons.erratum,
                answer = Lessons.wrongLine,
                question = a.prompt,
            )
        val alice =
            base
                .copy(attempts = listOf(a, later), seenKeys = setOf(1))
                .plan(Origin.ERROR, today + 1, a.id)
                .plan(Origin.STAR, today + 1)
                .plan(Origin.PERSONAL, today + 1)
        val bob = base.copy(seenKeys = setOf(1), report = "根据旧版讲义，三月销量环比增长 32%。")
        val unrelated =
            base
                .copy(
                    id = "yoy",
                    question = "今年 3 月的同比增长是多少？",
                    answer = "32%",
                    attempts =
                        listOf(
                            a.copy(
                                id = "other",
                                submitted = Work("32%", "与去年 3 月相比。"),
                                prompt = "计算同比增长率。",
                                original = Grade(Result.OK, Reason.CLEAR, "同比计算正确。"),
                            ),
                        ),
                )
                .plan(Origin.PERSONAL, today + 2)
        fun correct(item: Entry): Entry {
            if (item.id != "sales") return item
            return apply(item, 1, Lessons.correctedLine, "教师确认旧解析将同比写成环比。", ratioExample = true)
        }
        val afterA = correct(alice)
        val afterB = correct(bob)
        return listOf(
            Scenario(
                "甲 · 独立答对，被判错",
                alice,
                afterA,
                afterA.revisions.last().message + " 后来独立完成的借阅量复测仍有效。",
            ),
            Scenario("乙 · 只看过旧解析", bob, afterB, afterB.revisions.last().message),
            Scenario("丙 · 只做了无关题", unrelated, correct(unrelated), "未收到本题提醒。同比练习、结果和手动计划均不变。"),
        )
    }
}

object Cut {
    // 输入为实际保存的音频时间，不允许跨过暂停、撤权或录制中断形成的缺口。
    fun segment(at: Long, duration: Long, gaps: List<Long>, part: Int? = null): Clip {
        val t = at.coerceIn(0, duration)
        val points = gaps.filter { it in 0..duration }.sorted()
        val lo =
            points
                .filterIndexed { i, k -> k < t || k == t && i < (part ?: points.size) }
                .maxOrNull() ?: 0L
        val hi =
            points
                .filterIndexed { i, k -> k > t || k == t && i >= (part ?: points.size) }
                .minOrNull() ?: duration
        return Clip(lo, hi)
    }

    fun window(
        at: Long,
        duration: Long,
        gaps: List<Long> = emptyList(),
        extend: Long = 0,
        mark: ClassMarker? = null,
    ): Clip {
        val t = at.coerceIn(0, duration)
        val segment = segment(t, duration, gaps, mark?.part)
        val custom = mark?.selection
        if (
            custom != null &&
                custom.start in segment.start..t &&
                custom.end in t..segment.end &&
                custom.length in 1..600000
        )
            return custom
        return Clip(
            max(segment.start, t - 60000 - extend.coerceIn(0, 510000)),
            min(segment.end, t + 30000),
        )
    }

    fun merge(clips: List<Clip>, gaps: List<Long> = emptyList()): List<Clip> {
        val result = mutableListOf<Clip>()
        for (c in clips.filter { it.length > 0 }.sortedBy { it.start }) {
            val prev = result.lastOrNull()
            if (prev != null && prev.end >= c.start && c.start !in gaps)
                result[result.lastIndex] = prev.copy(end = max(prev.end, c.end))
            else result.add(c)
        }
        return result
    }

    fun forEntry(e: Entry, l: Lecture): Clip =
        window(e.anchor.markMs, l.duration, l.gaps, e.anchor.extendMs, e.anchor.classroom)

    fun forLecture(items: List<Entry>, l: Lecture) =
        merge(
            items.filter { it.accessible && it.anchor.recording == l.id }.map { forEntry(it, l) },
            l.gaps,
        )
}
