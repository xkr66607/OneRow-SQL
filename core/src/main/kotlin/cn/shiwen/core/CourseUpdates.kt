package cn.shiwen.core

import kotlinx.serialization.Serializable

@Serializable
data class CourseCorrection(
    val right: String,
    val explain: String,
    val why: String,
    val version: String,
    val at: Long,
)

data class CourseChange(
    val lesson: String,
    val from: String,
    val heading: String,
    val before: String,
    val after: String,
    val reason: String,
    val sheet: CourseSheet? = null,
    val answer: CourseResult? = null,
    val restore: Boolean = false,
)

private fun optionSource(answer: String, basis: String) =
    listOf(answer, basis).filter { it.isNotEmpty() }.joinToString(" · ")

fun Syllabus.changes(w: Workbook): List<CourseChange> {
    val out = mutableListOf<CourseChange>()
    val prior =
        w.visits.filter { it.course == id && it.version != version && it.opened.isNotEmpty() }
    val sheets = w.sheets.filter { it.course == id && it.version != version }
    if (prior.isEmpty() && sheets.isEmpty()) return out
    val byId = lessons.associateBy { it.id }
    for (v in prior) {
        val l = byId[v.lesson]
        val parts =
            listOf(
                Triple("concept", "概念", l?.concept),
                Triple("conditions", "成立条件", l?.conditions),
                Triple("example", "例题推演", l?.example),
                Triple("trap", "常见错解", l?.trap),
            )
        for ((key, title, after) in parts) {
            val before = v.opened[key] ?: continue
            if (before.isBlank() || before == after) continue
            out +=
                CourseChange(
                    v.lesson,
                    v.version,
                    title,
                    before,
                    after ?: "本版没有同节号，请核对目录。",
                    "曾打开此段，建议复查。不会改动你的笔记或计分。",
                )
        }
    }
    if (sheets.isEmpty()) return out
    val bank = bank()
    for (s in sheets) for (a in s.results) {
        if (a.status == "skip") continue
        val item = bank[a.key]
        val before = optionSource(a.right, a.explain)
        val base = CourseChange(a.lesson, s.version, a.question, before, "", "", s, a)
        val notice = s.advisory(a)
        if (notice != null && notice.edition == version && item?.lesson == a.lesson) {
            out += base.copy(after = item.task.question, reason = notice.detail)
            continue
        }
        if (item == null || item.lesson != a.lesson || item.task.question != a.question) {
            out += base.copy(after = "题目或节号已变化，保留原记录。", reason = "不能按题号推断为同一道题。")
            continue
        }
        val t = item.task
        val right = t.options?.getOrNull(t.correct ?: -1).orEmpty()
        val chosen = t.options.orEmpty().count { it == a.chosen } == 1
        val why =
            if (chosen) t.feedback?.getOrNull(t.options.orEmpty().indexOf(a.chosen)).orEmpty()
            else ""
        val old = a.correction
        if (old != null && old.version == version) {
            out +=
                base.copy(
                    before = optionSource(old.right, old.explain),
                    after = before,
                    reason = "已按本版恢复原题分值，仍保留上次判定和帮助记录。",
                )
            continue
        }
        if (a.explain == t.explain && a.right == right && a.why == why) continue
        val held = w.markFor(s, a).frozen
        val restore =
            old == null &&
                !held &&
                a.status == "no" &&
                a.right.isNotBlank() &&
                a.pick >= 0 &&
                right != a.right &&
                right.isNotBlank() &&
                chosen &&
                a.chosen == right &&
                t.points == a.points
        val reason =
            when {
                restore -> "原先选中的文字与新版答案一致，可确认恢复 " + a.points + " 分。"
                held -> "本人已暂停计分，请先看原答卷。"
                else -> "只提示复核，未改动原判。"
            }
        out += base.copy(after = optionSource(right, t.explain), reason = reason, restore = restore)
    }
    return out.sortedByDescending { it.restore }
}

fun Workbook.correct(
    c: Syllabus,
    expected: CourseSheet,
    answer: CourseResult,
    undo: Boolean = false,
    at: Long = now(),
): Workbook {
    val s = sheets.singleOrNull { it.id == expected.id } ?: error("作答已移除。")
    val a = s.results.singleOrNull { it.key == answer.key } ?: error("题目已变动。")
    require(s.course == c.id && s.version == expected.version && a == answer) { "作答有变化，请重新核对。" }
    val next =
        if (undo) {
            val old = requireNotNull(a.correction)
            a.copy(
                status = "no",
                right = old.right,
                explain = old.explain,
                why = old.why,
                correction = null,
            )
        } else {
            require(c.changes(this).any { it.restore && it.sheet === s && it.answer === a }) {
                "新版题面、分值或计分状态与预览不符。"
            }
            val t = c.bank().getValue(a.key).task
            a.copy(
                status = "yes",
                right = a.chosen,
                explain = t.explain,
                why = t.feedback?.getOrNull(t.correct ?: -1).orEmpty(),
                correction = CourseCorrection(a.right, a.explain, a.why, c.version, at),
            )
        }
    return copy(
        sheets =
            sheets.map { row ->
                if (row.id == s.id)
                    s.copy(results = s.results.map { if (it.key == a.key) next else it })
                else row
            },
    )
}
