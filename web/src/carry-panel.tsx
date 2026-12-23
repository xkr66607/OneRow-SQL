import { useEffect, useState, useRef } from 'react'
import { deviceCourses } from './storage.ts'
import { generationOf, inAccountSpace } from './local-space.ts'
import { liveLibrary } from './library-sync.ts'
import { infoOf } from './syllabus-index.ts'
import { useApp, Modal } from './ui.tsx'
import { carryChoices, carryCourse, pickCarry, occupied } from './carry.ts'
import type { Workbook } from './workbook.ts'

export function CarryPanel({ login }: { login: string }) {
  const { lib, save } = useApp()
  const [source, preview] = useState<Workbook>()
  const [course, pick] = useState('')
  const [busy, wait] = useState(false),
    [error, say] = useState(''),
    [ok, tell] = useState('')
  const sequence = useRef(0)
  function cancel() {
    sequence.current++
    preview(undefined)
    pick('')
    wait(false)
    say('')
  }
  useEffect(() => {
    const hide = () => {
      if (document.hidden) cancel()
    }
    document.addEventListener('visibilitychange', hide)
    return () => {
      sequence.current++
      document.removeEventListener('visibilitychange', hide)
    }
  }, [])
  if (!inAccountSpace()) return null
  const choices = source ? carryChoices(source) : []
  const already = source ? occupied(lib.workbook, source) : []
  const part = source && course && pickCarry(source, course)
  async function read() {
    const id = ++sequence.current
    wait(true)
    say('')
    tell('')
    try {
      const data = await deviceCourses()
      if (sequence.current === id) preview(data)
    } catch {
      if (sequence.current === id) say('暂时无法预览本机库，请稍后再试。')
    } finally {
      if (sequence.current === id) wait(false)
    }
  }
  async function copy() {
    if (busy || !part || already.includes(course)) return
    const id = ++sequence.current
    const stamp = generationOf()
    wait(true)
    say('')
    try {
      const latest = pickCarry(await deviceCourses(), course)
      if (sequence.current !== id) return
      if (JSON.stringify(latest) !== JSON.stringify(part))
        throw Error('本机进度已变动，请关闭后重新预览。')
      const saved = await save((d) => {
        if (
          id !== sequence.current ||
          stamp !== generationOf() ||
          !inAccountSpace() ||
          liveLibrary()
        )
          throw Error('学习库已切换或正在同步，请重新预览。')
        return { ...d, workbook: carryCourse(d.workbook, latest, course) }
      })
      if (sequence.current !== id) return
      if (!saved) throw Error('未能带入。请检查账号库或已有进度。')
      tell('已带入「' + (infoOf(course)?.title ?? course) + '」，本机原件保留。')
      cancel()
    } catch (e) {
      if (sequence.current === id) say((e as Error).message)
    } finally {
      if (sequence.current === id) wait(false)
    }
  }
  return (
    <>
      <button className="link" disabled={busy} onClick={() => void read()}>
        从本机带入一门课
      </button>
      {ok && <p role="status">{ok}</p>}
      {!source && error && <p role="alert">{error}</p>}
      {source && (
        <Modal title="预览本机课程" onClose={cancel}>
          <p>仅在本人设备操作。确认后复制到 {login} 的独立库。本机原件保留，已有进度不覆盖。</p>
          {choices.length ? (
            <label className="field">
              <span>选择本机课程</span>
              <select
                aria-label="选择本机课程"
                value={course}
                disabled={busy}
                onChange={(e) => pick(e.target.value)}
              >
                <option value="">请选择一门</option>
                {choices.map((c) => (
                  <option key={c} value={c}>
                    {infoOf(c)?.title ?? c}
                    {already.includes(c) ? ' · 账号库已有' : ''}
                  </option>
                ))}
              </select>
            </label>
          ) : (
            <p>本机还没有公共课学习记录。</p>
          )}
          {part && (
            <>
              <p>
                {part.visits.length} 次定位 · {part.notes.length} 条批注 · {part.drafts.length}{' '}
                份草稿 · {part.sheets.length} 份答卷
              </p>
              <small>
                随卷保留原答案、用过的帮助及自评。另有 {part.dates.length} 项复习安排、
                {part.issues.length}{' '}
                条纠错。不带班级通知、私人疑问、录音或保密资料。带入后会进入该账号的加密同步范围。
              </small>
              {part.drafts.some((d) =>
                lib.workbook.visits.some((v) => v.course === course && v.version === d.version && Math.max(v.at, v.alsoReadAt ?? 0) >= d.started),
              ) && <p>开卷后读过这门课。续答时只对同版同节的题目询问是否参考，不会把整卷记为求助。</p>}
              {!!part.notes.length && (
                <details>
                  <summary>复核本节批注</summary>
                  {part.notes.map((x) => (
                    <p key={x.id}>
                      {x.lesson}　{x.body}
                    </p>
                  ))}
                </details>
              )}
              {already.includes(course) ? (
                <p>账号库已有这门课的学习记录，未覆盖已有进度。</p>
              ) : (
                <button className="primary" disabled={busy} onClick={() => void copy()}>
                  确认复制到当前账号
                </button>
              )}
            </>
          )}
          {error && <p role="alert">{error}</p>}
          <button className="link" onClick={cancel}>
            取消带入
          </button>
        </Modal>
      )}
    </>
  )
}
