export type Family = 'travel' | 'integral' | 'share' | 'loop'
export function localHints(topic: Family, attempt: string): [string, string, string, string]
export function concept(task: {
  mode: string
  sources: { text: string }[]
  question: string
  attempt: string
}): Family | null
export function transferFor(
  family: Family,
  sources: { text: string }[],
): ReturnType<typeof computedQuestion>
export function computedQuestion(family: Family): {
  next: string
  reference: string
  calculation: { kind: 'motion' | 'area' | 'share' | 'loop'; a: number; b: number }
}
