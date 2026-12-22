package cn.shiwen.core

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LabCheckTest {
    private val created = java.time.LocalDate.parse("2028-02-28").toEpochDay()
    private val tomorrow = created + 1

    private fun setup(
        m: ExperimentMode = ExperimentMode.MOTION,
        values: List<String> = m.samples,
    ): Experiment {
        val w = Experiment(input = LabInput(m, values), prediction = "分段看").execute()
        return w.edit(LabChecks.schedule(w, 0, created))
    }

    private fun Experiment.edit(c: LabCheck) =
        copy(history = listOf(history[0].copy(check = c)) + history.drop(1))

    private fun Experiment.answer(
        first: String = "-1",
        second: String = "9",
        helped: Boolean = false,
        opened: Long = tomorrow,
    ): Experiment {
        val draft =
            edit(
                history
                    .first()
                    .check!!
                    .copy(
                        opened = opened,
                        first = first,
                        second = second,
                        helped = helped,
                        why = "分两段核算",
                    ),
            )
        val stored =
            Json.decodeFromString(
                Experiment.serializer(),
                Json.encodeToString(Experiment.serializer(), draft),
            )
        return stored.edit(LabChecks.submit(stored, 0, tomorrow))
    }

    @Test
    fun changedParameterReplaysWithoutBorrowingAnOldMeasurement() {
        val cases =
            listOf(
                Triple(setup(), "−１", "9"),
                Triple(setup(ExperimentMode.CURVE, listOf("x", "-1", "2", "0")), "8/2", "5"),
                Triple(setup(ExperimentMode.MATRIX), "8", "6"),
                Triple(
                    setup(
                        ExperimentMode.CIRCUIT,
                        listOf("1", "1", "100", "1600", "0 1 0 1 0 1 0 1"),
                    ),
                    "79.577",
                    "0.62268",
                ),
            )
        for ((w, a, b) in cases) {
            assertEquals(-1, w.pendingLab(created))
            assertEquals(0, w.pendingLab(tomorrow))
            val r = w.history.single()
            assertEquals("2028-02-29", r.check!!.due.date().toString())
            assertNull(r.check!!.snapshot)
            if (r.input.mode == ExperimentMode.CIRCUIT)
                assertEquals("", LabChecks.task(r)!!.input.fields[4])
            val submitted = w.answer(a, b)
            assertTrue(LabChecks.mark(submitted, 0)!!.independent)
            assertEquals(-1, submitted.pendingLab(tomorrow))
            assertTrue(runCatching { LabChecks.submit(submitted, 0, tomorrow) }.isFailure)
            assertNull(
                LabChecks.mark(
                    submitted.edit(submitted.history[0].check!!.copy(snapshot = "changed")),
                    0,
                ),
            )
        }
    }

    @Test
    fun onlyFirstUnassistedAnswerOnFreshValuesCanCount() {
        val w = setup()
        val wrong = LabChecks.mark(w.answer(second = "10"), 0)!!
        assertEquals(true to false, wrong.matches)
        assertFalse(wrong.independent)
        assertFalse(LabChecks.mark(w.answer(helped = true), 0)!!.independent)
        assertFalse(LabChecks.mark(w.answer(opened = created), 0)!!.independent)
        fun seen(x: Experiment) =
            x.copy(
                    input = LabInput(ExperimentMode.MOTION, listOf("04.00", "-5.0")),
                    prediction = "算过",
                )
                .execute()
        assertFalse(LabChecks.mark(seen(w).answer(), 0)!!.independent)
        assertTrue(LabChecks.mark(seen(w.answer()), 0)!!.independent)
    }

    @Test
    fun invalidInputsRequireCorrection() {
        for (v in
            listOf(
                "",
                "Infinity",
                "0x10",
                "1e999",
                "NaN",
                "1/0",
                "1/",
                "1/2/3",
                "1,2",
                "+",
                "--2",
            )) assertNull(LabChecks.number(v))
        assertEquals(-0.5, LabChecks.number("−１ / ２")!!, 1e-9)
        val w = setup()
        val c =
            w.history[0].check!!.copy(opened = tomorrow, first = "-1", second = "9", why = "test")
        assertTrue(runCatching { LabChecks.submit(w.edit(c), 0, tomorrow) }.isFailure)
        assertTrue(
            runCatching { LabChecks.submit(w.edit(c.copy(helped = false)), 0, created) }.isFailure,
        )
        assertNull(LabChecks.task(w.history[0].copy(summary = "edited")))
        assertTrue(
            runCatching { setup(ExperimentMode.CURVE, listOf("0", "-1", "1", "0")) }.isFailure,
        )
        assertTrue(
            runCatching { setup(ExperimentMode.MATRIX, listOf("0 0 0 0", "1 0 0 1", "1", "3")) }
                .isFailure,
        )
    }
}
