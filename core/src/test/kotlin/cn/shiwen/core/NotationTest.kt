package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class NotationTest {
    @Test
    fun repeatCountsLookOnlyAtAttemptsAtThisCue() {
        val t =
            java.time.LocalDate.of(2026, 5, 7)
                .atTime(12, 0)
                .atZone(java.time.ZoneId.systemDefault())
        fun at(days: Long, index: Int = 0, help: Boolean = false) =
            WordCheck(index, help, true, "cloze", t.plusDays(days).toInstant().toEpochMilli())
        val r =
            KeywordReview(
                listOf(WordGap(0, 1), WordGap(1, 2)),
                log = listOf(at(3), at(3), at(2, 1), at(1, help = true), at(0), at(0, help = true)),
            )
        assertEquals("未用提示写对的记录中，同日重答 2 次，跨日首答 1 次。", r.repeatSummary())
        assertEquals("", r.copy(log = listOf(at(0), at(1))).repeatSummary())
    }

    private fun match(expected: String, input: String): Boolean {
        val gap = WordGap(2, 2 + expected.length)
        val review = KeywordReview(listOf(gap), typed = input)
        return review.evaluate("填 $expected。").log.single().right
    }

    @Test
    fun symbolsAndFullWidthRecall() {
        for ((source, typed) in
            listOf(
                "x²" to "x^2",
                "x₂" to "x_2",
                "v⁻¹" to "v^(-1)",
                "n−1" to "n-1",
                "H₂O" to "H_2O",
                "VALUE" to "ｖａｌｕｅ",
                "x²³" to "x^(23)",
                "X^4" to "Ｘ＾４",
            )) {
            assertTrue(source, match(source, typed))
            assertTrue(typed, match(typed, source))
        }
        for ((source, typed) in
            listOf(
                "x²" to "x2",
                "x²" to "x₂",
                "x₂" to "x2",
                "23" to "2³",
                "H₂O" to "H2O",
                "X²" to "x^2",
                "x²3" to "x²³",
                "H₂O" to "h_2o",
                "tⁿ" to "tn",
            )) assertFalse(source, match(source, typed))
    }

    @Test
    fun exponentIsACompleteSuggestion() {
        val source = "① 考察 Σₙ₌₁^∞(−1)^(n−1)/√n。"
        val choices = KeywordReview.terms(source).map { source.substring(it.begin, it.end) }
        assertEquals(listOf("n−1", "(−1)^(n−1)", "√n"), choices.take(3))
        assertTrue(choices.intersect(setOf("考察", "Σₙ", "1", "n")).isEmpty())
    }

    @Test
    fun noSuperscriptInNumbers() {
        fun curve(x: String, b: String) =
            LabMath.calculate(LabInput(ExperimentMode.CURVE, listOf(x, "０", b, "１")))
        for (s in listOf("2²", "2₂", "2①", "²", "₁", "⑪", "1/2³", "³/₂")) {
            assertNull(s, LabChecks.number(s))
            assertTrue(s, runCatching { curve("x", s) }.isFailure)
        }
        assertEquals(-0.5, LabChecks.number("−１ ／ ２")!!, 1e-9)
        assertEquals(curve("x^2", "3").summary, curve("x²", "３").summary)
        assertTrue(runCatching { curve("x₂", "3") }.isFailure)
    }
}
