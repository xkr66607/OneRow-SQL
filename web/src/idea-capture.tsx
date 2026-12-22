import { useEffect, useState } from 'react'
import { AskHere } from './ask-here.tsx'
import { Choice } from './manuscript-sources.tsx'
import { Input } from './ui.tsx'
import { appendIdea, ideaLines, slots, type IdeaLine } from './idea.ts'
import type { Idea } from './dossier.ts'

export function IdeaCapture({
  v,
  set,
}: {
  v: Idea
  set: (patch: Partial<Idea>) => Promise<boolean>
}) {
  const [shown, open] = useState(false)
  const [text, write] = useState('')
  const [rows, pick] = useState<IdeaLine[]>([])
  const [busy, wait] = useState(false)
  function reset() {
    open(false)
    write('')
    pick([])
  }
  useEffect(() => {
    function hide() {
      if (document.hidden) reset()
    }
    document.addEventListener('visibilitychange', hide)
    return () => document.removeEventListener('visibilitychange', hide)
  }, [])
  if (!shown)
    return (
      <button className="outline" onClick={() => open(true)}>
        口述或手输想法
      </button>
    )
  function stage(value: string) {
    write(value)
    pick(ideaLines(value))
  }
  const result = appendIdea(v, rows)
  return (
    <div className="ms-idea-capture">
      <h3>先说一段，再逐句整理</h3>
      {!text && <AskHere purpose="idea" write={stage} />}
      <Input
        label="待整理的想法"
        placeholder="我想做……。反例是……。比较……。"
        multi={3}
        max={420}
        value={text}
        set={stage}
      />
      <small>
        最多 420 字、8 句。按标点断句，用关键词建议位置。修改原话会重新分配，可自行调整或跳过。
      </small>
      {rows.length > 8 ? (
        <p className="ms-error">超过 8 句，请分批整理。</p>
      ) : (
        rows.map((line, i) => (
          <div key={i} className="ms-idea-line">
            <p>{line.text}</p>
            <Choice
              label={'第 ' + (i + 1) + ' 句放入'}
              menu={slots}
              value={line.slot}
              on={(slot) => pick(rows.map((row, n) => (i === n ? { ...row, slot } : row)))}
            />
          </div>
        ))
      )}
      {rows.length > 0 && rows.length <= 8 && !result && (
        <p className="ms-error">至少选一句。追加后方向不能超过 180 字，其他各项不超过 1200 字。</p>
      )}
      <small>仅将选中的原话追加到编辑区，按项目设置保存和同步。未采用的内容切到后台即清空。</small>
      <button
        className="primary"
        disabled={!result || busy}
        onClick={async () => {
          if (!result || busy) return
          wait(true)
          try {
            if (await set(result)) reset()
          } finally {
            wait(false)
          }
        }}
      >
        写入选中内容
      </button>
      <button className="link" disabled={busy} onClick={reset}>
        丢弃口述草稿
      </button>
    </div>
  )
}
