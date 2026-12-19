package cn.shiwen.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** One explicitly selected course. No account, project, material, credential or chat fields. */
@Serializable
data class CourseFile(
    val course: String,
    val edition: String,
    val withNotes: Boolean,
    val journals: List<CourseNote>,
    val records: List<AnswerRow>,
    val readings: Map<String, Long>,
    val flags: List<Objection>,
    val session: TestSheet?,
)

data class NoteDifference(
    val topic: String,
    val local: String,
    val incoming: String,
    val addition: String,
    val fits: Boolean,
    val selected: Boolean,
) {
    companion object {
        private val separator = Regex("\\n{2,}")

        private fun parts(text: String) =
            text.replace("\r\n", "\n").replace('\r', '\n').split(separator).filter { block ->
                block.any { it != ' ' && it != '\t' }
            }

        /**
         * Only entire paragraphs match. Never edit the local note or deduplicate new text within
         * the file.
         */
        fun compare(
            topic: String,
            local: String,
            incoming: String,
            choose: Boolean,
        ): NoteDifference {
            val present = parts(local).toSet()
            val paragraphs = parts(incoming)
            val missing = paragraphs.filterNot { it in present }
            val addition =
                if (missing.isNotEmpty() && missing.size == paragraphs.size) incoming
                else missing.joinToString("\n\n")
            val fits = local.length + addition.length + 2 <= 1800
            return NoteDifference(
                topic,
                local,
                incoming,
                addition,
                fits,
                addition.isNotEmpty() && fits && choose,
            )
        }
    }
}

data class CourseMerge(
    val next: Campus,
    val added: Int,
    val conflicts: Int,
    val joined: Int,
    val attempts: Int,
    val skipped: Int,
    val ignoredNotes: Int,
    val resume: Boolean,
    val differences: List<NoteDifference>,
)

object CourseFiles {
    const val limit = 8 * 1024 * 1024
    private val header = "SHICRS01".encodeToByteArray()
    private const val stampLimit = 4102444800000L
    private val uuid = Regex("[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}")
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    private fun validate(index: Catalogue, b: Book, doc: CourseFile): CourseFile {
        require(doc.course == b.id && doc.edition == b.edition)
        val ids = b.lessons.map { it.id }.toSet()
        require(
            doc.journals.size <= ids.size &&
                doc.journals.map { it.topic }.distinct().size == doc.journals.size,
        )
        require(doc.flags.size <= 500 && doc.records.size <= 4000)
        val rows = mutableSetOf<String>()
        val batches = mutableSetOf<String>()
        val seen = mutableSetOf<String>()
        val questions = mutableSetOf<String>()
        val bank = Campus()
        for (j in doc.journals) {
            require(
                j.topic in ids &&
                    j.edition == b.edition &&
                    j.updated in 0..stampLimit &&
                    j.step in 0..2,
            )
            require(
                j.values.size <= 4 &&
                    j.values.all { it.isFinite() && abs(it) <= 10000 } &&
                    j.note.length <= 1800 &&
                    (doc.withNotes || j.note.isEmpty()),
            )
            require(j.prediction in listOf("none", "never", "compare") && j.seenCases in 0..3)
        }
        for (r in doc.records) {
            val q = requireNotNull(index.question(r.question))
            require(
                r.topic in ids &&
                    uuid.matches(r.id) &&
                    uuid.matches(r.batch) &&
                    seen.add(r.id) &&
                    rows.add(r.batch + "/" + r.number),
            )
            require(
                r.at in 0..stampLimit &&
                    r.day in 0..stampLimit / 86400000 &&
                    abs(r.at / 86400000 - r.day) <= 1 &&
                    r.number in 0..119,
            )
            require(
                r.chosen in -1..2 &&
                    r.mode in listOf("exam", "wrong", "practice", "recall") &&
                    r.reason.length <= 800 &&
                    (doc.withNotes || r.reason.isEmpty()),
            )
            require(
                index.reliable(bank, r) && r.why == q.why && (!r.consulted && !r.hinted || r.help),
            )
            require((r.mode == "recall") == (q.type == "transfer"))
            if (r.mode == "recall") {
                val proof = requireNotNull(r.proof)
                val check = requireNotNull(q.basis)
                require(
                    proof.prompt == check.prompt &&
                        proof.key == check.options[check.answer] &&
                        proof.why == check.why &&
                        (proof.selected.isEmpty() || proof.selected in check.options),
                )
            } else require(r.proof == null)
            batches.add(r.batch)
            questions.add(r.question)
        }
        require(
            doc.flags.all {
                it.question in questions &&
                    it.edition == b.edition &&
                    it.reason.length <= 500 &&
                    it.at in 0..stampLimit &&
                    (doc.withNotes || it.reason == "待核实")
            },
        )
        require(doc.readings.all { (key, d) -> key in ids && d in 0..stampLimit / 86400000 })
        doc.session?.let { x ->
            require(
                x.ids.size == 1 &&
                    x.until == 0L &&
                    x.started in 0..stampLimit &&
                    uuid.matches(x.id) &&
                    x.id !in batches &&
                    index.compatible(x),
            )
            val t = requireNotNull(index.forQuestion(x.ids.single()))
            require(
                t.id in ids &&
                    x.title == t.title &&
                    x.answers.single() in -1..2 &&
                    x.basis in -1..2,
            )
            require(
                x.mode == "practice" &&
                    index.question(x.ids.single())?.type != "transfer" &&
                    x.basis == -1 || x.mode == "recall",
            )
            require(
                (!x.consulted && !x.hinted || x.help.single()) &&
                    x.reasons.single().length <= 800 &&
                    (doc.withNotes || x.reasons.single().isEmpty()),
            )
        }
        return doc
    }

    fun select(index: Catalogue, b: Book, s: Campus, notes: Boolean): CourseFile {
        val ids = b.lessons.map { it.id }.toSet()
        val journals =
            s.journals.filter { it.topic in ids }.map { if (notes) it else it.copy(note = "") }
        val records =
            s.records.filter { it.topic in ids }.map { if (notes) it else it.copy(reason = "") }
        val qs = records.map { it.question }.toSet()
        val flags =
            s.flags.filter { it.question in qs }.map { if (notes) it else it.copy(reason = "待核实") }
        val x =
            s.session?.takeIf {
                it.until == 0L &&
                    it.mode in setOf("practice", "recall") &&
                    it.ids.first().substringBefore('-') in ids
            }
        val test = if (notes) x else x?.copy(reasons = listOf(""))
        return validate(
            index,
            b,
            CourseFile(
                b.id,
                b.edition,
                notes,
                journals,
                records,
                s.readings.filterKeys { it in ids },
                flags,
                test,
            ),
        )
    }

    fun merge(
        index: Catalogue,
        b: Book,
        current: Campus,
        payload: CourseFile,
        append: Boolean = false,
        selected: Set<String> = emptySet(),
    ): CourseMerge {
        val doc = validate(index, b, payload)
        val occupied = current.removed.toMutableSet()
        current.records.mapTo(occupied) { it.batch }
        current.session?.let { occupied.add(it.id) }
        val seen = current.records.map { it.id }.toSet()
        doc.records.filter { it.id in seen }.mapTo(occupied) { it.batch }
        val added = doc.records.filterNot { it.batch in occupied }
        val questions = added.map { it.question }.toSet()
        val flags =
            current.flags +
                doc.flags.filter { f ->
                    f.question in questions &&
                        current.flags.none { it.question == f.question && it.edition == f.edition }
                }
        val notes = current.journals.associateBy { it.topic }.toMutableMap()
        val differences = mutableListOf<NoteDifference>()
        var conflicts = 0
        var joined = 0
        var skipped = 0
        for (j in doc.journals) {
            if ((current.cleared[j.topic] ?: -1L) >= j.updated) {
                skipped++
                continue
            }
            val old = notes[j.topic]
            if (old == null) {
                notes[j.topic] = j
                continue
            }
            var text = old.note.ifEmpty { j.note }
            if (old.note.isNotEmpty() && j.note.isNotEmpty() && j.note != old.note) {
                val diff =
                    NoteDifference.compare(j.topic, old.note, j.note, append || j.topic in selected)
                differences.add(diff)
                if (diff.selected) {
                    text = old.note + "\n\n" + diff.addition
                    joined++
                } else if (diff.addition.isNotEmpty()) conflicts++
            }
            notes[j.topic] = (if (old.updated >= j.updated) old else j).copy(note = text)
        }
        val readings = current.readings.toMutableMap()
        doc.readings.forEach { (id, date) -> readings[id] = maxOf(date, readings[id] ?: 0L) }
        val resume = doc.session?.takeIf { current.session == null && it.id !in occupied }
        val session = current.session ?: resume
        val guarded =
            session?.mode == "recall" &&
                (readings[session.ids.single().substringBefore('-')] ?: -1) >= day(session.started)
        val state =
            current.copy(
                journals = notes.values.sortedByDescending { it.updated },
                records =
                    (current.records + added).sortedWith(
                        compareByDescending<AnswerRow> { it.at }
                            .thenBy { it.batch }
                            .thenBy { it.number },
                    ),
                flags = flags,
                readings = readings,
                session =
                    if (guarded) session?.copy(consulted = true, help = listOf(true)) else session,
            )
        return CourseMerge(
            state,
            notes.size - current.journals.size,
            conflicts,
            joined,
            added.size,
            doc.records.size - added.size,
            skipped,
            resume != null,
            differences.sortedBy { d -> b.lessons.indexOfFirst { it.id == d.topic } },
        )
    }

    private fun cipher(mode: Int, password: String, context: ByteArray): Cipher {
        require(password.length in 8..128)
        val scheme = PBEKeySpec(password.toCharArray(), context.copyOfRange(8, 24), 600000, 256)
        val key =
            try {
                SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(scheme).encoded
            } finally {
                scheme.clearPassword()
            }
        return try {
            Cipher.getInstance("AES/GCM/NoPadding").apply {
                init(
                    mode,
                    SecretKeySpec(key, "AES"),
                    GCMParameterSpec(128, context.copyOfRange(24, 36)),
                )
                updateAAD(context)
            }
        } finally {
            key.fill(0)
        }
    }

    fun seal(doc: CourseFile, password: String): ByteArray {
        val data = json.encodeToString(doc).encodeToByteArray()
        val prefix = header + ByteArray(28).also { SecureRandom().nextBytes(it) }
        try {
            require(data.size <= limit - 52)
            return prefix + cipher(Cipher.ENCRYPT_MODE, password, prefix).doFinal(data)
        } finally {
            data.fill(0)
        }
    }

    fun read(index: Catalogue, b: Book, file: ByteArray, password: String): CourseFile {
        require(file.size in 53..limit && file.copyOfRange(0, 8).contentEquals(header))
        val data =
            cipher(Cipher.DECRYPT_MODE, password, file.copyOfRange(0, 36))
                .doFinal(file, 36, file.size - 36)
        return try {
            validate(
                index,
                b,
                json.decodeFromString<CourseFile>(
                    data.decodeToString(throwOnInvalidSequence = true),
                ),
            )
        } finally {
            data.fill(0)
        }
    }
}
