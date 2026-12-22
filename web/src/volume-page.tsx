import { useLayoutEffect, useRef, useState } from 'react'
import {
  ChevronRight,
  ChevronLeft,
  ListTree,
  LibraryBig,
  BookMarked,
  SlidersHorizontal,
  Search,
  ArrowUpRight,
} from 'lucide-react'
import { useApp, Input, Title, Modal, Banner } from './ui.tsx'
import {
  goTo,
  putVolume,
  removeVolume,
  atLine,
  locator,
  heading,
  type Spot,
  type Volume,
} from './edition.ts'
import {
  EnterBook,
  Rebind,
  Survey,
  Margins,
  type Revise,
  type ReaderProps,
} from './volume-tools.tsx'
import { ReadAside, Lexicon } from './sentence-lab.tsx'
import { CurrentRead } from './reading-check.tsx'
import './volumes.css'

function Directory({ b, open, close }: ReaderProps) {
  const [v, choose] = useState(b.now.v),
    [q, search] = useState('')
  const e = b.editions[v]
  const needle = q.toLowerCase().trim()
  const hits = needle
    ? e.lines.flatMap((l, i) => (l.t.toLowerCase().includes(needle) ? [i] : []))
    : []
  const [n, count] = useState(50)
  const rows = needle ? hits : e.heads.map((h) => h.i)
  return (
    <Modal title="目录与定位" onClose={close}>
      <div className="stack">
        <label className="field">
          正在查找的版本
          <select
            aria-label="正在查找的版本"
            value={v}
            onChange={(ev) => {
              choose(Number(ev.target.value))
              count(50)
            }}
          >
            {b.editions.map((ed, i) => (
              <option key={i} value={i}>
                {ed.label}
              </option>
            ))}
          </select>
        </label>
        <Input
          label="在本版全文检索"
          value={q}
          set={(s) => {
            count(50)
            search(s)
          }}
          max={180}
          placeholder="输入原文片段"
        />
        <small>
          {needle ? '原文命中' : '目录'} · {rows.length} 处
        </small>
        {rows.slice(0, n).map((i) => (
          <button className="ink-result" key={i} onClick={() => open({ v, i })}>
            <small>{locator(b, { v, i })}</small>
            <strong>{needle ? e.lines[i].t : heading(e, i).h}</strong>
          </button>
        ))}
        {rows.length > n && (
          <button className="link" onClick={() => count(n + 50)}>
            再看五十处
          </button>
        )}
      </div>
    </Modal>
  )
}

function Options({ b, revise, close, open }: ReaderProps) {
  const { save, go } = useApp()
  const [next, set] = useState<boolean | null>(null)
  return (
    <Modal
      title="本书设置"
      onClose={() => {
        if (next === null) close()
      }}
    >
      <div className="stack">
        <h3>{b.title}</h3>
        <p>
          书架保存在当前浏览器，使用整库加密备份时会带上文字和批注。关闭外发无法收回之前已发送或导出的内容。
        </p>
        <label className="ink-check">
          <input
            type="checkbox"
            disabled={next !== null}
            checked={next ?? !b.lock}
            onChange={(e) => {
              const allowed = e.target.checked
              if (
                !allowed ||
                confirm('确认有权使用？开启后可用离线语音、导出批注，逐句翻译仍需单独同意。')
              ) {
                set(allowed)
                void revise((v) => ({ ...v, lock: !allowed })).finally(() => set(null))
              }
            }}
          />
          允许朗读、批注导出和单句翻译
        </label>
        <small role="status">
          {next === null ? (b.lock ? '本书外发已关闭' : '已保存权限') : '正在保存权限…'}
        </small>
        <small>仅针对本书。只调用本机可用的离线语音，朗读前请确认周围环境。</small>
        <h3>发往模型的片段 · {b.receipts.length}</h3>
        {b.receipts.slice(0, 30).map((r, i) => (
          <button className="ink-result" key={i} onClick={() => open(r.from)}>
            <small>
              {new Date(r.at).toLocaleString('zh-CN')} · {r.status}
            </small>
            <span>{r.service}</span>
            <span>{locator(b, r.from)}</span>
          </button>
        ))}
        {b.receipts.length > 0 && (
          <button className="outline" onClick={() => revise((v) => ({ ...v, receipts: [] }))}>
            清除本书发送记录
          </button>
        )}
        <button
          className="ink-delete link"
          onClick={async () => {
            if (!confirm('移除本书的全部版本、关联、批注和记录？已单独保存的文件不会消失。')) return
            if (await save((s) => ({ ...s, volumes: removeVolume(s.volumes, b.id) }))) {
              close()
              go('volumes')
            }
          }}
        >
          移除整本书
        </button>
      </div>
    </Modal>
  )
}

function Reader({ b }: { b: Volume }) {
  const { save } = useApp()
  const [view, set] = useState('')
  const [zoom, size] = useState(1)
  const before = useRef<null | (() => Promise<boolean>)>(null)
  const [side, select] = useState(false),
    [moving, move] = useState(false)
  const switching = useRef(false)
  const v = b.now.v,
    i = b.now.i,
    e = b.editions[v],
    n = e.lines.length
  const from = 12 * Math.floor(i / 12),
    end = Math.min(n, from + 12)
  const active = useRef<HTMLButtonElement | null>(null)
  const lead = useRef<HTMLDivElement | null>(null)
  const visible = b.trail.length > 0
  const prior = useRef(visible)
  const revise: Revise = (change) =>
    save((s) => {
      const book = s.volumes.list.find((x) => x.id === b.id)
      if (!book) throw Error('原件已移除。')
      return { ...s, volumes: putVolume(s.volumes, change(book)) }
    })
  async function surface(which: string) {
    if (before.current && !(await before.current())) return
    set(which)
  }
  async function open(s: Spot, aside = true) {
    if (switching.current) return
    switching.current = true
    move(true)
    try {
      if (before.current && !(await before.current())) return
      if (await revise((x) => goTo(x, s))) {
        select(aside)
        set('')
        requestAnimationFrame(() => {
          if (aside && window.innerWidth < 940) lead.current?.scrollIntoView({ block: 'start' })
        })
      }
    } finally {
      switching.current = false
      move(false)
    }
  }
  const close = () => set('')
  const props = { b, revise, open, close }
  useLayoutEffect(() => {
    const returning = prior.current && !visible
    prior.current = visible
    if (visible) return
    const id = requestAnimationFrame(() => {
      const el = active.current
      if (!el) return
      if (returning || !side || window.innerWidth >= 940) {
        const bounds = el.getBoundingClientRect()
        if (returning || bounds.bottom > window.innerHeight - 124 || bounds.top < 96)
          el.scrollIntoView({ block: 'center' })
        if (returning) el.focus({ preventScroll: true })
      }
    })
    return () => cancelAnimationFrame(id)
  }, [i, v, visible, side])
  const roots = new Set(
    b.marks
      .flatMap((m) => [m.source, ...m.to])
      .filter((s) => s.v === v)
      .map((s) => s.i),
  )
  return (
    <div className="ink-reader stack">
      <Title title={b.title} subtitle={b.course || '私人阅读'} back="volumes">
        <button className="outline" onClick={() => surface('toc')}>
          <ListTree />
          目录与定位
        </button>
        <button className="icon" aria-label="本书设置" onClick={() => surface('settings')}>
          <SlidersHorizontal />
        </button>
      </Title>
      <div className="ink-ribbon">
        <button onClick={() => surface('notes')}>
          <BookMarked />
          我的批注 · {b.marks.length}
        </button>
        <button onClick={() => surface('audit')}>资料体检</button>
        <button disabled={b.editions.length >= 6} onClick={() => surface('new')}>
          加入新版
        </button>
        {b.editions.length > 1 && <button onClick={() => surface('map')}>换版核对</button>}
      </div>
      <div className="ink-grid">
        <section className="ink-manuscript">
          <div className="spread ink-tools">
            <span>
              {e.label} · {i + 1} / {n}
            </span>
            <div className="row wrap">
              <button
                aria-pressed={b.focus}
                onClick={() => revise((x) => ({ ...x, focus: !x.focus }))}
              >
                行聚焦
              </button>
              <button
                aria-label="调大或还原字号"
                onClick={() => size(zoom >= 1.45 ? 1 : zoom + 0.24)}
              >
                Aa
              </button>
            </div>
          </div>
          <progress max={n} value={i + 1} />
          <div className="row wrap">
            <h2>{heading(e, i).h}</h2>
            <CurrentRead b={b} revise={revise} />
          </div>
          <small>点句子查概念、写批注或核对译文。</small>
          <div
            style={{ fontSize: zoom + 'em' }}
            className={'ink-lines' + (b.focus ? ' ink-focus' : '')}
          >
            {e.lines.slice(from, end).map((l, j) => {
              const k = j + from
              return (
                <button
                  key={k}
                  ref={k === i ? active : undefined}
                  className="ink-line"
                  aria-pressed={i === k}
                  onClick={() => open({ v, i: k })}
                >
                  <small>
                    {roots.has(k) ? '● ' : ''}
                    {k + 1}
                  </small>
                  <span>{l.t}</span>
                </button>
              )
            })}
          </div>
          <div className="ink-turn">
            <button
              className="link"
              disabled={from < 1}
              onClick={() => open({ v, i: Math.max(0, from - 12) }, false)}
            >
              <ChevronLeft />
              前一组
            </button>
            <span>
              {from + 1} – {end}
            </span>
            <button className="link" disabled={end >= n} onClick={() => open({ v, i: end }, false)}>
              下一组
              <ChevronRight />
            </button>
          </div>
        </section>
        <div ref={lead} className="ink-lead">
          <fieldset disabled={moving} className="ink-transition">
            <ReadAside
              key={v + '/' + i}
              {...props}
              before={(save) => {
                before.current = save
              }}
            />
          </fieldset>
          <button
            className="link ink-return"
            onClick={() => {
              active.current?.scrollIntoView({ block: 'center' })
              active.current?.focus({ preventScroll: true })
            }}
          >
            回到原句
          </button>
        </div>
      </div>
      {view === 'toc' && <Directory {...props} />}
      {view === 'audit' && <Survey {...props} />}
      {view === 'new' && <EnterBook b={b} close={close} />}
      {view === 'map' && <Rebind {...props} />}
      {view === 'settings' && <Options {...props} />}
      {view === 'notes' && <Margins {...props} />}
      {visible && <Lexicon b={b} revise={revise} />}
    </div>
  )
}

export default function VolumePage() {
  const { lib, route, id, go } = useApp()
  const [adding, set] = useState(false)
  const [q, search] = useState('')
  const b = lib.volumes.list.find((x) => x.id === id)
  if (route === 'volume')
    return b ? <Reader key={b.id} b={b} /> : <Title title="未找到这本书" back="volumes" />
  const needle = q.trim().toLowerCase()
  const all = lib.volumes.list.filter(
    (x) =>
      !needle ||
      [
        x.title,
        x.course,
        ...x.marks.map((m) => m.note + ' ' + m.ask),
        ...x.editions.flatMap((e) => [e.author, e.code, e.publisher, e.label]),
      ].some((s) => s.toLowerCase().includes(needle)) ||
      x.editions.some((e) => e.lines.some((l) => l.t.toLowerCase().includes(needle))),
  )
  return (
    <div className="stack ink-reader">
      <Title title="长文书架" subtitle="带上你的教材、论文或笔记。" back="library">
        <button
          className="primary"
          disabled={lib.volumes.list.length >= 80}
          onClick={() => set(true)}
        >
          <LibraryBig />
          放入长文
        </button>
      </Title>
      {!!lib.volumes.list.length && (
        <label className="searchline">
          <Search />
          <input
            aria-label="搜索书名、正文和批注"
            value={q}
            onChange={(e) => search(e.target.value)}
            placeholder="搜索书名、正文和批注"
          />
        </label>
      )}
      <div className="ink-shelf">
        {all.map((v, i) => (
          <button
            key={v.id}
            className={'ink-book ink-palette-' + (i % 4)}
            onClick={() => go('volume/' + v.id)}
          >
            <small>
              {v.editions.length} 版 · {v.marks.length} 处批注
            </small>
            <h2>{v.title}</h2>
            <p>{v.lock ? '本书已关闭外发' : atLine(v).t.slice(0, 96)}</p>
            <span>
              {locator(v)}
              <ChevronRight />
            </span>
          </button>
        ))}
      </div>
      {!lib.volumes.list.length ? (
        <section className="ink-welcome">
          <small>第一本书</small>
          <h2>
            上次卡住的那句，
            <br />
            下次从这里接着读。
          </h2>
          <p>读完一句，逐层找前置概念。换教材时保留原版，核对后再把批注连到新版。</p>
          <button className="outline" onClick={() => go('resources')}>
            没有文件，先看公共讲义
            <ArrowUpRight />
          </button>
        </section>
      ) : (
        !all.length && <Banner>没有匹配的书或批注。</Banner>
      )}
      {adding && <EnterBook close={() => set(false)} />}
    </div>
  )
}
