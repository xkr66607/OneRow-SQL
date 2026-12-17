package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    @Test
    fun changingOneMonthHasAPreciseEffectAndZeroIsNotGrowth() {
        val example = Trend.example(0)
        assertEquals("10%", example.monthly)
        assertEquals("10%", example.yearly)
        assertEquals("32%", example.copy(lastYear = 100).yearly)
        for (x in 0..200) assertEquals("10%", example.copy(lastYear = x).monthly)
        assertEquals("无定义", example.copy(previous = 0).monthly)
        assertEquals("15%", Trend.example(1).monthly)
        assertEquals("-8%", Trend.example(1).yearly)
    }

    @Test
    fun personalTimelineExcludesSamplesAndSeparatesReflection() {
        val now = day()
        val yesterday =
            (now - 1)
                .date()
                .atTime(14, 10)
                .atZone(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()
        val original = Entry(question = "例子", source = "材料", kind = Kind.CLOZE, answer = "词")
        val first = Practice.submit(original, Work("词"), 0, yesterday)
        val next = Practice.prepare(first, Transfer("新条件", "新依据", "重新核对", original.version))
        val more = Practice.submit(next, Work("意见", help = Aid.HINT), 1)
        val done = Practice.change(more, more.attempts.last().copy(reflection = Reflection.GOOD))
        val rows =
            StudyLog.collect(
                Shelf(
                    listOf(
                        done,
                        done.copy(sample = true),
                        done.copy(status = SourceStatus.REVOKED),
                    ),
                ),
            )
        assertEquals(2, rows.size)
        assertEquals(1, rows.count(ViewBy.SOLO::accepts))
        assertEquals(1, rows.count(ViewBy.SELF::accepts))
        assertEquals(1, rows.count(ViewBy.HELP::accepts))
        assertEquals(1, rows.count(ViewBy.TRANSFER::accepts))
        assertEquals("自评 · 会了", rows.first().outcome)
        assertEquals(7, StudyLog.week(rows, now).size)
        assertEquals(DayCount(now, 1, 0), StudyLog.week(rows, now).last())
    }
}
