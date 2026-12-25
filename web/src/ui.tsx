import { createContext, useContext, useEffect, useLayoutEffect, useRef, useState, type ReactNode } from 'react'
import {
  ArrowLeft,
  X,
  LoaderCircle,
  Check,
  NotebookPen,
  LockKeyhole,
  FileText,
  Image as ImageIcon,
  Mic,
  BookOpen,
  Star,
  type LucideIcon,
} from 'lucide-react'
import {
  allCourses,
  day,
  due,
  kinds,
  location,
  nice,
  safeTitle,
  stamp,
  type Entry,
  type Library,
} from './model.ts'
import type { Uploads } from './storage.ts'
import type { Server } from './service.ts'
export type Nav = (route: string) => void
export type Change = (fn: (old: Library) => Library, files?: Uploads) => Promise<boolean>
export type Ctx = {
  lib: Library
  route: string
  id: string
  go: Nav
  notice: (s: string) => void
  save: Change
  edit: (e: Entry, fn: (x: Entry) => Entry) => Promise<boolean>
  add: (items: Entry[], files?: Uploads) => Promise<boolean>
  server: Server | null
  connect: (s: Server | null) => void
  today: string
  creating: File | null
  openFile: (f?: File) => void
  block: (s: string) => void
  activeCourse: string
  library: (s?: string) => void
  find: () => void
}
export const Context = createContext<Ctx>(null!)
export const useApp = () => useContext(Context)
export function usePrevent(message: string) {
  const { block } = useApp()
  useEffect(() => {
    block(message)
    return () => block('')
  }, [message, block])
}
export function errorText(err: unknown) {
  if (err instanceof DOMException && err.name === 'QuotaExceededError')
    return '浏览器空间不足，未保存。请先备份并整理资料。'
  if (err instanceof Error && err.message.length <= 120 && /[\u4e00-\u9fa5]/.test(err.message))
    return err.message
  return '操作未完成，请检查内容或可用空间后重试。'
}
export function download(blob: Blob, name: string) {
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  window.setTimeout(() => URL.revokeObjectURL(a.href), 5000)
}
export function Modal({
  title,
  onClose,
  children,
  wide = false,
}: {
  title: string
  onClose: () => void
  children: ReactNode
  wide?: boolean
}) {
  const ref = useRef<HTMLDialogElement>(null)
  useLayoutEffect(() => {
    const el = ref.current!
    // Close before React detaches the dialog so the browser can refocus its opener.
    el.showModal()
    return () => el.close()
  }, [])
  return (
    <dialog
      className={wide ? 'wide' : ''}
      aria-label={title}
      ref={ref}
      onCancel={(e) => {
        e.preventDefault()
        onClose()
      }}
      onClick={(e) => {
        if (e.target === ref.current) {
          const b = e.currentTarget.getBoundingClientRect()
          if (
            e.clientX < b.left ||
            e.clientX > b.right ||
            e.clientY < b.top ||
            e.clientY > b.bottom
          )
            onClose()
        }
      }}
    >
      <header className="modalhead">
        <h2>{title}</h2>
        <button className="icon" aria-label="关闭" onClick={onClose}>
          <X />
        </button>
      </header>
      <div className="modalbody stack">{children}</div>
    </dialog>
  )
}
export function Banner({
  children,
  tone = 'info',
}: {
  children: ReactNode
  tone?: 'info' | 'warn' | 'bad'
}) {
  return (
    <div role={tone === 'bad' ? 'alert' : 'status'} className={'banner ' + tone}>
      {children}
    </div>
  )
}
export function Spinner() {
  return <LoaderCircle aria-hidden="true" className="spin" />
}
export function Title({
  title,
  subtitle,
  back,
  children,
}: {
  title: string
  subtitle?: string
  back?: string
  children?: ReactNode
}) {
  const { go } = useApp()
  return (
    <header className="heading">
      <div className="row titleline">
        {back && (
          <button className="icon circle" aria-label="返回" onClick={() => go(back)}>
            <ArrowLeft />
          </button>
        )}
        <div>
          <h1>{title}</h1>
          {subtitle && <p>{subtitle}</p>}
        </div>
      </div>
      <div className="row headtools">{children}</div>
    </header>
  )
}
export function Input({
  value,
  set,
  label,
  help = '',
  placeholder = '',
  multi = 0,
  max = 1600,
  optional = false,
  type = 'text',
  autoFocus = false,
}: {
  value: string
  set: (s: string) => void
  label: string
  help?: string
  placeholder?: string
  multi?: number
  max?: number
  optional?: boolean
  type?: string
  autoFocus?: boolean
}) {
  const props = { value, placeholder, maxLength: max, autoFocus, 'aria-label': label }
  return (
    <label className="field">
      <span>
        {label}
        {optional && <small>选填</small>}
      </span>
      {multi ? (
        <textarea {...props} rows={multi} onChange={(e) => set(e.target.value)} />
      ) : (
        <input {...props} type={type} autoComplete="off" onChange={(e) => set(e.target.value)} />
      )}
      {help && <small>{help}</small>}
    </label>
  )
}
export function Courses({ course, set }: { course: string; set: (s: string) => void }) {
  const { lib } = useApp()
  return (
    <label className="field">
      <span>
        课程或主题 <small>选填</small>
      </span>
      <input
        aria-label="课程或主题"
        value={course}
        placeholder="我的学习"
        list="courses"
        onChange={(event) => set(event.target.value)}
        maxLength={48}
      />
      <datalist id="courses">
        {allCourses(lib).map((c) => (
          <option value={c} key={c} />
        ))}
      </datalist>
    </label>
  )
}
export function Tile({ icon: Icon, tone = 'green' }: { icon: LucideIcon; tone?: string }) {
  return (
    <span className={'tile ' + tone}>
      <Icon />
    </span>
  )
}
export function Row({
  entry: e,
  onClick,
  compact = false,
  showPrivate = false,
  detail,
}: {
  entry: Entry
  onClick?: () => void
  compact?: boolean
  showPrivate?: boolean
  detail?: string
}) {
  const { go } = useApp()
  const info =
    e.local && !showPrivate
      ? e.phone
        ? '安卓文字 · 仅本机'
        : '仅本机'
      : e.course + ' · ' + location(e)
  const icon = e.local
    ? LockKeyhole
    : e.media?.kind === 'image'
      ? ImageIcon
      : e.media?.kind === 'audio'
        ? Mic
        : e.media?.kind === 'pdf'
          ? FileText
          : e.kind === 'cloze'
            ? BookOpen
            : NotebookPen
  return (
    <button
      className={'itemrow' + (compact ? ' compact' : '')}
      onClick={onClick ?? (() => go('item/' + e.id))}
    >
      <Tile
        icon={icon}
        tone={e.media?.kind === 'pdf' ? 'gold' : e.kind === 'audio' ? 'lilac' : 'green'}
      />
      <span className="labelpack">
        <strong>
          {e.restoredFrom ? '〔恢复副本〕' : ''}
          {showPrivate ? e.prompt : safeTitle(e)}
        </strong>
        <small>{detail ?? info + ' · ' + stamp(e.updated)}</small>
      </span>
      {e.favorite && <Star className="star" size={16} aria-label="已收藏" />}
      {!compact && (
        <span className="rowstatus">
          {e.archived
            ? '已存档'
            : e.verify || e.attempts.at(-1)?.dispute
              ? '待核实'
              : e.draft
                ? '有草稿'
                : due(e)
                  ? nice(due(e)) + '复习'
                  : kinds[e.kind]}
        </span>
      )}
    </button>
  )
}
export function Plan({ entry: e, close }: { entry: Entry; close: () => void }) {
  const { edit, notice, today } = useApp()
  const [date, set] = useState(e.due.manual || day(new Date().setDate(new Date().getDate() + 1)))
  const [star, setStar] = useState(false),
    [shift, setShift] = useState(false)
  const [busy, setBusy] = useState(false)
  async function apply(op: 'set' | 'stop' | 'clear') {
    setBusy(true)
    const ok = await edit(e, (x) => ({
      ...x,
      wrongFor: op === 'stop' ? undefined : x.wrongFor,
      favorite: op === 'set' && star ? true : x.favorite,
      due:
        op === 'stop'
          ? { manual: '', star: '', aid: '', wrong: '', practice: '' }
          : op === 'clear'
            ? { ...x.due, manual: '' }
            : shift
              ? {
                  ...x.due,
                  ...Object.fromEntries(
                    Object.entries(x.due)
                      .filter(([, d]) => d)
                      .map(([k]) => [k, date]),
                  ),
                }
              : { ...x.due, [star ? 'star' : 'manual']: date },
    }))
    setBusy(false)
    if (ok) {
      close()
      notice(
        op === 'set'
          ? '已安排在' + nice(date) + '，可在「复习」查看'
          : op === 'stop'
            ? '已停止当前提醒，收藏和作答不变'
            : '已撤销手动日期，其他原因保留',
      )
    }
  }
  return (
    <Modal title="安排复习" onClose={close}>
      <p>{safeTitle(e)}</p>
      <label className="field">
        <span>复习日期</span>
        <input
          type="date"
          aria-label="复习日期"
          value={date}
          min={today}
          onChange={(x) => set(x.target.value)}
        />
      </label>
      <label className="toggle">
        <input
          type="checkbox"
          checked={star}
          onChange={(x) => {
            setStar(x.target.checked)
            setShift(false)
          }}
        />
        作为收藏复习，保留原手动日期
      </label>
      {Object.values(e.due).some(Boolean) && (
        <label className="toggle">
          <input
            type="checkbox"
            checked={shift}
            onChange={(x) => {
              setShift(x.target.checked)
              setStar(false)
            }}
          />
          把这道题所有未完成的提醒一起改期
        </label>
      )}
      <small>同一项有多种原因时，复习页只显示一条，按最早的日期安排。</small>
      <div className="row wrap">
        <button
          className="primary"
          disabled={busy || !date || date < today || e.archived}
          onClick={() => apply('set')}
        >
          <Check />
          确认日期
        </button>
        {e.due.manual && (
          <button className="textbutton" onClick={() => apply('clear')}>
            撤销手动日期
          </button>
        )}
        {Object.values(e.due).some(Boolean) && (
          <button className="textbutton danger" onClick={() => apply('stop')}>
            停止全部提醒
          </button>
        )}
      </div>
    </Modal>
  )
}
