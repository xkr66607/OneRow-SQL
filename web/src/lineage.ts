import type { Entry } from './model.ts'

// phone.id on a first import is its own identity. A restored conflict has a new id.
export function parentIds(e: Entry) {
  return new Set(
    [...(e.upstream ?? []), e.restoredFrom, e.phone?.id !== e.id ? e.phone?.id : undefined].filter(
      (id): id is string => !!id,
    ),
  )
}

export function sourceOpen(e: Entry) {
  return !e.local && !e.archived && !e.verify
}

export function retainPrivateCopies(entries: Entry[]) {
  if (
    !entries.some((e) => e.upstream?.length || e.restoredFrom || (e.phone && e.phone.id !== e.id))
  )
    return entries
  const available = usableSources(entries)
  return entries.map((e) => {
    if (e.local || ![...parentIds(e)].some((id) => !available.has(id))) return e
    // Reopening the owner must not undo the protection inherited by this copy.
    return {
      ...e,
      local: true,
      sourceRevision: (e.sourceRevision ?? 1) + 1,
      privateRecall: undefined,
      permit: undefined,
    }
  })
}

export function descendants(entries: Entry[], id: string) {
  const children = new Map<string, string[]>()
  for (const e of entries)
    for (const parent of parentIds(e)) {
      const list = children.get(parent) ?? []
      list.push(e.id)
      children.set(parent, list)
    }
  const ids = new Set([id])
  for (const src of ids) for (const child of children.get(src) ?? []) ids.add(child)
  ids.delete(id)
  return ids
}

// Process roots before descendants. Missing owners or a cycle never enter the ready set.
// No recursion, including malformed restored archives and long chains.
export function usableSources(entries: Entry[], eligible: (e: Entry) => boolean = sourceOpen) {
  const children = new Map<string, string[]>(),
    wait = new Map<string, number>(),
    ready = new Set<string>()
  for (const e of entries) {
    if (!eligible(e)) continue
    const parents = parentIds(e)
    if (!parents.size) ready.add(e.id)
    else wait.set(e.id, parents.size)
    for (const parent of parents) {
      const list = children.get(parent) ?? []
      list.push(e.id)
      children.set(parent, list)
    }
  }
  for (const id of ready)
    for (const child of children.get(id) ?? []) {
      const remaining = wait.get(child)! - 1
      if (remaining === 0) ready.add(child)
      else wait.set(child, remaining)
    }
  return ready
}
