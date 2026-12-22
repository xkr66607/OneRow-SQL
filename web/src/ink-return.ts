import type { Entry, Library } from './model.ts'

export function returnPoint(items: Entry[], childId: string) {
  const child = items.find((e) => e.id === childId)
  const link = child?.inkReturn
  if (
    !child ||
    !link ||
    !child.local ||
    child.archived ||
    child.verify ||
    child.attempts.at(-1)?.dispute ||
    child.id === link.owner
  )
    return
  const owner = items.find((e) => e.id === link.owner)
  const book = owner?.ink
  if (
    !owner ||
    !book ||
    owner.archived ||
    owner.verify ||
    owner.attempts.at(-1)?.dispute ||
    owner.draft ||
    owner.kind === 'cloze' ||
    owner.kind === 'cover' ||
    owner.version !== link.version ||
    (owner.sourceRevision ?? 1) !== link.revision ||
    book.paused ||
    (book.mode === '独立训练' && !book.handed)
  )
    return
  const target = book.steps.find((s) => s.id === link.step)
  if (
    !target?.checked ||
    target.locked ||
    target.version !== link.edit ||
    target.text !== child.text
  )
    return
  return { owner, book, target }
}

export function selectReturnPoint(
  lib: Library,
  child: string,
  expectedOwner: string,
  at = Date.now(),
): Library {
  const point = returnPoint(lib.entries, child)
  if (!point || point.owner.id !== expectedOwner) throw Error('原稿有变，无法返回这一行。')
  const { owner, book, target } = point
  if (book.selected === target.id && book.page === target.page) return lib
  const ink = { ...book, page: target.page, selected: target.id }
  return {
    ...lib,
    entries: lib.entries.map((e) =>
      e.id === owner.id ? { ...e, ink, updated: Math.max(at, e.updated + 1) } : e,
    ),
  }
}
