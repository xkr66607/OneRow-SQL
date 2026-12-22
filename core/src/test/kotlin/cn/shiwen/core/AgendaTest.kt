package cn.shiwen.core

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class AgendaTest {
    private val subject = "访谈研究"
    private val raw = "周五18:00交报告、周一下午3点展示，地点：A309"
    private val today = "2026-12-17"

    private fun accept(t: Term, text: String = raw, b: Basis = Basis()) =
        t.accept(subject, t.suggest(text, subject, today).map { it.copy(checked = true) }, b)

    @Test
    fun deadlineMovesButVoicePresentationDoesNot() {
        val first = accept(Term(), "2031年4月10日19:30提交观察日志").term
        val audio = Basis("录音", from = "voice-episode-1", version = "4.1")
        val both = accept(first, "2031年4月14日下午3点展示观察日志", audio).term
        val (hand, talk) = both.ordered()
        val correction = "提交观察日志提前至2031年4月8日，展示时间不变。"
        val row = both.suggest(correction, subject, today).single()
        assertFalse(row.checked)
        assertEquals(hand.id, row.update)
        assertEquals(hand.time, row.time)
        val moved = accept(both, correction).term
        val (newHand, same) = moved.ordered()
        assertEquals(talk, same)
        assertEquals("", same.basis.single().body)
        assertEquals(audio.from, same.basis.single().from)
        assertEquals("2031-04-08", newHand.date)
        assertEquals(2, newHand.basis.size)
        assertEquals(hand.date, newHand.history.single().date)
        assertTrue(moved.suggest("展示照旧", subject, today).isEmpty())
    }

    @Test
    fun handoffAndRevision() {
        val s = accept(Term()).term
        val (a, b) = s.ordered()
        assertEquals("交付", a.kind)
        assertEquals("展示", b.kind)
        assertEquals(
            listOf("2026-12-18", "18:00", "交报告", "2026-12-21", "15:00", "A309", a.id),
            listOf(a.date, a.time, a.title, b.date, b.time, b.place, b.prereq),
        )
        val dup = accept(s, raw, Basis(type = "录音", from = "m0", version = "v1"))
        assertEquals(2, dup.merged)
        assertEquals(2, dup.term.tasks.size)
        assertEquals(dup.term.tasks, accept(dup.term).term.tasks)
        val changed = accept(dup.term, "展示改到下周二9:30")
        assertEquals(1, changed.changed)
        val (x, y) = changed.term.ordered()
        assertEquals(dup.term.ordered()[0], x)
        assertEquals("2026-12-22", y.date)
        assertEquals("A309", y.place)
        assertEquals("2026-12-21", y.history.single().date)
        assertEquals(a.id, y.prereq)
        assertEquals(listOf(x), changed.term.alarms(x.due() - 3600000, today))
        assertTrue(changed.term.copy(alarms = false).alarms(x.due(), today).isEmpty())
    }

    @Test
    fun ambiguousNotice() {
        assertEquals("", Agenda.proposals("2月30日交论文", today).single().date)
        assertTrue(runCatching { accept(Term(), "下月底交作业") }.isFailure)
        assertEquals("20:30", Agenda.proposals("明晚8点半预习", today).single().time)
        assertTrue(Agenda.proposals("周一9点考试", today).single().reason.contains("上下午"))
        assertTrue(
            runCatching { Term().accept(subject, Term().suggest(raw, subject, today)) }.isFailure,
        )
    }

    @Test
    fun seriesAndClashes() {
        val t = accept(Term(), "每周五19:00读文献").term
        assertEquals(4, accept(t, "每周五19:00读文献").term.tasks.size)
        val (a, b, c, d) = t.ordered()
        val withDone = t.set(c.copy(done = 1))
        val moved =
            withDone.reschedule(b.id, b.edit().copy(date = "2026-12-26", time = "20:00"), true)
        assertEquals(listOf(a.date, "2026-12-26", "2027-01-09"), moved.ordered().map { it.date })
        assertEquals(
            d.date,
            withDone
                .reschedule(b.id, b.edit().copy(date = "2026-12-26"), false)
                .ordered()
                .last()
                .date,
        )
        assertEquals(1, t.conflicts(b.edit().copy(time = "18:45")).size)
        assertTrue(t.conflicts(b.edit().copy(time = "19:30")).isEmpty())
        val ics =
            Agenda.calendar(
                t.set(a.copy(title = "访谈".repeat(39) + "\r\nBEGIN:VALARM,分号;")),
                ZoneId.of("Asia/Shanghai"),
            )
        assertTrue(ics.contains("DTSTART:20261218T110000Z"))
        assertTrue(ics.contains("UID:" + a.id + "@shiwen.local"))
        assertFalse(ics.contains("\r\nBEGIN:VALARM"))
        assertTrue(ics.lines().all { it.toByteArray().size <= 75 })
    }

    @Test
    fun focusWithOrWithoutMemory() {
        val t = Term(focus = ClockRun(target = "访谈", length = 60000, started = 10000))
        val paused = t.focus!!.pause(20000)
        assertEquals(10000L, paused.elapsed(31000))
        assertTrue(t.finish(true, 59000).sessions.isEmpty())
        val x =
            t.copy(memory = true, focus = paused.copy(started = 40000))
                .finish(false, 55000)
                .sessions
                .single()
        assertEquals(25000L, x.spent)
        assertFalse(x.onTrack)
    }
}
