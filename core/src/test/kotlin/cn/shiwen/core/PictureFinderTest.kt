package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class PictureFinderTest {
    @Test
    fun eachHueAndAlpha() {
        for ((i, c) in PictureFinder.colors.withIndex()) {
            val s = PictureFinder.measure(IntArray(1024) { c.second.toInt() })
            assertEquals(ShadeMatch(100, 100, true), s[i])
            assertEquals(1, s.count { it.area > 0 })
        }
        assertEquals(100, PictureFinder.measure(IntArray(1024) { 0x000000ff })[10].area)
        val edge =
            PictureFinder.measure(
                IntArray(1024) {
                    if (it % 32 in 3..28 && it / 32 in 3..28) -1 else 0xff3355ff.toInt()
                },
            )
        assertEquals(100, edge[0].border)
        assertFalse(edge[0].ground)
    }

    @Test
    fun secondaryCourseNeverGrantsAccess() {
        val raw =
            Entry(course = "会计", question = "财报", source = "年度报表。", anchor = Anchor(image = uid()))
        val e = Recall.grant(raw, "原文", listOf(0)).linkCourse(" 审计 ")
        assertNull(Recall.retire(raw, e).permit)
        val f = RecallFilter(course = "审计")
        assertTrue(e.pictureIn(f))
        assertFalse(e.copy(protected = true).pictureIn(f))
        assertFalse(e.copy(hidden = true).pictureIn(f))
        assertFalse(e.copy(reviewSource = true).pictureIn(f))
        assertFalse(e.copy(blockedBy = setOf("旧引用")).pictureIn(f))
        assertFalse(e.pictureIn(f.copy(until = e.created)))
        assertFalse(e.pictureIn(f.copy(category = "PDF")))
        val s = Shelf(items = listOf(e))
        assertEquals(1, Recall.find(s, "年度", false, f).size)
        assertTrue(Recall.find(s, "年度", true, f).isEmpty())
        assertFalse(e.linkCourse("审计", true).pictureIn(f))
        assertTrue(runCatching { e.linkCourse(" 审 计") }.isFailure)
        assertTrue(Recall.find(s, "审计").isNotEmpty())
    }
}
