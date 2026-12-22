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

    private val terrain =
        Json.decodeFromString<DegreeProfile>(
            File(source.parentFile, "degree-places.json").readText(),
        )

    @Test
    fun pageReferencesAreVersionAndRowSpecific() {
        assertEquals(2, degreeSourcePage("成绩单 第 ２ 页"))
        assertEquals(9, degreeSourcePage("页9"))
        assertEquals(1, degreeSourcePage("本人记录"))
        val ref =
            DegreeProof("earned", 2, 2, degreePdfVersion("%PDF-2.0 first".encodeToByteArray()))
        assertNotEquals(ref.version, degreePdfVersion("%PDF-2.0 revised".encodeToByteArray()))
        assertThrows(IllegalArgumentException::class.java) {
            degreePdfVersion("wrong format".encodeToByteArray())
        }
        val marked = terrain.withProof("earned", 2, ref)
        assertEquals(marked, codec.decodeFromString<DegreeProfile>(codec.encodeToString(marked)))
        assertThrows(IllegalArgumentException::class.java) { marked.copy(pdf = listOf(ref, ref)) }
        assertEquals(listOf(ref), marked.retainedProofs(marked.copy(focus = "新兴趣")))
        assertTrue(
            marked
                .retainedProofs(marked.copy(earned = marked.earned.replace("地形基础", "替换原文")))
                .isEmpty(),
        )
        assertTrue(marked.retainedProofs(marked.copy(cohort = "2028")).isEmpty())
        assertTrue(marked.retainedProofs(marked.blankFork()).isEmpty())
        assertTrue(marked.withProof("earned", 2, null).pdf.isEmpty())
        assertThrows(IllegalArgumentException::class.java) { marked.withProof("offers", 2, ref) }
    }

    @Test
    fun explicitExceptionsAndMakeups() {
        val m = hours("周一08:00-09:40单［1-16；停3/7］+周日10:00-11:00[3]")
        assertEquals(listOf(listOf(1, 5, 9, 11, 13, 15), listOf(3)), m.map { it.weeks.toList() })
        assertFalse(overlap(m, hours("周一09:10-11:40[3]")))
        assertTrue(overlap(m, hours("周一09:10-11:40[5]")))
        assertTrue(overlap(m, hours("周日10:10-10:30[3]")))
        assertFalse(overlap(m, hours("周日10:10-10:30双[1-8]")))
        listOf("[7-2]", "[0]", "[54]", "单[2]", "[1-4;停9]", "[1;停1]", "[2-]", "[3]+错误时间").forEach {
            assertTrue(it, hours("周五10:00-11:00" + it).isEmpty())
        }
    }

    @Test
    fun transferringRequiresFreshRecognition() {
        val pending = terrain.copy(earned = terrain.carryGrades())
        assertEquals(300, terrain.audit().quotas.single().got)
        val r = pending.audit()
        assertTrue(r.errors.isEmpty())
        assertEquals(2, r.quotas.single().row)
        assertEquals(0, r.quotas.single().got)
        assertEquals(listOf(2, 3), r.credits.map { it.row })
        assertTrue(r.credits.all { it.key == "P0" && it.form == "转专业" })
        assertTrue("先修待确认 G0" in r.rank(pending).single { it.offer.code == "RS" }.why)
        val accepted = pending.copy(earned = pending.earned.replace("转专业,成绩单第2页", "已确认,院系认定书4页,G0"))
        assertEquals(300, accepted.audit().quotas.single().got)
        assertTrue(accepted.audit().rank(accepted).single { it.offer.code == "RS" }.why.isEmpty())
        assertFalse(
            terrain.copy(earned = terrain.earned.replace(',', '\t')).carryGrades().contains("G0"),
        )
    }

    @Test
    fun enrolledBlocksButNeverBecomesAProposalOrAnEarnedCourse() {
        val r = terrain.audit()
        assertTrue(r.errors.isEmpty())
        assertEquals(7, r.offers.size)
        val (enrolled, same, freed) = r.offers
        assertNotEquals(enrolled.id, same.id)
        assertTrue(enrolled.enrolled)
        assertFalse("J01" in r.passed)
        val fixed = terrain.copy(locked = listOf(freed.id))
        val rs = r.rank(fixed)
        assertEquals(enrolled.id, rs.first().offer.id)
        assertFalse(rs.first().lock)
        assertTrue("同课不同班 · 吕 甲班 A210" in rs.single { it.offer.id == same.id }.why)
        assertTrue("时间冲突 · 地理测绘 吕 甲班 A210" in rs.single { it.offer.code == "Z1" }.why)
        assertEquals(listOf(freed.id), r.plan(fixed))
        assertEquals(listOf(freed.id), r.plan(fixed.copy(locked = listOf(enrolled.id, freed.id))))
        val pending = fixed.copy(earned = terrain.carryGrades())
        assertEquals(listOf(freed.id, r.offers.last().id), pending.audit().plan(pending))
        assertEquals(listOf(freed.id, r.offers[5].id), r.plan(fixed.copy(focus = "栅格")))
        val absent = fixed.copy(offers = fixed.offers.replace("录取表第2页", "-"))
        val row = absent.audit().rank(absent).single { it.offer.id == enrolled.id }
        assertFalse(row.offer.enrolled)
        assertTrue("缺少开课依据" in row.why)
        assertEquals(
            1,
            fixed.copy(offers = fixed.offers.replace("乙班 B201", "甲班 A210")).audit().errors.size,
        )
    }
}
