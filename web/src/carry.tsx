import { useState } from 'react'
import { ArrowLeftRight, Download } from 'lucide-react'
import { Banner, download, Modal } from './ui.tsx'
import { useStudy } from './campus.tsx'
import {
  mergeCourse,
  readCourse,
  sealCourse,
  selectCourse,
  type CourseFile,
} from './course-file.ts'
import { type Course } from './catalog.ts'

export function Carry({ c }: { c: Course }) {
  const [open, show] = useState(false)
  return (
    <>
      <button className="queueitem sheet" onClick={() => show(true)}>
        <ArrowLeftRight />
        <span>
          <b>换设备接着学</b>
          <small>用加密文件在安卓和网页之间带走这一门课</small>
        </span>
      </button>
      {open && <Exchange c={c} close={() => show(false)} />}
    </>
  )
}
function Exchange({ c, close }: { c: Course; close: () => void }) {
  const { s, change, notice } = useStudy()
  const [taking, setTaking] = useState(true)
  const [busy, wait] = useState(false)
  const [error, fail] = useState('')
  const [file, choose] = useState<File>()
  const [key, write] = useState('')
  const [again, repeat] = useState('')
  const [notes, include] = useState(false)
  const [append, setAppend] = useState(false)
  const [preview, review] = useState<CourseFile>()
  const topics = new Set(c.lessons.map((t) => t.id))
  const count = s.records.filter((r) => topics.has(r.topic)).length
  const units = s.journals.filter((j) => topics.has(j.topic)).length
  const unfinished =
    s.session &&
    !s.session.until &&
    ['practice', 'recall'].includes(s.session.mode) &&
    topics.has(s.session.ids[0].split('-')[0])
  const ok =
    key.length >= 8 && (taking ? key === again && !!(units || count || unfinished) : !!file)
  const merged = preview && mergeCourse(s, c, preview, append)
  function reset(mode: boolean) {
    setTaking(mode)
    fail('')
    review(undefined)
    choose(undefined)
    write('')
    repeat('')
    include(false)
    setAppend(false)
  }
  async function handle() {
    if (busy) return
    wait(true)
    fail('')
    try {
      if (preview && merged) {
        if (
          await change((old) => {
            if (JSON.stringify(old) !== JSON.stringify(s))
              throw Error('本机进度有变化，请重新预览。')
            return merged.next
          })
        ) {
          notice(
            '已合并 · 新增 ' +
              merged.attempts +
              ' 条作答' +
              (merged.resume ? '，可继续未交练习' : ''),
          )
          close()
        } else fail('未完成合并。请核对本机进度和存储空间。')
      } else if (taking) {
        const box = await sealCourse(selectCourse(s, c, notes), key)
        download(box, 'Shiwen-Course-' + Date.now() + '.swc')
        notice('已请求下载。换设备前请检查文件是否保存成功。')
        close()
      } else if (file) {
        const doc = await readCourse(c, file, key)
        mergeCourse(s, c, doc, false)
        review(doc)
        write('')
      }
    } catch (e) {
      fail(
        e instanceof Error && e.message.length < 90 && /[\u4e00-\u9fff]/.test(e.message)
          ? e.message
          : '文件结构、课程版本或存储容量不符合要求。没有写入。',
      )
    } finally {
      wait(false)
    }
  }
  return (
    <Modal title="换设备接着学" onClose={busy ? () => {} : close}>
      <p>
        {c.name} · {c.edition}
      </p>
      <div className="seg">
        {['带走本课', '从文件接续'].map((label, i) => (
          <button
            key={label}
            disabled={busy}
            aria-pressed={taking === (i === 0)}
            onClick={() => reset(i === 0)}
          >
            {label}
          </button>
        ))}
      </div>
      {taking ? (
        <>
          <p>
            将带走 {units} 节进度、{count} 条作答{unfinished ? '和未交的单题练习' : ''}
            。含提示使用与待核实标记。
          </p>
          <label className="toggle">
            <input
              type="checkbox"
              disabled={busy}
              checked={notes}
              onChange={(e) => include(e.target.checked)}
            />
            附上笔记、自写理由和异议说明
          </label>
          <small>默认不带自写文字。个人资料、组卷中的草稿、项目、模型口令和问答都留在此处。</small>
          {!(units || count || unfinished) && <Banner>先打开一节短课或完成一次练习。</Banner>}
        </>
      ) : preview && merged ? (
        <>
          <p>
            文件含 {preview.journals.length} 节进度与 {preview.records.length} 条作答，
            {preview.withNotes ? '包含自写文字' : '未附自写文字'}。
          </p>
          <Banner>
            将新增 {merged.added} 节、{merged.attempts} 条作答，跳过 {merged.skipped}{' '}
            条重复、已删除或与本机草稿冲突的记录。
            {preview.session &&
              (merged.resume ? '将接续未交单题。' : '已保留本机状态，不导入文件中的草稿。')}
          </Banner>
          {merged.ignoredNotes > 0 && (
            <small>{merged.ignoredNotes} 节进度早于本机清除时间，已跳过。</small>
          )}
          {!!(merged.joined + merged.conflicts) && (
            <label className="toggle">
              <input
                type="checkbox"
                disabled={busy}
                checked={append}
                onChange={(e) => setAppend(e.target.checked)}
              />
              把不同的笔记追加在本机笔记后
            </label>
          )}
          {merged.conflicts > 0 && (
            <small>
              {merged.conflicts} 节笔记内容不同或合并会超过 1800 字，仅保留本机笔记。请留好原文件。
            </small>
          )}
          <small>阅读位置按较新的记录接续，已有笔记不会被覆盖。练习时间依赖设备时钟。</small>
        </>
      ) : (
        <label className="labtext">
          选择课程接续文件
          <input
            type="file"
            disabled={busy}
            accept=".swc,application/octet-stream"
            onChange={(e) => choose(e.target.files?.[0])}
          />
        </label>
      )}
      {!preview && (
        <>
          <label className="labtext">
            文件口令
            <input
              type="password"
              autoComplete="new-password"
              maxLength={128}
              disabled={busy}
              placeholder="8 至 128 个字符"
              value={key}
              onChange={(e) => write(e.target.value)}
            />
          </label>
          {taking && (
            <>
              <label className="labtext">
                再输一次口令
                <input
                  type="password"
                  autoComplete="new-password"
                  disabled={busy}
                  maxLength={128}
                  value={again}
                  onChange={(e) => repeat(e.target.value)}
                />
              </label>
              {again && again !== key && <small>两次口令不一致</small>}
            </>
          )}
        </>
      )}
      <small>
        只打开自己生成的文件。在另一台设备进入同一课程，选择「从文件接续」。文件由你保管，忘记口令无法找回。删除应用记录不会撤回已导出的文件。
      </small>
      {error && <Banner tone="warn">{error}</Banner>}
      <div className="row wrap">
        <button className="outline" disabled={busy} onClick={close}>
          取消
        </button>
        <button className="primary" disabled={busy || (!preview && !ok)} onClick={handle}>
          {busy ? (
            '正在处理…'
          ) : taking ? (
            <>
              <Download />
              下载加密文件
            </>
          ) : preview ? (
            '确认合并'
          ) : (
            '解密并预览'
          )}
        </button>
      </div>
    </Modal>
  )
}
