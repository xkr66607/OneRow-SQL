// Mark exponents in the authored math texts only. Offsets always refer to the original UTF-16 source.
const mathCourses = new Set([
  'calculus',
  'chemistry',
  'discrete',
  'economics',
  'linear-algebra',
  'physics-lab',
  'physics',
  'probability',
  'statistics',
])
const powers = /\^(?:\([A-Za-z0-9.α-ω²₀−+×\/|间隔数∫ \-]{1,27}\)|kᵢ|\|k\||\d+\.\d+|[α∞πξmn])/gu

export function powerSpans(course: string, text: string) {
  if (!mathCourses.has(course) || !text.includes('^')) return []
  return Array.from(text.matchAll(powers), ({ index, 0: token }) => ({
    start: index,
    end: index + token.length,
  }))
}
