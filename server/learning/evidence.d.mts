export const amountMessage: string
export function missingAmount(task: {
  mode: string
  question: string
  sources: readonly { text: string }[]
}): boolean
