package cn.shiwen.study

import androidx.compose.ui.text.style.BaselineShift
import org.junit.Assert.*
import org.junit.Test

class CourseNotationTest {
    @Test
    fun sourceAndRangesDoNotMoveWithTheSuperscripts() {
        val raw = "📌 ∫₀^∞ e^(−2t)dt，aᵢ^kᵢ，0.6^|k|，K^α，e^0.909"
        val display = courseNotation("calculus", raw)
        assertEquals(raw, display.text)
        assertEquals(raw.indexOf('^'), display.spanStyles.first().start)
        val raised =
            display.spanStyles.filter { it.item.baselineShift == BaselineShift.Superscript }
        assertEquals(
            listOf("∞", "(−2t)", "kᵢ", "|k|", "α", "0.909"),
            raised.map { display.subSequence(it.start, it.end).text },
        )
        assertEquals("e^(−2t)", display.subSequence(raw.indexOf("e^"), raw.indexOf("dt")).text)
        assertTrue(courseNotation("calculus", "x^(n+1，^").spanStyles.isEmpty())
        assertTrue(courseNotation("programming", "a^n，r^2，b^(m+n)").spanStyles.isEmpty())
    }
}
