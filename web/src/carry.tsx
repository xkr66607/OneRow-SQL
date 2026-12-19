import { useEffect, useRef, useState } from 'react'
import { ArrowLeftRight, ChevronDown, Download } from 'lucide-react'
import { Banner, download, Modal } from './ui.tsx'
import { useStudy } from './campus.tsx'
import {
  mergeCourse,
  readCourse,
  sealCourse,
  selectCourse,
  type CourseFile,
  type NoteDifference,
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
function CompareNote({
  title,
  row,
  first,
  busy,
  choose,
}: {
  title: string
  row: NoteDifference
  first: boolean
  busy: boolean
  choose: (pick: boolean) => void
}) {
  const [expanded, expand] = useState(first)
  return (
    <section className="carry-note">
      <button
        type="button"
        aria-expanded={expanded}
        className="carry-heading"
        onClick={() => expand(!expanded)}
      >
        <span>
          {title}
          <small>
            {!row.addition
              ? '段落都在本机'
              : !row.fits
                ? '超出长度，保留本机'
                : row.selected
                  ? '将追加新段落'
                  : '保留本机'}
          </small>
        </span>
        <ChevronDown size={18} aria-hidden />
      </button>
      {expanded && (
        <div className="carry-content">
          <div className="carry-columns">
            <div>
              <small>本机笔记</small>
              <p dir="auto">{row.local}</p>
            </div>
            <div>
              <small>文件笔记</small>
              <p dir="auto">{row.incoming}</p>
            </div>
          </div>
          {row.addition && row.addition !== row.incoming && (
            <div className="carry-extra">
              <small>本机缺少的段落</small>
              <p dir="auto">{row.addition}</p>
            </div>
          )}
          {!row.addition ? (
            <small>整段内容都已存在，不改变本机顺序。</small>
          ) : row.fits ? (
            <label className="carry-choice">
              <input
                type="checkbox"
                disabled={busy}
                checked={row.selected}
                aria-label={'追加新段落 · ' + title}
                onChange={(e) => choose(e.target.checked)}
              />
              <span>
                追加到这节笔记末尾
                <small>合并后 {row.local.length + row.addition.length + 2} / 1800 字符</small>
              </span>
            </label>
          ) : (
            <small>
              合并需要 {row.local.length + row.addition.length + 2} 字符，超过
              1800。请保留原文件，整理本机笔记后再导入。
            </small>
          )}
        </div>
      )}
    </section>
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
  const [append, setAppend] = useState<ReadonlySet<string>>(new Set())
  const [original, remember] = useState<typeof s>()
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
  const stale =
    !!preview && !!original && original !== s && JSON.stringify(original) !== JSON.stringify(s)
  const merged = preview && !stale && mergeCourse(s, c, preview, append)
  const reading = useRef<HTMLParagraphElement>(null)
  useEffect(() => {
    if (!preview) return
    const el = reading.current
    el?.closest('dialog')?.scrollTo(0, 0)
    el?.focus({ preventScroll: true })
  }, [preview])
  function reset(mode: boolean) {
    setTaking(mode)
    fail('')
    review(undefined)
    choose(undefined)
    write('')
    repeat('')
    include(false)
    setAppend(new Set())
    remember(undefined)
  }
  async function handle() {
    if (busy || stale) return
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
        remember(s)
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
    <Modal
      wide={!!merged && merged.differences.length > 0}
      title="换设备接着学"
      onClose={busy ? () => {} : close}
    >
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
      ) : stale ? (
        <Banner tone="warn">本机记录已变更，请重新选择「从文件接续」并核对。</Banner>
      ) : preview && merged ? (
        <>
          <p ref={reading} tabIndex={-1}>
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
          {merged.differences.length > 0 && (
            <section className="carry-notes" aria-label="对照两端笔记">
              <b>对照两端笔记</b>
              <small>先保留本机内容。用空行分段，整段相同时只留本机原文。按节勾选后再确认。</small>
              {merged.differences.map((d, i) => (
                <CompareNote
                  key={d.topic}
                  row={d}
                  title={c.lessons.find((t) => t.id === d.topic)!.title}
                  first={i === 0}
                  busy={busy}
                  choose={(pick) => {
                    const next = new Set(append)
                    if (pick) next.add(d.topic)
                    else next.delete(d.topic)
                    setAppend(next)
                  }}
                />
              ))}
            </section>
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
      <div className={merged && merged.differences.length > 0 ? 'carry-actions' : 'row wrap'}>
        {merged && merged.differences.length > 0 && (
          <small role="status">
            准备追加 {merged.joined} 节<br />
            其余 {merged.differences.length - merged.joined} 节保留本机
          </small>
        )}
        <button className="outline" disabled={busy} onClick={close}>
          取消
        </button>
        <button className="primary" disabled={busy || stale || (!preview && !ok)} onClick={handle}>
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
