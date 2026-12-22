import { useState } from 'react'
import { Input, Modal, useApp } from './ui.tsx'
import { proposals, baseDate, conflicts, putTask, validDay, type Todo } from './term.ts'
import type { ClassVideo, VideoPoint } from './class-video-core.ts'

export function ClassReminder({
  video,
  point,
  disabled,
}: {
  video: ClassVideo
  point: VideoPoint
  disabled: boolean
}) {
  const { lib, save, go, notice } = useApp()
  const [show, open] = useState(false)
  const ref = 'mark-' + point.id
  const prior = lib.term.tasks.find((t) =>
    t.basis.some((b) => b.from === ref && b.version === 'class-video-v1'),
  )
  const [name, title] = useState('完成课堂作业')
  const [date, day] = useState(''),
    [time, clock] = useState('')
  const [pending, wait] = useState(false)
  const [detected, hint] = useState(false)
  function prepare() {
    if (prior) {
      go('agenda/' + prior.id)
      return
    }
    // Resolve "tomorrow" against the class, never the day the student reopens it.
    let rows: ReturnType<typeof proposals> = []
    try {
      rows = proposals(point.note, baseDate(video.created))
    } catch {
      rows = []
    }
    const unique = rows.length === 1 && rows[0].date ? rows[0] : undefined
    day(unique?.date ?? '')
    clock(unique?.time ?? '')
    hint(Boolean(unique))
    open(true)
  }
  const valid = !!name.trim() && validDay(date) && (!time || /^([01]\d|2[0-3]):[0-5]\d$/.test(time))
  async function add() {
    if (!valid || pending) return
    wait(true)
    const at = Date.now()
    const todo: Todo = {
      id: crypto.randomUUID(),
      title: name.trim(),
      course: '课堂作业',
      kind: '交付',
      date,
      time,
      alert: true,
      closed: false,
      updated: at,
      quiet: 0,
      done: 0,
      minutes: 30,
      place: '',
      person: '',
      parts: [],
      prereq: '',
      series: '',
      history: [],
      basis: [{ type: '课程', from: ref, version: 'class-video-v1', at, body: '' }],
    }
    try {
      if (
        await save((old) => {
          if (old.term.tasks.some((t) => t.basis.some((b) => b.from === ref)))
            throw Error('这项作业已有日程，请重新打开。')
          return { ...old, term: putTask(old.term, todo) }
        })
      ) {
        open(false)
        notice('已加入日程。回看录像可从日程依据进入。')
      }
    } finally {
      wait(false)
    }
  }
  const overlap = valid && conflicts(lib.term.tasks, { date, time, id: '', minutes: 30 }).length > 0
  return (
    <>
      <button className="outline" disabled={disabled || pending} onClick={prepare}>
        {prior ? '查看作业日程' : '把作业加入日程'}
      </button>
      {show && (
        <Modal
          title="确认课堂作业"
          onClose={() => {
            if (!pending) open(false)
          }}
        >
          {point.note && <p className="prose">{point.note}</p>}
          <small>{detected ? '按录课当天推测日期，请核对。' : '未找到唯一日期，请选择。'}</small>
          <Input label="日程标题" value={name} set={title} max={140} />
          <Input label="截止日期" type="date" value={date} set={day} />
          <Input label="截止时刻" type="time" optional value={time} set={clock} />
          {overlap && <small>与已有安排重叠，请核对时刻。</small>}
          <small>
            只保存标题、时间和随机定位码。开启同步后，日程可跨设备，原话、视频和标记仍留本机。删除录像不会删除日程。
          </small>
          <button className="primary" disabled={!valid || pending} onClick={add}>
            确认加入日程
          </button>
        </Modal>
      )}
    </>
  )
}
