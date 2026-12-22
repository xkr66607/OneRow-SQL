package cn.shiwen.core

import org.junit.Assert.*
import org.junit.Test

class InkReturnTest {
    private val book = InkBook().bind(InkArea.row(1)).mark { it.copy(text = "y=x", checked = true) }
    private val owner = Entry(question = "测试板书", protected = true, ink = book)
    private val link = InkReturn(owner.id, owner.version, owner.privacyEpoch, book.selected, 1)
    private val child =
        Entry(
            question = "只问一步",
            source = "y=x",
            protected = true,
            anchor = Anchor(inkReturn = link),
        )

    @Test
    fun cannotReturnAfterRevokeChangeOrDelete() {
        assertEquals(book, link.resolve(child, owner))
        assertNull(link.resolve(child, null))
        assertNull(link.resolve(child.copy(protected = false), owner))
        for (invalid in
            listOf(
                owner.copy(privacyEpoch = 1L),
                owner.copy(hidden = true),
                owner.copy(status = SourceStatus.REVOKED),
                owner.copy(ink = book.copy(paused = true)),
                owner.copy(ink = book.mark { it.copy(version = 2) }),
                owner.copy(ink = book.mark { it.copy(text = "y=2*x") }),
            )) {
            assertNull(link.resolve(child, invalid))
        }
    }

    @Test
    fun localLabHasNoSuggestionAndNeverLeavesTheDevice() {
        val s = Guidance.new(child).copy(checked = true, segment = 0)
        val item = s.attach(child)
        val ref = ExperimentRef(item.id, item.version, item.privacyEpoch, s.id, 0, localOnly = true)
        assertTrue(ref.valid(item))
        assertFalse(ref.copy(localOnly = false).valid(item))
        assertNull(ref.candidate(item))
        val lab = LabNote(experiment = Experiment(input = LabInput(), parent = ref))
        val shelf = Shelf(items = listOf(owner, item), labs = listOf(lab))
        assertTrue(Access.exportable(shelf).isEmpty())
        assertTrue(Portfolio.sources(shelf).isEmpty())
        val plan = reconcileLibrary(shelf, emptyMap(), LibraryCheck())
        assertTrue(plan.merged.isEmpty())
    }
}
