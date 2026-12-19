package cn.shiwen.core

import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString

private val studioUid = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

private fun String.validId() = studioUid.matches(this)

private val privileges = setOf("owner", "edit", "read")
val roomKinds =
    mapOf("support" to "可以支持", "limit" to "不能推出", "question" to "还要核实", "connection" to "跨学科联系")

fun permissionName(s: String) =
    when (s) {
        "owner" -> "发起人"
        "edit" -> "批注与认领"
        else -> "仅读"
    }

fun displayName(alias: String, user: String) =
    alias + if (user.isNotEmpty()) " · " + user.take(8) else ""

@Serializable
data class StudioDevice(val id: String, val label: String, val created: Long, val seen: Long)

@Serializable data class StudioEvent(val at: Long, val kind: String)

@Serializable
data class StudioUser(
    val user: String,
    val login: String,
    val alias: String,
    val device: String,
    val proof: String,
    val devices: List<StudioDevice>,
    val events: List<StudioEvent>,
    val token: String = "",
) {
    init {
        require(
            user.validId() &&
                device.validId() &&
                proof.length <= 512 &&
                devices.size <= 12 &&
                events.size <= 40 &&
                alias.length <= 28 &&
                devices.all { it.id.validId() && it.label.length <= 40 },
        )
    }

    val who
        get() = displayName(alias, user)

    val label
        get() = devices.find { it.id == device }?.label ?: "安卓"
}

@Serializable
data class RoomTitle(
    val id: String,
    val title: String,
    val access: String,
    val mode: String,
    val rev: Int,
    val expires: Long,
) {
    init {
        require(id.validId() && title.length <= 72 && access in privileges && rev > 0)
    }
}

@Serializable
data class Admission(
    val id: String,
    val access: String,
    val expires: Long,
    val user: String = "",
    val alias: String = "",
) {
    init {
        require(
            id.validId() &&
                access in privileges &&
                (user.isEmpty() || user.validId()) &&
                alias.length <= 28,
        )
    }
}

@Serializable
data class StudioList(val rooms: List<RoomTitle>, val waiting: List<Admission>) {
    init {
        require(rooms.size <= 24 && waiting.size <= 15)
    }
}

@Serializable
data class GuestPass(val invite: String, val code: String, val access: String, val expires: Long) {
    init {
        require(invite.validId() && Regex("[A-F0-9]{24}").matches(code) && access in privileges)
    }
}

@Serializable
data class InvitationView(
    val invite: String,
    val host: String,
    val alias: String,
    val title: String,
    val mode: String,
    val count: Int,
    val access: String,
    val expires: Long,
) {
    init {
        require(
            invite.validId() &&
                host.validId() &&
                title.length <= 72 &&
                count in 1..160 &&
                access in privileges,
        )
    }
}

@Serializable data class RoomMember(val user: String, val alias: String, val access: String)

@Serializable
data class RoomNote(
    val id: String,
    val user: String,
    val alias: String,
    val row: Int,
    val kind: String,
    val text: String,
    val parent: String,
    val keep: Boolean,
    val merged: Boolean,
    val alumni: Boolean,
    val at: Long,
) {
    init {
        require(
            id.validId() &&
                kind in roomKinds &&
                text.length in 1..1000 &&
                (!merged || keep) &&
                alias.length <= 28,
        )
    }

    val credit
        get() = displayName(alias, user) + if (alumni) "（已退出）" else ""
}

@Serializable
data class RoomTask(
    val id: String,
    val text: String,
    val alias: String,
    val user: String,
    val done: Boolean,
) {
    init {
        require(id.validId() && text.length in 1..180)
    }
}

data class SharedOpinion(val note: RoomNote, val authors: List<String>)

data class RoomReport(
    val opinions: List<SharedOpinion>,
    val missing: List<Int>,
    val contrast: List<Int>,
)

@Serializable
data class StudioRoom(
    val id: String,
    val title: String,
    val source: String,
    val mode: String,
    val access: String,
    val rev: Int,
    val expires: Long,
    val lines: List<String>,
    val notes: List<RoomNote>,
    val tasks: List<RoomTask>,
    val members: List<RoomMember>,
    val invites: List<Admission>,
) {
    init {
        require(
            id.validId() &&
                rev > 0 &&
                title.length <= 72 &&
                source.length <= 100 &&
                access in privileges,
        )
        require(
            lines.size in 1..160 &&
                lines.sumOf { it.length } <= 12000 &&
                notes.size <= 160 &&
                tasks.size <= 64 &&
                invites.size <= 10 &&
                members.size <= 12,
        )
        require(notes.all { it.row in 1..lines.size } && members.all { it.access in privileges })
    }

    val owner
        get() = access == "owner"

    val writing
        get() = access != "read" && mode == "room"

    fun report(): RoomReport {
        val grouped =
            notes
                .filter { it.merged }
                .groupBy {
                    Triple(
                        it.row,
                        it.kind,
                        Normalizer.normalize(it.text, Normalizer.Form.NFKC)
                            .trim()
                            .replace(Regex("\\s+"), " "),
                    )
                }
        val rows =
            grouped.values
                .map { SharedOpinion(it.first(), it.map { n -> n.credit }.distinct()) }
                .sortedBy { it.note.row }
        val indices = 1..lines.size
        val missing = indices.filter { i -> rows.none { it.note.row == i } }
        val contrast = indices.filter { i ->
            listOf("support", "limit").all { k ->
                rows.any { it.note.row == i && it.note.kind == k }
            }
        }
        return RoomReport(rows, missing, contrast)
    }
}

@Serializable
data class HandoffPage(
    val id: String = uid(),
    val title: String = "",
    val source: String = "",
    val body: String = "",
    val cursor: String = "",
    val device: String,
) {
    init {
        require(
            id.validId() &&
                title.length <= 160 &&
                source.length <= 12000 &&
                body.length <= 16000 &&
                cursor.length <= 240 &&
                device.length <= 40,
        )
    }

    val empty
        get() = title.isEmpty() && source.isEmpty() && body.isEmpty() && cursor.isEmpty()
}

@Serializable
data class PendingPage(val item: HandoffPage, val base: Int = 0, val op: String = uid()) {
    init {
        require(base >= 0 && op.validId())
    }

    fun edit(value: HandoffPage) = copy(item = value, op = uid())
}

@Serializable
data class PageTip(val id: String, val updated: Long, val rev: Int, val removed: Int) {
    init {
        require(id.validId() && rev > 0 && removed in 0..1)
    }
}

@Serializable
data class HandoffIndex(val list: List<PageTip>) {
    init {
        require(list.size <= 500)
    }
}

@Serializable
data class RemotePage(val id: String, val rev: Int, val op: String, val box: String) {
    init {
        require(id.validId() && op.validId() && rev > 0 && box.length <= 180000)
    }
}

@Serializable data class PageReceipt(val rev: Int, val updated: Long)

@Serializable
data class StudioAck(val ok: Boolean) {
    init {
        require(ok)
    }
}

// Same AES-GCM wire format as the browser. The account password is never the recovery key.
class HandoffLock(val user: String, phrase: String) {
    private val key: SecretKeySpec

    init {
        require(user.validId())
        val bytes = decode(phrase.trim())
        require(bytes.size == 32)
        key = SecretKeySpec(bytes, "AES")
        bytes.fill(0)
    }

    companion object {
        private val random = SecureRandom()

        private fun encode(raw: ByteArray) =
            Base64.getUrlEncoder().withoutPadding().encodeToString(raw)

        private fun decode(value: String) =
            Base64.getUrlDecoder().decode(value).also { require(encode(it) == value) }

        fun create() = encode(ByteArray(32).also(random::nextBytes))
    }

    private fun cipher(mode: Int, iv: ByteArray, id: String, rev: Int) =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(128, iv))
            updateAAD("shiwen-pad/1/$user/$id/$rev".toByteArray())
        }

    fun seal(id: String, rev: Int, text: String): String {
        val iv = ByteArray(12).also(random::nextBytes)
        return encode(iv + cipher(Cipher.ENCRYPT_MODE, iv, id, rev).doFinal(text.toByteArray()))
            .also { require(it.length <= 180000) }
    }

    fun read(id: String, rev: Int, box: String): String {
        require(box.length in 38..180000)
        val raw = decode(box)
        return cipher(Cipher.DECRYPT_MODE, raw.copyOfRange(0, 12), id, rev)
            .doFinal(raw, 12, raw.size - 12)
            .decodeToString(throwOnInvalidSequence = true)
    }

    private val proofLabel = "study notebook v1/"
    var capability: String = ""
        private set

    fun proof(): String {
        check(capability.isEmpty())
        return seal("proof", 1, proofLabel + create())
    }

    fun verify(proof: String) {
        val value = read("proof", 1, proof)
        require(value.startsWith(proofLabel))
        val grant = value.removePrefix(proofLabel)
        require(decode(grant).size == 32)
        capability = grant
    }

    fun encrypted(p: PendingPage) = seal(p.item.id, p.base + 1, codec.encodeToString(p.item))

    fun draft(p: PendingPage) = seal("draft", 0, codec.encodeToString(p))

    fun local(value: String) = codec.decodeFromString<PendingPage>(read("draft", 0, value))

    fun decodePage(id: String, v: RemotePage): HandoffPage {
        require(v.id == id)
        return codec.decodeFromString<HandoffPage>(read(id, v.rev, v.box)).also {
            require(it.id == id)
        }
    }
}
