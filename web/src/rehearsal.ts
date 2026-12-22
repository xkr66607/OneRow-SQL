import type { Project, Rehearsal, Round } from './studio.ts'
export type NoiseBand = { start: number; end: number }
export function hasNoise(round: Round, clip: NoiseBand) {
  return round.uncertain || !!round.noise?.some((b) => b.end > clip.start && b.start < clip.end)
}
// Marks are on recording time, so seeking and choosing another pair cannot erase them.
export function flagNoise(round: Round, clip: NoiseBand, remove = false): Round {
  if (
    !Number.isSafeInteger(clip.start) ||
    !Number.isSafeInteger(clip.end) ||
    clip.start < 0 ||
    clip.end > 86400000 ||
    clip.end <= clip.start
  )
    throw Error('请选择有效的录音时段。')
  const marks = (round.noise ?? []).filter(
    (b) => !remove || b.start !== clip.start || b.end !== clip.end,
  )
  if (!remove && !marks.some((b) => b.start === clip.start && b.end === clip.end)) marks.push(clip)
  if (marks.length > 12) throw Error('一版录音最多标 12 段，请先移除不需要的标记。')
  return { ...round, noise: marks }
}
export function pauseEstimate(samples: Float32Array, hz: number) {
  if (!Number.isFinite(hz) || hz < 8000 || samples.length < hz * 0.6) return null
  const step = Math.max(1, Math.round(hz * 0.05))
  let heard = false,
    quiet = 0,
    blocks = 0,
    pauses = 0
  for (let i = 0; i + step <= samples.length; i += step) {
    let sum = 0
    for (let j = i; j < i + step; j++) sum += samples[j] * samples[j]
    if (sum / step > 0.0004) {
      if (heard && quiet >= 6) pauses++
      heard = true
      blocks++
      quiet = 0
    } else quiet++
  }
  // Ignore exposed lead-in / trailing silence and abstain when the signal is too weak.
  return blocks >= 6 ? pauses : null
}
export function rehearsalFor(p: Project, a: Round, b: Round, atA: number, atB: number): Rehearsal {
  const r = p.rehearsal
  if (r && r.a === a.id && r.b === b.id) return r
  return {
    a: a.id,
    b: b.id,
    fromA: atA,
    fromB: atB,
    target: r?.target ?? '停顿',
    duration: r?.duration ?? 8,
    stage: 'align',
  }
}
// Strip only a generated local-drill prefix. A manually entered tempo stays the student's own.
export function originalCondition(value: string) {
  return value.replace(/^(?:(?:慢练 0\.75× · )?片段 · [0-9]{1,2} 秒 · (?:停顿|语速|节奏) · )+/u, '').trim()
}
export function rehearsalStep(p: Project, r: Rehearsal, whole = false): Partial<Project> {
  const a = p.rounds.find((x) => x.id === r.a)
  if (!a) throw Error('较早录音已移除，请重新选择。')
  const original = originalCondition(a.condition)
  const condition = whole
    ? original
    : (
        (r.slow ? '慢练 0.75× · ' : '') +
        '片段 · ' +
        r.duration +
        ' 秒 · ' +
        r.target +
        ' · ' +
        original
      ).slice(0, 240)
  return {
    rehearsal: { ...r, slow: whole ? false : r.slow, stage: whole ? 'whole' : 'repeat' },
    draft: { ...p.draft, condition },
  }
}
