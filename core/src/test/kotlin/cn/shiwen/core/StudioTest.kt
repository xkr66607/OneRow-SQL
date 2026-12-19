package cn.shiwen.core

import java.io.File
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class StudioTest {
    private val user = uid()

    private fun failToOpen(fn: () -> Unit) {
        assertTrue(runCatching { fn() }.isFailure)
    }

    @Test
    fun portableAuthenticatedProof() {
        val f =
            File(
                listOf(File(".."), File(".")).first { File(it, "web/tests").isDirectory },
                "web/tests/studio-vector.json",
            )
        val v = codec.parseToJsonElement(f.readText()).jsonObject
        fun field(s: String) = v.getValue(s).jsonPrimitive.content
        val key = HandoffLock(field("label").split('/')[2], field("key"))
        key.verify(key.proof())
        assertEquals(43, key.capability.length)
        assertEquals(field("plain"), key.read("proof", 1, field("sealed")))
        assertNotEquals(field("sealed"), HandoffLock(user, HandoffLock.create()).proof())
        failToOpen { HandoffLock(user, field("key")).verify(field("sealed")) }
        failToOpen { key.read("proof", 2, field("sealed")) }
        failToOpen { key.read("draft", 1, field("sealed")) }
    }

    @Test
    fun draftsAndRemoteVersionsAreNotInterchangeable() {
        val secret = HandoffLock.create()
        val key = HandoffLock(user, secret)
        val tablet = HandoffLock(user, secret)
        val p = PendingPage(HandoffPage(title = "河岸线", device = "手机", body = "湿地测量"))
        val doc = RemotePage(p.item.id, 1, p.op, key.encrypted(p))
        assertEquals(p.item, tablet.decodePage(p.item.id, doc))
        assertEquals(p, tablet.local(key.draft(p)))
        failToOpen { tablet.local(doc.box) }
        failToOpen { tablet.decodePage(uid(), doc) }
        failToOpen { key.decodePage(p.item.id, doc.copy(rev = 2)) }
        failToOpen { HandoffLock(user, HandoffLock.create()).local(key.draft(p)) }
        assertNotEquals(p.op, p.edit(p.item.copy(body = "复测")).op)
    }

    @Test
    fun duplicateAttributionKeepsDifferentConclusions() {
        val n = RoomNote(uid(), user, "甲", 1, "support", "有样本", "", true, true, false, now())
        val b =
            StudioRoom(
                uid(),
                "观察",
                "实验",
                "room",
                "owner",
                3,
                now(),
                listOf("样本", "补充"),
                listOf(
                    n,
                    n.copy(id = uid(), alias = "乙", user = uid()),
                    n.copy(id = uid(), kind = "limit", text = "没有对照组"),
                    n.copy(id = uid(), row = 2, merged = false),
                ),
                emptyList(),
                emptyList(),
                emptyList(),
            )
        val review = b.report()
        assertEquals(listOf(1), review.contrast)
        assertEquals(listOf(2), review.missing)
        assertEquals(listOf(2, 1), review.opinions.map { it.authors.size })
    }
}
