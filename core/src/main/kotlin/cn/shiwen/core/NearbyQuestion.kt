package cn.shiwen.core

// The transport never accepts an Entry, answer, document ID or attachment.
object NearbyQuestion {
    private val label =
        Regex(
            """(?:参考答案|正确答案|答案|参考解答|解答|答案解析|解析|解题思路|提示|answer|solution|hint)\s*[:：=]|(?:参考答案|正确答案|答案)(?:为|是)\s*[^什哪？?]|【(?:解析|答案|提示)】""",
            RegexOption.IGNORE_CASE,
        )
    private val heading =
        Regex(
            """^\s*(?:第\s*\d+\s*题|(?:题目?|问题)\s*\d+\s*[:：]|[0-9]+[.、]\s+)""",
            RegexOption.MULTILINE,
        )

    fun eligible(e: Entry): Boolean =
        e.kind == Kind.NOTE &&
            !e.sample &&
            !e.hidden &&
            !e.protected &&
            e.accessible &&
            !e.reviewSource &&
            e.question.isNotBlank() &&
            e.question.length <= 1800 &&
            e.links.isEmpty() &&
            e.anchor == Anchor() &&
            e.movie == null &&
            e.ink == null &&
            e.privateRecall == null &&
            e.permit == null &&
            e.transfer == null &&
            e.upstream.isEmpty()

    fun issue(course: String, body: String): String =
        when {
            course.isBlank() || body.isBlank() -> "请填写一个公开的课程简称和一道题。"
            course.length > 24 ||
                body.length > 1800 ||
                course.any { it in "?？\r\n\u0085\u2028\u2029" } ||
                course.contains(body.trim()) -> "简称会在申请前显示，请去掉题目、答案及隐私信息。"
            label.containsMatchIn(course) || label.containsMatchIn(body) -> "发现答案、解析或提示标记。请删去后只发题面。"
            heading.findAll(body).take(2).count() > 1 -> "发现多道题的编号。请只保留一道题。"
            else -> ""
        }

    fun draft(room: String, course: String, body: String): Array<Pair<String, Any>> {
        require(issue(course, body).isEmpty())
        return arrayOf(
            "room" to room,
            "label" to course.trim(),
            "body" to body.trim(),
            "accept" to true,
        )
    }
}
