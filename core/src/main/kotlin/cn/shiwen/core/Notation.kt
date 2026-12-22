package cn.shiwen.core

import java.text.Normalizer

// Normalizing a full numeric expression using NFKC flattens superscripts and subscripts.
internal fun narrowAscii(value: String) =
    buildString(value.length) {
        value.forEach { append(if (it in '！'..'～') (it.code - 0xfee0).toChar() else it) }
    }

private val minusSigns = Regex("[−–—]")

internal fun numericText(value: String) = narrowAscii(value).replace(minusSigns, "-").trim()

private val above = Regex("[⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ]+")
private val below = Regex("[₀-₉₊₋₌₍₎ₐ-ₜᵢ]+")
private val indexed = Regex("[¹²³ᵢ\u2070-\u209f^_√∫∏Σ−]")

fun hasNotation(value: String) = indexed.containsMatchIn(narrowAscii(value))

private fun term(word: String, marker: String): String {
    val s = Normalizer.normalize(word, Normalizer.Form.NFKC).replace('−', '-')
    return marker + if (s.length > 1) "($s)" else s
}

private val spaces = Regex("""[\s\p{Z}]+""")

private fun literal(value: String, formula: Boolean): String {
    val normalized =
        if (formula)
            Normalizer.normalize(narrowAscii(value), Normalizer.Form.NFC)
                .replace(above) { term(it.value, "^") }
                .replace(below) { term(it.value, "_") }
                .replace('−', '-')
        else Normalizer.normalize(value, Normalizer.Form.NFKC).lowercase()
    return normalized.trim().replace(spaces, " ")
}

internal fun sameRecallText(expected: String, typed: String): Boolean {
    val formula = hasNotation(expected) || hasNotation(typed)
    return literal(expected, formula) == literal(typed, formula)
}
