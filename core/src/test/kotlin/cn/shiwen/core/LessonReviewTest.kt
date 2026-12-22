package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class LessonReviewTest {
    private val book =
        Handbook(
            Json.decodeFromString<List<Subject>>(
                listOf(File(".."), File("."))
                    .map { File(it, "resources/handbook.json") }
                    .first { it.isFile }
                    .readText(),
            ),
        )
    private val lesson =
        Todo("下次课", "微积分", "上课", "2031-04-12", "09:30", basis = listOf(Basis(body = "班级通知")))

    @Test
    fun keepsPlaceEditsButRetiresTheOldTime() {
        val draft = Warmup(lesson.id, "rcal4", lesson.date, lesson.title, "独立尝试", "复习", 100L)
        val room = lesson.revise(lesson.edit().copy(place = "A207"), 200L)
        assertEquals(draft, room.lessonState(listOf(draft), 300L).latest)
        val moved = room.revise(room.edit().copy(time = "14:30"), 400L)
        val view = moved.lessonState(listOf(draft), 500L)
        assertTrue(view.changed)
        assertNull(view.latest)
        assertEquals(draft, view.earlier.single())
        assertFalse(moved.copy(done = 700L).lessonState(emptyList(), 800L).active)
        assertFalse(moved.copy(closed = true).lessonState(emptyList(), 800L).active)
        assertEquals(moved, upcomingLessons(listOf(lesson.copy(kind = "交付"), moved), 800L).first())
        assertTrue(upcomingLessons(listOf(moved), moved.due()).isEmpty())
    }

    @Test
    fun weakQuestionMayBeTheSecondOne() {
        val paths = Paths(book, emptyList())
        val paper = book.make(book.subjects.first(), "章节练习", listOf("rcal1"))
        val answered =
            paper.edit(1) { it.copy(reply = "尝试") }.finish().edit(1) { it.copy(self = "retry") }
        val (base, _) = requireNotNull(paths.preview("rcal4", listOf(answered)))
        assertEquals("rcal1", base.id)
        assertEquals(answered.rows[1].question, paths.warmupQuestion(base, listOf(answered)))
    }

    @Test
    fun phraseFiltersAndSingleChapterRouteAreScoped() {
        val index =
            ResourceIndex()
                .add(
                    SchoolLink(
                        title = "回归入门",
                        scope = "选修",
                        url = "https://uni.example.edu/library",
                    ),
                )
        val phrase = "搜索十分钟内可下载的中文材料"
        val hit = index.find(book, emptyList(), phrase)
        assertTrue(
            hit.isNotEmpty() &&
                hit.all {
                    it.unit.isNotBlank() &&
                        it.minutes in 1..10 &&
                        it.lang == "中文" &&
                        it.url.isEmpty()
                },
        )
        val row = index.find(book, emptyList(), "回归入门１０分钟以内可以下载的中文资料").first { it.id == "rprob6" }
        assertTrue(
            index.find(book, emptyList(), phrase, held = setOf(row.id)).none { it.id == row.id },
        )
        assertEquals("", searchIntent("中文系").labels)
        val new = row.addReading()
        val append = hit.first { it.id != row.id }.addReading(new)
        assertEquals(new.steps.single(), append.steps.first())
        assertEquals("", append.steps.last().date)
        assertEquals(append, row.addReading(append))
        assertTrue(
            runCatching {
                index.find(book, emptyList(), "", ResourceFilter(type = "校内")).first().addReading()
            }
                .isFailure,
        )
    }

    @Test
    fun conflictsAreVisibleAcrossWeeksAndMidnight() {
        val a = lesson.edit().copy(time = "23:45", repeat = "2")
        val b = lesson.edit().copy(date = "2031-04-20", time = "00:05")
        val arrows = noticeOverlaps(emptyList(), listOf(a, b))
        assertTrue(arrows[0].single().contains("第 2 项"))
        assertTrue(arrows[1].single().contains("第 1 项"))
        assertTrue(
            noticeOverlaps(emptyList(), listOf(a, b.copy(time = "00:15"))).all { it.isEmpty() },
        )
        assertTrue(
            noticeOverlaps(listOf(lesson.copy(date = b.date, time = b.time)), listOf(a))
                .single()
                .isNotEmpty(),
        )
    }

    @Test
    fun platformNotesDoNotSetCompletionOrMoveThePresentation() {
        val term = Term()
        val subject = "观察课"
        val raw = "2031年4月10日19:30提交观察日志、2031年4月14日15:00展示观察日志"
        val first =
            term
                .accept(
                    subject,
                    term.suggest(raw, subject, "2031-04-01").map { it.copy(checked = true) },
                    at = 90L,
                )
                .term
        val (hand, talk) = first.ordered()
        val note = hand.setReceipt("已接收", 100L)
        assertEquals(0L, note.done)
        assertEquals(hand.basis, note.receiptView().notices)
        val done = note.copy(done = 150L)
        val both = first.set(done)
        val changes = both.suggest("提交观察日志提前至2031年4月8日，展示时间不变。", subject, "2031-04-01")
        val updated = both.accept(subject, changes.map { it.copy(checked = true) }, at = 200L).term
        val moved = updated.tasks.first { it.id == hand.id }
        assertEquals(150L, moved.done)
        assertTrue(moved.receiptView().outdated)
        assertEquals(talk, updated.tasks.first { it.id == talk.id })
        assertEquals(2, moved.receiptView().notices.size)
        assertEquals(moved.receiptView().notices, moved.setReceipt("", 300L).basis)
        assertTrue(runCatching { hand.setReceipt("随意内容") }.isFailure)
    }
}
