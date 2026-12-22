package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class SubstitutionTest {
    private val formula = "u=2x+1，x:0→2"
    private val copied = "u:0→2"

    private fun paper(first: String = formula, second: String = copied) =
        InkBook(mode = "边写边查")
            .add("墨色", listOf(1000, 9000))
            .bind(InkArea.row(0))
            .mark { it.copy(tag = "推导", text = first, checked = true) }
            .bind(InkArea.row(1))
            .mark { it.copy(tag = "推导", text = second, checked = true) }

    private fun InkBook.result() = requireNotNull(inspect(requireNotNull(active)))
    private fun InkBook.check() = substitution(requireNotNull(active))
    private fun InkBook.disagree() = mark { it.copy(ignored = pairKey(it)) }

    @Test
    fun diagnoseThenCorrectOnlyTheSecondLine() {
        val a = paper()
        val first = a.steps.first()
        assertEquals("已读到换元式", a.inspect(first)!!.title)
        assertEquals("换元后沿用了原上下限", a.result().title)
        assertEquals(first, a.check()!!.previous)
        assertTrue(a.check()!!.canRevert && a.check()!!.mismatch)
        assertTrue(a.result().detail.contains("2×(0)+1"))
        assertTrue(a.result().detail.contains("2×(2)+1"))
        assertFalse(a.result().detail.contains("1→5"))
        val corrected = a.mark { it.transcribe("u:1→5").copy(checked = true) }
        assertEquals("换元上下限相符", corrected.result().title)
        assertFalse(corrected.check()!!.canRevert || corrected.check()!!.mismatch)
        assertEquals(first, corrected.steps.first())
        assertEquals(a.strokes, corrected.strokes)
        assertEquals(listOf(CorrectedLine(copied, 1)), corrected.active!!.prior)
        assertEquals(corrected, codec.decodeFromString<InkBook>(codec.encodeToString(corrected)))
    }

    @Test
    fun keepDirectionAndOnlyIdentifyTheAffectedEndpoint() {
        val decreasing = "t=-3*x+4，x从-1到2"
        assertEquals("换元上下限相符", paper(decreasing, "t:7→-2").result().title)
        assertEquals("先核对两端的顺序", paper(decreasing, "t:-2→7").result().title)
        val high = paper(decreasing, "t从7到2").result()
        assertTrue(high.detail.contains("原上限 x = 2"))
        assertTrue(high.detail.contains("-3×(2)+4"))
        assertFalse(high.detail.contains("原下限"))
        val low = paper(decreasing, "t:1→-2").result()
        assertTrue(low.detail.contains("-3×(-1)+4"))
        assertFalse(low.detail.contains("原上限"))
        listOf(
            " t ＝ −３ × x ＋ ４ ； x ： ２ -> −１ " to " t 从 －２ 到 ７ ",
            "u=x,x:3→0" to "u:3→0",
            "u=+x-2,x:0→-3" to "u:-2→-5",
            "u=-x^2+3,x:-2→0" to "u:-1→3",
            "u=x²,x:0→1" to "u:0→1",
            "t=999x²+999,x:0→999" to "t:999→997003998",
            "t=-999*x^2-999,x:-999→0" to "t:-997003998→-999",
        ).forEach { (a, b) -> assertEquals(a, "换元上下限相符", paper(a, b).result().title) }
    }

    @Test
    fun checkNoMoreThanTheAvailableEvidence() {
        for (value in listOf("u:1→4", "u:0→1")) {
            val a = paper("u=x²，x:-1→2", value)
            assertEquals("先核对单调区间", a.result().title)
            assertFalse(a.check()!!.mismatch || a.check()!!.canRevert)
        }
        listOf(
            "u=0x+1,x:0→2", "u=x³,x:0→2", "u=2*x^3,x:0→2", "u=x+1",
            "u=1000x,x:0→2", "u=x-1000,x:0→2", "u=x,x:-1000→2",
            "u=1 2x,x:0→2", "u=1　2x,x:0→2", "u=sin(x),x:0→2", "u=2x+1,t:0→2",
        ).forEach { text ->
            val a = paper(first = text)
            assertNull(a.check()?.previous)
            assertFalse(a.result().title.contains("相符"))
            assertFalse(a.result().title.contains("不相等"))
        }
        for (line in listOf("t:0→2", "x:0→2", "u:1.5→2", "u:0→1000000001", "u:-1000000001→0", "u:0→2？")) {
            val a = paper(second = line)
            assertFalse(a.check()!!.mismatch || a.check()!!.canRevert)
            assertNotEquals("换元上下限相符", a.result().title)
        }
        assertEquals("两行变量不同", paper(second = "t:1→5").result().title)
        assertEquals("先确认用哪个变量代入", paper(second = "x:0→2").result().title)
    }

    @Test
    fun returnToOriginalVariableIsAnExplicitAlternative() {
        for (line in listOf("换回x，x:0→2", "我打算换回原变量再代入", "我会先换回 x")) {
            val a = paper(second = line)
            assertEquals("换回原变量再代入", a.result().title)
            assertFalse(a.check()!!.mismatch)
        }
        assertEquals("换回后再查原界", paper(second = "换回x，x:2→0").result().title)
        val a = paper()
        val back = a.mark { it.copy(ask = "我打算换回原变量再代入。") }
        assertEquals("换回原变量再代入", back.result().title)
        assertFalse(back.check()!!.canRevert)
        for (ask in listOf("", "我不打算换回原变量再代入", "我打算换回原变量再代入？", "先换回x?", "如果换回x呢")) {
            assertTrue(back.mark { it.copy(ask = ask) }.check()!!.mismatch)
        }
    }

    @Test
    fun dismissalBelongsOnlyToBothConfirmedVersions() {
        val dismissed = paper().disagree()
        assertEquals("换回原变量再代入", dismissed.result().title)
        assertTrue(dismissed.check()!!.canRevert)
        assertTrue(dismissed.mark { it.copy(ignored = "") }.check()!!.mismatch)
        val first = dismissed.steps.first()
        val changed = dismissed.mark(first.id) { it.transcribe("u=3x+1，x:0→2") }
        assertNull(changed.check()?.previous)
        val confirmed = changed.mark(first.id) { it.copy(checked = true) }
        assertTrue(confirmed.check()!!.mismatch)
        assertNotEquals(confirmed.active!!.ignored, confirmed.pairKey(confirmed.active!!))
        val rewritten = dismissed.mark(first.id) { it.copy(checked = false) }
            .mark(first.id) { it.transcribe("u=x-3，x:0→2").copy(checked = true) }
        assertEquals(first.version, rewritten.steps.first().version)
        assertEquals("", rewritten.active!!.ignored)
        assertTrue(rewritten.check()!!.mismatch)
        val fixed = dismissed.mark { it.transcribe("u:1→5").copy(checked = true) }
        assertEquals("", fixed.active!!.ignored)
        assertEquals("换元上下限相符", fixed.result().title)
    }

    @Test
    fun onlyAdjacentConfirmedAndVisibleLinesAreCompared() {
        val a = paper()
        val first = a.steps.first()
        for (b in listOf(
            a.copy(mode = "静默记录"), a.copy(paused = true), a.copy(mode = "独立训练"),
        )) {
            assertNull(b.inspect(b.active!!))
            assertNull(b.check())
        }
        for (b in listOf(
            a.mark { it.copy(checked = false) }, a.mark { it.copy(locked = true) },
            a.mark(first.id) { it.copy(locked = true) }, a.mark(first.id) { it.copy(tag = "分录") },
            a.mark { it.copy(box = first.box) }, a.mark { it.copy(page = 1) },
        )) assertNull(b.check()?.previous)
        val handed = a.copy(mode = "独立训练").handPaper()
        assertTrue(handed.check()!!.mismatch)
        assertTrue(runCatching { handed.disagree() }.isFailure)
        assertEquals("找到一处不相等", paper("(x+1)^2", "x^2+1").result().title)
        assertEquals("本次试算未见差异", paper(second = "x+1=1+x").result().title)
    }
}
