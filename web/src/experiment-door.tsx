import { useRef } from 'react'
import { FlaskConical } from 'lucide-react'
import { useApp } from './ui.tsx'
import { sentences, type Entry } from './model.ts'
import { currentGuide, storeGuide, type Session } from './guide.ts'
import { beginExperiment, inferInput } from './experiments.ts'
import { sheetFor } from './traces.ts'

export default function ExperimentDoor({ e, session: s, attach=false }: { e: Entry; session: Session; attach?: boolean }) {
  const { save, go, lib } = useApp()
  const active = useRef(false)
  const old = lib.benches.list.find(
    (x) =>
      x.work.kind === 'experiment' &&
      x.work.parent?.id === e.id &&
      x.work.parent.guide === s.id &&
      !!x.work.parent.localOnly === e.local &&
      x.work.parent.version === e.version &&
      x.work.parent.revision === (e.sourceRevision ?? 1) &&
      x.work.parent.segment === (s.checked ? s.segment : -1),
  )
  async function open() {
    if (active.current) return
    if (old) return go('lab/' + old.id)
    const hash = location.hash
    active.current = true
    try {
      const parts = e.local ? [] : sentences(e.text)
      const selected = (s.checked ? parts.slice(s.segment, s.segment + 1) : parts.slice(0, 2))
        .map((x) => x.text)
        .join('\n')
      const kind = e.local
        ? 'curve'
        : (inferInput(selected)?.method ??
          (/位移|路程/.test(s.question)
            ? 'motion'
            : /矩阵/.test(s.question)
              ? 'matrix'
              : /(电阻|采样率|电路)/.test(s.question)
                ? 'circuit'
                : 'curve'))
      const row = sheetFor(
        beginExperiment(kind, {
          id: e.id,
          version: e.version,
          revision: e.sourceRevision ?? 1,
          guide: s.id,
          ...(e.local ? { localOnly: true as const } : {}),
          segment: s.checked ? s.segment : -1,
        }),
      )
      const ok = await save((d) => {
        const r = d.entries.find((x) => x.id === e.id)
        if (
          !r ||
          r.local !== e.local ||
          !!r.attempts.at(-1)?.dispute ||
          !currentGuide(r, s) ||
          (!attach&&!r.guidance?.some((g) => g.id === s.id && g.at === s.at)) || (attach && (r.draft?.help==='none' || r.local || r.updated!==e.updated))
        )
          throw Error('原句已变，请先核对。')
        if (d.benches.list.length >= 400) throw Error('请先整理已存实验。')
        return { ...d, entries:attach?d.entries.map(x=>x.id===r.id?storeGuide(r,s):x):d.entries,
          benches: { ...d.benches, list: [row, ...d.benches.list] } }
      })
      if (ok && hash === location.hash) go('lab/' + row.id)
    } finally {
      active.current = false
    }
  }
  return (
    <button className="outline" onClick={() => void open()}>
      <FlaskConical size={17} />
      {e.local
        ? old
          ? '继续本机实验'
          : '手填条件做本机实验'
        : old
          ? '继续原句实验'
          : '用原句改条件'}
    </button>
  )
}
