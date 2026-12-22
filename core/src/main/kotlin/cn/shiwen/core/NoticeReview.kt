package cn.shiwen.core

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

private data class NoticeSlot(val start: Long, val end: Long, val date: String, val time: String) {
    fun overlaps(that: NoticeSlot) = start < that.end && that.start < end
}

private fun slot(date: String, time: String, minutes: Int): NoticeSlot {
    val start =
        LocalDate.parse(date)
            .atTime(LocalTime.parse(time))
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    return NoticeSlot(start, start + minutes * 60000L, date, time)
}

fun noticeOverlaps(tasks: List<Todo>, rows: List<NoticeItem>): List<List<String>> {
    val replaced = rows.filter { it.checked && it.update.isNotBlank() }.map { it.update }.toSet()
    val active =
        tasks
            .filter { it.time.isNotBlank() && !it.closed && it.done == 0L && it.id !in replaced }
            .map { it to slot(it.date, it.time, it.minutes) }
    val windows = rows.map { r ->
        if (r.time.isBlank() || !r.valid()) emptyList()
        else
            List(r.repeat.toInt()) { n ->
                slot(
                    LocalDate.parse(r.date).plusWeeks(n.toLong()).toString(),
                    r.time,
                    r.minutes.toInt(),
                )
            }
    }
    return rows.mapIndexed { i, r ->
        val matches = linkedSetOf<String>()
        windows[i].forEach { w ->
            active.forEach { (t, whenDue) ->
                if (t.id != r.update && w.overlaps(whenDue))
                    matches.add(t.title + " · " + t.date + " " + t.time)
            }
            windows.forEachIndexed { j, other ->
                if (i != j)
                    other
                        .firstOrNull { w.overlaps(it) }
                        ?.let { common ->
                            matches.add(
                                "同一通知第 " + (j + 1) + " 项 · " + common.date + " " + common.time,
                            )
                        }
            }
        }
        matches.toList()
    }
}

private const val receiptVersion = "manual-school-receipt-v1"
private const val receiptPrefix = "本人摘记学校平台状态 · "
val receiptStates = listOf("已接收", "待批阅", "已退回", "已撤回", "未提交")

private fun Basis.isReceipt() =
    type == "其他" &&
        from.isBlank() &&
        version == receiptVersion &&
        receiptStates.any { body == receiptPrefix + it }

data class ReceiptView(val notices: List<Basis>, val note: Basis?, val outdated: Boolean) {
    val state
        get() = note?.body?.removePrefix(receiptPrefix).orEmpty()
}

fun Todo.receiptView(): ReceiptView {
    val notices = basis.filterNot { it.isReceipt() }
    val note = if (notices.isEmpty()) null else basis.firstOrNull { it.isReceipt() }
    return ReceiptView(
        notices.ifEmpty { basis },
        note,
        note != null && lessonState(emptyList()).version > note.at,
    )
}

fun Todo.setReceipt(state: String, at: Long = now()): Todo {
    val notices = receiptView().notices
    require(state == "" || state in receiptStates && notices.size < 40)
    val next =
        if (state.isBlank()) notices
        else notices + Basis("其他", receiptPrefix + state, "", receiptVersion, at)
    return copy(basis = next, updated = at)
}
