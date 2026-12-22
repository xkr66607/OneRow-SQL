package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class EvidenceGapTest {
    @Test
    fun sharedAmountCases() {
        val file =
            listOf(
                    File("../server/learning/amount-fixtures.json"),
                    File("server/learning/amount-fixtures.json"),
                )
                .first { it.isFile }
        val rows = Json.parseToJsonElement(file.readText()).jsonArray
        assertTrue(rows.size >= 19)
        for (case in rows) {
            val (q, s, expected) = case.jsonArray
            val source = listOf(Passage("S1", s.jsonPrimitive.content))
            val task = Request(q.jsonPrimitive.content, "diagnose", source, "猜测是 300 元。")
            for (mode in listOf("diagnose", "explain", "hint", "transfer")) {
                assertEquals(
                    q.toString(),
                    expected.jsonPrimitive.boolean,
                    EvidenceGap.missingAmount(task.copy(mode = mode)),
                )
            }
            for (mode in listOf("translate", "card")) assertFalse(
                EvidenceGap.missingAmount(task.copy(mode = mode)),
            )
        }
    }
}
