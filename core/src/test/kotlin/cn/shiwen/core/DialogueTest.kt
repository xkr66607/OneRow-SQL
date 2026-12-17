package cn.shiwen.core

import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DialogueTest {
    private val remote =
        Turn(
            "回答",
            Role.COACH,
            at = 4,
            attribution = "模型 · 外部服务",
            quotes = listOf(Passage("S1", "受保护原句")),
            next = "换个情境",
            reference = "复核用",
        )
    private val student = Turn("原问题", Role.STUDENT, at = 3)
    private val local = Turn("本地引导", Role.COACH, at = 2, attribution = "本机学习引导")
    private val entry =
        Entry(
                question = "问题",
                source = "原文",
                chat = listOf(Turn("本地问题", Role.STUDENT, at = 1), local, student, remote),
            )
            .plan(Origin.PERSONAL, 26)

    @Test
    fun restrictionHidesEntireExchangeAndDisablesBothDraftPaths() {
        assertEquals(remote, Dialogue.suggestion(entry, true, "4"))
        for ((e, enabled) in
            listOf(
                entry to false,
                entry.copy(protected = true) to true,
                entry.copy(reviewSource = true) to true,
            )) {
            val shown = Dialogue.history(e, enabled)
            assertEquals(local, shown.single().reply)
            assertEquals("本地问题", shown.single().question.text)
            assertNull(Dialogue.suggestion(e, enabled, "4"))
            assertTrue(runCatching { Dialogue.review(e, enabled, remote, true, "") }.isFailure)
        }
        assertTrue(Dialogue.history(entry.copy(status = SourceStatus.REVOKED), true).isEmpty())
        assertTrue(Dialogue.history(entry.copy(blockedBy = setOf("parent")), true).isEmpty())
        assertEquals(2, Dialogue.history(entry, true).size)
    }

    @Test
    fun objectionSuspendsUseWithoutChangingPersonalPractice() {
        val flagged = Dialogue.review(entry, true, remote, true, "  对照分母  ")
        assertEquals(entry.plans, flagged.plans)
        assertEquals(entry.due, flagged.due)
        assertFalse(flagged.waitingForCheck)
        assertTrue(Dialogue.pending(flagged, true))
        assertFalse(Dialogue.pending(flagged, false))
        assertEquals("对照分母", flagged.chat.last().reviewNote)
        assertNull(Dialogue.suggestion(flagged, true, "4"))
        assertTrue(runCatching { Dialogue.review(flagged, true, remote, false, "") }.isFailure)
        val done = Dialogue.review(flagged, true, flagged.chat.last(), false, "留档")
        assertFalse(Dialogue.pending(done, true))
        assertEquals("换个情境", Dialogue.suggestion(done, true, "4")?.next)
        assertNull(Dialogue.suggestion(done.copy(version = 2), true, "4"))
    }

    @Test
    fun oldDataUnknownSourcesAndBrokenPairsAreHandledConservatively() {
        val old =
            Json.decodeFromString<Turn>(
                """{"text":"回答","role":"COACH","attribution":"模型 · 网关规则换题"}""",
            )
        assertFalse(old.pendingReview)
        assertTrue(Dialogue.usesGateway(old))
        assertTrue(Dialogue.usesGateway(old.copy(attribution = "未识别")))
        assertTrue(Dialogue.usesGateway(local.copy(viaGateway = true)))
        assertFalse(Dialogue.usesGateway(local.copy(attribution = "本机原文检索")))
        val broken = entry.copy(chat = listOf(remote, student, student))
        assertTrue(Dialogue.history(broken, true).isEmpty())
        assertNull(Dialogue.suggestion(entry.copy(chat = entry.chat + student + remote), true, "4"))
    }
}
