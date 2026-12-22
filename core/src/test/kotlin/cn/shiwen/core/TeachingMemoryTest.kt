package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class TeachingMemoryTest {
    private val source =
        Entry(question = "电势差", course = "物理", source = "参考点很重要", memo = "用生活类比，不透露项目代号橙树")
    private val target = Entry(question = "重力势能", course = "物理")
    private val shelf =
        Shelf(items = listOf(source, target), profile = Profile(memoryAllowed = true))

    @Test
    fun permissionAndCourseRequired() {
        assertTrue(TeachingMemory.current(shelf, target, source))
        assertFalse(TeachingMemory.current(shelf.copy(profile = Profile()), target, source))
        assertFalse(TeachingMemory.current(shelf, target.copy(course = "数学"), source))
        assertFalse(TeachingMemory.current(shelf, target.copy(protected = true), source))
        assertTrue(
            TeachingMemory.current(
                shelf,
                target.copy(course = "数学", courseLinks = listOf("物理")),
                source,
            ),
        )
        val q = TeachingMemory.phrase(target.question, source)
        assertTrue(q.contains("类比"))
        assertFalse(q.contains("橙树") || q.contains(source.question))
        assertFalse(Access.exportable(shelf).any { it.memo.isNotEmpty() })
    }

    @Test
    fun invalidSourcesRetireInsideStorage() {
        for (e in
            listOf(
                source.copy(protected = true),
                source.copy(note = "改了"),
                source.copy(hidden = true),
                source.copy(question = "新题面"),
                source.copy(source = "改动"),
                source.copy(status = SourceStatus.REVOKED),
                source.copy(version = 2),
                source.copy(upstream = listOf("missing")),
            )) {
            val written = mutableListOf<Entry>()
            val changed =
                TeachingMemory.keep(shelf, shelf.copy(items = listOf(e, target)), written::add)
            assertEquals("", written.single().memo)
            assertTrue(TeachingMemory.candidates(changed, target).isEmpty())
            assertFalse(TeachingMemory.current(changed, target, source))
        }
    }

    @Test
    fun correctionDisplacesOldInstruction() {
        val corrected = source.copy(memo = "用反例让我对比")
        val changed =
            TeachingMemory.keep(shelf, shelf.copy(items = listOf(corrected, target))) {
                fail("do not purge a correction")
            }
        assertFalse(TeachingMemory.current(changed, target, source))
        assertTrue(TeachingMemory.current(changed, target, corrected))
        assertEquals(TeachingStyle.CONTRAST, TeachingStyle.suggest(corrected.memo))
        assertFalse(TeachingMemory.phrase(target.question, corrected).contains("类比"))
    }
}
