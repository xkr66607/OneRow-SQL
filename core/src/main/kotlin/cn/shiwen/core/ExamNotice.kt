package cn.shiwen.core

import java.text.Normalizer
import java.time.LocalDate

data class ExamEvidence(
    val headline: String,
    val window: String = "",
    val date: String = "",
    val reasons: List<String> = emptyList(),
    val evidence: List<Pair<Int, String>> = emptyList(),
    val sections: List<String> = emptyList(),
    val missing: List<String> = emptyList(),
    val extra: List<String> = emptyList(),
    val unmatched: List<String> = emptyList(),
)

private val scopeWords =
    Regex("""(?:考试范围|考试内容|考核范围|考查范围|期末范围|期中范围|期末考|期中考|必考|考查)\s*[:：]\s*([^\n。；;!?！？]+)""")
private val examWords = Regex("考试|期末|期中|考查|必考|测验|补考|免考|开卷|闭卷|考核范围")
private val exceptionWords = Regex("暂定|可能|拟定|猜|待定|更正|改为|除了?|以外|延期|推迟|不考|不含|取消|补考|另行|[?？]")
private val examDates = Regex("""(?<!\d)(20\d\d)[年./-](\d{1,2})[月./-](\d{1,2})(?:日|号)?(?!\d)""")
private val examTime =
    Regex(
        """(?:考试时间|测验时间|考试日期|考试安排|开考时间)\s*:?\s*20\d\d|20\d{2}[年./-]\d{1,2}[月./-]\d{1,2}[日号]?\s*(?:举行考试|开考|进行考试)""",
    )
private val otherTime = Regex("发布|发出|更新|截止|报名")

fun examEvidence(
    row: CourseJoin,
    course: String,
    version: String,
    chapters: List<UnitHeading>,
    today: LocalDate,
    personal: String = "",
): ExamEvidence {
    if (!row.active || row.course != course) return ExamEvidence("请先选择有效的教学班。")
    val evidence =
        row.notice.lines().mapIndexedNotNull { i, raw ->
            if (examWords.containsMatchIn(raw)) (i + 1) to raw.trim() else null
        }
    val normalized = evidence.map { Normalizer.normalize(it.second, Normalizer.Form.NFKC) }
    val quotes = normalized.flatMap { scopeWords.findAll(it).map { m -> m.groupValues[1].trim() } }
    val dates =
        normalized
            .filter { examTime.containsMatchIn(it) && !otherTime.containsMatchIn(it) }
            .flatMap {
                examDates.findAll(it).map { m ->
                    val (_, y, month, d) = m.groupValues
                    runCatching { LocalDate.of(y.toInt(), month.toInt(), d.toInt()) }.getOrNull()
                }
            }
            .distinct()
    val next = today.plusDays(8L - today.dayOfWeek.value)
    val end = next.plusDays(6)
    val date = dates.singleOrNull()
    val current = row.outlineVersion.isBlank() || row.outlineVersion == version
    val exceptions = exceptionWords.containsMatchIn(row.notice)
    val approved = current && row.source.isNotBlank() && !exceptions && quotes.size == 1
    fun mapScope(text: String) =
        classPlan(version, chapters, row.copy(outline = text, chapters = emptyList()))
    val plan = mapScope(if (approved) quotes[0] else "")
    val memo = mapScope(personal)
    val reasons = buildList {
        if (!current) add("课程版本已变，请先核对原通知与新目录。")
        if (row.source.isBlank()) add("缺少通知出处，请核对发件人和日期。")
        if (quotes.isEmpty()) add("没有明确的考查范围，不能从教学大纲推断。")
        if (quotes.size > 1 || exceptions) add("有多份范围、例外或不确定说法，请对照原句确认。")
        if (date == null) add("没有唯一的完整考试日期，无法确认是否在下周。")
    }
    val confirmed = approved && plan.ready && plan.missing.isEmpty()
    val title =
        when {
            !confirmed || date == null -> "目前无法确认下周考什么"
            date in next..end -> "本班通知列在下周"
            else -> "通知日期不在下周"
        }
    return ExamEvidence(
        title,
        "$next 至 $end",
        date?.toString().orEmpty(),
        reasons,
        evidence,
        if (approved) plan.sections.toList() else emptyList(),
        plan.missing,
        if (confirmed) (memo.sections - plan.sections).toList() else emptyList(),
        memo.missing,
    )
}
