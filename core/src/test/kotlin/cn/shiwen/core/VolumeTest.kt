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
    fun printedPagesRespectPhysicalGaps() {
        val e =
            Edition.sections(
                "第 1 页\n第一段。\u000c\u000c第 3 页\n第二段。\u000cPage 5 of 8\n标题。\n2024\n第 9 页\n末行。",
                PaperMeta("校样"),
            )
        assertEquals(listOf(2), e.gaps)
        val audit = e.pageClues()
        assertEquals(3, audit.labels)
        assertEquals(3, audit.gaps.single().left.file)
        assertEquals(4, audit.gaps.single().right.file)
        assertEquals(1, audit.gaps.single().shortBy)
        assertEquals(0, Edition.sections("2001\u000c2025", PaperMeta("数字")).pageClues().labels)
        assertTrue(
            Edition.sections("第1页\n第9页\u000c第11页", PaperMeta("歧义")).pageClues().gaps.isEmpty(),
        )
    }

    @Test
    fun complementarySectionsOnlyStoreValidatedPointers() {
        val shared = "两组数据的计量口径必须保持一致。"
        val alpha = Edition.sections("# 概念\n$shared\n例1 同地区对照。\n# 练习\n读图。", PaperMeta("甲"))
        val beta = Edition.sections("# 观察\n$shared\n例2 同年份对照。", PaperMeta("乙"))
        val first = alpha.chapterDifferences(beta).first()
        assertEquals(listOf(1 to 1), first.same)
        assertEquals(listOf(2), first.examples)
        val original = Volume("课堂", "统计", listOf(alpha, beta))
        val left = LineSpot()
        val right = LineSpot(1, 0)
        val updated =
            original
                .pickSection(left, true)
                .pickSection(right, true)
                .pickSection(right, true)
                .markRead(left, true)
        assertEquals(listOf(left, right), updated.readingList)
        assertEquals(listOf(left), updated.readSections)
        assertTrue(updated.validReading())
        val removed = updated.pickSection(right, false)
        assertEquals(original.editions, removed.editions)
        assertEquals(listOf(left), removed.readingList)
        assertTrue(runCatching { removed.markRead(LineSpot(1, 1), true) }.isFailure)
        assertFalse(removed.copy(readingList = listOf(right, right)).validReading())
        assertFalse(removed.copy(readSections = listOf(LineSpot(1, 99))).validReading())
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
