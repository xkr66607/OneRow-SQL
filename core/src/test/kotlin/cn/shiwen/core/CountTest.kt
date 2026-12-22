package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class CountTest {
    @Test
    fun twoFasterAndSlower() {
        val e = FieldSheet.example()
        val m = e.measure()!!
        assertEquals(listOf(2.0, 3.0), m.pairs[0])
        assertEquals(listOf(9.0, 10.0), m.pairs[1])
        assertEquals(listOf(60.0 / 9.0, 48.0 / 9.0), m.pairs[2])
        assertEquals(listOf(5.5, 6.5), m.pairs[3])
        assertTrue(m.reversal)
        assertEquals("更低", m.result)
        assertEquals("更高", m.fixed)
        assertFalse(e.copy(condition = "晴", events = "2", seconds = "60").validReading)
        assertThrows(IllegalArgumentException::class.java) { e.checkGuess() }
    }

    @Test
    fun missedNotZero() {
        var w = FieldSheet()
        for ((count, seconds) in listOf(3 to 90, 27 to 180, 9 to 180, 15 to 90)) {
            w =
                w.copy(events = count.toString(), seconds = seconds.toString(), condition = "正向进门")
                    .record()
        }
        w = w.copy(guess = "更高").checkGuess().copy(why = "两组观察时长比例不同").save()
        val old = w.output(0)
        val summary = w.summary(0)
        assertEquals(w, w.save())
        assertFalse(w.copy(why = "改", condition = "新", events = "1", seconds = "60").validReading)
        w = w.copy(cell = 0, skip = true, reason = "大雨中断").record()
        assertNull(w.measure())
        assertFalse(w.copy(seconds = "60", condition = "雨后").validReading)
        w = w.copy(seconds = "60", events = "0", condition = "雨后").record()
        assertEquals(0, w.active()[0]!!.events)
        assertEquals(0.0, w.measure()!!.pairs[0][0], 0.0)
        assertFalse(w.revealed)
        val later = w.copy(guess = "更低").checkGuess().copy(weight = 0, why = "个人笔记").save()
        assertEquals(summary, later.summary(0))
        val report = later.summary(1)
        assertTrue("补测了甲时段一" in report && "4.5 / 6.5" in report && "9 / 10" in report)
        assertFalse(listOf("北门", "南门", "大雨", "正向", "平峰", "雨后", "个人笔记", "人次").any { it in report })
        val edited = later.copy(weight = 100, why = "只改假设").save()
        assertTrue("没有新增有效观察" in edited.changes(2))
        val x = codec.decodeFromString<LabNote>(codec.encodeToString(LabNote(field = w)))
        assertEquals(old, x.field!!.output(0))
    }

    @Test
    fun limits() {
        val x = FieldSheet(events = "3", seconds = "60", condition = "晴")
        assertTrue(x.validReading)
        for (t in
            listOf(
                x.copy(a = x.b),
                x.copy(unit = ""),
                x.copy(early = x.late),
                x.copy(seconds = "9"),
                x.copy(seconds = "3601"),
                x.copy(condition = ""),
                x.copy(skip = true),
            )) assertFalse(t.validReading)
        val zero =
            FieldSheet.example().let {
                it.copy(history = it.history.map { row -> row.copy(events = 0) })
            }
        assertFalse(zero.measure()!!.reversal)
        assertEquals("相同", zero.measure()!!.fixed)
    }
}
