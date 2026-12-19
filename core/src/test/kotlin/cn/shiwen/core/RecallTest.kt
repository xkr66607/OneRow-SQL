package cn.shiwen.core

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Test

class RecallTest {
    private val day = LocalDate.of(2026, 12, 15)
    private val created =
        day.minusDays(2).atTime(22, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    private val e =
        Entry(
            question = "访谈",
            course = "调研",
            created = created,
            source = "未获授权的正文。",
            note = "受访人姓名不导出。试点样本量为32人。后续复核。",
            anchor = Anchor(fileLabel = "私有文件名.txt"),
        )
    private val a = Recall.grant(e, "笔记", listOf(1))
    private val b = Recall.grant(e.copy(id = uid(), note = "试点样本量为37人。"), "笔记", listOf(0))
    private val s = Shelf(items = listOf(a, b))

    @Test
    fun answerOnlyApproved() {
        val records = Recall.find(s, "我上周怎么记的样本量？", true, today = day)
        assertEquals(2, records.size)
        assertEquals(1, Recall.different(records).size)
        assertTrue(Recall.find(s, "样本量", true, RecallFilter(until = created)).isEmpty())
        assertTrue(Recall.find(s, "样本量", true, RecallFilter(course = "生化")).isEmpty())
        assertTrue(Recall.find(s, "姓名", true).isEmpty())
        assertTrue(Recall.find(s, "正文", true).isEmpty())
        val txt = Recall.digest(s, records)
        assertTrue("S2" in txt && "32人" in txt && "37人" in txt)
        assertFalse(listOf("未获", "正文", "姓名", "复核", "私有").any { it in txt })
    }

    @Test
    fun withdrawnChangedOrHidden() {
        val items = Recall.find(s, "样本量", true).filter { it.id == a.id }
        for (x in
            listOf(
                a.copy(protected = true),
                a.copy(hidden = true),
                a.copy(reviewSource = true),
                a.copy(note = "新"),
                a.copy(question = "改名"),
                a.copy(course = "新课程"),
                a.copy(version = 2),
                a.copy(privacyEpoch = 1),
            )) {
            val next = Recall.retire(a, x)
            assertNull(next.permit)
            assertThrows(IllegalArgumentException::class.java) {
                Recall.digest(Shelf(listOf(next)), items)
            }
        }
        for (x in listOf(a.copy(permit = null), Recall.grant(a, "笔记", listOf(1)))) {
            assertThrows(IllegalArgumentException::class.java) {
                Recall.digest(Shelf(listOf(x)), items)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            Recall.grant(a.copy(protected = true), "笔记", listOf(0))
        }
    }

    @Test
    fun keepCopies() {
        assertEquals(
            2,
            Recall.duplicates(s.items + a.copy(id = uid(), protected = true)).single().size,
        )
        assertEquals(2, Recall.grouped(Recall.find(s, "正文")).single().size)
        val rows =
            listOf("Rule x² is not x", "Rule x2 is not x", "rule x2 is not x", "rule x2 is notx")
                .map { e.copy(source = it) }
        assertTrue(Recall.duplicates(rows).isEmpty())
    }

    @Test
    fun booksAndMovies() {
        val book = Volume("草稿", "组织", listOf(Edition.sections("第一节 观察\n核对样本量。", PaperMeta("春"))))
        val m =
            Footage(
                "实录",
                "content://provider/file",
                "1".repeat(64),
                5000,
                1000,
                shift = 250,
                cues = listOf(CaptionLine(SectionTime(100, 4500), "样本量不足")),
            )
        val s = Shelf(films = listOf(m), volumes = listOf(book))
        assertTrue(Recall.find(s, "样本量").isEmpty())
        val local = s.copy(volumes = listOf(book.copy(lock = false)))
        val list = Recall.find(local, "样本量", filter = RecallFilter(movies = true))
        assertEquals(2, list.size)
        assertEquals(350L, list.first { it.kind == "视频" }.time)
        assertEquals(1, list.first { it.kind == "长文" }.index)
        assertTrue(Recall.find(local, "样本量", true, RecallFilter(movies = true)).isEmpty())
    }
}
