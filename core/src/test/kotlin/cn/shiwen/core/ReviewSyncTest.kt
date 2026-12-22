package cn.shiwen.core

import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class ReviewSyncTest {
    private val start = 1797300000000L
    private val source =
        Entry(
            question = "截至 3 日，收到多少份？",
            kind = Kind.CLOZE,
            answer = "116",
            source = "截至 3 日，共收到答卷 116 份。",
            created = start,
        )

    private fun answer(
        e: Entry,
        response: String,
        note: String,
        hint: Boolean = false,
        delay: Long = 5000L,
    ): Entry {
        var w = Work(response = response)
        if (hint) w = w.withAid(Aid.HINT)
        return Practice.submit(e, w, 0, start + delay).copy(note = note)
    }

    private fun state(e: Entry) = Shelf(items = listOf(e))

    private fun stamp(s: Reconciled) = LibraryCheck(1, "", s.seen)

    private fun open(e: Entry) = reconcileLibrary(state(e), emptyMap(), LibraryCheck())

    @Test
    fun independentAttemptsAndOneUpcomingReviewThroughReconnect() {
        val initial = open(source)
        val here = answer(source, "101", "第一份记录")
        val there = answer(source, "161", "第二份记录", true, 9000L)
        val left = reconcileLibrary(state(here), initial.merged, stamp(initial))
        val right = reconcileLibrary(state(there), left.merged, stamp(initial))
        val c = right.conflicts.single()
        assertTrue(c.combine && c.duplicate)
        val combined =
            reconcileLibrary(
                state(there),
                left.merged,
                stamp(initial),
                mapOf(c.id to LibraryDecision(c.stamp, LibraryChoice.BOTH)),
            )
        val card = combined.next.items.single()
        assertEquals(source.id, card.id)
        assertTrue(card.note.contains(here.note) && card.note.contains(there.note))
        assertEquals(here.attempts + there.attempts, card.attempts)
        assertEquals("161", card.attempts.last().submitted.initialAnswer?.response)
        assertEquals(1, card.plans.count { it.done == null })
        assertEquals(day(start) + 1, card.due)
        val received = reconcileLibrary(state(here), combined.merged, stamp(left))
        for (synced in listOf(combined, received)) {
            val second = reconcileLibrary(synced.next, combined.merged, stamp(synced))
            assertEquals(0, second.pushed)
            assertTrue(second.conflicts.isEmpty())
            val copy = second.next.items.single()
            assertEquals(card.attempts, copy.attempts)
            assertEquals(card.note, copy.note)
            assertEquals(card.due, copy.due)
        }
    }

    @Test
    fun firstWebReceiptRecomputesMarksAndRejectsChangedAttemptId() {
        val a = answer(source, "116", "原答", false, 2000)
        val b = answer(a, "060", "换一个量筒", true)
        val id = "n/" + source.id
        val line = codec.parseToJsonElement(open(b).merged.getValue(id)).jsonObject
        val browser =
            JsonObject(
                line + mapOf("mobile" to JsonPrimitive(""), "browser" to JsonPrimitive("{}")),
            )
        val back = reconcileLibrary(Shelf(), mapOf(id to browser.toString()), LibraryCheck())
        val card = back.next.items.single()
        assertEquals(b.attempts, card.attempts)
        assertEquals(listOf(Result.OK, Result.BAD), card.attempts.map { it.original.result })
        assertEquals(Aid.HINT, card.attempts.last().submitted.help)
        assertEquals(b.due, card.due)
        val shared = checkNotNull(card.exportReview())
        val stale = shared.records.first().copy(response = "000")
        assertThrows(IllegalArgumentException::class.java) {
            card.restoreReview(shared.copy(records = listOf(stale, shared.records.last())))
        }
        assertThrows(IllegalArgumentException::class.java) {
            shared.copy(records = listOf(stale, stale))
        }
    }

    @Test
    fun choosingThisVersionExcludesAPreviousWebAnswerButOrdinaryEditingKeepsIt() {
        val start = open(source)
        val a = answer(source, "112", "不保留")
        val b = answer(source, "116", "确认版", true)
        val id = "n/" + source.id
        val line = codec.parseToJsonElement(open(a).merged.getValue(id)).jsonObject
        val other =
            JsonObject(
                line + mapOf("mobile" to JsonPrimitive(""), "browser" to JsonPrimitive("{}")),
            )
        val remote = mapOf(id to other.toString())
        val read = reconcileLibrary(Shelf(), remote, LibraryCheck())
        val ordinary =
            reconcileLibrary(
                state(read.next.items.single().copy(note = "正常修改")),
                remote,
                stamp(read),
            )
        assertEquals(
            "{}",
            codec
                .parseToJsonElement(ordinary.merged.getValue(id))
                .jsonObject
                .getValue("browser")
                .jsonPrimitive
                .content,
        )
        val c = reconcileLibrary(state(b), remote, stamp(start)).conflicts.single()
        fun choose(choice: LibraryChoice) =
            reconcileLibrary(
                state(b),
                remote,
                stamp(start),
                mapOf(id to LibraryDecision(c.stamp, choice)),
            )
        val picked = choose(LibraryChoice.HERE)
        val out = codec.parseToJsonElement(picked.merged.getValue(id)).jsonObject
        assertEquals("", out.getValue("browser").jsonPrimitive.content)
        assertEquals(
            b.attempts,
            reconcileLibrary(Shelf(), picked.merged, LibraryCheck()).next.items.single().attempts,
        )
        assertEquals(a.attempts, choose(LibraryChoice.THERE).next.items.single().attempts)
        val shared = checkNotNull(b.exportReview())
        val rich = b.copy(attempts = b.attempts.map { it.copy(objection = "复查") })
        assertSame(rich, rich.restoreReview(shared))
        assertThrows(IllegalArgumentException::class.java) {
            shared.records.single().copy(help = "none", initial = SharedStart("1", "", false))
        }
    }

    @Test
    fun replayTiedAttemptsInSubmissionOrderButMergeBranchesDeterministically() {
        val first = answer(source, "116", "第一次")
        val second = answer(first, "117", "第二次", true)
        val reverse =
            listOf("ffffffff-ffff-4fff-8fff-ffffffffffff", "00000000-0000-4000-8000-000000000001")
        val shared = checkNotNull(second.exportReview())
        assertEquals(shared.records[0].at, shared.records[1].at)
        val tied =
            shared.copy(records = shared.records.mapIndexed { i, a -> a.copy(id = reverse[i]) })
        assertEquals(reverse, source.restoreReview(tied).attempts.map { it.id })
        val other = answer(source, "113", "另一端", true)
        assertEquals(
            checkNotNull(combineAnswers(first, other)).attempts.map { it.id },
            checkNotNull(combineAnswers(other, first)).attempts.map { it.id },
        )
    }

    @Test
    fun sharedBaselineIsCountedOnceUnlessTheOriginalAnswerChanged() {
        val base = answer(source, "116", "原答")
        val a = answer(base, "102", "甲", false, 6000)
        val b = answer(base, "120", "乙", true, 7000)
        val together = checkNotNull(combineAnswers(a, b))
        assertEquals(3, together.attempts.map { it.id }.distinct().size)
        assertEquals(3, together.attempts.size)
        val changed = b.attempts.first().copy(submitted = Work(response = " 116 "))
        assertNull(combineAnswers(a, b.copy(attempts = listOf(changed, b.attempts.last()))))
    }

    @Test
    fun distinctVersionsPermissionsAndManualDatesStaySeparate() {
        val a = answer(source, "111", "甲")
        val b = answer(source, "126", "乙", true)
        listOf(
                a,
                b.copy(id = uid()),
                b.copy(course = "另一班"),
                b.copy(source = "另有 116 份"),
                b.copy(note = "很长的备注".repeat(1800)),
                b.copy(plans = b.plans + Plan(Origin.PERSONAL, "手动", day() + 10)),
            )
            .forEach {
                assertNull(combineAnswers(a, it))
            }
        for (other in
            listOf(
                b.copy(reviewSource = true),
                b.copy(version = 2),
                b.copy(protected = true),
                b.copy(hidden = true),
                b.copy(status = SourceStatus.REVOKED),
                b.copy(attempts = listOf(b.attempts.single().copy(objection = "先复核"))),
                b.copy(draft = Work("草稿")),
            )) {
            assertNull(other.exportReview())
        }
    }
}
