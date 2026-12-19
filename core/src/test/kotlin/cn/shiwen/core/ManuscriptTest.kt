package cn.shiwen.core

import java.io.File
import kotlinx.serialization.Serializable
import org.junit.*
import org.junit.Assert.*

@Serializable
private data class DemoQuote(
    val title: String,
    val family: String,
    val body: String,
    val n: String,
    val year: String,
    val conditions: String,
    val role: String,
)

@Serializable
private data class PaperFixture(
    val goal: String,
    val sources: List<DemoQuote>,
    val data: String,
    val omit: List<Int>,
)

class ManuscriptTest {
    private val root = listOf(File("."), File("..")).first { File(it, "web/tests").isDirectory }
    private val demo =
        codec.decodeFromString<PaperFixture>(
            File(root, "web/tests/inquiry-example.json").readText(),
        )
    private val run =
        DataRun(
            name = "北门计时",
            unit = "分钟",
            condition = "晚课后",
            raw = demo.data,
            omitted = demo.omit,
            why = "重号与设备故障",
        )
    private val shelf =
        Shelf(items = demo.sources.map { Entry(question = it.title, source = it.body) })
    private val rows =
        demo.sources.mapIndexed { i, x ->
            RoundNote(
                family = x.family,
                ref = Pinpoint.from(shelf.items[i]),
                citation = Citation(year = x.year, sample = x.n, conditions = x.conditions),
            )
        }
    private val part =
        ClaimNote(
            "发现",
            text = "这次记录证明了所有情况都有帮助。",
            reason = "预约区不同",
            links = rows.mapIndexed { i, r -> r.link(demo.sources[i].role) },
            run = run.id,
        )
    private val draft = PaperDraft(demo.goal, author = "林同学", paragraphs = listOf(part))
    private val m = Manuscript(draft, runs = listOf(run))
    private val p = Project(ActivityKind.INQUIRY, goal = demo.goal, rounds = rows, manuscript = m)

    @Test
    fun showsBothCasesAndUnknown() {
        val report = p.printable(shelf).plain()
        assertEquals(2, p.paperReview(shelf).paragraphs.single().count)
        assertTrue(
            listOf("样本 100", "样本 未披露", "同源引用", "[3] 反例", "n=4", "中位数 2.5").all { it in report },
        )
        assertFalse(listOf("样本 0", "S05", "本周观察了100名学生").any { it in report })
        assertFalse(
            p.paperReview(shelf, draft.copy(paragraphs = listOf(part.copy(reason = "")))).allow,
        )
        val noData = draft.copy(paragraphs = listOf(part.copy(run = "")))
        assertEquals("没有其他支持依据", p.withdrawalPreview(shelf, rows[1], noData).single().note)
        assertTrue(p.withdrawalPreview(shelf, rows[2]).single().lostCounter)
    }

    @Test
    fun sourcesAffectFiguresAndRestoringDoesNotReauthorize() {
        val test = part.copy(links = part.links.dropLast(1))
        val doc = draft.copy(paragraphs = listOf(test, ClaimNote("计划", text = "下次继续")))
        val before =
            m.copy(draft = doc, runs = listOf(run.copy(links = listOf(part.links.last()))))
                .publish("第一版")
        val project = p.copy(manuscript = before.restore(0))
        val record = shelf.items.last()
        for (stale in
            listOf(
                record.copy(hidden = true),
                record.copy(privacyEpoch = 2),
                record.copy(protected = true),
                record.copy(version = 4),
            )) {
            val s = shelf.copy(items = shelf.items.dropLast(1) + stale)
            assertEquals(listOf(1), project.paperReview(s).blocked.map { it.number })
            assertTrue(runCatching { project.printable(s) }.isFailure)
        }
        assertFalse(
            project
                .copy(rounds = rows.dropLast(1) + rows.last().copy(edition = uid()))
                .paperReview(shelf)
                .allow,
        )
    }

    @Test
    fun keepsFailedWorkWithoutDroppingRepeatedObservations() {
        val z = run.inspect()
        assertEquals(6, z.before.n)
        assertEquals(3.0, z.before.median)
        assertEquals(4, z.after.n)
        assertEquals(2.5, z.after.median)
        assertEquals(2.25, z.after.average)
        assertEquals(listOf(1, 1, 1, 1), listOf(z.invalid, z.missing, z.repeats, z.candidates))
        assertEquals(0.0, z.rows.last().value)
        assertEquals(demo.data, z.rows.joinToString("\n") { it.raw })
        assertTrue(run.copy(why = "").issue().contains("排除"))
        val none = run.copy(raw = "a,NaN\nb,未披露\nc,=1+2", omitted = emptyList())
        assertNull(none.inspect().before.average)
        assertTrue(none.issue().contains("失败"))
        assertTrue(none.copy(failure = "故障").issue().isEmpty())
    }

    @Test
    fun changeOneParagraphAndKeepHistory() {
        val old = ClaimNote("解释", text = "入口的的排队时间")
        val saved = m.copy(draft = draft.copy(paragraphs = listOf(part, old))).publish("初稿")
        val delta =
            saved.draft
                .change(part.id) { it.revise("证明了", false) }
                .change(old.id) { it.revise("的的", true) }
        val v = saved.copy(draft = delta)
        assertEquals("解释 · 正文", saved.draft.diff(v.draft).single().first)
        val txt = p.copy(manuscript = v).printable(shelf).plain()
        assertTrue("入口的排队时间" in txt && "证明了" in txt)
        val latest = v.restore(0)
        assertEquals(3, latest.versions.size)
        assertEquals(saved.draft, latest.draft)
        val raw = codec.encodeToString(Manuscript.serializer(), latest)
        assertEquals(latest, codec.decodeFromString<Manuscript>(raw))
        val bad =
            m.copy(
                draft =
                    draft.copy(title = "</title><script>alert(1)</script>").change(part.id) {
                        it.copy(speak = "<img src=x>")
                    },
            )
        val deck = p.copy(manuscript = bad).printable(shelf).slides()
        assertTrue(
            "default-src" in deck && "&lt;img" in deck && "<script" !in deck && "<img" !in deck,
        )
    }
}
