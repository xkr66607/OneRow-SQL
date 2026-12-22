package cn.shiwen.core

import java.time.Instant
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class PaperStatusTest {
    private val doi = "10.5555/focus.2"
    private val base = WatchedPaper(doi, "row", "revision")
    private val today = Instant.parse("2027-03-05T00:00:00Z").toEpochMilli()
    private val flag =
        """{"DOI":"10.5555/note","type":"retraction","source":"retraction-watch","updated":{"date-parts":[[2025,1,3]]}}"""

    private fun raw(changes: String = "", key: String = doi, date: String = "2025-01-05") =
        """{"status":"ok","message-type":"work","message":{"DOI":"$key","title":["公开文献"],"abstract":"NEVER_KEEP","indexed":{"date-time":"${date}T00:00:00Z"}$changes}}"""
            .encodeToByteArray()

    private fun facts(changes: String = "") = PaperStatus.parse(raw(changes), doi)

    private val tagged by lazy { facts(""","updated-by":[$flag,$flag]""") }

    @Test
    fun exactDoiWithoutQueries() {
        assertEquals(
            "10.1016/s0140-6736(97)11096-0",
            PaperStatus.name(" https://doi.org/10.1016/S0140-6736(97)11096-0 "),
        )
        assertEquals("https://api.crossref.org/works/$doi", PaperStatus.url("DOI: 10.5555/FOCUS.2"))
        listOf(
                "10.5555/../a",
                "10.5555/n/./x",
                "10.5555/x//v",
                "10.5555/foo%2Fdata",
                "10.5555/x#test",
                "https://doi.org.invalid/$doi",
                "$doi?private=1",
                "10.5555/文献",
                "$doi\n$doi",
            )
            .forEach { s ->
                assertEquals("", PaperStatus.name(s))
                assertThrows(IllegalArgumentException::class.java) { PaperStatus.url(s) }
            }
    }

    @Test
    fun correctionDirectionAndDataMinimization() {
        assertEquals(1, tagged.changes.size)
        assertEquals("2025-01-03", tagged.changes.first().date)
        assertTrue(tagged.risk)
        val notice = facts(""","update-to":[$flag]""")
        assertFalse(notice.risk)
        assertTrue(notice.label.contains("本篇是更新通知"))
        assertTrue(facts().label.contains("状态仍未知"))
        assertFalse(codec.encodeToString(tagged).contains("NEVER_KEEP"))
    }

    @Test
    fun invalidAndMismatchedWork() {
        val examples =
            listOf(
                raw(key = "10.5555/wrong"),
                raw(""","updated-by":null"""),
                raw(""","update-to":[{}]"""),
                raw(date = "2023-02-31"),
                raw(""","updated-by":[${flag.replace("2025,1,3","2025,2,29")}]"""),
                byteArrayOf(),
                ByteArray(PaperStatus.LIMIT + 1),
            )
        examples.forEach { b ->
            assertThrows(IllegalArgumentException::class.java) { PaperStatus.parse(b, doi) }
        }
    }

    @Test
    fun repeatedFactsPreserveHistory() {
        val a = base.received(tagged, true, today).choose(today, today + 1)
        val b = a.received(tagged, true, today + PaperStatus.DAY)
        assertEquals(1, b.copies.size)
        assertEquals(today + PaperStatus.DAY, b.success)
        assertEquals(today, b.chosen)
        assertThrows(IllegalArgumentException::class.java) { a.choose(12, today + 3) }
    }

    @Test
    fun oldOrConflictingResponseCannotSupplantBaseline() {
        val a = base.received(tagged, true, today).choose(today, today + 1)
        val b = a.received(facts(), true, today + 4)
        assertTrue(b.risks(today + 5).any { "同一索引时间" in it })
        val c = b.received(PaperStatus.parse(raw(date = "2024-10-08"), doi), false, today + 6)
        assertEquals(b.success, c.success)
        assertTrue(c.copies.first().older)
        val back = c.choose(today + 4, today + 7)
        assertEquals(3, back.copies.size)
        assertTrue(back.risks(today + 7).any { "历史含撤稿" in it })
    }

    @Test
    fun optedInActiveEditionOnly() {
        val a = base.received(facts(), true, today)
        assertFalse(a.due(today + PaperStatus.DAY))
        val daily = a.copy(daily = true)
        assertFalse(daily.due(today + PaperStatus.DAY - 1))
        assertTrue(daily.due(today + PaperStatus.DAY))
        val issue = daily.failed("断网", today + PaperStatus.DAY)
        assertEquals(a.copies, issue.copies)
        assertEquals(today, issue.success)
        assertTrue(issue.risks(today + 2 * PaperStatus.DAY).any { "过期" in it })
        assertNotNull(a.option(listOf(DoiOption("row", "revision", "依据"))))
        assertNull(a.option(listOf(DoiOption("row", "changed", "依据"))))
        assertNotEquals(a.key, a.copy(row = "other").key)
    }

    @Test
    fun conflictingDirections() {
        val both = facts(""","updated-by":[$flag],"update-to":[$flag]""")
        assertTrue(base.received(both, false, today).risks(today).any { "两个方向" in it })
        assertThrows(IllegalArgumentException::class.java) {
            base.received(both.copy(doi = "10.5555/other"), true, today)
        }
    }
}
