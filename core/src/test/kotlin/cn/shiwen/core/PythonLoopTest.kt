package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class PythonLoopTest {
    private val sample = PythonLoop.example
    private val longer = sample.replace("1, 3", "1, 4")

    @Test
    fun offerOnlyEditsThatReproduceThePrediction() {
        fun tryIt(code: String, predicted: String) =
            PythonNotebook().check(code, predicted).current!!.checkPrediction()
        assertTrue(tryIt(sample, "34").contains("终点从 3 改成 4"))
        assertTrue(tryIt(sample, "4 7").contains("改成 =。"))
        assertEquals("", tryIt(sample, "24 7"))
        assertEquals("", tryIt(sample, "24 31"))
        assertEquals("", tryIt(sample, "29"))
        assertTrue(tryIt(sample.replace("1, 3", "-1, -3, -1"), "36").contains("终点从 -3 改成 -4"))
        assertEquals("", tryIt(sample.replace("1, 3", "1, 6"), "56"))
        assertTrue(tryIt(sample.replace("1, 3", "1, 4, 2"), "35").isEmpty())
        val ambiguous = sample.replace("20", "8").replace("1, 3", "1, 2")
        assertTrue(tryIt(ambiguous, "4").contains("多种改法"))
    }

    private fun reject(source: String, reason: String = "") {
        val failure = runCatching { PythonLoop.read(source) }.exceptionOrNull()
        assertTrue(
            failure is IllegalArgumentException && failure.message.orEmpty().contains(reason),
        )
    }

    @Test
    fun previewsBeforePredictionAndFindsTheFirstWrongRound() {
        val trace = PythonLoop.read(sample)
        assertEquals(listOf(24, 31), trace.frames.map { it.after })
        assertEquals(PythonFrame(2, 2, 2, 7, 24, 31), trace.frames[1])
        assertTrue(trace.preview().contains("不含终点 3"))
        assertFalse(trace.preview().contains("31"))
        val book = PythonNotebook().check(sample, "24，30").move(2)
        assertEquals(2, book.current!!.firstMiss!!.round)
        assertTrue(book.current!!.feedback().contains("你填 30"))
        assertEquals(24, book.move(1).current!!.trace.frames.first().after)
        assertEquals(0, book.move(0).current!!.cursor)
        assertTrue(runCatching { book.move(3) }.isFailure)
        val changed = book.check(longer, "34")
        assertEquals(listOf(24, 31, 34), changed.current!!.trace.frames.map { it.after })
        assertTrue(changed.current!!.feedback().contains("只核对最终值"))
        assertNull(changed.current!!.firstMiss)
        val clue = changed.move(3).current!!.evidence(changed.previous)
        assertTrue(clue.contains("第 3 轮开始不同"))
        assertTrue(clue.contains("终点 3 → 4"))
        assertTrue(clue.contains("current 从 31 变为 34"))
        assertEquals(2, book.current!!.cursor)
    }

    @Test
    fun directValuesReplacementAndDescendingReadsAreDistinct() {
        val text = "wet_2 = [-1, 0, 9]\r\nAmt = +1\r\nfor one in wet_2:\r\n\tAmt -= one\r\n"
        val direct = PythonLoop.read(text)
        assertEquals(direct, PythonLoop.read("\n  \n" + text + "\n"))
        assertEquals(listOf(24, 31), PythonLoop.predictions("24、 31", 2))
        assertEquals(31, PythonLoop.read(sample.replace("daily", "x".repeat(40))).result)
        assertEquals(listOf(2, 2, -7), direct.frames.map { it.after })
        assertFalse(direct.prints)
        assertTrue(direct.describe(direct.frames[0]).contains("one = -1"))
        val assigned = PythonLoop.read(text.replace("-=", "="))
        assertEquals(listOf(-1, 0, 9), assigned.frames.map { it.after })
        val reverse = PythonLoop.read(sample.replace("1, 3", "-1, -7, -2"))
        assertEquals(listOf(-1, -3, -5), reverse.frames.map { it.index })
        assertEquals(listOf(5, 3, 1), reverse.frames.map { it.position })
        assertEquals(listOf(25, 28, 32), reverse.frames.map { it.after })
        val stop = PythonLoop.read(sample.replace("1, 3", "len( daily )"))
        assertEquals(56, stop.result)
        assertEquals(6, stop.frames.size)
        assertEquals(29, PythonLoop.read(sample.replace("1, 3", "0,len(daily),len(daily)")).result)
        assertEquals(28, PythonLoop.read(sample.replace("1, 3", "4, 1, -3")).result)
    }

    @Test
    fun rangeAndIntegerLimitsAreCheckedBeforeACardCanBeStored() {
        val zero = PythonNotebook().check(sample.replace("1, 3", "3, 1"), "20").current!!
        assertTrue(zero.trace.frames.isEmpty())
        assertTrue(zero.feedback().contains("没有进入循环"))
        reject(sample.replace("1, 3", "1, 4, 0"), "步长")
        reject(sample.replace("1, 3", "5, 8"), "第 2 轮下标 6 越界")
        reject(sample.replace("1, 3", "-5, -10, -1"), "第 3 轮下标 -7 越界")
        reject(sample.replace("1, 3", "-1000000, 1000000"), "64 轮")
        reject(sample.replace("1, 3", "-1000000, -999999"), "下标 -1000000 越界")
        val wide =
            "a = [${List(64) { "-1000000" }.joinToString()}]\nb = 1000000\n" +
                "for x in range(len(a)):\n    b -= a[x]"
        assertEquals(65_000_000, PythonLoop.read(wide).result)
        reject(wide.replace("len(a)", "-64, 1"), "64 轮")
        reject(wide.replaceFirst("[", "[9, "), "64 个整数")
        reject(sample.replace("[9, 4, 7, 3, 8, 5]", "[]"))
        reject(sample.replace("= 20", "= 1000001"))
        reject(sample.replace("= 20", "= -1000001"))
        reject(sample + " ".repeat(PythonLoop.maxLength))
    }

    @Test
    fun onlyTheDeclaredNamesAndExactFourOrFiveLinesAreAccepted() {
        listOf(
                "for",
                "False",
                "class",
                "async",
                "return",
                "print",
                "range",
                "len",
                "current",
                "pos",
                "1st",
                "雨量",
                "foo.bar",
            )
            .forEach { reject(sample.replace("daily", it)) }
        listOf(
                sample.replace("pos", "current"),
                sample.replace("current", "for"),
                sample.replace("pos", "len"),
                sample.replace("1, 3", "len(other)"),
                sample.replace("1, 3", "0, 2, 1, 2"),
                sample.replace("1, 3", "1, 03"),
                sample.replace("1, 3", "1, len(daily)-1"),
                sample.replace("[9,", "[09,"),
                sample.replace("[9,", "[9,,"),
                sample.replace("= 20", "= -01"),
                sample.replace("= 20", "= 2.0"),
                sample.replace("    current", "current"),
                sample.replace("    current", "    other"),
                sample.replace("daily[pos]", "daily[p]"),
                sample.replace("daily[pos]", "other[pos]"),
                sample.replace("daily[pos]", "daily[pos] * 2"),
                sample.replace("+=", "*="),
                sample.replace("print(current)", "print(daily)"),
                sample.replace("print(current)", "    print(current)"),
                sample.replace("print(current)", "print(current); more()"),
                sample.replace("print(current)", "import os"),
                sample + "\nprint(current)",
                sample.replace("daily", "n".repeat(41)),
                "a = [1]\nx = 0\nfor v in a:\n x += other",
            )
            .forEach { reject(it) }
    }

    @Test
    fun finalOnlyDoesNotInventAnEarlierErrorAndChangedPathsCanEndTogether() {
        val finalGuess = PythonNotebook().check(sample, "22").current!!
        assertNull(finalGuess.firstMiss)
        assertTrue(finalGuess.feedback().contains("无法据此判断"))
        val different = PythonLoop.read(sample.replace("1, 3", "2, 0, -1"))
        assertEquals(finalGuess.trace.result, different.result)
        assertTrue(different.differenceFrom(finalGuess.trace).contains("第 1 轮开始不同"))
        listOf("", "024 31", "24 31 34", "24,", "31.0", "-2x", "100000001", "7".repeat(2000))
            .forEach {
                assertTrue(runCatching { PythonNotebook().check(sample, it) }.isFailure)
            }
    }

    @Test
    fun replayPreservesTheChosenBaselineAndSurvivesLocalSerialization() {
        val first = PythonNotebook().check(sample, "24 31").move(1).reflect("先读下标")
        val both = first.check(longer, "24,31,34").move(3).reflect("右端不含")
        val replay = both.replay(0)
        assertEquals("先读下标", replay.current!!.note)
        assertEquals(0, replay.current!!.cursor)
        val branch = replay.check(sample.replace("+=", "-="), "16 9").move(2)
        assertEquals(1, branch.previous!!.number)
        assertEquals(9, branch.current!!.trace.result)
        val stored = LabNote(loop = Loop(python = branch))
        assertEquals(stored, codec.decodeFromString<LabNote>(codec.encodeToString(stored)))
        assertEquals(3, both.current!!.cursor)
        assertEquals("右端不含", both.current!!.note)
        var book = PythonNotebook()
        repeat(13) { book = book.check(sample, "31") }
        assertEquals((2..13).toList(), book.runs.map { it.number })
        assertTrue(runCatching { book.check(sample + "\npass", "31") }.isFailure)
        assertEquals(13, book.current!!.number)
    }

    @Test
    fun privatePythonNeverEntersTheAutomaticLibraryEvenWithACardAndAnOlderLoop() {
        val plain = LabNote(loop = Loop())
        val original = codec.encodeToString(plain)
        assertFalse(original.contains("\"python\""))
        assertEquals(plain, codec.decodeFromString<LabNote>(original))
        val code = sample.replace("daily", "my_private_material")
        val book = PythonNotebook().check(code, "24,30").move(1).reflect("不要同步复盘")
        val lab = LabNote(loop = Loop(python = book))
        val card =
            Entry(
                course = "Python 循环",
                question = "怎样从上一轮接着计算？",
                source = book.current!!.evidence(null),
                protected = true,
            )
        val shelf = Shelf(items = listOf(card), labs = listOf(plain, lab))
        val data = portableRows(shelf)
        assertTrue("a/labs/${lab.id}" in data.privateIds)
        assertTrue("n/${card.id}" in data.privateIds)
        assertEquals(original, data.rows["a/labs/${plain.id}"])
        val first = reconcileLibrary(shelf, emptyMap(), LibraryCheck())
        assertFalse(first.merged.containsKey("a/labs/${lab.id}"))
        assertFalse(first.merged.containsKey("n/${card.id}"))
        val publicText = first.merged.values.joinToString()
        for (secret in listOf("my_private_material", "不要同步复盘", card.question)) assertFalse(
            publicText.contains(secret),
        )
        val next = reconcileLibrary(shelf, first.merged, LibraryCheck(seen = first.seen))
        assertEquals(0, next.pushed)
        assertEquals(book, next.next.labs.find { it.id == lab.id }!!.loop!!.python)
    }
}
