package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class DashboardTest {
    @Test
    fun sameComparisonNumbersWarnOnlyForRecognisedMeasurements() {
        val x = "去年 3 月销售额为 120 万元；今年 2 月销售额为 120 万元；今年 3 月销售额为 132 万元。请计算环比和同比。"
        assertTrue(Comparison.matchingBases(x))
        assertFalse(Comparison.matchingBases(x.replace("去年 3 月销售额为 120", "去年 3 月销售额为 100")))
        assertFalse(Comparison.matchingBases(x.replaceFirst("万元", "元")))
        assertFalse(Comparison.matchingBases(x.replace("环比", "季节")))
        assertFalse(Comparison.matchingBases("两个数据都是120。", "环比"))
    }

    private val t = day()
    private val recent = Entry(question = "今天的原文", touched = 200)
    private val older = Entry(question = "昨天的复习", touched = 100).plan(Origin.PERSONAL, t)
    private val demo = Lessons.sample(Kind.RATIO).plan(Origin.PERSONAL, t)

    @Test
    fun aDeadlineDoesNotMoveThePreviousQuestion() {
        val s = Shelf(listOf(demo, older, recent))
        assertEquals(recent, s.continuePersonal())
        assertEquals(listOf(older), s.personalDue(t))
        assertTrue(s.personalDue(t - 1).isEmpty())
    }

    @Test
    fun pinnedAndDraftWorkOutrankUnrelatedMaterial() {
        val draft = older.copy(draft = Work("草稿"))
        val s = Shelf(listOf(recent, draft, demo))
        assertEquals(draft, s.continuePersonal())
        assertEquals(recent, s.copy(profile = Profile(pinned = recent.id)).continuePersonal())
    }

    @Test
    fun reschedulingDoesNotReopenCompletedWork() {
        val old = Plan(Origin.STAR, "user", t - 2, t - 1)
        val scheduled = older.copy(plans = older.plans + old).moveDue(t + 4)
        assertEquals(old, scheduled.dueFrom(Origin.STAR))
        assertEquals(t + 4, scheduled.due)
    }

    @Test
    fun sampleOnlyOrArchivedDoesNotBecomePersonalWork() {
        val s = Shelf(listOf(older.archive(), demo), profile = Profile(pinned = demo.id))
        assertNull(s.continuePersonal())
        assertTrue(s.personalDue(t).isEmpty())
    }
}
