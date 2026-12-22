import { useRef } from 'react'
import {
  PlayCircle,
  LibraryBig,
  ArrowRight,
  BookOpen,
  Files,
  ClipboardList,
  ChevronRight,
  FlaskConical,

} from 'lucide-react'
import type {Library} from "./model.ts"
import { useApp } from './ui.tsx'
import { categoryOf, matching, consult, units, putPaper, type Hand, type Paper } from './hand.ts'

export function useShelf() {
  const { save, lib, go, notice } = useApp(),
    h = lib.hand,
    pending = useRef(false)
  const change = (update: (old: Hand) => Hand) => save((d) => ({ ...d, hand: update(d.hand) }))
  async function openPaper(p: Paper) {
    if (pending.current) return
    pending.current = true
    const hash = location.hash
    let dest = p.id
    const ok = await change((s) => {
      const prev = s.papers.find(
        (x) =>
          !x.finished &&
          x.edition === p.edition &&
          x.mode === p.mode &&
          x.book === p.book &&
          x.rows.map((y) => y.id).join() === p.rows.map((y) => y.id).join(),
      )
      if (prev) {
        dest = prev.id
        return s
      }
      if (s.papers.length >= 1000) throw Error('请在我的卷夹整理旧卷，再开一份新卷。')
      return putPaper(s, p)
    })
    pending.current = false
    if (ok && hash === location.hash) {
      if (p.id !== dest) notice('已有相同范围的未交答卷，已接着上次的进度打开。')
      go('paper/' + dest)
    }
  }
  return { h, change, go, openPaper }
}

export function LibraryNav({ personal = false }: { personal?: boolean }) {
  const { go, lib } = useApp()
  return (
    <nav className="lib-switch" aria-label="材料归属">
      <button aria-pressed={!personal} onClick={() => go('resources')}>
        <LibraryBig />
        公共资料
      </button>
      <button aria-pressed={personal} onClick={() => go('library')}>
        <Files />
        我的资料 · {lib.entries.length}
      </button>
      <button className="link" onClick={() => go('papers')}>
        <ClipboardList />
        我的卷夹
      </button>
    </nav>
  )
}
export function FirstLinks() {
  const { go } = useApp()
  return (
    <nav className="door-row">
      <button onClick={() => go('resources')}>
        <LibraryBig />
        <span>
          <b>公共资料</b>
          <small>讲义与模拟卷</small>
        </span>
        <ChevronRight />
      </button>
      <button onClick={() => go('labs')}>
        <FlaskConical />
        <span>
          <b>我的实验</b>
          <small>改参数找错</small>
        </span>
        <ChevronRight />
      </button>
      <button onClick={() => go('films')}>
        <PlayCircle />
        <span>
          <b>网课与作品</b>
          <small>精听与回看</small>
        </span>
        <ChevronRight />
      </button>
    </nav>
  )
}

export function studyStops(lib:Library) {
  const h=lib.hand
  const paper = h.papers.find((x) => !x.finished)
  const bench = lib.benches.list[0],
    item = units.get(h.last)
  const lastItem = h.marks.find((x) => x.unit === h.last)
  const latest = h.papers[0],
    film = lib.films.list[0]
  const picks = [
    ...(film
      ? [{ dest: 'film/' + film.id, name: film.title, tip: '回到视频片段', at: film.updated }]
      : []),
    ...(paper
      ? [
          {
            dest: 'paper/' + paper.id,
            name: paper.name,
            tip: '做到第 ' + (paper.index + 1) + ' 题',
            at: paper.updated,
          },
        ]
      : []),
    ...(bench
      ? [
          {
            dest: 'lab/' + bench.id,
            name: bench.title,
            tip: bench.work.kind === 'trace' ? '第 ' + bench.work.index + ' 轮' : '继续比较',
            at: bench.updated,
          },
        ]
      : []),
    ...(item
      ? [{ dest: 'reader/' + item.id, name: item.topic, tip: '上次的讲义', at: lastItem?.at ?? 0 }]
      : []),
    ...(latest?.finished
      ? [{ dest: 'paper/' + latest.id, name: latest.name, tip: '核对答卷', at: latest.updated }]
      : []),
  ].sort((a, b) => b.at - a.at)
  return picks
}
export function ResourceSearch({ value, close }: { value: string; close: () => void }) {
  const { change, go } = useShelf()
  if (!value.trim()) return null
  const rows = matching(value).flatMap(({ b, chapters }) => chapters.map((u) => ({ b, u })))
  if (!rows.length) return null
  return (
    <>
      <b>公共资料 · {rows.length} 章</b>
      {rows.slice(0, 3).map(({ b, u }) => (
        <button
          key={u.id}
          className="queueitem"
          onClick={() => {
            close()
            go('reader/' + u.id)
          }}
        >
          <BookOpen />
          <span>
            {u.topic}
            <small>{b.name} · 自编全文</small>
          </span>
          <ChevronRight />
        </button>
      ))}
      <button
        className="link"
        onClick={async () => {
          const category = categoryOf(value)
          if (await change((s) => ({ ...s, query: value.slice(0, 80), subject: '', category }))) {
            close()
            go('resources')
          }
        }}
      >
        在资料库展开 <ArrowRight />
      </button>
    </>
  )
}
export { consult }
