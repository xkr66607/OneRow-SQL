import { useState } from 'react'
import { useApp, Input } from './ui.tsx'
import { classNameOf } from './class-outline.ts'
import { infoOf } from './syllabus-index.ts'
import { joined, shelfPath } from './syllabus-search.ts'
import { examNotice } from './exam-evidence.ts'
import type { Selection } from './workbook.ts'

export function ExamNotice({ row, close }: { row: Selection; close?: () => void }) {
  const { go, today } = useApp()
  const [note, type] = useState('')
  const info = infoOf(row.course)
  if (!info) return null
  const answer = examNotice(info, row, today, note)
  return (
    <div className="stack sw-notice">
      <b>{answer.headline}</b>
      <small>下周 {answer.window}　仅核对你保存的通知，未连接学校。</small>
      <strong>
        {info.title} · {classNameOf(row)}
      </strong>
      {row.source && <small>出处　{row.source}</small>}
      {answer.date && <p>原文日期　{answer.date}</p>}
      {answer.reasons.map((s) => (
        <p key={s}>{s}</p>
      ))}
      {answer.evidence.length > 0 ? (
        <details open>
          <summary>查看相关原句 · {answer.evidence.length} 行</summary>
          {answer.evidence.map((x) => (
            <p key={x.line}>
              第 {x.line} 行　{x.raw}
            </p>
          ))}
        </details>
      ) : (
        <p>没有可引用的考试通知。</p>
      )}
      {!!answer.sections.length && (
        <>
          <small>通知可对应 {answer.sections.length} 节。可回原讲义核对，未改动组卷或日程。</small>
          <div className="row wrap">
            {answer.sections.map((id) => (
              <button
                key={id}
                className="link"
                onClick={() => {
                  close?.()
                  go(shelfPath(row.course, id))
                }}
              >
                {id}
              </button>
            ))}
          </div>
          {answer.missing.length ? (
            <p>待核对　{answer.missing.join('、')}</p>
          ) : (
            <>
              <Input
                label="对照我的复习笔记（选填节号）"
                max={400}
                value={note}
                set={type}
                placeholder="例如 1.8、5.2、12.3"
              />
              {!!answer.extra.length && <b>仅笔记多列，通知未列　{answer.extra.join('、')}</b>}
              {!!answer.unmatched.length && <p>笔记暂未匹配　{answer.unmatched.join('、')}</p>}
              {note.trim() && !answer.extra.length && !answer.unmatched.length && (
                <small>输入的节次都在上述范围内。</small>
              )}
            </>
          )}
        </>
      )}
    </div>
  )
}

export function ClassEvidence({ row }: { row: Selection }) {
  const [open, expand] = useState(false)
  return (
    <div className="sw-more">
      <button className="link" aria-expanded={open} onClick={() => expand(!open)}>
        {open ? '收起考试通知' : '下周考什么？核对本班通知'}
      </button>
      {open && <ExamNotice row={row} />}
    </div>
  )
}
export function NoticeLookup({ close }: { close?: () => void }) {
  const { lib } = useApp()
  const w = lib.workbook
  const [selected, allow] = useState('')
  const rows = w.joins.filter(
    (r) => r.active && joined(w, r.course)?.id === r.id && r.notice.trim() && infoOf(r.course),
  )
  const result = rows.find((x) => x.id + '@' + x.at === selected)
  if (!rows.length)
    return <small>没有已保存的本班通知。可以在对应课程的「我的班级范围」补充通知与出处。</small>
  return (
    <div className="sheet stack">
      <b>只查一份本班通知</b>
      <small>选择当前教学班，限本次在本机核对。不会发送给模型。</small>
      {rows.map((r) => (
        <button
          key={r.id}
          className="outline"
          onClick={() => allow(r === result ? '' : r.id + '@' + r.at)}
        >
          {r === result ? '收起' : '查阅'} · {infoOf(r.course)?.title} · {classNameOf(r)}
        </button>
      ))}
      {result && <ExamNotice key={selected} row={result} close={close} />}
    </div>
  )
}
