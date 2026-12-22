import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { Input, Modal, Banner, useApp, errorText, usePrevent } from './ui.tsx'
import { type Sheet, recognize } from './media.tsx'
import type { Entry, Rect } from './model.ts'
import { goTo, putVolume } from './edition.ts'
import { currentStatus, liveLibrary, subscribeSync } from './library-sync.ts'
import {
  addRelay,
  findRelayLines,
  joinRelayNotes,
  mayRevise,
  otherRelayNote,
  relayHitOpen,
  relayOpen,
  relayPage,
  reviewRelay,
  reviseRelay,
  type RelayForm,
  type RelayHit,
} from './paper-relay.ts'

function Selection({ sheet, rect }: { sheet: Sheet; rect: Rect }) {
  const ref = useRef<HTMLCanvasElement>(null)
  useEffect(() => {
    const target = ref.current
    if (!target) return
    const source = sheet.canvas
    const w = source.width * rect.w,
      h = source.height * rect.h
    target.width = Math.max(1, Math.round(w))
    target.height = Math.max(1, Math.round(h))
    target
      .getContext('2d')
      ?.drawImage(
        source,
        rect.x * source.width,
        rect.y * source.height,
        w,
        h,
        0,
        0,
        target.width,
        target.height,
      )
  }, [rect, sheet])
  return (
    <canvas
      ref={ref}
      aria-label="纸面选区预览"
      style={{ display: 'block', width: '100%', maxHeight: '23dvh', objectFit: 'contain' }}
    />
  )
}

export function CaptureRelay({
  sheet,
  rect,
  course,
  question,
}: {
  sheet: Sheet
  rect: Rect
  course: string
  question: string
}) {
  const [opened, show] = useState(false)
  return (
    <>
      <button className="outline" onClick={() => show(true)}>
        仅用圈内文字接力
      </button>
      {opened && (
        <RelayPreview
          sheet={sheet}
          rect={rect}
          course={course}
          question={question}
          close={() => show(false)}
        />
      )}
    </>
  )
}

function RelayPreview({
  sheet,
  rect,
  course,
  question,
  close,
}: {
  sheet: Sheet
  rect: Rect
  course: string
  question: string
  close: () => void
}) {
  const { save, go, notice, block } = useApp()
  const [subject, setSubject] = useState(course.slice(0, 36))
  const [ask, setAsk] = useState(question.length <= 160 ? question : '')
  const [text, write] = useState('')
  const [page, setPage] = useState(String(sheet.page))
  const [form, review] = useState<RelayForm>()
  const [consent, agree] = useState(false)
  const [processing, work] = useState('')
  const [message, say] = useState('')
  const saving = useRef(false)
  const live = useRef(true)
  useEffect(() => {
    live.current = true
    return () => {
      live.current = false
    }
  }, [])
  async function read() {
    work('正在识别圈内文字…')
    say('')
    try {
      const result = await recognize(sheet, rect, (m) => {
        if (live.current) work(m)
      })
      if (!live.current) return
      if (!result || result.length > 280) throw Error()
      write(result)
      say('这是识别草稿。请对照选区核对文字、数字和符号。')
    } catch {
      if (live.current) say('没有得到合适的短句，请手动誊写或重新圈选。')
    } finally {
      if (live.current) work('')
    }
  }
  async function submit() {
    if (!consent || !form || saving.current) return
    saving.current = true
    work('正在保存…')
    const at = location.hash
    let id = '',
      reused = false
    const ok = await save((d) => {
      if (!live.current || location.hash !== at) throw Error('已退出预览，本次不接力。')
      const result = addRelay(d, form)
      id = result.id
      reused = result.reused
      return result.lib
    })
    if (live.current && location.hash === at) {
      work('')
      if (ok) {
        block('')
        go('item/' + id)
        notice(
          reused
            ? '已打开原接力，没有新增记录。'
            : '已存为一条普通疑问。其他设备请在资料库搜索“纸面接力”。',
        )
      } else say('尚未新建。若同页已有这条问题，请先在原记录核对。')
    }
    saving.current = false
  }
  return (
    <Modal
      title={form ? '确认要接力的文字' : '从纸面接着学'}
      onClose={() => {
        if (!saving.current) close()
      }}
    >
      {!form ? (
        <>
          <Selection sheet={sheet} rect={rect} />
          <small>只誊写获准使用的一处文字。整页、其他输入及图片不会随接力保留。</small>
          <button className="link" disabled={!!processing || !!text} onClick={read}>
            试读圈内文字
          </button>
          <Input
            label="圈内原句"
            value={text}
            set={write}
            multi={2}
            max={280}
            placeholder="可自己誊写，保留公式和单位"
          />
          <Input label="纸面页码" value={page} set={setPage} max={5} />
          <Input label="接力课程" value={subject} set={setSubject} max={36} optional />
          <Input
            label="接力问题"
            value={ask}
            set={setAsk}
            max={160}
            multi={2}
            placeholder="到下一台设备后，想接着弄清什么？"
          />
          <button
            className="primary"
            disabled={!!processing || !text.trim() || !ask.trim()}
            onClick={() => {
              try {
                review(reviewRelay({ quote: text, question: ask, course: subject, page }))
                agree(false)
                say('')
              } catch (err) {
                say(errorText(err))
              }
            }}
          >
            预览接力范围
          </button>
        </>
      ) : (
        <>
          <strong>
            {form.course} · 纸面第 {form.page} 页
          </strong>
          <blockquote>{form.quote}</blockquote>
          <p>{form.question}</p>
          <p>
            保存为普通文字疑问。开启学习库同步后，同一账号已授权的设备都能接收。离线时先保存在本机。原图、文件名、音视频和其他输入不随此条保存。
          </p>
          <label className="toggle">
            <input type="checkbox" checked={consent} onChange={(x) => agree(x.target.checked)} />
            我核对过选区，有权把这些文字加入普通学习库
          </label>
          <button className="primary" disabled={!consent || !!processing} onClick={submit}>
            确认保存接力
          </button>
          <button
            className="link"
            disabled={!!processing}
            onClick={() => {
              review(undefined)
              agree(false)
              say('')
            }}
          >
            返回改字
          </button>
        </>
      )}
      {(processing || message) && <small role="status">{processing || message}</small>}
      <button className="link" disabled={saving.current} onClick={close}>
        取消接力
      </button>
    </Modal>
  )
}

function CompareRelay({
  entry: e,
  draft,
  write,
}: {
  entry: Entry
  draft: string
  write: (s: string) => void
}) {
  const state = useSyncExternalStore(subscribeSync, currentStatus)
  const conflict = state.clashes.find((c) => c.id === 'n/' + e.id)
  const other = conflict && otherRelayNote(e, conflict)
  if (!conflict) return null
  if (!other)
    return (
      <Banner tone="warn">这条记录有其他改动。请在学习库同步中核对版本，接力不会自动覆盖。</Banner>
    )
  const merged = joinRelayNotes(e.note, other)
  const combined = merged === e.note
  return (
    <div className="stack">
      <strong>另一台设备也写了笔记</strong>
      <blockquote>{other}</blockquote>
      {combined ? (
        <button
          className="outline"
          disabled={state.busy || draft !== e.note || state.phase !== 'ready'}
          onClick={() => {
            if (
              currentStatus().clashes.some(
                (x) => x.id === conflict.id && x.stamp === conflict.stamp,
              )
            )
              liveLibrary()?.resolve(conflict, 'here')
          }}
        >
          确认采用已合并的本机笔记
        </button>
      ) : merged.length <= 8000 ? (
        <>
          <small>不同的段落会加入下方草稿。请人工核对后保存，再确认采用合并版。</small>
          <button className="outline" disabled={draft !== e.note} onClick={() => write(merged)}>
            把两端不同段落放入草稿
          </button>
        </>
      ) : (
        <small>合并后超过 8000 字，请先自行精简。</small>
      )}
    </div>
  )
}

export function RelayDesk({
  entry: e,
  note,
  write,
  focus,
}: {
  entry: Entry
  note: string
  write: (s: string) => void
  focus: () => void
}) {
  const { lib, save, notice, go } = useApp()
  const [word, search] = useState(e.text)
  const [hits, set] = useState<RelayHit[]>()
  const [selected, choose] = useState<RelayHit>()
  const [quote, change] = useState(e.text)
  const [page, changePage] = useState(String(relayPage(e)))
  const [editing, show] = useState(false)
  const [busy, lock] = useState(false)
  const current = selected && relayHitOpen(lib, e, selected) ? selected : undefined
  const dirty = note !== e.note
  usePrevent(dirty ? '接力笔记尚未保存，确认离开？' : '')
  function look(byPage = false) {
    choose(undefined)
    set(findRelayLines(lib, e, word, byPage))
  }
  async function open(h: RelayHit) {
    if (dirty || busy || !relayHitOpen(lib, e, h)) return
    if (h.kind === 'public') {
      go('reader/' + h.id)
      return
    }
    const prev = location.hash
    lock(true)
    const ok = await save((d) => {
      if (!relayHitOpen(d, e, h)) throw Error('课件或权限已经变化，请重新查找。')
      const v = d.volumes.list.find((x) => x.id === h.id)!
      return { ...d, volumes: putVolume(d.volumes, goTo(v, { v: h.v, i: h.i })) }
    })
    if (ok && location.hash === prev) go('volume/' + h.id)
    lock(false)
  }
  async function revise() {
    lock(true)
    if (await save((d) => reviseRelay(d, e, quote, page))) {
      notice('已更新原句和页码，保留原来的笔记。')
      show(false)
    }
    lock(false)
  }
  const visible = (hits ?? []).filter((h) => relayHitOpen(lib, e, h))
  return (
    <div className="stack">
      <h3>{e.sourceName}</h3>
      <small>同一账号开启同步后，可在另一端搜“纸面接力”。在下方续写，记得保存。原图未带入。</small>
      <div className="row wrap">
        <button className="outline" disabled={busy} onClick={() => look()}>
          对照本机课件
        </button>
        {mayRevise(lib, e) && (
          <button
            className="link"
            disabled={busy || dirty}
            onClick={() => {
              change(e.text)
              changePage(String(relayPage(e)))
              show(true)
            }}
          >
            校对接力原句
          </button>
        )}
      </div>
      {editing && (
        <Modal title="校对接力原句" onClose={() => show(false)}>
          <Input label="修正圈内原句" value={quote} set={change} multi={3} max={280} />
          <Input label="修正纸面页码" value={page} set={changePage} max={5} />
          <small>更新这条普通资料的原句和页码，不新建疑问。已有笔记请另行检查。</small>
          <button className="primary" disabled={busy || !quote.trim()} onClick={revise}>
            保存原句校对
          </button>
        </Modal>
      )}
      {hits && (
        <>
          <Input
            label="课件定位词"
            value={word}
            set={(v) => {
              search(v)
              choose(undefined)
              set([])
            }}
            max={280}
          />
          <div className="row wrap">
            <button className="link" disabled={!word.trim()} onClick={() => look()}>
              按文字查找
            </button>
            <button className="link" onClick={() => look(true)}>
              按纸面页码查找
            </button>
          </div>
          <small>
            只查本机已允许使用的教材和内置讲义。跳过锁定资料和未交卷章节。候选不是自动认定的出处。
          </small>
          {!visible.length && <p>暂无可用对应，请缩短关键词或核对纸面页码。</p>}
          {visible.map((h) => (
            <button
              className="outline"
              key={h.kind + h.id + '/' + h.v + '/' + h.i}
              style={{
                display: 'block',
                whiteSpace: 'normal',
                textAlign: 'left',
                overflowWrap: 'anywhere',
              }}
              aria-pressed={h === current}
              onClick={() => choose(h)}
            >
              {h.title} · {h.location}
            </button>
          ))}
          {current && (
            <>
              <strong>请对照两处文字</strong>
              <p>纸面 · {e.text}</p>
              <blockquote>{current.excerpt}</blockquote>
              <small>只把这句定位写到笔记草稿，课件正文不会随之复制。</small>
              <p>{current.stamp}</p>
              <div className="row wrap">
                <button className="outline" disabled={busy || dirty} onClick={() => open(current)}>
                  {current.kind === 'volume' ? '打开课件原页' : '打开讲义原章'}
                </button>
                <button
                  className="primary"
                  disabled={joinRelayNotes(note, current.stamp).length > 8000}
                  onClick={() => {
                    write(joinRelayNotes(note, current.stamp))
                    focus()
                  }}
                >
                  核对后加入笔记草稿
                </button>
              </div>
              {dirty && <small>先保存笔记，再打开原页。</small>}
            </>
          )}
        </>
      )}
      <CompareRelay entry={e} draft={note} write={write} />
    </div>
  )
}
export function useRelayNote(e: Entry, note: string, write: (s: string) => void) {
  const [base, remember] = useState(e.note)
  const enabled = relayOpen(e)
  useEffect(() => {
    if (enabled && e.note !== base && (note === base || note === e.note)) {
      remember(e.note)
      write(e.note)
    }
  }, [base, e.note, enabled, note, write])
  const conflict = enabled && base !== e.note && note !== base && note !== e.note
  const merged = conflict ? joinRelayNotes(note, e.note) : note
  return {
    conflict,
    control:
      conflict && relayOpen(e) ? (
        <div>
          <strong>编辑期间有新版，先核对这段文字</strong>
          <blockquote>{e.note}</blockquote>
          <button
            className="link"
            disabled={merged.length > 8000}
            onClick={() => {
              remember(e.note)
              write(merged)
            }}
          >
            保留两边的文字
          </button>
          <button
            className="link"
            onClick={() => {
              remember(e.note)
              write(e.note)
            }}
          >
            放弃草稿并采用新版
          </button>
        </div>
      ) : null,
  }
}
