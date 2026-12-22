import { useState, useMemo, useEffect, useRef } from 'react'
import { FileUp, ChevronRight, Layers3 } from 'lucide-react'
import { Modal, Input, useApp, usePrevent, Banner, download } from './ui.tsx'
import {
  addEdition,
  sections,
  newVolume,
  putVolume,
  emptyMeta,
  atLine,
  locator,
  checkEdition,
  uniqueExamples,
  suggest,
  mapTo,
  exportMargins,
  word,
  type Edition,
  type Volume,
  type Memo,
  type Spot,
} from './edition.ts'
import { bookFile } from './book-file.ts'
import { ReadingCheck, PageCheck } from './reading-check.tsx'

export type Revise = (change: (b: Volume) => Volume) => Promise<boolean>
export type ReaderProps = { b: Volume; revise: Revise; open: (s: Spot) => void; close: () => void }

function chunkEnd(raw: string, start: number) {
  let end = Math.min(raw.length, start + 4800)
  const breakAt = raw.lastIndexOf('\n', end - 1)
  if (end < raw.length && breakAt > start + 3500) end = breakAt + 1
  if (end > start && /[\uD800-\uDBFF]/.test(raw[end - 1])) end--
  return end
}

function TextWindow({ source, onChange }: { source: string; onChange: (s: string) => void }) {
  const [x, pos] = useState(0),
    [end, through] = useState(() => chunkEnd(source, 0))
  const [prior, trail] = useState<number[]>([])
  const [error, say] = useState('')
  const from = (i: number) => {
    pos(i)
    through(chunkEnd(source, i))
  }
  function edit(text: string) {
    const next = source.slice(0, x) + text + source.slice(end)
    if (next.length > 800000) {
      say('合并后超过 80 万字，请分卷。原文未变。')
      return
    }
    say('')
    if (next.length <= 8000 && x === 0) through(next.length)
    else if (text.length <= 6500) through(x + text.length)
    else through(chunkEnd(next, x))
    onChange(next)
  }
  const shown = source.slice(x, end)
  return (
    <div className="stack">
      <label className="field">
        长文正文
        <textarea
          rows={8}
          aria-label="长文正文"
          value={shown}
          spellCheck={false}
          onChange={(e) => edit(e.target.value)}
          onPaste={(e) => {
            const incoming = e.clipboardData.getData('text/plain')
            if (!incoming) return
            e.preventDefault()
            const a = e.currentTarget
            edit(
              shown.slice(0, a.selectionStart) +
                incoming.replace(/\r\n?/g, '\n') +
                shown.slice(a.selectionEnd),
            )
          }}
        />
      </label>
      <div className="spread">
        <small role="status">
          预览 {x ? x + 1 : source.length ? 1 : 0} – {end} / {source.length} 字
        </small>
        {(x > 0 || end < source.length) && (
          <div className="row wrap">
            <button
              className="link"
              disabled={!prior.length}
              onClick={() => {
                from(prior.at(-1)!)
                trail(prior.slice(0, -1))
              }}
            >
              上一段预览
            </button>
            <button
              className="link"
              disabled={end >= source.length}
              onClick={() => {
                trail([...prior, x])
                from(end)
              }}
            >
              下一段预览
            </button>
          </div>
        )}
      </div>
      {error && <Banner tone="warn">{error}</Banner>}
    </div>
  )
}

export function EnterBook({ b, close }: { b?: Volume; close: () => void }) {
  const { lib, save, go, notice, block } = useApp()
  const [meta, update] = useState(emptyMeta)
  const [title, name] = useState(b?.title || ''),
    [course, tag] = useState(b?.course || '')
  const [raw, text] = useState(''),
    [offset, align] = useState('0')
  const [kind, set] = useState<Edition['kind']>('文本'),
    [busy, wait] = useState(false),
    [progress, describe] = useState(''),
    [error, warn] = useState('')
  const [file, linked] = useState('')
  const seq = useRef<AbortController | null>(null)
  useEffect(() => () => seq.current?.abort(), [])
  const dirty = !!(raw || meta.label || (title !== b?.title && title))
  usePrevent(dirty ? '尚未保存这份长文。离开会放弃输入。' : '')
  const entries = lib.entries.filter(
    (x) => x.text.trim() && !x.local && !x.archived && !x.verify && !x.film,
  )
  function cancel() {
    if (dirty && !confirm('放弃这份尚未保存的资料？')) return
    seq.current?.abort()
    block('')
    close()
  }
  async function load(f?: File) {
    if (!f || busy || (raw && !confirm('用文件内容替换当前输入？'))) return
    const controller = new AbortController()
    seq.current = controller
    wait(true)
    warn('')
    describe('正在本机读取…')
    try {
      const result = await bookFile(f, controller.signal, (x, n) =>
        describe('正在提取第 ' + x + ' / ' + n + ' 页'),
      )
      if (controller.signal.aborted) return
      if (!b && !title.trim()) name(f.name.replace(/\.[^.]+$/, '').slice(0, 160))
      set(result.kind)
      linked('')
      text(result.raw)
    } catch (e) {
      warn((e as Error).message)
    } finally {
      wait(false)
      describe('')
    }
  }
  async function apply() {
    if (busy) return
    try {
      if (!Number.isInteger(Number(offset)) || Number(offset) < -2999 || Number(offset) > 9999)
        throw Error('页码差请填 -2999 到 9999 的整数。')
      const parsed = sections(raw, { ...meta, offset: Number(offset) }, kind)
      const next = b ? addEdition(b, parsed) : newVolume(title, course, parsed)
      wait(true)
      warn('')
      const ok = await save((s) => {
        if (b && s.volumes.list.find((x) => x.id === b.id)?.updated !== b.updated)
          throw Error('此书已变化，请重开核对。')
        if (file) {
          const e = s.entries.find((v) => v.id === file)
          if (
            !e ||
            e.archived ||
            e.local ||
            e.verify ||
            e.text !== entries.find((x) => x.id === file)?.text
          )
            throw Error('原件已变化，未复制。')
        }
        return { ...s, volumes: putVolume(s.volumes, next) }
      })
      if (ok) {
        block('')
        close()
        if (!b) go('volume/' + next.id)
        else notice('保留原版。请打开换版核对，逐条决定是否关联。')
      }
    } catch (e) {
      warn(e instanceof Error && e.name !== 'ZodError' ? e.message : '请核对版次、文字或页码。')
    } finally {
      wait(false)
    }
  }
  return (
    <Modal title={b ? '保留原版，再加一版' : '放入长文书架'} onClose={cancel} wide>
      <div className="stack">
        {!b && (
          <div className="ink-fields">
            <Input label="书名或论文标题" max={160} value={title} set={name} />
            <Input label="课程或主题" max={160} value={course} set={tag} optional />
          </div>
        )}
        <div className="ink-fields">
          <Input
            label="版次或日期"
            max={160}
            value={meta.label}
            set={(label) => update({ ...meta, label })}
            placeholder="第二版 · 2025"
          />
          <Input
            label="书页减文件页"
            value={offset}
            set={align}
            help="文件第 7 页是书页 1，请填 -6。"
          />
        </div>
        <details>
          <summary>书目信息</summary>
          <div className="stack">
            <Input
              label="作者或译者"
              max={160}
              value={meta.author}
              set={(author) => update({ ...meta, author })}
            />
            <Input
              label="出版方或期刊"
              max={160}
              value={meta.publisher}
              set={(publisher) => update({ ...meta, publisher })}
            />
            <Input
              label="ISBN 或 DOI"
              max={160}
              value={meta.code}
              set={(code) => update({ ...meta, code })}
            />
          </div>
        </details>
        <label className="ink-file">
          <FileUp />选 TXT、MD 或 PDF
          <input
            type="file"
            disabled={busy}
            aria-label="导入长文文件"
            accept=".txt,.md,.pdf,text/plain,text/markdown,application/pdf"
            onChange={(e) => {
              void load(e.target.files?.[0])
              e.target.value = ''
            }}
          />
        </label>
        {entries.length > 0 && (
          <label className="field">
            或从本机普通资料复制
            <select
              value={file}
              disabled={busy}
              aria-label="从普通资料复制文字"
              onChange={(e) => {
                const v = entries.find((x) => x.id === e.target.value)
                if (!v) {
                  linked('')
                  return
                }
                if (raw && !confirm('替换当前输入？')) return
                linked(v.id)
                text(v.text)
                set('文本')
                if (!b && !title.trim()) name(v.prompt.slice(0, 160))
              }}
            >
              <option value="">选择本人有权保留的独立副本</option>
              {entries.map((e) => (
                <option key={e.id} value={e.id}>
                  {e.prompt.slice(0, 64)}
                </option>
              ))}
            </select>
          </label>
        )}
        {progress && <p role="status">{progress}</p>}
        {!busy && (
          <TextWindow
            key={file}
            source={raw}
            onChange={(s) => {
              text(s)
              set('本人校正')
            }}
          />
        )}
        <small>长文分段预览，保存时包含全部正文。用 #、第几章或 Chapter 1 划分目录。</small>
        <small>
          最多 24 MiB、80 万字或 2 万句。本机保存文字快照和页码，不留 PDF
          原文件。原件之后的更改不会传到这份独立副本，受限内容请勿导入。
        </small>
        {raw.includes('\f') && (
          <small>
            检测到 {raw.split('\f').length}{' '}
            页。编辑时保留换页符，空白页和疑似乱码可在“资料体检”中核对。
          </small>
        )}
        {kind === 'PDF 文字层' && (
          <Banner>
            按 PDF 文字层顺序读取，扫描图、公式和双栏可能错位。存入前可在上方改字、调序，请另存原
            PDF 核对。
          </Banner>
        )}
        {error && <Banner tone="warn">{error}</Banner>}
        <button
          className="primary"
          disabled={busy || !title.trim() || !meta.label.trim() || !raw.trim()}
          onClick={apply}
        >
          {b ? '保存新版' : '存入并阅读'}
        </button>
      </div>
    </Modal>
  )
}

function LocatorPick({ b, m, v, revise, open, close }: { m: Memo; v: number } & ReaderProps) {
  const current = m.to.filter((s) => s.v === v).map((s) => s.i)
  const [picked, choose] = useState(current)
  const [q, search] = useState('')
  const [n, type] = useState('')
  const e = b.editions[v]
  const suggested = useMemo(() => suggest(b, m.source, v), [b, m.source, v])
  const options = q.trim()
    ? e.lines
        .flatMap((l, i) =>
          l.t.toLowerCase().includes(q.trim().toLowerCase()) ? [{ i, reason: '查找结果' }] : [],
        )
        .slice(0, 30)
    : suggested
  const manual = /^\d+$/.test(n) && e.lines[Number(n) - 1] ? Number(n) - 1 : -1
  const rows = [
    ...new Set([...picked, ...(manual >= 0 ? [manual] : []), ...options.map((x) => x.i)]),
  ]
  async function confirm(values: number[]) {
    if (await revise((x) => mapTo(x, m.id, v, values))) close()
  }
  return (
    <section className="stack">
      <div className="ink-paper stack">
        <small>{locator(b, m.source)}</small>
        <b>{atLine(b, m.source).t}</b>
        <p>{m.note || m.ask || m.translation || '已记下术语'}</p>
      </div>
      <p>
        在 {e.label} 中选 1 或 2
        处。系统用原句、相邻句和部分重合给候选，不能判断数学等价或观点是否相同。
      </p>
      <div className="ink-fields">
        <Input label="在新版找原词" value={q} set={search} max={120} />
        <Input
          label="或按句号编号定位"
          value={n}
          set={type}
          placeholder={'1 至 ' + e.lines.length}
        />
      </div>
      {!rows.length && (
        <Banner>没找到可靠对应。可用关键词或句子编号手动定位，也可以不迁移。</Banner>
      )}
      {rows.map((i) => (
        <button
          key={i}
          className="ink-binding"
          aria-label={'关联第 ' + (i + 1) + ' 句'}
          aria-pressed={picked.includes(i)}
          disabled={picked.length >= 2 && !picked.includes(i)}
          onClick={() =>
            choose(picked.includes(i) ? picked.filter((x) => x !== i) : [...picked, i])
          }
        >
          <small>
            {options.find((x) => x.i === i)?.reason || '本人选择'} · {locator(b, { v, i })}
          </small>
          <span>{e.lines[i].t}</span>
        </button>
      ))}
      <div className="row wrap">
        <button className="primary" disabled={!picked.length} onClick={() => confirm(picked)}>
          确认关联 {picked.length} 处
        </button>
        {current.length > 0 && (
          <button className="outline" onClick={() => confirm([])}>
            撤销本版关联
          </button>
        )}
        <button className="link" onClick={() => open(m.source)}>
          回旧版原句
        </button>
      </div>
    </section>
  )
}
export function Rebind(props: ReaderProps) {
  const { b, close } = props
  const [v, set] = useState(b.editions.length - 1)
  const [memo, pick] = useState('')
  const source = b.marks.filter((m) => m.source.v !== v)
  const m = source.find((x) => x.id === memo)
  return (
    <Modal title="换版核对" wide onClose={close}>
      <div className="stack">
        <label className="field">
          目标版本
          <select
            aria-label="目标版本"
            value={v}
            onChange={(e) => {
              set(Number(e.target.value))
              pick('')
            }}
          >
            {b.editions.map((x, i) => (
              <option value={i} key={i}>
                {x.label}
              </option>
            ))}
          </select>
        </label>
        {m ? (
          <>
            <button className="link" onClick={() => pick('')}>
              返回全部批注
            </button>
            <LocatorPick {...props} key={m.id + v} m={m} v={v} />
          </>
        ) : (
          <>
            <p>只增加指向新版的链接。原始批注留在原版，旧译文不会冒充新版译文。</p>
            {source.map((x) => (
              <button className="ink-result" key={x.id} onClick={() => pick(x.id)}>
                <small>
                  {locator(b, x.source)} · {x.to.some((s) => s.v === v) ? '已有对应' : '待核对'}
                </small>
                <strong>{atLine(b, x.source).t}</strong>
                <span>{x.note || x.ask || '检查关联'}</span>
              </button>
            ))}
            {!source.length && <Banner>其他版本还没有批注。先回原版标一句，再来对照。</Banner>}
          </>
        )}
      </div>
    </Modal>
  )
}
export function Survey(props: ReaderProps) {
  const { b, open, close } = props
  const v = b.now.v,
    e = b.editions[v]
  const data = useMemo(() => checkEdition(e), [e])
  const [other, choose] = useState(v === 0 ? 1 : 0)
  const compare = b.editions[other]
  const unique = useMemo(() => (compare ? uniqueExamples(e, compare) : []), [e, compare])
  return (
    <Modal title="资料体检" onClose={close}>
      <div className="stack">
        <h3>
          {b.title} · {e.label}
        </h3>
        <p>
          {e.kind} · {e.heads.length} 个目录项 · {e.lines.length} 句
        </p>
        <small>{[e.author, e.publisher, e.code].filter(Boolean).join(' · ') || '未填书目'}</small>
        <p>无文字页　{data.gaps.join('、') || '无'}。空白可能来自扫描或留白，无法据此判断缺页。</p>
        <PageCheck b={b} open={open} />
        <h3>疑似缺字 · {data.marks.length}</h3>
        {data.marks.slice(0, 20).map((i) => (
          <button className="ink-result" key={i} onClick={() => open({ v, i })}>
            {e.lines[i].t}
          </button>
        ))}
        <h3>重复句 · {data.repeats.length}</h3>
        {data.repeats.slice(0, 20).map(({ a, b: i }) => (
          <button className="ink-result" key={i} onClick={() => open({ v, i })}>
            <small>
              第 {a + 1} 与 {i + 1} 句
            </small>
            {e.lines[i].t}
          </button>
        ))}
        {compare && (
          <>
            <label className="field">
              和哪版比较
              <select
                aria-label="和哪版比较"
                value={other}
                onChange={(event) => choose(Number(event.target.value))}
              >
                {b.editions.map(
                  (x, j) =>
                    j !== v && (
                      <option key={j} value={j}>
                        {x.label}
                      </option>
                    ),
                )}
              </select>
            </label>
            <h3>本版独有例题候选 · {unique.length}</h3>
            {unique.slice(0, 25).map((i) => (
              <button className="ink-result" key={i} onClick={() => open({ v, i })}>
                {e.lines[i].t}
              </button>
            ))}
          </>
        )}
        <ReadingCheck {...props} other={other} />
        <small>
          仅比较带例题字样的文本、重复整句与常见缺字符号。没有相同措辞也可能是同一道题，核对后再处理。不会自动删除。
        </small>
      </div>
    </Modal>
  )
}
export function Margins({ b, close, open }: ReaderProps) {
  const [quotes, include] = useState(false)
  const output = useMemo(() => (b.lock ? '' : exportMargins(b, quotes)), [b, quotes])
  return (
    <Modal title="我的批注与术语" wide onClose={close}>
      <div className="stack">
        <p>
          {b.marks.length} 处标记 · {new Set(b.marks.flatMap((m) => m.terms)).size} 个术语
        </p>
        {!b.marks.length && <Banner>在正文点一句，写下自己的问题或收进一个术语。</Banner>}
        {b.marks.map((m) => (
          <article key={m.id} className="ink-paper stack">
            <button className="ink-result" onClick={() => open(m.source)}>
              <small>{locator(b, m.source)}</small>
              <strong>{atLine(b, m.source).t}</strong>
              {m.ask && <span>疑问　{m.ask}</span>}
              {m.note && <span>批注　{m.note}</span>}
              {m.terms.length > 0 && <span>{m.terms.map((k) => word(k)?.name).join(' / ')}</span>}
            </button>
            {m.to.map((s) => (
              <button key={s.v + '/' + s.i} className="link" onClick={() => open(s)}>
                <Layers3 />
                {locator(b, s)}
                <ChevronRight />
              </button>
            ))}
          </article>
        ))}
        {!b.lock && !!b.marks.length && (
          <>
            <label className="ink-check">
              <input type="checkbox" checked={quotes} onChange={(e) => include(e.target.checked)} />
              我有权带出原句，导出时包含所标原句
            </label>
            <details>
              <summary>预览纯文本</summary>
              <pre className="ink-output">{output}</pre>
            </details>
            <button
              className="primary"
              onClick={() =>
                download(
                  new Blob([output], { type: 'text/plain;charset=utf-8' }),
                  '拾问-本人批注.txt',
                )
              }
            >
              导出本书批注
            </button>
          </>
        )}
        {b.lock && <small>本书已关闭外发。如有权限，可在本书设置单独开启。</small>}
      </div>
    </Modal>
  )
}
