import { sentences, type Library, type Entry } from './model.ts'
export type Receipt = Library['receipts'][number]
// Commit the user's send boundary using the same optimistic revision as their data.
// Saving a receipt never grants permission to send another question.
export function authorise(d: Library, e: Entry, ticket: Receipt): Library {
  const now = d.entries.find((x) => x.id === e.id)
  if (
    !now ||
    now.local ||
    now.archived ||
    now.verify ||
    d.blocked.includes(e.id) ||
    now.updated !== e.updated ||
    now.version !== e.version ||
    now.text !== e.text ||
    now.prompt !== e.prompt ||
    ticket.entry !== e.id ||
    ticket.version !== e.version
  )
    throw Error('材料或权限有变化。请回到原文重新选择。')
  const valid = new Set(sentences(now.text).map((q) => q.id))
  if (
    !ticket.refs.length ||
    ticket.refs.length > 4 ||
    ticket.refs.some((ref) => !valid.has(ref)) ||
    new Set(ticket.refs).size !== ticket.refs.length
  )
    throw Error('请重新选择 1 至 4 句原文。')
  return { ...d, receipts: [ticket, ...d.receipts].slice(0, 200) }
}
export function settle(d: Library, id: string, state: Receipt['state']) {
  const found = d.receipts.find((r) => r.id === id)
  if (!found || found.state !== 'started') return d
  return { ...d, receipts: d.receipts.map((r) => (r === found ? { ...r, state } : r)) }
}
