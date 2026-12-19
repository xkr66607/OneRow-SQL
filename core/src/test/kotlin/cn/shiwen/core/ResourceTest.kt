package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class ResourceTest {
    private val file =
        listOf(File(".."), File("."))
            .map { File(it, "resources/handbook.json") }
            .first { it.isFile }
    private val book = Handbook(Json.decodeFromString<List<Subject>>(file.readText()))

    @Test
    fun definiteAndIndefiniteIntegralsHaveDifferentLandingPages() {
        for (q in listOf("定积分", "微积分基本公式")) assertEquals(
            "rcal7",
            book.matching(q).first().second.first().id,
        )
        assertEquals("rcal6", book.matching("不定积分").first().second.first().id)
        assertTrue(book.matching("曲面积分").isEmpty())
    }

    @Test
    fun directoryIsSearchableAndOffline() {
        val index = ResourceIndex()
        val items = index.find(book, emptyList(), "")
        assertEquals(102, items.distinctBy { it.id }.size)
        assertEquals(26, items.count { it.url.isNotEmpty() })
        assertEquals(76, items.count { it.unit.isNotEmpty() })
        val hit =
            index.find(
                book,
                emptyList(),
                "回归入门",
                ResourceFilter(chinese = true, exercise = true, save = true, quick = true),
            )
        assertTrue(hit.any { it.unit == "rprob6" })
        assertTrue(book.chapters.getValue("rprob6").plainText().contains("预测值为 11"))
        val pinned = index.pin("rprob6")
        assertEquals(
            "rprob6",
            pinned.find(book, emptyList(), "", ResourceFilter(pins = true)).single().unit,
        )
    }

    @Test
    fun localAndRestrictedEntriesStayScoped() {
        val link =
            SchoolLink(title = "校内课程", scope = "选修", url = "https://Library.example.org/school")
        val index = ResourceIndex().add(link)
        assertTrue(runCatching { index.add(link.copy(id = uid())) }.isFailure)
        listOf(
                "http://example.org",
                "https://example.org/?token=abc",
                "https://user@example.edu",
                "https://127.0.0.1/test",
                "https://example.edu/#abc",
                "file:///a",
            )
            .forEach {
                assertFalse(ResourceIndex.safeAddress(it))
            }
        val e = Entry(question = "回归入门作业", source = "因变量", protected = true)
        assertTrue(index.find(book, listOf(e), "回归", ResourceFilter(type = "个人")).isEmpty())
        val marked = index.flag(link.id, "需登录").pin(link.id)
        assertEquals(
            "https://library.example.org/school",
            marked.find(book, listOf(e), "", ResourceFilter(type = "校内")).single().url,
        )
        assertEquals(ResourceIndex(), marked.drop(link.id))
    }
}
