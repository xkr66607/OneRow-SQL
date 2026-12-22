package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class DegreeDirectoryTest {
    private val data by lazy {
        val f =
            listOf(File("."), File(".."))
                .map { File(it, "resources/degree-directory.json") }
                .first { it.isFile }
        Json.decodeFromString<DegreeDirectory>(f.readText())
    }

    private fun majors(q: String, level: String = "") = data.lookup("major", q, level)

    private fun schools(q: String) = data.lookup("school", q)

    @Test
    fun totalsAgreeWithPublishedSources() {
        assertEquals(listOf(2952, 244, 883, 184, 1150), data.groups.map { it.rows.size })
        assertEquals(3196, schools("").size)
        assertEquals(2217, majors("").size)
        val counts = majors("").groupingBy { it.level }.eachCount()
        assertEquals(117, counts["研究生 · 一级学科"])
        assertEquals(36, counts["研究生 · 专业学位（硕博）"])
        assertEquals(31, counts["研究生 · 专业学位（仅硕士）"])
        assertEquals(811, counts["高职专科"])
        assertEquals(339, counts["职业本科"])
        assertEquals(1412, data.lookup("school", "", "普通高校 · 本科").size)
        assertEquals(1540, data.lookup("school", "", "普通高校 · 专科").size)
    }

    @Test
    fun namesCodesAndPossibleAliases() {
        val hits = schools("北大")
        assertTrue(hits.size > 1)
        assertTrue(hits.take(6).any { it.name == "北京大学" })
        assertTrue(hits.single { it.name == "北京大学" }.reason.startsWith("可能的简称"))
        assertEquals("北京大学", schools("４１１１０１０００１").single().title)
        assertEquals(0, schools("北京大学").first().score)
        assertTrue(schools("浮岚合成学院").isEmpty())
        assertTrue(majors("4111010001").isEmpty())
        assertEquals("软件工程", majors("软工").single { it.code == "080902" }.name)
    }

    @Test
    fun distinctLevelsAndLegacyCode() {
        assertEquals(
            listOf("1002", "100201K", "1051", "520101K"),
            majors("临床医学").filter { it.name == "临床医学" }.map { it.code },
        )
        assertEquals(listOf("330302", "530302"), majors("大数据与会计").map { it.code })
        assertEquals("软件工程（080902 · 普通本科）", majors("软件工程", "普通本科").first().title)
        assertEquals("0835", majors("软件工程", "研究生 · 一级学科").first().code)
        val candidate = majors("０８３２０１tk").single()
        assertEquals("原专业代码相同", candidate.reason)
        assertEquals("140001TK", candidate.code)
    }

    @Test
    fun distinctCandidateWhenOldCodeWasReused() {
        val former = majors("0651").filter { it.relation.isNotEmpty() }
        assertEquals(listOf("0651", "1451"), former.map { it.code })
        assertEquals("原 0651 文物与博物馆 → 0651 博物馆", former[0].relation)
        assertEquals("原 0651 文物与博物馆 → 1451 文物", former[1].relation)
        assertEquals(
            listOf("1301", "1352", "1353"),
            majors("音乐与舞蹈学").filter { it.relation.isNotEmpty() }.map { it.code }.sorted(),
        )
        assertEquals("信息资源管理", majors("图书情报与档案管理").first().name)
        assertEquals("", majors("工商管理").single { it.code == "1251" }.relation)
        assertEquals(
            "原 1202 工商管理 → 1202 工商管理学",
            majors("工商管理").single { it.code == "1202" }.relation,
        )
        assertFalse(majors("0651", "普通本科").any { it.relation.isNotEmpty() })
    }

    @Test
    fun invalidIndexDataCannotBeOpened() {
        val g = data.groups.first()
        assertTrue(runCatching { data.copy(groups = listOf(g, g)) }.isFailure)
        assertTrue(
            runCatching { g.copy(link = "https://www.moe.gov.cn.invalid/schools") }.isFailure,
        )
        assertTrue(runCatching { g.copy(rows = listOf(listOf("999", "误码", "未知"))) }.isFailure)
        assertTrue(runCatching { g.copy(rows = listOf(listOf("4111010001", "", "未知"))) }.isFailure)
    }
}
