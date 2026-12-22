package cn.shiwen.core

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class AnswerEvidenceTest {
    private val source =
        Entry(question = "第二周借出多少册？", source = "第一周100册，第二周120册", kind = Kind.CLOZE, answer = "120")
    private val hand =
        source.copy(
            draft = Work(response = "本机图稿", artwork = "drawing-" + uid()),
            touched = source.touched + 1,
        )
    private val id = "n/" + source.id

    private fun shelf(vararg e: Entry) = Shelf(items = e.toList())

    private fun check(r: Reconciled) = LibraryCheck(1, "", r.seen)

    private fun first(e: Entry) = reconcileLibrary(shelf(e), emptyMap(), LibraryCheck())

    @Test
    fun draftRecordsPreHintWordsOnceAndTheNewQuestionRetainsItsOwnKey() {
        val w = Work("111", "按纸上三道竖线抄写", dictated = true, artwork = "drawing-" + uid())
        val hint = w.withAid(Aid.HINT)
        val revised = hint.copy(response = "102", reasoning = "看错位数").withAid(Aid.EXAMPLE)
        val entered = Practice.submit(source.copy(draft = revised), w.copy(response = "102"), 0)
        val a = entered.attempts.single()
        assertEquals(Aid.EXAMPLE, a.submitted.help)
        assertEquals("111", a.submitted.initialAnswer?.response)
        assertEquals(w.reasoning, a.submitted.initialAnswer?.reasoning)
        assertTrue(a.submitted.initialAnswer?.dictated == true)
        assertTrue(a.submitted.initialAnswer?.pictured == true)
        assertFalse(Practice.independent(entered, a))
        assertEquals(Result.BAD, a.original.result)
        val corrected = Practice.change(entered, a.copy(mistake = "审题", takeaway = "核对位数"))
        val challenge =
            Practice.change(corrected, corrected.attempts.single().copy(objection = "核对计数范围"))
        assertTrue(challenge.waitingForCheck)
        assertFalse(Practice.independent(challenge, challenge.attempts.single()))
        val photo = Access.exportable(shelf(corrected)).single()
        assertTrue(photo.artIds.isEmpty())
        assertFalse(codec.encodeToString(photo).contains(w.artwork))
        val next =
            Practice.prepare(corrected, Transfer("改为四天，平均每天几册？", "30册", "开放日改为四天", source.version))
        val final =
            Practice.submit(
                next,
                Work(response = "30册", reasoning = "120除以4", dictated = true),
                1,
                a.at + 86400000,
            )
        assertEquals("30册", final.attempts.last().alternate?.reference)
        assertEquals("核对位数", final.attempts.first().takeaway)
        assertEquals(Aid.NONE, final.attempts.last().submitted.help)
        assertEquals(Result.OPEN, final.attempts.last().original.result)
        assertFalse(Practice.independent(final, final.attempts.last()))
    }

    @Test
    fun twoSkippedRoundsAndRemovingPhotoNeverCreateAnUnrequestedTombstone() {
        val a = first(source)
        val project = portableRows(shelf(hand))
        assertTrue(id in project.pausedAnswers)
        assertFalse(id in project.privateIds)
        assertFalse(id in project.rows)
        assertTrue(first(hand).merged.isEmpty())
        var last = a
        repeat(2) {
            last = reconcileLibrary(shelf(hand), a.merged, check(last))
            assertEquals(1, last.paused)
            assertEquals(a.merged, last.merged)
            assertEquals(a.seen, last.seen)
            assertEquals(0, last.pushed + last.pulled)
        }
        val done = Practice.submit(hand, checkNotNull(hand.draft), 0)
        assertTrue(first(done).merged.isEmpty())
        val clear =
            done.copy(
                attempts =
                    done.attempts.map { it.copy(submitted = it.submitted.withoutAnswerPhoto()) },
            )
        val unpaused = reconcileLibrary(shelf(clear), a.merged, check(last))
        assertEquals(1, unpaused.pushed)
        assertFalse(unpaused.merged.getValue(id).contains(checkNotNull(hand.draft).artwork))
        assertEquals(0, reconcileLibrary(shelf(clear), unpaused.merged, check(unpaused)).pushed)
    }

    @Test
    fun localDeletionExplicitPrivacyAndParentRevocationTakePriority() {
        val a = first(source)
        val paused = reconcileLibrary(shelf(hand), a.merged, check(a))
        for (s in
            listOf(
                shelf(),
                shelf(hand.copy(protected = true)),
                shelf(hand.copy(blockedBy = setOf(uid()))),
            )) {
            val removed = reconcileLibrary(s, paused.merged, check(paused))
            assertEquals("", removed.merged.getValue(id))
            val next = reconcileLibrary(s, removed.merged, check(removed))
            assertEquals(0, next.pulled + next.pushed)
        }
        val parent = Entry(question = "允许引用的页")
        val child = source.copy(upstream = listOf(parent.id))
        val original = reconcileLibrary(shelf(parent, child), emptyMap(), LibraryCheck())
        val gone =
            reconcileLibrary(
                shelf(parent.copy(protected = true), child.copy(draft = hand.draft)),
                original.merged,
                check(original),
            )
        assertEquals("", gone.merged.getValue(id))
    }

    @Test
    fun remoteEditsAndRemoteDeletionDuringAPauseNeedReviewAfterReconnection() {
        val a = first(source)
        for (other in listOf(shelf(), shelf(source.copy(note = "另一端的新记录")))) {
            val remote = reconcileLibrary(other, a.merged, check(a))
            val paused = reconcileLibrary(shelf(hand), remote.merged, check(a))
            assertEquals(remote.merged, paused.merged)
            assertEquals(a.seen, paused.seen)
            assertEquals(hand.artIds, paused.next.items.single().artIds)
            val clear = shelf(hand.copy(draft = checkNotNull(hand.draft).withoutAnswerPhoto()))
            val resumed = reconcileLibrary(clear, remote.merged, check(paused))
            val conflict = resumed.conflicts.single()
            assertEquals(id, conflict.id)
            assertFalse(conflict.here.contains(checkNotNull(hand.draft).artwork))
            val choice = mapOf(id to LibraryDecision(conflict.stamp, LibraryChoice.THERE))
            val chosen = reconcileLibrary(clear, remote.merged, check(paused), choice)
            assertEquals(other.items.size, chosen.next.items.size)
            assertEquals(other.items.singleOrNull()?.note, chosen.next.items.singleOrNull()?.note)
        }
    }

    @Test
    fun forgedRemotePhotoIdentifiersCannotBindToAnExistingFile() {
        val parcel = codec.parseToJsonElement(first(source).merged.getValue(id)).jsonObject
        for ((key, body) in
            listOf(
                "browser" to """{"draft":{"artwork":"untrusted"}}""",
                "browser" to """{"attempts":[{"artwork":"untrusted"}]}""",
                "mobile" to codec.encodeToString(hand),
            )) {
            val next = JsonObject(parcel + (key to JsonPrimitive(body))).toString()
            assertTrue(
                runCatching { reconcileLibrary(shelf(), mapOf(id to next), LibraryCheck()) }
                    .isFailure,
            )
        }
    }
}
