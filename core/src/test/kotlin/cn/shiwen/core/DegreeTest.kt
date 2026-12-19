package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DegreeTest {
    private val source =
        File(
            listOf(File("."), File("..")).first { File(it, "web/tests").isDirectory },
            "web/tests/degree-exercise.json",
        )
    private val d = Json.decodeFromString<DegreeProfile>(source.readText())

    @Test
    fun repeatTransferAndConflict() {
        val a = d.audit()
        assertTrue(a.errors.isEmpty())
        assertTrue(d.ready(a))
        assertEquals(listOf(300, 0), a.quotas.map { it.got })
        assertEquals(listOf(250, 600), a.quotas.map { it.missing })
        assertEquals(1, a.credits.count { it.accepted })
        assertEquals(2, a.credits.count { it.flags.any { v -> "冲突" in v } })
        assertEquals(setOf("M1", "M2"), a.passed)
        assertEquals("2.5", points(a.quotas.first().missing))
        val b = d.copy(earned = d.earned + "\nＭ１,高数,3,必修,已确认,页5,A2").audit()
        assertTrue(b.passed.isEmpty())
        assertEquals(0, b.quotas.first().got)
        assertTrue(
            d.copy(rules = "#只有注释\n", earned = "", offers = "").let { !it.ready(it.audit()) },
        )
    }

    @Test
    fun oneTeacherPerClassAndPrerequisites() {
        val a = d.audit()
        val top = a.rank(d).first().offer
        assertEquals("甲", top.teacher)
        val fixed = d.copy(locked = listOf(top.id), focus = "写作")
        val r = a.rank(fixed)
        assertEquals("甲", r.first().offer.teacher)
        assertTrue("同课不同班" in r.first { it.offer.teacher == "乙" }.why.single())
        assertTrue("时间冲突" in r.first { it.offer.teacher == "丙" }.why.single())
        assertTrue(r.first { it.offer.teacher == "丁" }.why.isEmpty())
        assertEquals(3, r.first { it.offer.teacher == "戊" }.why.size)
        assertEquals(
            listOf("甲", "丁"),
            a.plan(fixed).map { key -> a.offers.first { it.id == key }.teacher },
        )
        assertFalse(overlap(hours("周一08:00-09:00"), hours("周一09:00-10:00")))
        assertEquals(0, hours("周六12:60-13:00").size)
        assertTrue(overlap(hours("周天8:00-9:00双"), hours("周一13:00-14:00+星期日08:00~09:00")))
    }

    @Test
    fun cohortsNeverMergeMarks() {
        val new =
            d.blankFork().copy(cohort = "2027", offers = d.offers.lines()[1].replace("抽样", "抽样+访谈"))
        assertNotEquals(d.id, new.id)
        assertTrue(new.audit().passed.isEmpty())
        val a = d.audit().offers.first()
        val b = new.audit().offers.single()
        assertEquals(listOf("抽样"), a.shared(b))
        assertEquals(listOf("编程实验"), a.distinct(b))
        assertEquals(listOf("访谈"), b.distinct(a))
    }
}
