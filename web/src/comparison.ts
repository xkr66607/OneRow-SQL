import { matchingBases, contrastCase } from '../../server/learning/contrast.mjs'
import type { Entry, Transfer } from './model.ts'
export { matchingBases }

export function localContrast(e: Entry, round: number): Transfer | null {
  const question = contrastCase(e.text, e.prompt, round)
  return question
    ? { source: 'rule', prompt: question.next, focus: question.focus, key: question.reference }
    : null
}
