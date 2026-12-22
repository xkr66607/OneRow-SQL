import { z } from 'zod'
import { paperReview, ideaProblem, review } from './evidence.ts'
import { selectedPrompt } from './idea.ts'
import { type Library } from './model.ts'
import { load, revisionChannel } from './storage.ts'
import { acknowledgement, board, request, StudioError, type Studio } from './studio-client.ts'

// No paper text, references or credentials in the receipt or in the room identifier.
// A receipt can only lead to an owner-checked discussion on this service and account.
const receipt = z.object({
  room: z.uuidv4(),
  project: z.uuid(),
  para: z.uuid(),
  edition: z.int().min(1).max(100),
  ideaFields: z.int().min(1).max(15).optional(),
  at: z.int().nonnegative(),
  created: z.int().nonnegative(),
  revoked: z.boolean().default(false),
})
type Receipt = z.infer<typeof receipt>
export type Selection = Pick<Receipt, 'project' | 'para' | 'edition' | 'at' | 'ideaFields'>
export type Offer = Selection & { body: string }
const oneLine = (v: string) => v.replace(/[\r\n\t\u0085\u2028\u2029]+/gu, ' ').trim()
import { generationOf, localScope } from './local-space.ts'
const prefix = (s: Studio) => 'shiwen.discussion.' + localScope() + s.url + '/' + s.user + '/'
const names = (s: Studio) => Object.keys(localStorage).filter((key) => key.startsWith(prefix(s)))
const keyOf = (s: Studio, room: string) => prefix(s) + room

export function discussionOffer(
  lib: Library,
  selection: Selection,
  latest = true,
): Offer | undefined {
  const p = lib.projects.list.find((p) => p.id === selection.project)
  const d = p?.dossier
  if (!p || p.kind !== 'research' || p.archived || !d) return
  if (selection.ideaFields !== undefined) {
    const { edition, at, ideaFields } = selection
    const item = d.ideas[edition - 1]
    if (
      !item ||
      item.id !== selection.para ||
      item.at !== at ||
      p.needsCheck ||
      item.status !== '选为课题' ||
      ideaProblem(item) ||
      d.ideas.slice(edition).some((y) => y.origin === item.origin) ||
      item.links.some((l) =>
        review(
          p.rounds.find((r) => r.id === l.row),
          lib.entries,
          l,
        ),
      )
    )
      return
    const proposed = selectedPrompt(item, ideaFields)
    if (!proposed) return
    const body = oneLine(proposed)
    if (body && body.length <= 12000)
      return { project: p.id, para: item.id, edition, at, ideaFields, body }
    return
  }
  const v = d.versions[selection.edition - 1]
  if (!v || v.at !== selection.at) return
  const part = v.draft.paragraphs.find((x) => x.id === selection.para)
  if (!part) return
  if (
    latest &&
    (d.versions.length !== selection.edition ||
      JSON.stringify(d.draft.paragraphs.find((x) => x.id === part.id)) !== JSON.stringify(part))
  )
    return
  const checked = paperReview(p, lib.entries, d, { ...v.draft, paragraphs: [part] })
  if (!checked.allow) return
  const body = oneLine(part.text)
  if (body) return { project: p.id, para: part.id, edition: selection.edition, at: v.at, body }
}

export function forgetDiscussions(s: Studio) {
  for (const key of names(s)) localStorage.removeItem(key)
}
const waiting = '本机已限制引用。在线评议尚未确认关闭，请联网后用原账号回共读室复核。'
const sweeps = new WeakMap<Studio, Promise<string>>()
export async function closeInvalid(s: Studio | undefined): Promise<string> {
  if (!s) return '如有评议，请用发起账号回共读室复核。'
  // Serialize the manual withdrawal, lobby refresh and source watcher.
  const epoch = generationOf()
  const work = (sweeps.get(s) ?? Promise.resolve()).then(() => epoch === generationOf() ? sweep(s) : waiting)
  sweeps.set(s, work)
  try {
    return await work
  } finally {
    if (sweeps.get(s) === work) sweeps.delete(s)
  }
}
async function sweep(s: Studio): Promise<string> {
  try {
    const epoch = generationOf()
    const list = names(s)
    if (!list.length) return ''
    const lib = await load()
    let closed = 0
    let pending = false
    for (const name of list) {
      if (generationOf() !== epoch) return waiting
      try {
        const r = receipt.parse(JSON.parse(localStorage.getItem(name) ?? 'null'))
        if (keyOf(s, r.room) !== name) throw Error()
        if (!r.revoked && discussionOffer(lib, r, false)) {
          // A room lasts one day. Keep newer records even if offline or the local clock differs.
          if (Date.now() - r.created > 7 * 86400000) {
            try {
              await request(s, 'room', { room: r.room }, board)
            } catch (error) {
              if (error instanceof StudioError && error.code === 403) localStorage.removeItem(name)
            }
          }
          continue
        }
        // Keep the withdrawal even if the project is restored while offline.
        if (!r.revoked) {
          try {
            localStorage.setItem(name, JSON.stringify({ ...r, revoked: true }))
          } catch {
            // A full local store should not prevent closing the online room now.
          }
        }
        if (typeof navigator !== 'undefined' && navigator.onLine === false) {
          pending = true
          continue
        }
        const current = await request(s, 'room', { room: r.room }, board)
        if (current.id !== r.room || current.access !== 'owner' || !current.discussionOnly)
          throw Error()
        await request(s, 'close', { room: r.room, rev: current.rev }, acknowledgement)
        localStorage.removeItem(name)
        closed++
      } catch (error) {
        if (error instanceof StudioError && error.code === 403) {
          // Already inaccessible (closed or expired). Don't treat this as a new confirmation.
          localStorage.removeItem(name)
        } else pending = true
      }
    }
    return pending
      ? waiting
      : closed
        ? '已关闭受影响的 ' + closed + ' 个单段评议室，旧邀请失效。'
        : ''
  } catch {
    return waiting
  }
}

// A source may be restricted in a different screen or tab. Keep the watcher alive
// for this authenticated account only, independent of the currently visible page.
export function watchDiscussions(s: Studio, notify: (message: string) => void) {
  const channel = revisionChannel()
  let timer: number | undefined
  let stopped = false
  let last = ''
  let retry = 0
  const check = async () => {
    if (document.hidden || stopped) return
    const status = await closeInvalid(s)
    if (stopped) return
    if (status && status !== last) notify(status)
    last = status
    // A temporary service error need not toggle the browser's online indicator.
    if (status === waiting && navigator.onLine && retry < 2)
      timer = window.setTimeout(check, [8000, 30000][retry++])
  }
  const schedule = () => {
    window.clearTimeout(timer)
    if (document.hidden || stopped) return
    retry = 0
    timer = window.setTimeout(check, 750)
  }
  channel?.addEventListener('message', schedule)
  window.addEventListener('shiwen-study-edited', schedule)
  window.addEventListener('online', schedule)
  document.addEventListener('visibilitychange', schedule)
  schedule()
  return () => {
    stopped = true
    window.clearTimeout(timer)
    channel?.close()
    window.removeEventListener('shiwen-study-edited', schedule)
    window.removeEventListener('online', schedule)
    document.removeEventListener('visibilitychange', schedule)
  }
}

export async function publishDiscussion(
  s: Studio,
  offer: Offer,
  room: string,
  active: () => boolean,
) {
  const fresh = discussionOffer(await load(), offer)
  if (!active() || !fresh || fresh.body !== offer.body)
    throw Error('内容或权限已变化，请重新核对。')
  const { project, para, edition, at, ideaFields } = fresh
  const key = keyOf(s, room)
  const data = receipt.parse({ room, project, para, edition, at, ideaFields, created: Date.now() })
  // Write first. A lost response must not prevent later revocation from finding the room.
  localStorage.setItem(key, JSON.stringify(data))
  const r = await request(
    s,
    'createDiscussion',
    {
      room,
      discussionOnly: true,
      mode: 'room',
      days: 1,
      body: fresh.body,
    },
    board,
  )
  if (
    !r.discussionOnly ||
    r.mode !== 'room' ||
    r.access !== 'owner' ||
    r.id !== room ||
    r.lines.length !== 1 ||
    r.lines[0] !== fresh.body
  )
    throw Error('服务未确认范围，请到共读室核对并关闭异常分享。')
  localStorage.setItem(key, JSON.stringify(data))
  if (discussionOffer(await load(), offer)?.body !== fresh.body || !active()) {
    localStorage.setItem(key, JSON.stringify({ ...data, revoked: true }))
    await request(s, 'close', { room, rev: r.rev }, acknowledgement)
    localStorage.removeItem(key)
    throw Error('发送时资料改变，已关闭本次评议。')
  }
  return r.id
}
