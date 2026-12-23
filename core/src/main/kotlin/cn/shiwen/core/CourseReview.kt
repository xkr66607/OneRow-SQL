package cn.shiwen.core

// Only a known published snapshot can be exempted. Neither text nor item id alone is enough.
data class CourseAdvisory(
    val title: String,
    val detail: String,
    val exempt: Boolean,
    val edition: String,
)

fun CourseSheet.advisory(r: CourseResult): CourseAdvisory? {
    if (
        course == "calculus" &&
            version == "2026.12.21.1" &&
            r.lesson == "12.3" &&
            r.key == "t:12.3" &&
            r.question == "交卷前，为 Σₙ₌₁^∞ xⁿ/n 选择包含全部收敛点的区间。"
    ) {
        val exempt = r.status == "no" && r.pick == 2 && r.chosen == "[−1,1]" && r.right == "[−1,1)"
        return CourseAdvisory(
            if (exempt) "旧题有歧义 · 暂不计分" else "旧题措辞已修订",
            "原题问“包含”，[−1,1) 与 [−1,1] 都符合。−1 处交错收敛，1 处发散，所以只有 [−1,1) 恰好是收敛域。" +
                if (exempt) "本题不扣分，不自动列为错题或弱项。手动安排仍保留。" else "",
            exempt,
            "2026.12.23.1",
        )
    }
    if (
        course == "structures" &&
            version == "2026.12.1" &&
            r.lesson == "10.1" &&
            r.key == "v:10.1" &&
            r.question == "升序 n 项且始终用首项作枢轴，两侧会如何分裂？说明一次稳妥的改进及其局限。"
    ) {
        return CourseAdvisory(
            "原解析缺少前提",
            "有重复值，三路划分可一次取走多个等值项。即使初始严格递增，也要保证以后每轮的首项仍是最小值，才能连续推出两侧为 0 和 n−1。如果你指出条件不足，可以据此调整自评。",
            false,
            "2026.12.23.1",
        )
    }
    return null
}

data class ReviewTarget(val sheet: CourseSheet, val r: CourseResult, val rating: CourseMark?)

fun CourseResult.needsPractice(m: CourseMark?) =
    status == "no" || m?.rating == "again" || m?.rating == "partial"

fun ReviewTarget.matchesRetry(edition: String, question: String) =
    r.question == question || sheet.advisory(r)?.edition == edition
