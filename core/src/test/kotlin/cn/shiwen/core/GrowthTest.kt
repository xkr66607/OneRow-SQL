package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class GrowthTest {
    private val root: File =
        listOf(File(".."), File(".")).first { File(it, "resources/handbook.json").isFile }
    private val handbook: Handbook =
        Handbook(
            Json.decodeFromString<List<Subject>>(File(root, "resources/handbook.json").readText()),
        )
    private val paths: Paths =
        Paths(
            handbook,
            Json.decodeFromString<List<PathPattern>>(
                File(root, "resources/routes.json").readText(),
            ),
        )
    private val route: LearningRoute =
        paths.create("portrait", "拍人像", "2026 秋季", "跨专业", "手机", "2026-09-01", "2026-09-07", 40)
    private val record =
        Statement(
            uid(),
            "角度",
            "2026 春季",
            "先前的拍摄",
            "本人固定角度后拍摄",
            "只供复查",
            "独立完成",
            "私人署名",
            now(),
            now(),
        )

    @Test
    fun reachEveryStep() {
        assertEquals(16, paths.patterns.size)
        assertTrue(
            paths.patterns
                .flatMap { it.stages }
                .all { it.unit == "" || it.unit in handbook.chapters },
        )
        assertEquals("portrait", paths.suggest("只有手机，每天四十分钟，一个月学人像摄影").id)
        assertEquals("interview", paths.suggest("我要完成一次访谈研究").id)
        assertEquals(
            15,
            paths
                .create(
                    "mine",
                    "测量",
                    "我的学期",
                    "",
                    "",
                    "2026-02-01",
                    "2026-03-01",
                    30,
                    "复现实验 | 用不同温度重做测量 | 提供原始数值 | 15",
                )
                .steps
                .single()
                .minutes,
        )
    }

    @Test
    fun planningKeepsOldWorkAndDoesNotPromiseAnImpossibleDeadline() {
        val x = route.step(0) { it.copy(proof = record.id, personal = "三次记录") }
        val w = Artifact(record, retained = true)
        val g = Growth().put(x).put(w)
        val live = g.credit(x, emptyList())
        assertEquals(setOf(0), live)
        val p = x.plan(live, "2026-09-11", "2026-09-11", 30)
        assertEquals(x.steps.first(), p.route.steps.first())
        assertEquals(90, p.shortage)
        assertEquals(120, p.raise)
        assertEquals("2026-09-14", p.extend)
        assertEquals(3, p.late.size)
        assertTrue(g.put(w.copy(revoked = true)).credit(p.route, emptyList()).isEmpty())
        assertTrue(g.remove(w.id).credit(x, emptyList()).isEmpty())
        assertTrue(
            g.put(w.copy(report = record.copy(help = "仅观摩")))
                .credit(p.route, emptyList())
                .isEmpty(),
        )
    }

    @Test
    fun changedItemsLoseProofAndCanNoLongerBeExported() {
        val e = Entry(question = "我观察到什么？", source = "同一个球的影子")
        val refs = Portfolio.sources(Shelf(items = listOf(e)))
        val x = Artifact(record, refs.single().ref)
        assertTrue(x.inspect(refs).ok)
        for (items in
            listOf(
                listOf(e.copy(privacyEpoch = 1)),
                listOf(e.copy(protected = true)),
                listOf(e.copy(hidden = true)),
                emptyList(),
            )) {
            val other = Portfolio.sources(Shelf(items = items))
            assertFalse(x.inspect(other).ok)
            assertTrue(runCatching { Portfolio.export(listOf(x), other) }.isFailure)
        }
        val data = Portfolio.export(listOf(x), refs)
        assertFalse(data.json().contains(e.id))
        assertFalse(data.text(true).contains("私人署名"))
        assertFalse(data.text(true).contains("只供复查"))
        val g = Portfolio.read(data.json()).merge(Growth()).next
        assertFalse(g.works.single().inspect(refs).ok)
        assertEquals(1, data.merge(g).duplicates)
        assertEquals(1, data.copy(works = listOf(record.copy(role = "冲突"))).merge(g).conflicts)
        assertEquals(0, data.merge(g.remove(record.id)).added)
    }

    @Test
    fun importedRecordFromWebIsUnconfirmedAndContainsNoRawMaterial() {
        val raw = File(root, "web/tests/portfolio-example.swfolio").readText()
        val file = Portfolio.read(raw)
        val imported = file.merge(Growth())
        assertEquals("三份侧光记录", imported.next.works.single().report.title)
        assertTrue(imported.next.works.single().imported)
        assertFalse(file.json().contains("合成人物不公开的原件标题"))
        assertEquals(file, Portfolio.read(file.json()))
    }

    @Test
    fun preclassCheckUsesPreviouslyMissedEvidence() {
        val b = handbook.subjects[0]
        val first = handbook.make(b, "章节练习", listOf("rcal1"))
        val answered =
            first.edit(0) { it.copy(reply = "有") }.finish().edit(0) { it.copy(self = "retry") }
        assertEquals("rcal3", paths.preview("rcal4", emptyList())?.first?.id)
        assertEquals("rcal1", paths.preview("rcal4", listOf(answered))?.first?.id)
    }
}
