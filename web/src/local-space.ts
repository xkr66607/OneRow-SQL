// Separate local databases for the device and for each signed-in account.
// Keep only the current opaque namespace in memory. Reopening returns to the
// device space. This is UI isolation, not encryption against a browser user.
const deployment = typeof location === 'undefined' ? 'test' : new URL('./', location.href).pathname
let scope = deployment
let generation = 0
const observers = new Set<() => void>()
const cleanup = new Set<() => void>()
export const localScope = () => scope
export const deviceScope = () => deployment
export const inAccountSpace = () => scope !== deployment
export const generationOf = () => generation
export function subscribeSpace(fn: () => void) {
  observers.add(fn)
  return () => {
    observers.delete(fn)
  }
}
// Modules own their database handles and caches for the life of this document.
export function onSpaceExit(fn: () => void) {
  cleanup.add(fn)
}
export function enterSpace(owner = '', renew = false) {
  if (owner && !/^[a-f0-9]{64}$/u.test(owner)) throw Error('无法打开当前学习空间。')
  const next = owner ? deployment + ':account-' + owner : deployment
  if (scope === next && !renew) return
  for (const close of cleanup) close()
  scope = next
  generation++
  for (const fn of observers) fn()
}
