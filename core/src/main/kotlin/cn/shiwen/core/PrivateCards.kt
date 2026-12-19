package cn.shiwen.core

import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

@Serializable
data class PrivateCard(
    val id: String = uid(),
    val cue: String = "",
    val body: String = "",
    val updated: Long = now(),
) {
    init {
        require(cue.length <= 160 && body.length <= 12000 && uidString(id))
    }
}

private fun uidString(id: String) = runCatching {
    UUID.fromString(id).toString() == id
}
    .getOrDefault(false)

@Serializable
data class PrivateCards(val list: List<PrivateCard> = emptyList()) {
    init {
        require(list.size <= 80 && list.map { it.id }.distinct().size == list.size)
    }

    fun replace(x: PrivateCard, at: Long = now()) =
        PrivateCards(listOf(x.copy(updated = at)) + list.filterNot { it.id == x.id })
}

@Serializable
data class CardEnvelope(
    val version: Int = 1,
    val revision: String,
    val salt: String,
    val iv: String,
    val data: String,
) {
    init {
        require(
            version == 1 &&
                uidString(revision) &&
                salt.length == 24 &&
                iv.length == 16 &&
                data.length <= 11000000,
        )
    }
}

private fun ByteArray.base() = Base64.getEncoder().encodeToString(this)

private fun String.bytes() = Base64.getDecoder().decode(this)

class CardKey private constructor(private val handle: SecretKey, private val salt: String) {
    private fun cipher(action: Int, nonce: ByteArray, revision: String): Cipher {
        require(nonce.size == 12)
        return Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(action, handle, GCMParameterSpec(128, nonce))
            updateAAD("shiwen.private.cards.1/$revision".toByteArray())
        }
    }

    fun encrypt(cards: PrivateCards): CardEnvelope {
        val id = uid()
        val iv = random(12)
        val raw = codec.encodeToString(cards).toByteArray()
        try {
            return CardEnvelope(
                revision = id,
                salt = salt,
                iv = iv.base(),
                data = cipher(Cipher.ENCRYPT_MODE, iv, id).doFinal(raw).base(),
            )
        } finally {
            raw.fill(0)
        }
    }

    private fun decrypt(box: CardEnvelope): PrivateCards {
        val plain =
            cipher(Cipher.DECRYPT_MODE, box.iv.bytes(), box.revision).doFinal(box.data.bytes())
        try {
            return codec.decodeFromString<PrivateCards>(String(plain, Charsets.UTF_8))
        } finally {
            plain.fill(0)
        }
    }

    companion object {
        const val IDLE_MS = 90000L
        private val rng = SecureRandom()

        private fun random(n: Int) = ByteArray(n).also { rng.nextBytes(it) }

        fun unlock(pass: CharArray, box: CardEnvelope?): Pair<CardKey, PrivateCards> {
            val salt = box?.salt?.bytes() ?: random(16)
            val spec =
                try {
                    require(
                        pass.size in 12..128 &&
                            pass.count { !it.isWhitespace() } >= 12 &&
                            salt.size == 16,
                    )
                    PBEKeySpec(pass, salt, 600000, 256)
                } finally {
                    pass.fill('\u0000')
                }
            val bytes =
                try {
                    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                        .generateSecret(spec)
                        .encoded
                } finally {
                    spec.clearPassword()
                }
            val handle =
                try {
                    SecretKeySpec(bytes, "AES")
                } finally {
                    bytes.fill(0)
                }
            val key = CardKey(handle, salt.base())
            return key to if (box == null) PrivateCards() else key.decrypt(box)
        }
    }
}

class DrawerSession(val key: CardKey, val revision: String?, val cards: PrivateCards) {
    fun save(current: CardEnvelope?, next: PrivateCards): Pair<DrawerSession, CardEnvelope> {
        require(current?.revision == revision)
        val box = key.encrypt(next)
        return DrawerSession(key, box.revision, next) to box
    }
}
