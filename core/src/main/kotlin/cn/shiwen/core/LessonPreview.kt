package cn.shiwen.core

data class LessonState(
    val version: Long,
    val earlier: List<Warmup>,
    val current: List<Warmup>,
    val active: Boolean,
) {
    val latest
        get() = current.firstOrNull()

    val changed
        get() = latest == null && earlier.isNotEmpty()

    val status
        get() =
            when {
                !active -> "只看预习记录"
                changed -> "调课后重选章节"
                latest?.score == "跳过" -> "已跳过预习"
                !latest?.score.isNullOrEmpty() -> "查看课前自测"
                latest != null -> "继续五分钟预习"
                else -> "五分钟预习"
            }
}

fun Todo.lessonState(previews: List<Warmup>, at: Long = now()): LessonState {
    // A location-only change should not reset a student's work.
    val version =
        history.firstOrNull { it.title != title || it.date != date || it.time != time }?.at ?: 0L
    val earlier = previews.filter { it.id == id }.sortedByDescending { it.updated }
    return LessonState(
        version,
        earlier,
        earlier.filter { it.day == date && it.title == title && it.updated >= version },
        !closed && done == 0L && due() > at,
    )
}

fun upcomingLessons(tasks: List<Todo>, at: Long = now()) =
    tasks
        .filter { !it.closed && it.done == 0L && it.due() > at }
        .sortedWith(compareByDescending<Todo> { it.kind == "上课" }.thenBy { it.due() })
