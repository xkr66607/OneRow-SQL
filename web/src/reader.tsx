import { ContrastView } from './contrast-view.tsx'
import { displayPins, excerpt, previewNew, singleHighlight } from './passage-compare.ts'
import { useMemo, useState, useRef, useEffect } from 'react'
import { BookOpenText, Link2, Highlighter, FileText, X, ArrowDown, PencilLine } from 'lucide-react'
import { useApp, Banner, Modal, errorText } from './ui.tsx'
import { sentences, type Entry } from './model.ts'
import { anchor, lookup, type Project, type Round, type Pin } from './studio.ts'
import {
  addTexts,
  collectPair,
  emptyClip,
  sameLine,
  sourceGroups,
  focusOf,
  cited,
} from './reading.ts'

export type ResearchProps = {
  p: Project
  put: (v: Partial<Project>, entries?: Entry[]) => Promise<boolean>
}
const display = (n: number) => String(n + 1).padStart(2, '0')
export const jumpTo = (selector: string, focus = true) => {
  requestAnimationFrame(() => {
    const el = document.querySelector<HTMLElement>(selector)
    if (!el || (el.contains(document.activeElement) && document.activeElement !== el)) return
    if (focus) el.focus({ preventScroll: true })
    el.scrollIntoView({ block: 'start', behavior: 'instant' })
  })
}

function ImportSources({ p, put, close }: ResearchProps & { close: () => void }) {
  const { lib } = useApp()
  const pins = displayPins(p)
  const fixed = pins.length === 1 && (!p.excerpt?.left || singleHighlight(p)) ? excerpt(lib.entries, pins[0]) : undefined
  const docs = lib.entries.filter(
    (x) =>
      !x.local &&
      !x.archived &&
      !x.verify &&
      x.text.trim() &&
      !p.sources?.some((t) => t.id === x.id && lookup([x], t)),
  )
  const [rows, set] = useState(() =>
    (fixed ? [1] : [0, 1]).map(() => ({ name: '', text: '', id: '' })),
  )
  const [error, warn] = useState('')
  const [busy, saving] = useState(false)
  const dirty = rows.some((r) => r.text || r.id || r.name)
  const cancel = () => {
    if (!busy && (!dirty || confirm('放弃还没放入资料库的原文？'))) close()
  }
  async function commit() {
    if (busy) return
    saving(true)
    try {
      const { pins, added } = addTexts(p, rows, lib.entries)
      const preview = previewNew(p, pins, [...added, ...lib.entries])
      const selected = singleHighlight(p)
      const keepPair = selected && preview.length === 2 && sameLine(selected, preview[0])
      if (await put({ sources: pins, preview: preview.length ? preview : undefined,
        ...(keepPair ? { excerpt: emptyClip() } : {}),
      }, added)) {
        close()
        jumpTo('.folio')
      } else warn('未能保存，请先保留原文并检查本机存储。')
    } catch (e) {
      warn(errorText(e))
    } finally {
      saving(false)
    }
  }
  return (
    <Modal title={fixed ? '补上材料乙' : '把原文放在一起读'} onClose={cancel} wide>
      <p>从个人资料库选，或粘贴有权使用的原文。新文字同时保存到本机资料库，默认不发送给模型。</p>
      <div className="folio-split">
        {fixed && (
          <div className="stack">
            <b>材料甲 · 已保留 S{fixed.pin.segment + 1}</b>
            <small>{fixed.e.prompt}</small>
            <blockquote>{fixed.text}</blockquote>
          </div>
        )}
        {rows.map((r, i) => {
          const change = (patch: Partial<typeof r>) =>
            set((items) => items.map((x, k) => (k === i ? { ...x, ...patch } : x)))
          const tag = '材料' + (fixed || i ? '乙' : '甲')
          return (
            <fieldset key={i} disabled={busy} className="stack">
              <legend>
                {tag}
                {i === 1 ? ' · 可选' : ''}
              </legend>
              {docs.length > 0 && (
                <select
                  aria-label={tag + '来源'}
                  value={r.id}
                  onChange={(e) => change({ id: e.target.value })}
                >
                  <option value="">粘贴或打开文本</option>
                  {docs.map((d) => (
                    <option key={d.id} value={d.id}>
                      {d.prompt.slice(0, 45)} · 第{d.version}版
                    </option>
                  ))}
                </select>
              )}
              {!r.id && (
                <>
                  <input
                    aria-label={tag + '标题'}
                    placeholder="标题或出处"
                    maxLength={120}
                    value={r.name}
                    onChange={(e) => change({ name: e.target.value })}
                  />
                  <textarea
                    rows={7}
                    aria-label={tag + '正文'}
                    placeholder={'粘贴' + tag + '原文，可分段'}
                    value={r.text}
                    onChange={(e) => change({ text: e.target.value })}
                  />
                  <input
                    aria-label={tag + '文件'}
                    type="file"
                    accept=".txt,.md,text/plain,text/markdown"
                    onChange={async (e) => {
                      const f = e.currentTarget.files?.[0]
                      if (!f) return
                      e.currentTarget.value = ''
                      if (f.size > 200000) return warn('单份最多 200 KB，请分段导入。')
                      if (r.text && !confirm('用选中的文件替换本栏草稿？')) return
                      try {
                        saving(true)
                        const text = new TextDecoder('utf-8', { fatal: true }).decode(
                          await f.arrayBuffer(),
                        )
                        change({ name: f.name.slice(0, 120), text })
                        warn('')
                      } catch {
                        warn('无法读取。请另存为 UTF-8 的 TXT 或 Markdown。')
                      } finally {
                        saving(false)
                      }
                    }}
                  />
                  <small>TXT / Markdown　{r.text.length} / 50000</small>
                </>
              )}
            </fieldset>
          )
        })}
      </div>
      {error && <Banner tone="warn">{error}</Banner>}
      <div className="row wrap">
        <button className="primary" onClick={commit} disabled={busy || !dirty}>
          放入对读区
        </button>
        <button className="link" onClick={cancel}>
          取消
        </button>
      </div>
    </Modal>
  )
}

function Sheet({
  pin,
  select,
  remove,
  p,
  index,
}: {
  pin: Pin
  select: (t: Pin) => void
  remove: () => void
  p: Project
  index: number
}) {
  const { lib } = useApp(),
    e = lookup(lib.entries, pin)
  const lines = useMemo(() => sentences(e?.text ?? ''), [e?.text])
  const [query, filter] = useState('')
  const needle = query.trim().toLowerCase()
  const found = lines
    .map((x, i) => ({ ...x, i }))
    .filter((x) => !needle || x.text.toLowerCase().includes(needle))
  const picked = [p.excerpt?.left, p.excerpt?.right].find((x) => x && x.id === pin.id)
  const [page, change] = useState(() => Math.floor((picked?.segment ?? 0) / 24))
  const cur = Math.min(page, Math.max(0, Math.ceil(found.length / 24) - 1))
  const surface = useRef<HTMLDivElement>(null)
  function flip(n: number) {
    change(n)
    surface.current?.scrollTo(0, 0)
  }
  return (
    <article className="original-page">
      <header>
        <div>
          <small>
            原文 {display(index)}　v{pin.version}
          </small>
          <h3>{e?.prompt ?? '引用暂停'}</h3>
        </div>
        <button className="icon" aria-label={'移出原文' + (index + 1)} onClick={remove}>
          <X />
        </button>
      </header>
      {e ? (
        <>
          {lines.length > 12 && (
            <input
              aria-label={'筛选原文' + (index + 1)}
              value={query}
              placeholder="按词找句"
              onChange={(e) => {
                filter(e.target.value)
                flip(0)
              }}
            />
          )}
          <div className="column-text" ref={surface}>
            {found.slice(cur * 24, (cur + 1) * 24).map(({ id, text, i }) => {
              const x = anchor(e, i),
                active = sameLine(picked ?? null, x),
                mark = p.rounds.findIndex((r) => sameLine(r.ref, x))
              return (
                <button
                  key={id}
                  onClick={() => select(x)}
                  aria-pressed={active}
                  aria-label={'原文' + (index + 1) + ' 第' + (i + 1) + '句 ' + text.slice(0, 72)}
                >
                  <sup>{mark < 0 ? id : '证' + (mark + 1)}</sup>
                  {text}
                </button>
              )
            })}
            {!found.length && <p>没有找到这句话。换一个关键词试试。</p>}
          </div>
          {found.length > 24 && (
            <div className="spread">
              <button className="link" disabled={!cur} onClick={() => flip(cur - 1)}>
                上页
              </button>
              <small>
                {cur + 1} / {Math.ceil(found.length / 24)}
              </small>
              <button
                className="link"
                disabled={cur + 1 >= Math.ceil(found.length / 24)}
                onClick={() => flip(cur + 1)}
              >
                下页
              </button>
            </div>
          )}
        </>
      ) : (
        <Banner tone="warn">
          文件已更正、移除或受限。旧句不再展示，独立笔记保留。请重新选取可用的版本。
        </Banner>
      )}
    </article>
  )
}
export function Folio({ p, put }: ResearchProps) {
  const { lib } = useApp()
  const [adding, open] = useState(false)
  useEffect(() => {
    if (!location.hash.endsWith('/pair')) return
    const frame = requestAnimationFrame(() => {
      const target =
        document.querySelector<HTMLElement>('.contrast') ??
        document.querySelector<HTMLElement>('.folio')
      target?.scrollIntoView({ block: 'start', behavior: 'instant' })
      target?.focus({ preventScroll: true })
    })
    return () => cancelAnimationFrame(frame)
  }, [])
  const [error, warn] = useState('')
  const [pending, wait] = useState(false)
  const sources = p.sources ?? []
  const c = p.excerpt ?? emptyClip()
  const update = (patch: Partial<typeof c>) => {
    warn('')
    return put({ excerpt: { ...c, ...patch } })
  }
  function select(t: Pin) {
    const row = p.rounds.find((r) => sameLine(r.ref, t))
    if (row) {
      void put({ focus: row.id, preview: undefined }).then((ok) => {
        if (ok) jumpTo('#current-evidence')
      })
      return
    }
    if (sameLine(c.left, t)) {
      void update({ left: c.right, right: null })
      return
    }
    if (sameLine(c.right, t)) {
      void update({ right: null })
      return
    }
    if (!c.left || c.left.id === t.id) {
      void update({ left: t })
      return
    }
    void update({ right: t })
  }
  async function add() {
    if (pending) return
    try {
      wait(true)
      const changes = collectPair(p, lib.entries)
      if (await put(changes)) {
        warn('')
        jumpTo('#current-evidence')
      }
    } catch (e) {
      warn(errorText(e))
    } finally {
      wait(false)
    }
  }
  return (
    <section className="folio" tabIndex={-1}>
      <div className="spread">
        <h2>
          <BookOpenText /> {sources.length ? '在原文上圈句' : '两份材料，一起读'}
        </h2>
        <button className={sources.length ? 'link' : 'primary'} onClick={() => open(true)}>
          <FileText />
          {sources.length ? '加原文' : '导入两篇原文'}
        </button>
      </div>
      <ContrastView p={p} put={put} add={() => open(true)} />
      <small>
        {sources.length
          ? '可点下方原文换句。导入时只从开头 20 句试选，出处可稍后再填。'
          : '选用个人资料、TXT 或粘贴文字。也可以在下方直接记一条证据。'}
      </small>
      {adding && <ImportSources p={p} put={put} close={() => open(false)} />}
      {sources.length > 0 && (
        <div className="folio-split">
          {sources.map((t, i) => (
            <Sheet
              key={t.id + ':' + t.version + ':' + t.revision + ':' + i}
              pin={t}
              index={i}
              p={p}
              select={select}
              remove={() => {
                if (!confirm('只从对读区移出，原文和已存证据仍保留。')) return
                void put({
                  sources: sources.filter((_, k) => i !== k),
                  excerpt: emptyClip(),
                  preview: undefined,
                })
              }}
            />
          ))}
        </div>
      )}
      {c.left && (
        <section className="marking">
          <div className="spread">
            <h3>
              <Highlighter />
              {c.right ? '两句是否共用一个出处？' : '这句来自哪里？'}
            </h3>
            <button className="link" onClick={() => update(emptyClip())}>
              取消圈选
            </button>
          </div>
          {[c.left, c.right].map(
            (a, i) =>
              a && <blockquote key={i}>{cited(lib.entries, a) ?? '无法读取这条原文'}</blockquote>,
          )}
          {!c.right && (
            <div className="toolstrip">
              {['待核对', '原句', '实测记录', '单独采访', '转述'].map((k) => (
                <button key={k} aria-pressed={k === c.kind} onClick={() => update({ kind: k })}>
                  {k}
                </button>
              ))}
            </div>
          )}
          <label className="labtext">
            {c.right ? '共同出处' : '出处或受访者'}
            <input
              value={c.family}
              maxLength={240}
              placeholder={c.right ? '例如 林氏家书' : '例如 3月4日门卫访谈'}
              onChange={(e) => update({ family: e.target.value })}
            />
          </label>
          <button className="primary" onClick={add} disabled={pending}>
            <Link2 />
            {c.right ? '标为同源并保存' : '单独列为证据'}
          </button>
          {error && <Banner tone="warn">{error}</Banner>}
        </section>
      )}
    </section>
  )
}

export function EvidenceTrack({ p, put }: { p: Project; put: ResearchProps['put'] }) {
  const { lib } = useApp(),
    current = focusOf(p)
  const groups = sourceGroups(p, lib.entries)
  const known = groups.filter((g) => !g.uncertain)
  return (
    <div className="source-path">
      <div className="spread">
        <b>
          {p.rounds.length} 条依据 · {known.length} 个已标出处
        </b>
        <small>点编号接着写</small>
      </div>
      {groups.map((g) => (
        <div key={g.rows[0]}>
          <span>
            {g.family}
            {g.rows.length > 1 ? ' · 同源' : ''}
          </span>
          <div className="toolstrip">
            {g.rows.map((i) => (
              <button
                key={p.rounds[i].id}
                aria-pressed={current === p.rounds[i]}
                onClick={async () => {
                  if (await put({ focus: p.rounds[i].id, preview: undefined }))
                    jumpTo('#current-evidence')
                }}
              >
                材料 {i + 1}
              </button>
            ))}
          </div>
        </div>
      ))}
      <small>按你标出的上游合并。出处不同仍须核实独立性。</small>
    </div>
  )
}

export function OpenQuestion({ p, put, active }: { active?: Round } & ResearchProps) {
  const box = useRef<HTMLTextAreaElement>(null)
  const sel = useRef(p.cursor)
  const cursor = useRef(p.cursor)
  useEffect(() => {
    if (!location.hash.endsWith('/resume')) return
    const frame = requestAnimationFrame(() => {
      const el = box.current
      const page = el?.closest<HTMLElement>('.research-desk')
      if (!el || !page || page.dataset.restored) return
      page.dataset.restored = 'true'
      if (el === document.activeElement) return
      const a = sel.current ?? [el.value.length, el.value.length]
      const view = document.getElementById('current-evidence')
      if (view) {
        view.scrollIntoView({ block: 'start', behavior: 'instant' })
        view.focus({ preventScroll: true })
      } else el.scrollIntoView({ block: 'center', behavior: 'instant' })
      if (el.getBoundingClientRect().bottom < window.innerHeight - 60)
        el.focus({ preventScroll: true })
      el.setSelectionRange(a[0], a[1])
    })
    return () => cancelAnimationFrame(frame)
  }, [])
  function remember(t: HTMLTextAreaElement) {
    if (cursor.current?.[0] === t.selectionStart && cursor.current?.[1] === t.selectionEnd) return
    cursor.current = [t.selectionStart, t.selectionEnd]
    void put({ cursor: cursor.current })
  }
  return (
    <div className="pencil">
      <label className="labtext">
        <span>
          <PencilLine /> 尚未解决的问题
        </span>
        <textarea
          ref={box}
          value={p.next}
          aria-label="尚未解决的问题"
          maxLength={2000}
          placeholder="接下来还要找什么证据？"
          rows={2}
          onChange={(e) => {
            const t = e.currentTarget
            cursor.current = [t.selectionStart, t.selectionEnd]
            void put({ next: t.value, cursor: cursor.current })
          }}
          onSelect={(e) => remember(e.currentTarget)}
          onBlur={(e) => remember(e.currentTarget)}
        />
      </label>
      {active && (
        <button
          className="link"
          onClick={() => {
            const panel = document.querySelector<HTMLDetailsElement>('.research-notes')
            if (panel) panel.open = true
            jumpTo('#check-evidence')
          }}
        >
          <ArrowDown />
          记下验证过程
        </button>
      )}
    </div>
  )
}
