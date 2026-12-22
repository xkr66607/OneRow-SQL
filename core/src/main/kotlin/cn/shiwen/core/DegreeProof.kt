package cn.shiwen.core

import java.security.MessageDigest
import java.text.Normalizer
import kotlinx.serialization.Serializable

// A version reference never includes a local path, URI, grant or rendered page.
@Serializable
data class DegreeProof(val sheet: String, val row: Int, val page: Int, val version: String) {
    init {
        require(sheet in setOf("rules", "earned", "offers"))
        require(row in 1..400 && page in 1..9999 && Regex("[0-9a-f]{64}").matches(version))
    }
}

fun degreeSourcePage(source: String): Int {
    val value = Normalizer.normalize(source, Normalizer.Form.NFKC)
    val groups = Regex("""(?:第\s*)?(\d{1,4})\s*页|页\s*(\d{1,4})""").find(value)?.groupValues
    return (groups?.get(1)?.toIntOrNull() ?: groups?.get(2)?.toIntOrNull() ?: 1).coerceAtLeast(1)
}

fun DegreeProfile.proofRow(sheet: String, row: Int): String {
    val raw =
        when (sheet) {
            "rules" -> rules
            "earned" -> earned
            "offers" -> offers
            else -> return ""
        }
    return raw.lineSequence().elementAtOrNull(row - 1).orEmpty()
}

fun DegreeProfile.retainedProofs(after: DegreeProfile): List<DegreeProof> {
    if (
        id != after.id ||
            school != after.school ||
            campus != after.campus ||
            cohort != after.cohort ||
            term != after.term ||
            major != after.major
    )
        return emptyList()
    return pdf.filter { p ->
        val line = proofRow(p.sheet, p.row)
        line.isNotEmpty() && line == after.proofRow(p.sheet, p.row)
    }
}

fun DegreeProfile.withProof(sheet: String, row: Int, proof: DegreeProof?): DegreeProfile {
    require(
        proof == null ||
            (proof.sheet == sheet && proof.row == row && proofRow(sheet, row).isNotEmpty()),
    )
    return copy(pdf = pdf.filterNot { it.sheet == sheet && it.row == row } + listOfNotNull(proof))
}

fun degreePdfVersion(bytes: ByteArray): String {
    require(
        bytes.size in 5..24 * 1024 * 1024 && String(bytes, 0, 5, Charsets.US_ASCII) == "%PDF-",
    ) {
        "请选择 24 MiB 以内的 PDF 原件。"
    }
    return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
