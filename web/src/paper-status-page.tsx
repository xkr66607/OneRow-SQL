import { useEffect, useRef, useState } from 'react'
import { BookOpenCheck, ExternalLink } from 'lucide-react'
import { useApp, Input } from './ui.tsx'
import { localWorkspaceOwner } from './studio.tsx'
import type { PageData } from './manuscript-sources.tsx'
import { review, withoutSource, linksFor } from './evidence.ts'
import {
  type StatusLibrary,
  lookupPaper,
  readStatus,
  updateStatus,
  publicIssue,
} from './paper-status-io.ts'
import {
  type StatusTrack,
  type StatusScope,
  type StatusCopy,
  type PaperChange,
  doiName,
  crossrefUrl,
  projectScope,
  statusDay,
  statusBytes,
  statusLimit,
  blankTrack,
  activeTrack,
  sameTrack,
  trackKey,
  receivedPaper,
  failedPaper,
  paperFacts,
  choosePaper,
  duePaper,
  differing,
  eventText,
  changeLabel,
  statusRisks,
  sourceText,
  sizeIssue,
} from './paper-status.ts'
import './paper-status.css'

const time = (ms: number) => (ms ? new Date(ms).toLocaleString('zh-CN', { hour12: false }) : '尚无')
function Original({ doi }: { doi: string }) {
  return (
    <a href={crossrefUrl(doi)} target="_blank" rel="noreferrer">
      {doi} <ExternalLink size={14} />
    </a>
  )
}
export function PaperStatus({ page }: { page: PageData }) {
  const { lib } = useApp(),
    owner = localWorkspaceOwner()
  const options: StatusScope[] = [
    { row: projectScope, edition: projectScope, label: '仅本项目 · 不指定依据' },
  ]
  page.p.rounds.forEach((r, i) => {
    if (r.ref && !review(r, lib.entries))
      options.push({
        row: r.id,
        edition: [r.edition ?? r.id, r.ref.id, r.ref.version, r.ref.revision, r.ref.segment].join(
          '/',
        ),
        label: '依据 ' + (i + 1) + ' · ' + (r.family || '可核原件').slice(0, 38),
      })
  })
  const key = JSON.stringify([owner, page.p.id, ...options.map((x) => [x.row, x.edition])])
  return <WatchPanel key={key} {...{ page, owner, options }} />
}
function WatchPanel({
  page,
  owner,
  options,
}: {
  page: PageData
  owner: string
  options: StatusScope[]
}) {
  const [book, load] = useState<StatusLibrary>()
  const [open, toggle] = useState(false)
  const [input, write] = useState('')
  const [row, link] = useState(projectScope)
  const [ask, preview] = useState<StatusTrack>()
  const [issue, say] = useState('')
  const [busy, wait] = useState('')
  const [now, tick] = useState(Date.now())
  const task = useRef<AbortController | undefined>(undefined),
    alive = useRef(false)
  const paused = useRef(new Map<string, number>()),
    currentKey = useRef('')
  const rows = book?.rows ?? []
  const visible = rows.filter((x) => activeTrack(x, options))
  const doi = doiName(input)
  const scope = options.find((s) => s.row === row) ?? options[0]
  const draft = blankTrack(doi, scope.row, scope.edition)
  const editing = rows.find((r) => sameTrack(r, draft)) ?? draft
  const risk = visible.filter(
    (r) => statusRisks(r, now).length || r.copies[0]?.received !== r.chosen,
  ).length
  function valid() {
    return alive.current && owner === localWorkspaceOwner()
  }
  function stop() {
    if (!task.current) return
    paused.current.set(currentKey.current, Date.now() + statusDay)
    task.current.abort()
    task.current = undefined
    wait('')
    say('已停止，未排队重试。已订阅的记录如需停用，请点退订。')
  }
  useEffect(() => {
    alive.current = true
    let current = true
    readStatus(owner, page.p.id)
      .then(async (x) => {
        if (!current || !valid()) return
        // Changing or revoking the source invalidates its prior polling consent.
        const safe = x.rows.map((r) =>
          r.daily && !activeTrack(r, options) ? { ...r, daily: false } : r,
        )
        const next = safe.some((r, i) => r !== x.rows[i])
          ? await updateStatus(x, safe, () => current && valid())
          : x
        if (current && valid()) load(next)
      })
      .catch(() => {
        if (current && valid()) say('无法读取本机加密记录，请在 HTTPS 或本机环境检查浏览器存储。')
      })
    const changed = () => {
      if (document.hidden) {
        stop()
        preview(undefined)
      } else tick(Date.now())
    }
    const back = () => tick(Date.now())
    const id = setInterval(back, 60000)
    document.addEventListener('visibilitychange', changed)
    window.addEventListener('online', back)
    return () => {
      alive.current = false
      current = false
      task.current?.abort()
      clearInterval(id)
      document.removeEventListener('visibilitychange', changed)
      window.removeEventListener('online', back)
    }
  }, [])
  async function save(r: StatusTrack, remove = false, controller?: AbortController) {
    if (!book || !valid()) return
    const ok = () => valid() && !controller?.signal.aborted
    const prior = book.rows.filter((x) => !sameTrack(x, r))
    const updated = remove ? prior : [r, ...prior]
    if (updated.length > statusLimit) {
      say('本项目最多保留 8 条，先移除不需要的记录。')
      return
    }
    try {
      const next = await updateStatus(book, updated, ok)
      if (ok()) {
        load(next)
        tick(Date.now())
        preview(undefined)
        say(remove ? '已移除本机跟踪及历史。' : '已保存到本机，仅供本人核对。')
      }
    } catch {
      if (!ok()) return
      say('本机记录可能已在另一页修改。请重新打开对照页核对。')
    }
  }
  async function run(r: StatusTrack, mode: 'once' | 'subscribe' | 'daily' | 'file', file?: File) {
    if (!valid() || !book || task.current || !activeTrack(r, options) || document.hidden) return
    if (rows.length >= statusLimit && !rows.some((x) => sameTrack(x, r))) {
      say('本项目最多保留 8 条，先移除不需要的记录。')
      return
    }
    const ctl = new AbortController()
    currentKey.current = trackKey(r)
    task.current = ctl
    const ok = () => valid() && !ctl.signal.aborted && !document.hidden
    wait(r.doi)
    say('')
    preview(undefined)
    const runCurrent = async () => {
      const current = await readStatus(owner, page.p.id)
      if (!ok()) return
      if (current.revision !== book.revision) {
        load(current)
        say('其他页面的记录已变化，本次未查询。请重新核对。')
        return
      }
      if (mode === 'daily' && !current.rows.some((x) => sameTrack(x, r) && duePaper(x, Date.now())))
        return
      const prior = mode === 'subscribe' ? { ...r, daily: true } : r
      let next: StatusTrack
      if (file) {
        if (file.size > statusBytes) throw Error(sizeIssue)
        const facts = paperFacts(
          new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer()),
          r.doi,
        )
        next = receivedPaper(prior, facts, 'file', Date.now())
      } else {
        try {
          const facts = await lookupPaper(r.doi, ctl.signal)
          next = receivedPaper(prior, facts, 'api', Date.now())
        } catch (e) {
          if (!ok()) return
          next = failedPaper(prior, publicIssue(e), Date.now())
        }
      }
      if (!ok()) return
      await save(next, false, ctl)
      if (ok() && mode !== 'daily') {
        write('')
        toggle(true)
      }
    }
    try {
      // Re-read the subscription inside the lock. Another tab may have just refreshed or stopped it.
      if (!file && navigator.locks) {
        await navigator.locks.request(
          'shiwen-crossref-public-v1',
          { signal: ctl.signal },
          runCurrent,
        )
      } else await runCurrent()
    } catch (e) {
      if (ok()) say(file ? publicIssue(e) : '未能读取本机状态，已停止。')
    } finally {
      if (task.current === ctl) {
        task.current = undefined
        if (valid()) wait('')
      }
    }
  }
  useEffect(() => {
    if (!book || busy || ask || document.hidden || !navigator.onLine) return
    const due = visible.find(
      (r) => duePaper(r, now) && (paused.current.get(trackKey(r)) ?? 0) <= now,
    )
    if (!due) return
    const timer = setTimeout(() => void run(due, 'daily'), 2000)
    return () => clearTimeout(timer)
  }, [book, busy, ask, now])
  return (
    <section className="ps-watch">
      <button
        aria-label="论文状态复核"
        className="ps-toggle"
        aria-expanded={open}
        onClick={() => {
          toggle(!open)
          preview(undefined)
        }}
      >
        <BookOpenCheck />
        <span>
          <b>论文状态复核</b>
          <small>
            {risk ? risk + ' 条需核对' : '查公开 DOI 的更正与撤稿关联'} ·{' '}
            {visible.filter((x) => x.daily).length} 条订阅
          </small>
        </span>
        {open ? '收起' : '展开'}
      </button>
      {issue && <p role="status">{issue}</p>}
      {busy && (
        <p role="status">
          正在核对 {busy}　
          <button className="link" onClick={stop}>
            停止本次
          </button>
        </p>
      )}
      {open && book && (
        <>
          <small>
            仅在本机按项目保存。{owner === 'device' ? '访客共用此浏览器记录。' : ''}
            不会写入稿件、同步或发给团队。删除项目前请在此移除不需要的记录。
          </small>
          <Input
            label="公开 DOI"
            value={input}
            max={220}
            set={(v) => {
              write(v)
              preview(undefined)
            }}
            placeholder="10.1021/am300292v"
          />
          <label className="field">
            本地关联
            <select
              aria-label="本地关联"
              value={row}
              onChange={(e) => {
                link(e.target.value)
                preview(undefined)
              }}
            >
              {options.map((x) => (
                <option key={x.row} value={x.row}>
                  {x.label}
                </option>
              ))}
            </select>
          </label>
          {input && !doi && (
            <small>
              请填完整公开 DOI 或 https://doi.org/ 链接。不接受查询参数、片段及其他网址。
            </small>
          )}
          <div className="row wrap">
            <button className="outline" disabled={!doi || !!busy} onClick={() => preview(editing)}>
              预览查询
            </button>
            <label className="ps-file">
              导入公开元数据 JSON
              <input
                aria-label="导入公开元数据 JSON"
                type="file"
                accept="application/json,.json"
                disabled={!doi || !!busy}
                onChange={(e) => {
                  const file = e.target.files?.[0]
                  e.target.value = ''
                  if (file) void run(editing, 'file', file)
                }}
              />
            </label>
          </div>
          <small>
            可导入不超过 1 MiB 的 Crossref 单篇作品
            JSON。只提取题名、日期、标识与更新关系，不上传文件。
          </small>
          {ask && (
            <div className="ps-ask">
              <b>仅把下方公开 DOI 发给 Crossref</b>
              <code>{crossrefUrl(ask.doi)}</code>
              <span>本地保留　{options.find((x) => x.row === ask.row)?.label}</span>
              <small>
                来源会看到 IP
                和浏览器信息。不会发送项目、笔记、原文或账号。订阅后仅在本项目的材料对照页位于前台且联网时，每
                24 小时复核一次。离开会中止进行中的请求。
              </small>
              <button className="primary" disabled={!!busy} onClick={() => void run(ask, 'once')}>
                确认本次查询
              </button>
              {!ask.daily && (
                <button
                  className="outline"
                  disabled={!!busy}
                  onClick={() => void run(ask, 'subscribe')}
                >
                  确认查询并订阅每日复核
                </button>
              )}
              <button className="link" onClick={() => preview(undefined)}>
                取消查询
              </button>
            </div>
          )}
          {rows.map((r) => {
            const scope = options.find((o) => o.row === r.row && o.edition === r.edition)
            return (
              <article key={trackKey(r)} className="ps-paper">
                {scope ? (
                  <>
                    <b>{scope.label}</b>
                    <strong>{r.doi}</strong>
                    <small>
                      上次尝试 {time(r.attempt)}　在线成功 {time(r.success)}
                    </small>
                    <small>
                      {!r.daily
                        ? '未订阅'
                        : r.copies.length >= 20
                          ? '已暂停'
                          : '前台每日复核 · 下次不早于 ' + time(r.attempt + statusDay)}
                    </small>
                    {statusRisks(r, now).map((tip) => (
                      <b className="ps-warn" key={tip}>
                        {tip}
                      </b>
                    ))}
                    {r.copies.length > 0 && (
                      <Copies
                        key={r.copies[0].received}
                        {...{ r, page }}
                        choose={(x) => void save(choosePaper(r, x, Date.now()))}
                        busy={!!busy}
                      />
                    )}
                    <button
                      className="outline"
                      disabled={!!busy || r.copies.length >= 20}
                      onClick={() => {
                        write(r.doi)
                        link(r.row)
                        preview(r)
                        setTimeout(
                          () =>
                            document.querySelector('.ps-ask')?.scrollIntoView({ block: 'center' }),
                          0,
                        )
                      }}
                    >
                      {r.daily ? '手动复核' : '复核或订阅'}
                    </button>
                  </>
                ) : (
                  <small>原依据已变更、缺失或受限。已停查，不显示标识与记录。</small>
                )}
                {r.daily && (
                  <button
                    className="link"
                    disabled={!!busy}
                    onClick={() => void save({ ...r, daily: false })}
                  >
                    退订每日复核
                  </button>
                )}
                <button
                  className="link"
                  disabled={!!busy}
                  onClick={() => {
                    if (confirm('移除本机对此条的跟踪与全部快照？不会改稿件或删除原依据。'))
                      void save(r, true)
                  }}
                >
                  移除此条跟踪
                </button>
              </article>
            )
          })}
        </>
      )}
    </section>
  )
}
function EventItem({ item }: { item: PaperChange }) {
  return (
    <p>
      {eventText(item)} · {sourceText(item.source)} · {item.date || '日期未知'}
      <br />
      <Original doi={item.doi} />
    </p>
  )
}
function Copies({
  r,
  page,
  choose,
  busy,
}: {
  r: StatusTrack
  page: PageData
  choose: (x: number) => void
  busy: boolean
}) {
  const { lib } = useApp()
  const [selected, pick] = useState(r.copies[0].received)
  const [filter, search] = useState('')
  const selectedCopy = r.copies.find((c) => c.received === selected) ?? r.copies[0]
  const basis = r.copies.find((c) => c.received === r.chosen)
  const compare = basis && basis !== selectedCopy ? basis : r.copies.find((c) => c !== selectedCopy)
  const diff = compare ? differing(compare, selectedCopy) : undefined
  const affected = r.row !== projectScope ? withoutSource(page.p, page.d, lib.entries, r.row) : []
  const old =
    r.row !== projectScope
      ? page.d.versions.flatMap((v, i) =>
          withoutSource(page.p, page.d, lib.entries, r.row, v.draft).length ? [i + 1] : [],
        )
      : []
  const matches = (c: StatusCopy) =>
    !filter ||
    [new Date(c.received).toLocaleDateString('sv-SE'), ...c.changes.map((x) => x.date)].some((x) =>
      x.includes(filter),
    )
  return (
    <>
      <strong>{changeLabel(r.copies[0])}</strong>
      <small>
        新到记录需本人确认 · 当前基准 {time(r.chosen)} · 设置于 {time(r.decided)}
      </small>
      <details open={r.copies.length > 1}>
        <summary>历史与差异 · {r.copies.length} 版</summary>
        <input
          aria-label="按接收日或通知日期筛选"
          value={filter}
          placeholder="YYYY-MM-DD"
          onChange={(e) => search(e.target.value)}
          maxLength={10}
        />
        {r.copies.map(
          (s, i) =>
            matches(s) && (
              <button
                className="link"
                aria-pressed={selected === s.received}
                key={s.received}
                onClick={() => pick(s.received)}
              >
                查看第 {r.copies.length - i} 版 · {time(s.received)}
              </button>
            ),
        )}
        {!r.copies.some(matches) && <small>该日期没有记录，当前对照未变。</small>}
        {diff && (
          <p>
            与{compare === basis ? '所选基准' : '另一版'}相比 · 新增 {diff.incoming.length}{' '}
            条，未再列出 {diff.gone.length} 条{diff.label ? '，题名或发布日期变化' : ''}
          </p>
        )}
        {diff?.gone.map((x, i) => (
          <p key={i}>
            未再列出　{eventText(x)} · {x.doi}
          </p>
        ))}
      </details>
      <b>
        {selectedCopy === r.copies[0] ? '最近接收' : '历史快照'} ·{' '}
        {selectedCopy.source === 'api' ? 'Crossref 在线' : '本机文件 · 未验证'}
      </b>
      <span>{selectedCopy.title || '题名待核'}</span>
      <small>
        出版 {selectedCopy.published || '日期未知'}　索引 {time(selectedCopy.indexed)}　接收{' '}
        {time(selectedCopy.received)}
      </small>
      {selectedCopy.older && <small>这版索引可能早于先前记录。</small>}
      {selectedCopy.changes.map((x, i) => (
        <EventItem key={i} item={x} />
      ))}
      {!selectedCopy.changes.length && <p>元数据未列出更新关系，不足以证明无变化。</p>}
      <small>
        通知日期不代表生效日。具体原因、适用范围和是否撤销请核对出版方原文。查看在线元数据{' '}
        <Original doi={r.doi} />
      </small>
      {selectedCopy !== basis && (
        <button
          className="outline"
          disabled={busy}
          onClick={() => {
            if (confirm('只调整本机对照基准，不更改稿件、引用、权限或最新记录。确定切换？'))
              choose(selectedCopy.received)
          }}
        >
          {selectedCopy === r.copies[0] ? '确认用这版作对照' : '回退到这版对照'}
        </button>
      )}
      {r.row === projectScope ? (
        <small>限本项目，未指定引用依据。</small>
      ) : (
        <>
          <b>本项目待查 · {affected.length} 段</b>
          {affected.map((x) => (
            <button key={x.number} className="link" onClick={() => page.move('正文/' + x.part.id)}>
              核对第 {x.number} 段 ·{' '}
              {linksFor(x.part, page.d).some((y) => y.row === r.row)
                ? '直接引用'
                : '同上游或同原件'}
              {x.removed ? ' · 含统计图' : ''}
            </button>
          ))}
          {old.length > 0 && <small>曾用于历史版本 {old.join('、')}</small>}
        </>
      )}
    </>
  )
}
