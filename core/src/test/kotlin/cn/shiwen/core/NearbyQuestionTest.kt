package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class NearbyQuestionTest {
    private val sample =
        Entry(
            question = "球从静止下落，速度能与时间成正比吗？",
            source = "教师原文不在题面",
            answer = "忽略空气阻力",
            hint = "先找力",
            note = "私人想法",
        )

    @Test
    fun explicitSingleQuestionFields() {
        assertTrue(NearbyQuestion.eligible(sample))
        val data = NearbyQuestion.draft(uid(), "物理", sample.question).toMap()
        assertEquals(setOf("label", "body", "room", "accept"), data.keys)
        assertEquals(sample.question, data["body"])
        assertTrue(
            listOf(sample.source, sample.answer, sample.hint, sample.note).none {
                it in data.toString()
            },
        )
        listOf(
                sample.copy(hidden = true),
                sample.copy(protected = true),
                sample.copy(sample = true),
                sample.copy(reviewSource = true),
                sample.copy(upstream = listOf(uid())),
                sample.copy(blockedBy = setOf(uid())),
            )
            .forEach {
                assertFalse(NearbyQuestion.eligible(it))
            }
    }

    @Test
    fun explicitSolutionAndMultipleQuestions() {
        listOf("答案：甲", "【提示】系数", "SOLUTION: a", "第1题 甲\n第2题 乙", "问题1：甲\n问题2：乙").forEach {
            assertThrows(IllegalArgumentException::class.java) {
                NearbyQuestion.draft(uid(), "测试", it)
            }
        }
        assertTrue(NearbyQuestion.issue("答案：甲", sample.question).isNotEmpty())
        assertTrue(NearbyQuestion.issue("数学", "原式的答案是什么？").isEmpty())
    }

    @Test
    fun noBroaderScope() {
        val n = uid()
        val v = InvitationView(n, uid(), "青山", "物理", "card", 1, "read", now(), nearby = true)
        assertEquals(v, codec.decodeFromString<InvitationView>(codec.encodeToString(v)))
        assertThrows(IllegalArgumentException::class.java) { v.copy(access = "edit") }
        assertThrows(IllegalArgumentException::class.java) { v.copy(count = 2) }
        assertThrows(IllegalArgumentException::class.java) { v.copy(copy = uid(), pending = true) }
        assertThrows(IllegalArgumentException::class.java) {
            Admission(n, "read", now(), uid(), "青山", "1", "物理")
        }
        val room =
            StudioRoom(
                uid(),
                "物理",
                "当面单题",
                "card",
                "read",
                1,
                now(),
                listOf(sample.question),
                emptyList(),
                emptyList(),
                emptyList(),
                emptyList(),
                nearby = true,
            )
        assertThrows(IllegalArgumentException::class.java) { room.copy(lines = listOf("两道", "题")) }
        assertThrows(IllegalArgumentException::class.java) { room.copy(access = "edit") }
    }
}
