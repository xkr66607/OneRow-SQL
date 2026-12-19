package cn.shiwen.core

import java.io.File
import kotlinx.serialization.Serializable
import org.junit.Assert.*
import org.junit.Test

class GuidanceTest {
    private val root =
        listOf(File(".."), File(".")).first { File(it, "resources/guidance.json").isFile }
    private val guide =
        Guide(
            codec.decodeFromString<List<Approach>>(
                File(root, "resources/guidance.json").readText(),
            ),
            codec.decodeFromString<GuideParams>(
                File(root, "resources/guide-helper.json").readText(),
            ),
        )

    @Serializable data class Query(val q: String, val expected: String)

    @Test
    fun weakSignalsDoNotBecomeASpecificHint() {
        val rows =
            codec.decodeFromString<List<Query>>(File(root, "web/tests/guide-dec19.json").readText())
        val ranks = rows.map { guide.classify(it.q) }
        val direct =
            rows.indices.filter { ranks[it].isNotEmpty() && !guide.askDirection(ranks[it]) }
        assertEquals(72, rows.size)
        assertEquals(
            44,
            rows.indices.count { rows[it].expected == ranks[it].firstOrNull()?.method?.unit },
        )
        assertEquals(40, direct.size)
        assertEquals(36, direct.count { rows[it].expected == ranks[it].first().method.unit })
        assertTrue(guide.askDirection(guide.classify("我想换一个变量")))
    }

    @Test
    fun sharedCorpusAndUnseenPlainLanguage() {
        assertEquals(216, guide.methods.sumOf { it.examples.size })
        val samples =
            codec.decodeFromString<List<Query>>(
                File(root, "web/tests/guide-unseen.json").readText(),
            )
        assertEquals(60, samples.size)
        val choices = samples.map { guide.classify(it.q).firstOrNull()?.method?.unit }
        assertEquals(54, samples.indices.count { samples[it].expected == choices[it] })
        assertEquals(3, choices.count { it == null })
        assertTrue(guide.classify("期中考试范围？").isEmpty())
        assertTrue(guide.classify("你是谁").isEmpty())
        assertTrue(guide.classify("本周会考哪几节循环").isEmpty())
        assertEquals("rsoc5", guide.classify("能用期末考试成绩直接推断补课导致进步吗？").first().method.unit)
        assertEquals("rlin4", guide.classify("x+2y=8，2x+4y=14 这组怎么做").first().method.unit)
        assertTrue(guide.classify("waiting for you").isEmpty())
        assertTrue(guide.suggested(Guidance.new(Entry(question = "这周考什么？")), null).isEmpty())
    }

    @Test
    fun localGuideRetrievesEvidenceAndRemembersHelpWithoutTrustingOldReferences() {
        val e = Entry(question = "是房间导致出勤率提高吗", source = "原房间为单层。出勤率提高后增加晚班车。")
        val s = Guidance.new(e).copy(checked = true, segment = 1)
        assertEquals(1, guide.evidence(Tutor.lines(e), s.question).first())
        val saved = s.attach(e, Aid.HINT)
        assertEquals(Aid.HINT, saved.draft?.help)
        assertTrue(s.current(saved))
        assertFalse(s.current(saved.copy(version = 2)))
        assertFalse(s.current(saved.copy(privacyEpoch = 2)))
        assertFalse(s.current(saved.copy(hidden = true)))
        val again = s.copy(own = "同一周还有其他变化").attach(saved, Aid.EXAMPLE)
        assertEquals(1, again.guidance.size)
        assertEquals(Aid.EXAMPLE, again.draft?.help)
        assertTrue(runCatching { s.attach(e.copy(version = 2)) }.isFailure)
    }

    @Test
    fun symbolicCheckReportsOneWitnessButNeverClaimsProof() {
        val d = IdentityProbe.inspect("(x+1)²=x^2+1")
        assertTrue(d.detail.contains("左边为 4，右边为 2"))
        assertEquals("先限定取值范围", IdentityProbe.inspect("(x²-9)/(x-3)=x+3").title)
        assertTrue(IdentityProbe.inspect("0.2+0.1=0.3").detail.contains("3/10"))
        assertEquals("本次试算未见差异", IdentityProbe.inspect("(x+1)²=x²+2x+1").title)
        assertEquals("这一步数值相等", IdentityProbe.inspect("−2^2=-4").title)
        assertEquals("先限定取值范围", IdentityProbe.inspect("0^0=1").title)
        for (x in
            listOf(
                "",
                "1=1=1",
                "3foo=3",
                "1 2 = 12",
                "2^23=1",
                "sin(x)=x",
                "3+(=3",
                "12=12!",
            )) assertEquals("暂不能检验", IdentityProbe.inspect(x).title)
    }
}
