package cn.shiwen.core

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class PrivateCardTest {
    @Test
    fun separateUnlock() {
        val phrase = uid()
        val copy = phrase.toCharArray()
        val (key, start) = CardKey.unlock(copy, null)
        assertTrue(copy.all { it == '\u0000' })
        val sample = PrivateCard(cue = "路口", body = "蓝色路牌有四块")
        val cards = start.replace(sample)
        val first = DrawerSession(key, null, start)
        val (next, box) = first.save(null, cards)
        val encoded = codec.encodeToString(box)
        assertTrue("蓝色" !in encoded && "路口" !in encoded && phrase !in encoded)
        val (_, stored) =
            CardKey.unlock(phrase.toCharArray(), codec.decodeFromString<CardEnvelope>(encoded))
        assertEquals(cards, stored)
        val edit = next.cards.replace(sample.copy(body = "复测"))
        assertEquals(1, edit.list.size)
        val newer = next.save(box, edit).second
        assertNotEquals(box.iv, newer.iv)
        assertThrows(IllegalArgumentException::class.java) { first.save(newer, start) }
        assertThrows(IllegalArgumentException::class.java) { next.save(null, start) }
        assertThrows(Exception::class.java) { CardKey.unlock(uid().toCharArray(), box) }
        assertThrows(Exception::class.java) {
            CardKey.unlock(phrase.toCharArray(), box.copy(revision = uid()))
        }
    }

    @Test
    fun limits() {
        assertThrows(IllegalArgumentException::class.java) {
            CardKey.unlock("short".toCharArray(), null)
        }
        assertThrows(IllegalArgumentException::class.java) {
            PrivateCards(List(81) { PrivateCard() })
        }
        assertThrows(IllegalArgumentException::class.java) { PrivateCard(body = "中".repeat(12001)) }
    }
}
