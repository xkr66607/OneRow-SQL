package cn.shiwen.core

fun ResourceRow.addReading(previous: LearningRoute? = null, at: Long = now()): LearningRoute {
    require(source == "自编" && unit.isNotBlank() && unit == id && minutes > 0 && url.isEmpty())
    if (previous != null && previous.steps.any { it.unit == unit }) return previous
    val today =
        java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val step =
        LearningStep(
            title,
            "读完本机讲义，用自己的话写下一个条件和一个例子。",
            "合上讲义，说明例子为何满足这个条件。把自己的解释留作证明。",
            unit,
            minutes,
            date = if (previous == null) today.toString() else "",
        )
    if (previous != null) return previous.copy(steps = previous.steps + step, updated = at)
    return LearningRoute(
        "短读 · " + title,
        book,
        Portfolio.term(today),
        "",
        "",
        today.toString(),
        today.toString(),
        maxOf(10, minutes),
        listOf(step),
        "短读按讲义正文估时。自测和整理证明可另行安排。",
        at = at,
        updated = at,
    )
}

fun ResourceRow.accessScope(held: Boolean = false) =
    when (source) {
        "自编" -> if (held) "本章尚未交卷，暂不提供含解析的下载。" else "本机自编 · 可保存全文供个人学习"
        "校内" -> "仅登记入口。全文、下载授权和实际费用以本校账号为准。"
        "个人" -> "本人原件 · 本机查看，未核实转发授权。"
        else -> "公开外链 · 全文和下载授权看原站，公开可读不等于允许转载。"
    }
