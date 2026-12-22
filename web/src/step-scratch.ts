import { z } from 'zod'
import type { Entry } from './model.ts'
import { usable, type Exchange } from './step-check.ts'

export const scratch = z.object({
  stamp: z.string().max(64),
  text: z.string().max(1200),
  first: z.string().max(20),
  second: z.string().max(20),
  help: z.boolean().optional(),
})
export type Scratch = z.infer<typeof scratch>
export const blankScratch = (): Scratch => ({ stamp: '', text: '', first: '', second: '' })
export const hasScratch = (r: Scratch) => Boolean(r.text || r.first || r.second || r.help != null)

// An unsubmitted answer lives outside the library. A reissued question, another
// source revision or the same material imported a second time gets a new key.
export function scratchKey(e: Entry, c: Exchange) {
  const p = c.probe
  return p && p.opened != null && p.submitted == null && usable(e, c)
    ? 'step/' + JSON.stringify([e.id, c.at, e.version, p.revision, p.opened])
    : ''
}
export function retiredScratch(previous: Entry[], current: Entry[]) {
  const keys = new Set<string>()
  for (const e of previous)
    for (const c of e.chat) {
      const id = scratchKey(e, c)
      if (id) keys.add(id)
    }
  if (keys.size) for (const e of current) for (const c of e.chat) keys.delete(scratchKey(e, c))
  return keys
}
