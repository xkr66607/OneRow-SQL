import { useEffect, useState, useRef } from 'react'
import {
  Camera,
  FileUp,
  PenLine,
  RotateCw,
  ScanText,
  Trash2,
  Undo2,
  Check,
  ChevronLeft,
  ChevronRight,
  ClipboardPaste,
  FileText,
  Mic,
} from 'lucide-react'
import { Banner, Courses, Input, Modal, Spinner, Tile, Title, useApp, usePrevent } from './ui.tsx'
import { FineRegion } from './fine-region.tsx'
import { NewInk } from './ink-page.tsx'
import { asBlob, useSheet, Surface, recognize } from './media.tsx'
import {
  blank,
  initial,
  newId,
  clearPlans,
  tomorrow,
  type Attachment,
  type Kind,
  type Rect,
} from './model.ts'
import { accepts } from './home.tsx'
import { CaptureRelay } from './paper-relay-view.tsx'
export function Drawing({ done, close }: { done: (blob: Blob) => void; close: () => void }) {
  const c = useRef<HTMLCanvasElement>(null),
    finger = useRef<number | null>(null)
  const [has, drew] = useState(false)
  function reset() {
    const ctx = c.current!.getContext('2d')!
    ctx.fillStyle = '#fff'
    ctx.fillRect(0, 0, 1280, 840)
    ctx.lineWidth = 4
    ctx.strokeStyle = '#18372f'
    ctx.lineCap = 'round'
    ctx.lineJoin = 'round'
    drew(false)
  }
  useEffect(reset, [])
  return (
    <Modal title="手写一页" onClose={close} wide>
      <canvas
        width="1280"
        height="840"
        className="writing"
        ref={c}
        onPointerDown={(e) => {
          if (!e.isPrimary) return
          finger.current = e.pointerId
          e.currentTarget.setPointerCapture(e.pointerId)
          const r = e.currentTarget.getBoundingClientRect(),
            ctx = c.current!.getContext('2d')!
          ctx.beginPath()
          ctx.moveTo(((e.clientX - r.x) * 1280) / r.width, ((e.clientY - r.y) * 840) / r.height)
        }}
        onPointerMove={(e) => {
          if (e.pointerId !== finger.current) return
          const r = e.currentTarget.getBoundingClientRect(),
            ctx = c.current!.getContext('2d')!
          ctx.lineTo(((e.clientX - r.x) * 1280) / r.width, ((e.clientY - r.y) * 840) / r.height)
          ctx.stroke()
          drew(true)
        }}
        onPointerUp={() => {
          finger.current = null
        }}
        onPointerCancel={() => {
          finger.current = null
        }}
      />
      <div className="sectionhead">
        <button className="outline" onClick={reset}>
          清空画布
        </button>
        <button
          className="primary"
          disabled={!has}
          onClick={async () => done(await asBlob(c.current!))}
        >
          用这页
        </button>
      </div>
    </Modal>
  )
}
export default function Capture() {
  const { lib, go, block, save, notice, id, today, creating, activeCourse } = useApp()
  const dateParam = /^\d{4}-\d{2}-\d{2}$/.test(id) && id >= today ? id : ''
  const [source, setSource] = useState<File | null>(null),
    [name, setName] = useState('')
  const [page, setPage] = useState(1),
    [angle, turn] = useState(0),
    [rects, box] = useState<Rect[]>([])
  const [browsing, browse] = useState(false)
  const [kind, choose] = useState<Kind>('note')
  const [prompt, question] = useState(creating ? lib.quick : ''),
    [course, subject] = useState(activeCourse || (creating ? lib.quickCourse : ''))
  const [text, write] = useState(''),
    [answer, key] = useState(''),
    [tip, hint] = useState('')
  const [mode, plan] = useState(dateParam),
    [local, protect] = useState(false),
    [keep, retain] = useState(true)
  const [info, warn] = useState(''),
    [busy, status] = useState(''),
    [drawing, draw] = useState(false),
    [more, expand] = useState(false)
  const [sketch, startSketch] = useState(id === 'ink' && !creating)
  const [drag, over] = useState(false)
  const file = useRef<HTMLInputElement>(null),
    photo = useRef<HTMLInputElement>(null),
    raw = useRef<HTMLDivElement>(null)
  const { sheet, err } = useSheet(source, page, angle)
  const dirty = !!(text || prompt || answer || source || tip)
  usePrevent(dirty ? '这条材料尚未保存，确认离开？' : '')
  function clear() {
    setSource(null)
    setName('')
    box([])
    turn(0)
    setPage(1)
    retain(true)
    if (kind === 'cover') choose('note')
  }
  async function take(f: File) {
    if (busy) return
    if (!f.size || f.size > 24 * 1024 * 1024) {
      warn('请使用 24 MB 以内的非空材料。')
      return
    }
    if (f.name.length > 300) {
      warn('请缩短文件名后再试。')
      return
    }
    const isText = /^text\/(plain|markdown)/.test(f.type) || /\.(txt|md)$/i.test(f.name)
    if (!isText && !['image/jpeg', 'image/png', 'image/webp', 'application/pdf'].includes(f.type)) {
      warn('支持 JPG、PNG、WebP、PDF、TXT 和 Markdown。')
      return
    }
    if ((text || source) && !window.confirm('换一份材料会清除这页的圈选和原文，保留疑问。继续吗？'))
      return
    status('读取材料中…')
    warn('')
    try {
      const t = isText ? await f.text() : ''
      clear()
      setName(f.name)
      write(t.slice(0, 30000))
      key('')
      if (isText && t.length > 30000) warn('文字仅取前 30000 个字符，保存前请检查。')
      if (!isText) setSource(f)
    } catch {
      warn('无法读取文件。你可以直接输入原句。')
    } finally {
      status('')
    }
  }
  useEffect(() => {
    if (creating) void take(creating)
  }, [creating])
  useEffect(() => {
    function paste(event: ClipboardEvent) {
      const f = event.clipboardData?.files[0]
      if (f && f.type.startsWith('image/')) {
        event.preventDefault()
        void take(f)
      }
    }
    window.addEventListener('paste', paste)
    return () => window.removeEventListener('paste', paste)
  })
  function show(n: number) {
    if (text && !window.confirm('换页会清空当前圈选和原文，确认换页？')) return
    setPage(n)
    box([])
    write('')
    warn('')
    key('')
  }
  async function ocr() {
    if (!sheet || busy) return
    status('准备本机文字识别…')
    warn('')
    try {
      const value = await recognize(sheet, rects.at(-1), status)
      if (!value) {
        warn('没有识别出清晰的印刷文字。请重新圈选，或手动输入。')
        return
      }
      write((prev) => (prev.trimEnd() + '\n' + value).trim().slice(0, 30000))
      warn('已写入材料原文。请核对公式、数字和专有名词，手写内容建议自己输入。')
    } catch {
      warn('本机识别未完成。可以先保存图片或手动输入，联网后在设置中准备离线包。')
    } finally {
      status('')
    }
  }
  const term = answer.trim(),
    original = text.trim()
  const valid =
    kind === 'cloze'
      ? !!term && original.includes(term) && term !== original && original.length <= 1900
      : kind === 'cover'
        ? !!sheet && rects.length && keep
        : kind === 'excerpt'
          ? !!original || (!!sheet && keep)
          : prompt.trim() || original || (!!sheet && keep)
  async function submit() {
    if (!valid || busy || (source && !sheet && keep)) return
    status('正在保存…')
    try {
      const media: Attachment | null =
        keep && source && sheet
          ? {
              id: newId(),
              kind: source.type === 'application/pdf' ? 'pdf' : 'image',
              name: source.name,
              page,
              pages: sheet.pages,
              rects,
              angle,
              at: 0,
              end: 0,
            }
          : null
      const title =
        kind === 'cloze'
          ? blank(original, term)
          : kind === 'excerpt'
            ? original.slice(0, 56) || '第 ' + page + ' 页摘录'
            : prompt.trim() ||
              (kind === 'cover'
                ? '被遮住的部分是什么？'
                : original.slice(0, 68) || '第 ' + page + ' 页，这里还没听懂')
      if (title.length > 2000) {
        warn('卡片过长，请先选取一小段原文。')
        return
      }
      const e = initial(title, {
        text: original,
        kind,
        course: course.trim() || '我的学习',
        term: kind === 'excerpt' ? '' : term,
        hint: kind === 'excerpt' ? '' : tip.trim(),
        sourceName: keep || !source ? name : '',
        media,
        local,
        due: { ...clearPlans(), manual: kind === 'excerpt' ? '' : mode },
        archived: kind === 'excerpt',
      })
      const ok = await save(
        (d) => ({
          ...d,
          entries: [e, ...d.entries],
          resume: e.archived ? d.resume : e.id,
          ...(creating && lib.quick === d.quick ? { quick: '', quickCourse: '' } : {}),
        }),
        media && source ? new Map([[media.id, source]]) : undefined,
      )
      if (ok) {
        block('')
        go('item/' + e.id)
        notice(
          e.archived
            ? '已保存到资料库的「已存档」'
            : mode
              ? '已存到资料库，复习日期为 ' + mode
              : '已保存到资料库 · ' + (local ? '仅本机' : e.course),
        )
      } else warn('没有保存，请检查本地空间和输入。')
    } finally {
      status('')
    }
  }
  return (
    <>
      <Title title="学习眼" subtitle="拍照圈选、导入讲义或输入文字。录课堂可标记原秒。" back="today">
        <button className="outline" onClick={() => go('record')}>
          <Mic />
          录课堂
        </button>
      </Title>
      <div className="capturegrid">
        <section className="sheet stack">
          <div className="sectionhead">
            <h2>材料预览</h2>
            {name && (
              <button className="link" disabled={!!busy} onClick={() => file.current?.click()}>
                更换材料
              </button>
            )}
          </div>
          <input
            type="file"
            hidden
            ref={file}
            aria-label="选择材料"
            accept={accepts}
            onChange={(e) => {
              const f = e.target.files?.[0]
              e.target.value = ''
              if (f) void take(f)
            }}
          />
          <input
            type="file"
            hidden
            ref={photo}
            accept="image/*"
            capture="environment"
            onChange={(e) => {
              const f = e.target.files?.[0]
              e.target.value = ''
              if (f) void take(f)
            }}
          />
          {!source && !name && (
            <>
              <button
                className={'dropzone' + (drag ? ' drag' : '')}
                disabled={!!busy}
                onClick={() => file.current?.click()}
                onDragOver={(e) => {
                  e.preventDefault()
                  over(true)
                }}
                onDragLeave={() => over(false)}
                onDrop={(e) => {
                  e.preventDefault()
                  over(false)
                  if (e.dataTransfer.files.length) void take(e.dataTransfer.files[0])
                }}
              >
                <Tile icon={FileUp} />
                <strong>选择相册或文件</strong>
                <span>拖到这里，或按 Ctrl + V 粘贴截图</span>
                <small>图片、PDF、TXT、Markdown · 24 MB 以内</small>
              </button>
              <div className="row wrap toolrow">
                <button className="outline" onClick={() => photo.current?.click()}>
                  <Camera />
                  拍照
                </button>
                <button className="outline" onClick={() => draw(true)}>
                  <PenLine />
                  手写
                </button>
                {!dirty && (
                  <button className="outline" onClick={() => startSketch(true)}>
                    <PenLine />
                    多页推导草稿
                  </button>
                )}
                <button
                  className="outline"
                  onClick={() => raw.current?.querySelector('textarea')?.focus()}
                >
                  <ClipboardPaste />
                  手输
                </button>
              </div>
            </>
          )}
          {name && (
            <div className="sectionhead">
              <small className="break">{name}</small>
              <button className="icon" aria-label="移除附件" disabled={!!busy} onClick={clear}>
                <Trash2 />
              </button>
            </div>
          )}
          {err && <Banner tone="bad">{err}</Banner>}
          {source && !sheet && !err && (
            <p className="row">
              <Spinner />
              正在打开材料…
            </p>
          )}
          {source && sheet && (
            <>
              <div className="row wrap">
                {sheet.pages > 1 ? (
                  <>
                    <button
                      className="icon"
                      aria-label="上一页"
                      disabled={page <= 1 || !!busy}
                      onClick={() => show(page - 1)}
                    >
                      <ChevronLeft />
                    </button>
                    <b>
                      第 {page} / {sheet.pages} 页
                    </b>
                    <button
                      className="icon"
                      aria-label="下一页"
                      disabled={page >= sheet.pages || !!busy}
                      onClick={() => show(page + 1)}
                    >
                      <ChevronRight />
                    </button>
                  </>
                ) : (
                  <small>
                    {browsing ? '上下滑动浏览原图。' : '拖动圈选，滑出图片松手可取消。'}
                  </small>
                )}
                {source.type !== 'application/pdf' && (
                  <button
                    className="textbutton"
                    disabled={!!busy}
                    onClick={() => {
                      turn((n) => (n + 1) % 4)
                      box([])
                      warn('已旋转，请重新圈选。')
                    }}
                  >
                    <RotateCw />
                    旋转
                  </button>
                )}
                {rects.length > 0 && (
                  <button
                    className="textbutton"
                    disabled={!!busy}
                    onClick={() => box((v) => v.slice(0, -1))}
                  >
                    <Undo2 />
                    撤回一处
                  </button>
                )}
              </div>
              <div className="row wrap">
                <button className="link" aria-pressed={browsing} onClick={() => browse(!browsing)}>
                  {browsing ? '切回圈选' : '滑动浏览'}
                </button>
                <FineRegion
                  sheet={sheet}
                  rects={rects}
                  disabled={!!busy}
                  apply={(r) => box((v) => [...v.slice(0, -1), r])}
                />
              </div>
              <Surface
                sheet={sheet}
                rects={rects}
                mark={
                  busy || browsing || rects.length >= 12
                    ? undefined
                    : (r) => box((v) => (v.length < 12 ? [...v, r] : v))
                }
              />
              <div className="row wrap">
                <button className="soft" disabled={!!busy} onClick={ocr}>
                  <ScanText />
                  {rects.length > 1 ? '识别最后一处' : rects.length ? '识别选区' : '识别本页'}
                </button>
                {sheet.content && !rects.length && (
                  <button
                    className="textbutton"
                    disabled={!!busy}
                    onClick={() => {
                      if (!text || confirm('用当前页的文字替换材料原文？')) write(sheet.content)
                    }}
                  >
                    <FileText />
                    提取本页文字
                  </button>
                )}
                <small>
                  {rects.length
                    ? rects.length +
                      ' 处圈选' +
                      (rects.length >= 12 ? ' · 已达上限' : browsing ? ' · 浏览中' : ' · 拖动追加')
                    : '圈选后可设置遮挡练习'}
                </small>
              </div>
              <label className="toggle">
                <input
                  type="checkbox"
                  checked={keep}
                  onChange={(e) => {
                    retain(e.target.checked)
                    if (!e.target.checked && kind === 'cover') choose('note')
                  }}
                />
                保留{source.type === 'application/pdf' ? '整份 PDF' : '原图'}和圈选位置
              </label>
              {!keep && <Banner tone="warn">只保留文字，保存后无法跳回原件。</Banner>}
            </>
          )}
          {busy && (
            <small className="row">
              <Spinner />
              {busy}
            </small>
          )}
          {info && <Banner tone="warn">{info}</Banner>}
          <div ref={raw}>
            <Input
              label="材料原文"
              help="保存前可直接改字。只提问时可以不填。"
              placeholder="粘贴或校对课堂原句…"
              value={text}
              set={write}
              multi={source ? 3 : 5}
              max={30000}
            />
          </div>
        </section>
        <section className="sheet stack">
          <h2>这次想做什么？</h2>
          <div className="tabs">
            {(['note', 'excerpt', 'cloze', ...(source && keep ? ['cover'] : [])] as Kind[]).map(
              (k) => (
                <button
                  key={k}
                  aria-pressed={k === kind}
                  onClick={() => {
                    if (k !== kind) {
                      choose(k)
                      key('')
                    }
                  }}
                >
                  {k === 'note' ? '提问' : k === 'cloze' ? '挖空' : k === 'cover' ? '遮挡' : '摘录'}
                </button>
              ),
            )}
          </div>
          {kind === 'cloze' ? (
            <>
              <Input
                label="想遮住的原词"
                max={80}
                placeholder="输入原文中确实出现的词"
                value={answer}
                set={key}
              />
              {valid ? (
                <Banner>{blank(original, term)}</Banner>
              ) : (
                <small>原文不超过 1900 字。相同的词会一起隐藏。</small>
              )}
            </>
          ) : kind === 'excerpt' ? (
            <Banner>摘录保存在资料库的「已存档」，不会安排复习。</Banner>
          ) : (
            <Input
              label="我的疑问"
              placeholder={
                kind === 'cover' ? '被遮住的部分是什么？' : '哪里没想通？可以只写一句话。'
              }
              value={prompt}
              set={question}
              multi={3}
              max={600}
            />
          )}
          {kind === 'cover' && !rects.length && (
            <Banner tone="warn">请先在材料上圈出想遮住的位置。</Banner>
          )}
          <Courses course={course} set={subject} />
          {kind !== 'excerpt' && (
            <>
              <button className="link" onClick={() => expand((v) => !v)}>
                {more ? '收起' : '＋ 添加'}参考与提示
              </button>
              {more && (
                <>
                  {kind !== 'cloze' && (
                    <Input label="参考答案" multi={3} optional value={answer} set={key} />
                  )}
                  <Input label="给自己的一步提示" optional value={tip} set={hint} max={320} />
                </>
              )}
              <details className="planfold" open={!!mode || undefined}>
                <summary>复习日期 · {mode || '暂不安排'}</summary>
                <div className="tabs">
                  <button aria-pressed={!mode} onClick={() => plan('')}>
                    现在学习
                  </button>
                  <button aria-pressed={mode === tomorrow()} onClick={() => plan(tomorrow())}>
                    明天复测
                  </button>
                  <button aria-pressed={!!mode && mode !== tomorrow()} onClick={() => plan(today)}>
                    自选日期
                  </button>
                </div>
                {mode && (
                  <input
                    aria-label="安排日期"
                    type="date"
                    min={today}
                    value={mode}
                    onChange={(e) => plan(e.target.value)}
                  />
                )}
              </details>
            </>
          )}
          <label className="toggle">
            <input type="checkbox" checked={local} onChange={(e) => protect(e.target.checked)} />
            仅在本机学习，禁止发送给 AI
          </label>
          {sheet && rects.length === 1 && kind === 'note' && !local && !mode && !busy && (
            <CaptureRelay sheet={sheet} rect={rects[0]} question={prompt} course={course} />
          )}
          <button
            className="primary block"
            onClick={submit}
            disabled={!!busy || !valid || (!!source && !sheet && keep) || (!!mode && mode < today)}
          >
            {busy ? <Spinner /> : <Check />}
            {kind === 'excerpt' ? '保存摘录到资料库' : mode ? '保存并安排复习' : '保存并继续学习'}
          </button>
          <small>保存到当前浏览器的资料库。未经确认不会发送材料。</small>
        </section>
      </div>
      {sketch && <NewInk course={course} stop={() => startSketch(false)} />}
      {drawing && (
        <Drawing
          close={() => draw(false)}
          done={(b) => {
            draw(false)
            void take(new File([b], '手写讲义.png', { type: 'image/png' }))
          }}
        />
      )}
    </>
  )
}
