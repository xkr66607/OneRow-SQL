package cn.shiwen.core

import kotlin.math.abs
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ExperimentTest {
    private fun assertFails(op: () -> Any?) =
        assertTrue(runCatching(op).exceptionOrNull() is IllegalArgumentException)

    private fun curve(x: String, a: String = "-2", b: String = "2", t: String = "1") =
        LabMath.calculate(LabInput(ExperimentMode.CURVE, listOf(x, a, b, t)))

    @Test
    fun checkTheSameIndependentFixturesAsWeb() {
        val source = requireNotNull(javaClass.getResourceAsStream("/experiment-reference.json"))
        val cases = Json.parseToJsonElement(source.bufferedReader().use { it.readText() }).jsonArray
        assertEquals(180, cases.size)
        for (row in cases) {
            val (kind, fields, expected) = row.jsonArray
            val spec =
                LabInput(
                    ExperimentMode.valueOf(kind.jsonPrimitive.content),
                    fields.jsonArray.map { it.jsonPrimitive.content },
                )
            val summary = LabMath.calculate(spec).summary
            val values =
                Regex("""-?\d+(?:\.\d+)?(?:e[+-]?\d+)?""", RegexOption.IGNORE_CASE)
                    .findAll(summary)
                    .map { it.value.toDouble() }
                    .toList()
            assertEquals(expected.jsonArray.size, values.size)
            expected.jsonArray.forEachIndexed { i, n ->
                val v = n.jsonPrimitive.double
                assertEquals("$spec, $summary", v, values[i], maxOf(1e-9, abs(v) * 1e-6))
            }
        }
    }

    @Test
    fun partialParsesAndUnknownEvidenceAreRejected() {
        for (raw in
            listOf(
                "1/0",
                "x/2",
                "x^3+",
                "sin(x)",
                "x**2",
                "1 2x",
                "x^7",
                "3++x",
                "x^(-1)",
                "Math.random()",
            )) assertFails { LabMath.polynomial(raw) }
        assertNull(LabMath.infer("若 y=x^2+sin(x) 在 [0,1] 上有界。"))
        assertEquals(
            listOf("x^2-1", "-2", "2", ""),
            LabMath.infer("设 y= x²−1 在 [−2, 2] 上积分。")?.fields,
        )
        assertEquals(listOf("-3.5", "7"), LabMath.infer("小车向左走 3.5 米，然后向右移动 7 米。")?.fields)
        assertEquals("定积分 1.333333 · 几何面积 4 · 斜率 2", curve("x²-1").summary)
        assertEquals("定积分 -1.333333 · 几何面积 4 · 斜率 0", curve("x²-1", "2", "-2", "0").summary)
    }

    @Test
    fun signalAndMatrixCases() {
        fun series(v: String, rate: String = "1600") =
            LabMath.calculate(LabInput(ExperimentMode.CIRCUIT, listOf("1", "1", "100", rate, v)))
        val result = series("0 1 0 -1 0 1 0 -1")
        assertEquals(2, result.spectrum.size)
        assertTrue(result.steps.last().contains("400 Hz，幅值约 1 V"))
        assertEquals(1.0, series("1 -1 1 -1 1 -1 1 -1").spectrum.last().dots.last().second, 1e-9)
        assertFails { series("0 1 0 -1 0 1 0 -1", "200") }
        assertFails { series("0,1,,2,1,2,3,4,5,6,7") }
        assertTrue(
            LabMath.calculate(
                    LabInput(ExperimentMode.MATRIX, listOf("1 1 0 1", "2,0,0,1", "1", "0")),
                )
                .caution
                .contains("不能据此断定"),
        )
    }

    @Test
    fun onlyLinkedExperimentsAreLocalAndReplaysDoNotRewriteSources() {
        val first =
            Experiment(LabInput(ExperimentMode.MOTION, listOf("4", "-6")), prediction = "位移为负")
                .execute()
        assertFails { first.execute() }
        assertFails { first.copy(prediction = "再做一次").execute() }
        val second =
            first
                .copy(input = first.input.copy(fields = listOf("4", "6")), prediction = "位移正")
                .execute()
        assertEquals("位移 -2 m · 路程 10 m", second.history.first().replay()?.summary)
        assertNull(second.history.first().copy(summary = "待核").replay())
        assertTrue(second.summaryAt(1).contains("只改了 第二段"))
        val record = LabNote(experiment = second.copy(parent = ExperimentRef("a", 1, 3, "b", 0)))
        val portable = portableRows(Shelf(labs = listOf(record)))
        assertTrue("a/labs/" + record.id in portable.privateIds)
        assertFalse("a/labs/" + record.id in portable.rows)
    }
}
