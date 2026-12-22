package cn.shiwen.core

import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class PrivateRecallTest {
    private val at =
        LocalDate.of(2026, 3, 1)
            .atTime(12, 0)
            .atZone(ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
    private val text = "单一产品下，单位边际贡献＝单价－单位变动成本。"
    private val original = Entry(question = "单位边际贡献怎样计算？", source = text, protected = true)
    private val target =
        KeywordReview.terms(text).first().let { PrivateTarget(0, it.begin, it.end) }

    private fun shelf(e: Entry) = Shelf(items = listOf(e))

    private fun saved() = original.recordCue(target, CueAction.Answer("单位边际贡献"), at)

    @Test
    fun fullTermAndLessonIdentity() {
        for (s in listOf(text, "单位边际贡献等于单价减去单位变动成本。", "前置条件，单位边际贡献 = 单价 - 单位变动成本。")) {
            assertEquals(
                listOf("单位边际贡献", "单价", "单位变动成本"),
                KeywordReview.terms(s).take(3).map { s.substring(it.begin, it.end) },
            )
        }
        val key = "course:enterprise~6.2"
        assertTrue(CourseOrigin.sameTopic(key, "course:enterprise~9.1"))
        assertFalse(CourseOrigin.sameTopic(key, "course:logic~6.2"))
        assertFalse(CourseOrigin.sameTopic(key, "6.2"))
        assertEquals(CourseOrigin("enterprise", "6.2"), CourseOrigin.parse(key))
        assertNull(CourseOrigin.parse("course:enterprise~/../9.1"))
    }

    @Test
    fun privateHintSurvivesRestartAndNeverStoresTypedAnswer() {
        val first = original.recordCue(target, CueAction.Help, at)
        val back = codec.decodeFromString<Entry>(codec.encodeToString(first))
        assertFalse(back.cueFor(target).practice().mask(text).contains("单位边际贡献"))
        assertTrue(back.cueFor(target).hint)
        assertEquals(original.id, shelf(back).privateQueue(day(at)).single().id)
        val used = back.recordCue(target, CueAction.Answer("单位边际贡献"), at)
        assertEquals(PrivateCheck(at, true, true), used.cueFor(target).log.single())
        assertEquals(day(at), used.cueFor(target).due)
        val wrong = used.recordCue(target, CueAction.Answer("不要保存这行输入"), at + 1)
        assertFalse(codec.encodeToString(wrong).contains("不要保存这行输入"))
        assertFalse(codec.encodeToString(wrong.privateRecall).contains("单位边际贡献"))
        assertTrue(wrong.attempts.isEmpty())
        assertTrue(wrong.plans.isEmpty())
        assertFalse(wrong.cueFor(target).log.first().right)
        assertEquals(1, shelf(wrong).privateQueue(day(at)).size)
    }

    @Test
    fun privateRetryDatesAndRemovalStayWithTheEntry() {
        val d = day(at)
        val first = saved()
        assertEquals(d + 1, first.cueFor(target).due)
        assertTrue(shelf(first).privateQueue(d).isEmpty())
        val delayed = first.recordCue(target, CueAction.Answer("单位边际贡献"), at + 86400000)
        assertEquals(d + 4, delayed.cueFor(target).due)
        val custom = delayed.recordCue(target, CueAction.Schedule(d + 9))
        val sameDay = custom.recordCue(target, CueAction.Answer("单位边际贡献"), at + 86400001)
        assertEquals(d + 9, sameDay.cueFor(target).due)
        val cancelled = sameDay.recordCue(target, CueAction.Schedule(null))
        assertTrue(shelf(cancelled).privateQueue(d + 20).isEmpty())
        val cleared = cancelled.recordCue(target, CueAction.Remove)
        assertEquals(original, cleared)
        val more =
            (1..45).fold(first) { row, i -> row.recordCue(target, CueAction.Answer("错误"), at + i) }
        assertEquals(40, more.cueFor(target).log.size)
    }

    @Test
    fun privateCueRevokedOnVisibilityOrSourceChange() {
        val e = saved()
        assertNotNull(Recall.retire(e, e.copy(note = "本机笔记")).privateRecall)
        val changed =
            listOf(
                e.copy(protected = false),
                e.copy(hidden = true),
                e.copy(reviewSource = true),
                e.copy(source = "已经更正"),
                e.copy(privacyEpoch = 1),
                e.copy(version = 2),
                e.copy(id = uid()),
            )
        changed.forEach { after ->
            assertNull(Recall.retire(e, after).privateRecall)
        }
        assertNull(Access.apply(shelf(e), e.id, true).single().privateRecall)
        assertNull(e.archive().privateRecall)
        assertTrue(
            runCatching { e.copy(protected = false).recordCue(target, CueAction.Help) }.isFailure,
        )
        assertTrue(runCatching { e.recordCue(target.copy(segment = 15), CueAction.Help) }.isFailure)
    }

    @Test
    fun privateCueExcludedFromSyncTextExportPadAndCourseFiles() {
        val e = saved()
        val s = shelf(e)
        assertTrue(s.projects.isEmpty())
        assertTrue(portableRows(s).rows.isEmpty())
        assertTrue(reconcileLibrary(s, emptyMap(), LibraryCheck()).merged.isEmpty())
        assertTrue(Access.exportable(s).isEmpty())
        assertFalse(e.canSeedPad())
        val stale = e.copy(protected = false)
        assertFalse(stale.canSeedPad())
        assertTrue(stale.copy(privateRecall = null).canSeedPad())
        val emitted = reconcileLibrary(shelf(stale), emptyMap(), LibraryCheck()).merged
        assertFalse(emitted.values.single().contains("privateRecall"))
        assertFalse(codec.encodeToString(Access.exportable(shelf(stale))).contains("privateRecall"))
        val root = listOf(File(".."), File(".")).first { File(it, "courses/linear.json").isFile }
        val book = codec.decodeFromString<Book>(File(root, "courses/linear.json").readText())
        val doc = CourseFiles.select(Catalogue(listOf(book)), book, s.campus, true)
        val raw = codec.encodeToString(doc)
        assertFalse(raw.contains("privateRecall") || raw.contains(e.question) || raw.contains(text))
    }

    @Test
    fun rejectPrivateRowsInMobileBrowserAndEnvelope() {
        val e = saved()
        val clean = e.copy(protected = false, privateRecall = null)
        val wire = reconcileLibrary(shelf(clean), emptyMap(), LibraryCheck()).merged
        val id = "n/" + e.id
        val row = codec.parseToJsonElement(wire.getValue(id)).jsonObject
        val state = codec.encodeToJsonElement(e.privateRecall)
        val bad =
            listOf(
                "mobile" to JsonPrimitive(codec.encodeToString(e.copy(protected = false))),
                "browser" to
                    JsonPrimitive(buildJsonObject { put("privateRecall", state) }.toString()),
                "privateRecall" to state,
            )
        bad.forEach { pair ->
            val line = JsonObject(row + pair).toString()
            assertTrue(
                pair.first,
                runCatching { reconcileLibrary(Shelf(), mapOf(id to line), LibraryCheck()) }
                    .isFailure,
            )
        }
        assertEquals(clean, reconcileLibrary(Shelf(), wire, LibraryCheck()).next.items.single())
    }
}
