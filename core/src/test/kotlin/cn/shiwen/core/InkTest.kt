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
}
