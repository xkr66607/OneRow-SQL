package cn.shiwen.core

import java.io.File
import org.junit.*
import org.junit.Assert.*

class VolumeTest {
    private val root = listOf(File("."), File("..")).first { File(it, "web/tests").isDirectory }
    private val words =
        Lexicon(
            codec.decodeFromString<List<TermCard>>(File(root, "resources/lexicon.json").readText()),
        )
    private val input =
        codec.decodeFromString<Map<String, String>>(
            File(root, "web/tests/volume-exercise.json").readText(),
        )
    private val a = Edition.sections(input.getValue("before"), PaperMeta("初稿", offset = -1))
    private val b = Edition.sections(input.getValue("after"), PaperMeta("修订"))
    private val spot = LineSpot(0, 2)
    private val note =
        MarginNote(
            spot,
            note = "为何要缩小步长",
            ask = "哪种步长合适",
            translation = "仅对旧句的译文",
            terms = listOf("gradient"),
        )
    private val book = Volume("学习率", "数学", listOf(a)).go(spot).write(note).add(b)

    @Test
    fun deepReturn() {
        val deep =
            listOf("gradient", "slope", "function").fold(book) { v, k -> v.descend(words, k) }
        assertEquals("函数", words[deep.trail.last()].name)
        assertEquals(input.getValue("target"), deep.at().t)
        assertTrue("文件页 2 / 书页 1" in deep.spot())
        assertEquals("gradient", words.related(deep.at().t).first().id)
        assertTrue(runCatching { deep.descend(words, "slope") }.isFailure)
    }

    @Test
    fun mappingKeepsOriginal() {
        assertTrue(book.suggest(spot, 1).map { it.i }.containsAll(listOf(1, 3)))
        val linked = book.mapTo(note.id, 1, listOf(1, 3))
        assertEquals(note.id, linked.associated(LineSpot(1, 3)).single().id)
        assertNull(linked.original(LineSpot(1, 3)))
        assertTrue(linked.mapTo(note.id, 1, emptyList()).original()!!.to.isEmpty())
        assertTrue(runCatching { linked.mapTo(note.id, 1, listOf(1, 3, 5)) }.isFailure)
        assertTrue(runCatching { linked.output(words, false) }.isFailure)
        val output = linked.copy(lock = false).output(words, false)
        assertTrue(note.note in output && "Gradient descent" !in output)
        assertEquals(1, b.uniqueExamples(a).size)
        assertEquals(listOf(2), b.gaps)
        assertEquals(1, b.checkEdition().repeats.size)
        assertEquals(1, b.checkEdition().marks.size)
    }

    @Test
    fun signsAndSymbols() {
        val old = Edition.sections("f(x) = -2x²", PaperMeta("初稿"))
        listOf("f(x) = +2x²", "f(x) ≠ -2x²", "f(x) = -2x2", "F(x) = -2x²").forEach { s ->
            val v = Volume("符号", "", listOf(old, Edition.sections(s, PaperMeta("新版"))))
            assertFalse(v.suggest(LineSpot(), 1).any { it.reason == "同句" })
        }
    }

    @Test
    fun longUnicode() {
        val body =
            "甲".repeat(319) + "🎞 末句。\n" + (0 until 12000).joinToString("\n") { "观测 $it 用于本章。" }
        val e = Edition.sections(body, PaperMeta("初稿"))
        assertEquals(12002, e.lines.size)
        assertTrue(
            e.lines.all {
                it.t.length <= 320 &&
                    it.t.encodeToByteArray(throwOnInvalidSequence = true).isNotEmpty()
            },
        )
        assertTrue(runCatching { Edition.sections("x".repeat(800001), PaperMeta("初稿")) }.isFailure)
    }
}
