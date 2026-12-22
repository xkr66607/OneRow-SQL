// NFKC on a numeric field alone turns both 2² and 2₂ into 22.
// Narrow only full-width ASCII. Digit and scientific-notation checks are left to each field.
export function narrowAscii(value: string) {
  return value.replace(/[！-～]/g, (c) => String.fromCharCode(c.charCodeAt(0) - 0xfee0))
}

export function numericText(value: string) {
  return narrowAscii(value).replace(/[−–—]/g, '-').trim()
}

const above = /[⁰¹²³⁴⁵⁶⁷⁸⁹⁺⁻⁼⁽⁾ⁿⁱ]+/gu
const below = /[₀-₉₊₋₌₍₎ₐ-ₜᵢ]+/gu
const indexed = /[¹²³ᵢ\u2070-\u209f^_√∫∏Σ−]/u
export function hasNotation(value: string) {
  return indexed.test(narrowAscii(value))
}

function term(raw: string, marker: string) {
  const normal = raw.normalize('NFKC').replace(/−/g, '-')
  return marker + (normal.length > 1 ? '(' + normal + ')' : normal)
}

function literal(value: string, formula: boolean) {
  const normalized = formula
    ? narrowAscii(value)
        .normalize('NFC')
        .replace(above, (word) => term(word, '^'))
        .replace(below, (word) => term(word, '_'))
        .replace(/−/g, '-')
    : value.normalize('NFKC').toLowerCase()
  return normalized.trim().replace(/\s+/gu, ' ')
}

export function sameRecallText(expected: string, typed: string) {
  const formula = hasNotation(expected) || hasNotation(typed)
  return literal(expected, formula) === literal(typed, formula)
}
