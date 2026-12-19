export type Family = 'travel' | 'integral' | 'share'
export function localHints(topic: Family, attempt: string): [string, string, string, string]
export function concept(task: {
  mode: string
  sources: { text: string }[]
  question: string
  attempt: string
}): Family | null
export function computedQuestion(family: Family): {
  next: string
  reference: string
  calculation: { kind: 'motion' | 'area' | 'share'; a: number; b: number }
}
