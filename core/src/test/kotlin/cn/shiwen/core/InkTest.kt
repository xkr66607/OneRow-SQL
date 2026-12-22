package cn.shiwen.core

import org.junit.*
import org.junit.Assert.*

class InkTest {
    private val one = InkArea.row(0)
    private val two = InkArea.row(1)

    @Test
    fun eraseOptOutDoesNotExposeOlderLines() {
        val before = InkBook().add("墨色", listOf(1000, 9000))
        val after = before.retain(true).add("蓝色", listOf(2230, 14505)).undo()
        assertEquals(2, after.tick)
        assertEquals(1, after.visible(1).size)
        assertTrue(after.visible(2).isEmpty())
        assertEquals(before, after.retain(false))
        assertTrue(runCatching { before.copy(paused = true).add("墨色", listOf(120023)) }.isFailure)
        assertTrue(runCatching { before.add("墨色", listOf(-35)) }.isFailure)
        assertTrue(runCatching { before.flip(2) }.isFailure)
        assertTrue(runCatching { before.bind(InkArea(0, 930, 500, 200)) }.isFailure)
    }

    @Test
    fun contactInvalidatesOnlyTheAffectedStep() {
        val ref =
            InkBook(mode = "独立训练")
                .bind(one)
                .mark { it.copy(tag = "推导", checked = true, text = "(x+1)^2") }
                .bind(two)
                .mark { it.copy(tag = "推导", checked = true, text = "x^2+1") }
        assertNull(ref.inspect(ref.active!!))
        val done = ref.copy(handed = true)
        assertTrue(done.inspect(done.active!!)!!.title.contains("不相等"))
        assertTrue(runCatching { done.undo() }.isFailure)
        val changed = ref.add("墨色", listOf(InkArea.point(.2f, .25f), InkArea.point(.22f, .32f)))
        assertTrue(changed.steps.first().checked)
        assertFalse(changed.active!!.checked)
        val unclear = done.copy(mode = "边写边查").mark { it.copy(locked = true) }
        assertTrue(unclear.inspect(unclear.active!!)!!.title.contains("核对"))
        val fixed = ref.mark { it.transcribe("x^2+2*x+1").copy(checked = true) }.copy(handed = true)
        assertTrue(fixed.inspect(fixed.active!!)!!.title.contains("未见差异"))
        assertEquals("x^2+1", fixed.active!!.prior.single().text)
        assertTrue(ref.overlaps(two).size == 1)
        assertFalse(ref.bind(InkArea.row(3), true).active!!.checked)
    }

    @Test
    fun viewsOnTheSameLocationDoNotOverwrite() {
        val target =
            InkBook().flip(1).bind(one).mark {
                it.copy(target = "桥梁", lens = "结构受力").observation {
                    it.copy(fact = "三座桥墩", guess = "连续梁")
                }
            }
        val later = target.mark { it.copy(lens = "建筑史").observation { it.copy(fact = "刻有建造时间") } }
        assertTrue(later.active!!.fact().guess.isEmpty())
        assertEquals("连续梁", later.mark { it.copy(lens = "结构受力") }.active!!.fact().guess)
        assertNull(later.flip(0).active)
        assertEquals(2, later.flip(0).flip(1).active!!.notes.size)
    }

    @Test
    fun multirowRefusalAndIndependentRetest() {
        var a = InkBook(mode = "独立训练").bind(one).mark { it.copy(tag = "推导", ask = "中间一项呢？") }
        val id = a.selected
        val raw = "(x+1)^2\n\nx^2+1"
        assertTrue(runCatching { a.splitRows(id, "one") }.isFailure)
        assertTrue(runCatching { a.splitRows(id, "x\n".repeat(9)) }.isFailure)
        assertTrue(runCatching { a.copy(paused = true).splitRows(id, raw) }.isFailure)
        assertTrue(runCatching { a.mark { it.copy(locked = true) }.splitRows(id, raw) }.isFailure)
        a = a.splitRows(id, raw)
        assertEquals(2, a.steps.size)
        assertEquals("中间一项呢？", a.active!!.ask)
        assertEquals("", a.steps.last().ask)
        assertEquals(a.active!!.box.y + a.active!!.box.h, a.steps.last().box.y)
        a =
            a.mark { it.copy(checked = true) }
                .copy(selected = a.steps.last().id)
                .mark { it.copy(checked = true) }
        assertNull(a.inspect(a.active!!))
        a = a.handPaper()
        assertTrue(runCatching { a.mark { it.transcribe("x") } }.isFailure)
        assertTrue(a.inspect(a.active!!)!!.title.contains("不相等"))
        assertTrue(compareHint(a.steps.first()).contains("交叉"))
        a = a.copy(handed = false, mode = "边写边查")
        a = a.mark { it.copy(ignored = a.pairKey(it)) }
        assertEquals("这两行分开记录", a.inspect(a.active!!)!!.title)
        val overlap = a.mark { it.copy(box = one) }
        assertTrue(overlap.inspect(overlap.active!!)!!.title.contains("重叠"))
        a = a.mark { it.transcribe("x^2+2*x+1").copy(checked = true) }
        assertEquals("本次试算未见差异", a.inspect(a.active!!)!!.title)
        assertNull(a.copy(mode = "静默记录").inspect(a.active!!))
        a = a.copy(mode = "独立训练").handPaper()
        assertEquals(listOf("x^2+1", "x^2+2*x+1"), a.active!!.submissions.map { it.text })
        assertTrue(runCatching { a.handPaper().splitRows(a.selected, raw) }.isFailure)
        a =
            a.handPaper()
                .flip(1)
                .bind(one)
                .mark { it.copy(tag = "推导", text = "x+3", checked = true) }
                .handPaper()
        assertEquals("推导起点", a.inspect(a.active!!)!!.title)
    }

    @Test
    fun groupedCentsRefuseUnclearAmount() {
        var a = InkBook(mode = "边写边查").bind(two).mark { it.copy(tag = "分录") }
        a = a.splitRows(a.selected, "借：库存商品 ￥1,000.01\n借 应交税费 60.25\n贷 银行存款 1060.25")
        fun check() = a.inspect(a.steps.last())!!
        for (s in a.steps.drop(1)) a = a.mark(s.id) { it.copy(checked = true) }
        assertEquals("先核对分录行", check().title)
        a = a.mark { it.copy(checked = true) }
        assertTrue(check().detail.contains("0.01 元"))
        a = a.copy(selected = a.steps.last().id)
        for (bad in
            listOf(
                "贷 银行存款 1060.255",
                "贷 银行存款 -1060.26",
                "贷 银行存款 1,060,26",
                "贷 银行存款 $1060.26",
                "贷 银行存款 10 60.26",
            )) {
            a = a.mark { it.transcribe(bad).copy(checked = true) }
            assertEquals("先核对分录行", check().title)
        }
        a = a.mark { it.transcribe("贷 银行存款 1060.26").copy(checked = true) }
        assertEquals("借贷合计相等", check().title)
    }
}
