import './companion.css'
import { useEffect, useState } from 'react'
import { Bookmark, CirclePause, Trash2 } from 'lucide-react'
import { day, type Entry } from './model.ts'
import {
  canRemember,
  emptyMemory,
  reminders,
  saveReminder,
  styles,
  suggestedStyle,
  type Memory,
  type Reminder,
  type TeachingStyle,
} from './companion.ts'
import { deviceMemory, memoryChannel } from './storage.ts'
import { Banner, Input, useApp } from './ui.tsx'

function useMemory() {
  const { lib, notice } = useApp()
  const [memory, display] = useState<Memory>(emptyMemory)
  const [error, warn] = useState('')
  const [ready, loaded] = useState(false)
  const [busy, wait] = useState(false)
  useEffect(() => {
    let active = true,
      ticket = 0
    function refresh() {
      const current = ++ticket
      void deviceMemory()
        .then((value) => {
          if (active && current === ticket) {
            display(value)
            loaded(true)
            warn('')
          }
        })
        .catch(() => {
          if (active && current === ticket) {
            display(emptyMemory())
            loaded(false)
            warn('本机记忆暂时不可读，已停止复用。')
          }
        })
    }
    const channel = memoryChannel()
    if (channel) channel.onmessage = refresh
    window.addEventListener('companion-change', refresh)
    window.addEventListener('focus', refresh)
    refresh()
    return () => {
      active = false
      channel?.close()
      window.removeEventListener('companion-change', refresh)
      window.removeEventListener('focus', refresh)
    }
  }, [lib.rev])
  async function update(next: () => Memory, message: string) {
    if (busy || !ready) return false
    wait(true)
    try {
      const stored = await deviceMemory({ rev: lib.rev, prior: memory.stamp, value: next() })
      display(stored)
      warn('')
      notice(message)
      return true
    } catch (err) {
      warn(err instanceof Error ? err.message : '更新失败，请检查可用空间。')
      try {
        display(await deviceMemory())
      } catch {
        loaded(false)
      }
      return false
    } finally {
      wait(false)
    }
  }
  return { memory, error, disabled: !ready || busy, update }
}
const choices = Object.keys(styles) as TeachingStyle[]
export function MemoryPanel() {
  const { lib, go } = useApp()
  const { memory: m, error, disabled, update } = useMemory()
  const sources = new Map(lib.entries.map((e) => [e.id, e]))
  return (
    <section className="sheet stack" aria-label="伙伴记忆">
      <div className="spread">
        <h2>伙伴记忆</h2>
        <span className="pill">
          {m.enabled ? '已开启' : '已暂停'} · {m.rows.length} 条
        </span>
      </div>
      <p>把适合你的讲法记在一条疑问下。你可以先看来源，再决定这次要不要用。</p>
      <button
        className="outline"
        aria-pressed={m.enabled}
        disabled={disabled}
        onClick={() =>
          void update(
            () => ({ ...m, enabled: !m.enabled }),
            m.enabled ? '已暂停，原有提醒留在本机。' : '可以在疑问的笔记下方记一句。',
          )
        }
      >
        {m.enabled ? <CirclePause /> : <Bookmark />}
        {m.enabled ? '暂停复用' : '允许复用我的记忆'}
      </button>
      <small>
        手写提醒只留在当前浏览器，不随账号、备份或分享带走。选用模型讲解时只附上预览中的通用讲法。收回授权、修改原文或笔记、归档或删除来源时会同时移除提醒。
      </small>
      {error && <Banner tone="bad">{error}</Banner>}
      {m.rows.map((r) => {
        const e = sources.get(r.id)
        if (
          !e ||
          !canRemember(e) ||
          r.version !== e.version ||
          r.revision !== (e.sourceRevision ?? 1)
        )
          return null
        return (
          <article key={r.id} className="stack">
            <small>
              {e.course} · v{r.version} · {day(r.saved)} · {r.allCourses ? '允许跨课' : '限同课程'}
            </small>
            <b>{e.prompt.slice(0, 80)}</b>
            <p className="prose">{r.note}</p>
            <small>上次选的讲法 · {styles[r.style].name}</small>
            <div className="row wrap">
              <button className="link" onClick={() => go('item/' + e.id)}>
                {m.enabled ? '查看与修改' : '查看来源'}
              </button>
              <button
                className="link"
                disabled={disabled}
                onClick={() =>
                  void update(
                    () => ({ ...m, rows: m.rows.filter((x) => x.id !== r.id) }),
                    '已忘掉这条，保留笔记和作答。',
                  )
                }
              >
                忘掉这条
              </button>
            </div>
          </article>
        )
      })}
      {m.rows.length > 0 && (
        <button
          className="outline"
          disabled={disabled}
          onClick={() => {
            if (confirm('清除本机所有伙伴记忆并关闭复用？保留笔记、以往答卷与已经发送的问答。'))
              void update(emptyMemory, '已清空并关闭伙伴记忆。')
          }}
        >
          <Trash2 />
          清空并关闭记忆
        </button>
      )}
    </section>
  )
}

export function MemoryAtSource({ entry: e, dirty }: { entry: Entry; dirty: boolean }) {
  const api = useMemory()
  const row = api.memory.rows.find((r) => r.id === e.id)
  if (!api.memory.enabled || !canRemember(e)) return null
  return (
    <MemoEditor key={e.id + ':' + (row?.saved ?? 0)} entry={e} row={row} api={api} dirty={dirty} />
  )
}
function MemoEditor({
  entry: e,
  row,
  api,
  dirty,
}: {
  entry: Entry
  row?: Reminder
  api: ReturnType<typeof useMemory>
  dirty: boolean
}) {
  const [note, set] = useState(row?.note ?? '')
  const [style, pick] = useState<TeachingStyle | undefined>(row?.style)
  const [allCourses, cross] = useState(!!row?.allCourses)
  const selected = style ?? suggestedStyle(note)
  return (
    <div className="stack">
      <Input
        label="只记住这一句"
        multi={2}
        value={note}
        set={set}
        max={250}
        placeholder="例如，先用生活类比帮我想清楚"
      />
      <small>下次怎么提醒我 · 可改，原句只留在本机</small>
      <div className="row wrap">
        {choices.map((s) => (
          <button
            key={s}
            className={selected === s ? 'soft' : 'outline'}
            aria-pressed={selected === s}
            onClick={() => pick(s)}
          >
            {styles[s].name}
          </button>
        ))}
      </div>
      <label className="row memory-any">
        <input type="checkbox" checked={allCourses} onChange={(e) => cross(e.target.checked)} />
        其他课程也可提醒
      </label>
      {dirty && <small>先保存改动的笔记，再确认这条提醒。</small>}
      {api.error && <Banner tone="bad">{api.error}</Banner>}
      <button
        className="link"
        disabled={
          api.disabled ||
          dirty ||
          !note.trim() ||
          (row?.note === note.trim() && row.style === selected && row.allCourses === allCourses)
        }
        onClick={() =>
          void api.update(
            () => saveReminder(api.memory, e, note, selected, allCourses),
            '提醒已在本机更新。',
          )
        }
      >
        更新记忆
      </button>
    </div>
  )
}

export function MemoryChoice({
  entry: e,
  chosen,
  apply,
  local = false,
}: {
  entry: Entry
  chosen?: Reminder
  apply: (r?: Reminder) => void
  local?: boolean
}) {
  const { lib } = useApp()
  const { memory: m, disabled } = useMemory()
  const [index, at] = useState(0)
  const list = reminders(m, lib, e)
  const record =
    (chosen && list.find((x) => x.reminder.id === chosen.id)) ||
    list[index % Math.max(1, list.length)]
  if (!record || disabled) return null
  const { source, reminder: r } = record
  return (
    <aside className="stack memory-tip">
      <small>
        你在「{source.course}」记下 · {source.prompt.slice(0, 36)} · v{r.version}
      </small>
      <p className="prose">{r.note}</p>
      <small>
        {local ? '使用这道题的本机讲法' : '本次可附上这句通用要求，个人提醒不发送'} ·{' '}
        {styles[r.style].cue}
      </small>
      <div className="row wrap">
        {chosen ? (
          <button className="link" onClick={() => apply(undefined)}>
            取消本次使用
          </button>
        ) : (
          <button className="link" onClick={() => apply(r)}>
            这次用{styles[r.style].name}
          </button>
        )}
        {!chosen && list.length > 1 && (
          <button className="link" onClick={() => at(index + 1)}>
            换一条 · {(index % list.length) + 1}/{list.length}
          </button>
        )}
      </div>
    </aside>
  )
}
export function useChoices(e: Entry) {
  const { lib } = useApp()
  const { memory: m } = useMemory()
  return reminders(m, lib, e)
}
