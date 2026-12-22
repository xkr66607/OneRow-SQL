package cn.shiwen.core

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ClassOutlineTest {
    private val index =
        listOf(
            UnitHeading(
                "1",
                "上",
                "first",
                listOf(SectionHeading("1.7", "极限", false), SectionHeading("1.8", "连续", false)),
            ),
            UnitHeading(
                "5",
                "下",
                "second",
                listOf(
                    SectionHeading("5.1", "极限", true),
                    SectionHeading("5.2", "积分公式", false),
                    SectionHeading("5.3", "换元", false),
                ),
            ),
            UnitHeading("12", "级数", "second", listOf(SectionHeading("12.3", "幂级数", false))),
        )
    private val saved =
        CourseJoin(
            course = "calculus",
            school = "北校",
            term = "秋",
            major = "会计",
            alias = "数学乙",
            edition = "八版",
            outlineVersion = "1",
        )

    @Test
    fun separatePublishedNoticeFromPersonalNotesAndOtherClasses() {
        val r = saved.copy(source = "教师通知 12 月 18 日", notice = "考试时间：2026年12月30日\n考试范围：1.8、5.2。")
        fun see(row: CourseJoin, n: Int = 22) =
            examEvidence(
                row,
                "calculus",
                "1",
                index,
                java.time.LocalDate.of(2026, 12, n),
                "1.8、5.2、12.3",
            )
        assertEquals("本班通知列在下周", see(r).headline)
        assertEquals("2026-12-28 至 2027-01-03", see(r).window)
        assertEquals(listOf("12.3"), see(r).extra)
        assertEquals(listOf("1.8", "5.2"), see(r).sections)
        assertEquals(see(r).headline, see(r, 27).headline)
        assertEquals("通知日期不在下周", see(r, 28).headline)
        for (bad in
            listOf(
                r.copy(source = ""),
                r.copy(outlineVersion = "0"),
                r.copy(notice = "2026年12月30日发布。期末考试范围：5.2。"),
                r.copy(notice = "考试时间：2026-02-30\n考试范围：1.8。"),
                r.copy(notice = r.notice + "\n另有 5.2 不考"),
                r.copy(notice = r.notice + "\n考试范围：12.3"),
                r.copy(notice = r.notice + "\n考试日期：2026年12月31日"),
                r.copy(notice = "第 3 讲：1.8、5.2"),
            )) assertEquals("目前无法确认下周考什么", see(bad).headline)
        assertTrue(see(r.copy(course = "physics")).evidence.isEmpty())
        assertTrue(see(r.copy(active = false)).evidence.isEmpty())
    }

    @Test
    fun explicitScopeIsLosslessAndDeduplicated() {
        val lines = syllabusRows("12月8日\n第 3 讲：1.8、5.2、补充讲义\n补考时间：12:30\n第九周：５．２，幂级数")
        val p = classPlan("1", index, saved.copy(outline = lines))
        assertTrue(p.ready)
        assertEquals(listOf("1.8", "5.2", "12.3"), p.sections.toList())
        assertEquals(listOf("补充讲义"), p.missing)
        assertEquals(listOf("1", "5", "12"), p.chapters)
        assertEquals(2, p.meetings.size)
        assertTrue(p.meetings.all { "5.2" in it.sections })
    }

    @Test
    fun bothWholeChaptersAndRanges() {
        val p =
            classPlan(
                "1",
                index,
                saved.copy(chapters = listOf("1"), outline = "第一讲：第1章、1.8、5.1–5.3、5.3-5.1、极限"),
            )
        assertEquals(5, p.sections.size)
        assertEquals(listOf("5.3-5.1", "极限"), p.missing)
    }

    @Test
    fun noWideningForStaleOrMissing() {
        assertFalse(classPlan("2", index, saved.copy(outline = "5.1")).ready)
        assertFalse(classPlan("1", index, saved.copy(outline = "16.1")).ready)
        assertFalse(classPlan("1", index, saved.copy(outline = "12:30")).ready)
        assertFalse(classPlan("1", index, null).active)
        assertTrue(
            classPlan("1", index, CourseJoin(course = "calculus", chapters = listOf("1"))).ready,
        )
    }

    @Test
    fun twoClassesSurviveRoundTripAndNeverReuseEachOthersDraft() {
        val a = saved.copy(at = 123, outline = "第1讲：1.8")
        val b = saved.copy(at = 124, id = uid(), term = "春", outline = "5.2")
        val w =
            codec.decodeFromString<Workbook>(codec.encodeToString(Workbook(joins = listOf(a, b))))
        assertEquals(b, w.joinFor("calculus"))
        assertEquals(setOf("5.2"), classPlan("1", index, w.joinFor("calculus")).sections)
        assertEquals(setOf("1.8"), classPlan("1", index, w.joins.first()).sections)
        assertFalse(sameClassForm("class:" + a.id, "class:" + b.id))
        assertFalse(sameClassForm("class:" + a.id, "custom"))
        assertTrue(sameClassForm("class:" + a.id, "class:" + a.id))
    }
}
