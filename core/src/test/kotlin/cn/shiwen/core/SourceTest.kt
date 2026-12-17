package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class SourceTest {
    val source = Entry(question = "试验记录", source = "样本是120件。样本是120件。另一组是5人。")
    val a = Evidence.cite(source, Tutor.lines(source)[0])
    val b = Evidence.cite(source, Tutor.lines(source)[1])
    val another = Entry(question = "复核报告", source = "另一家机构也进行了访谈。")
    val c = Evidence.cite(another, Tutor.lines(another).single())

    fun make(link: Reference) =
        Entry(
            kind = Kind.CLOZE,
            question = "样本是 ____ 件",
            answer = "120",
            source = link.quote,
            links = listOf(link),
        )

    private val t = now()

    @Test
    fun twoIdenticalSentencesHaveDistinctIdentity() {
        val keep = make(b)
        val old =
            Practice.submit(make(a), Work("132"), 0)
                .plan(Origin.STAR, day() + 2)
                .plan(Origin.PERSONAL, day() + 1)
        val independent = make(a).copy(links = emptyList())
        val unrelated = make(Evidence.cite(source, Tutor.lines(source)[2]))
        val snapshot = Shelf(listOf(source, old, keep, independent, unrelated))
        val impact = SourceChanges.preview(snapshot, source.id, 1, "S1", "120", "132", "复核样本量", t)
        assertEquals("样本是132件。样本是120件。另一组是5人。", impact.source.source)
        assertEquals(2, impact.unaffected)
        assertEquals(1, impact.fixed)
        val card = impact.changes.single()
        assertEquals(old.id, card.id)
        assertEquals(Result.BAD, card.attempts.single().original.result)
        assertEquals(Result.OK, card.grade(card.attempts.single()).result)
        assertEquals(2, card.plans.size)
        assertEquals(old.starred, card.starred)
        assertEquals(old.dueFrom(Origin.PERSONAL), card.dueFrom(Origin.PERSONAL))
        assertEquals("120", keep.answer)
        assertEquals(
            impact,
            SourceChanges.preview(snapshot, source.id, 1, "S1", "120", "132", "复核样本量", t),
        )
    }

    @Test
    fun reportNeedsAuthorReviewAndNoSourceIsCountedTwice() {
        val refs =
            listOf(
                a.copy(origin = "同一封信", nature = Nature.RELAY),
                b.copy(origin = " 同一封信 ", nature = Nature.RELAY),
                c.copy(origin = "录音 3", nature = Nature.FIRST, relation = Relation.DISPUTE),
            )
        val s = Shelf(listOf(source, another))
        val report =
            Evidence.compare(s, refs, "能推断全年吗？", "我暂不同意。", "只有三月的数据。")
                .plan(Origin.PERSONAL, day() + 1)
        assertTrue(Evidence.describe(refs).any { "2 组" in it })
        assertTrue(Evidence.describe(refs).any { "同源" in it })
        val affected =
            SourceChanges.preview(
                s.copy(items = s.items + report),
                source.id,
                1,
                "S2",
                "120",
                "100",
                "老师确认",
            )
        val pending = affected.changes.single()
        assertEquals(report.answer, pending.answer)
        assertTrue(pending.reviewSource)
        assertEquals(report.plans, pending.plans)
        assertNull(pending.due)
        assertEquals("待复核", Practice.level(pending).takeLast(3))
        assertTrue(runCatching { Tutor.request(pending, "请解释", Teaching.EXPLAIN) }.isFailure)
        assertTrue(runCatching { Practice.submit(pending, Work("A"), 0) }.isFailure)
    }

    @Test
    fun changedSegmentCannotSilentlyChangeItsNeighbours() {
        val ambiguous = source.copy(source = "120和120一样。")
        assertTrue(
            runCatching {
                SourceChanges.preview(
                    Shelf(listOf(ambiguous)),
                    source.id,
                    1,
                    "S1",
                    "120",
                    "121",
                    "复核",
                )
            }
                .isFailure,
        )
        for ((ver, new) in listOf(4 to "132", 1 to "132。100", 1 to "120")) {
            assertTrue(
                runCatching {
                    SourceChanges.preview(
                        Shelf(listOf(source)),
                        source.id,
                        ver,
                        "S2",
                        "120",
                        new,
                        "复核",
                    )
                }
                    .isFailure,
            )
        }
    }

    @Test
    fun mixedRecordsInheritPrivacyAndRejectStaleLinks() {
        val shelf = Shelf(listOf(source.copy(protected = true), another))
        val report = Evidence.compare(shelf, listOf(a, c), "对读", "不确定", "缺失")
        assertTrue(report.protected)
        assertTrue(runCatching { Tutor.request(report, "原文", Teaching.LEAD) }.isFailure)
        assertTrue(
            runCatching {
                Evidence.compare(shelf, listOf(a, c.copy(version = 2)), "比较", "暂缓", "不确定")
            }
                .isFailure,
        )
        assertTrue(
            runCatching { Evidence.compare(shelf, listOf(a, b), "同一份", "观点", "边界") }.isFailure,
        )
    }
}
