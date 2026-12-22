package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class NearMaterialsTest {
    private val autumn =
        Entry(question = "秋季讲义", source = "样地边界不随探测器的角度变化。湿度为 53%。按原比例放大。", course = "地理")
    private val spring =
        Entry(question = "春季讲义", source = "样地边界不随探测器的角度变化。湿度为 55%。按原比例放大。两张图需分别校验。", course = "地理")

    @Test
    fun changedNumbersRemainDistinct() {
        val result = NearMaterials.near(listOf(autumn, spring, autumn.copy(id = uid())))
        val found = result.pairs.single()
        assertTrue(found.both!!.original.contains("样地边界"))
        assertEquals(
            setOf("湿度为 53%。", "湿度为 55%。", "两张图需分别校验。"),
            found.pair.flatMap { it.only }.map { it.original }.toSet(),
        )
        assertEquals(1, NearMaterials.near(listOf(autumn, spring), "春季").count)
        assertEquals(2, NearMaterials.near(listOf(autumn, spring), "地理").count)
    }

    @Test
    fun lockedOrUnrelatedEntriesCannotParticipate() {
        val variants =
            listOf(
                autumn.copy(protected = true),
                autumn.copy(status = SourceStatus.REVOKED),
                autumn.copy(hidden = true),
                autumn.copy(draft = Work()),
                autumn.copy(upstream = listOf("missing")),
            )
        for (v in variants) assertEquals(1, NearMaterials.near(listOf(spring, v)).count)
        assertTrue(
            NearMaterials.near(listOf(autumn, spring.copy(source = "将美术馆开放时间延长至下午五点。")))
                .pairs
                .isEmpty(),
        )
    }
}
