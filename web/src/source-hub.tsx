import { useState } from 'react'
import { Star, Search, ArrowRight, ExternalLink, Plus, Download } from 'lucide-react'
import { Title, useApp, Input, Modal, download } from './ui.tsx'
import { day } from './model.ts'
import { subjects, chapterId, type Unit } from './hand.ts'
import {
  blankIndex,
  saveLink,
  safeAddress,
  conditions,
  unlistLink,
  markLink,
  warnings,
  type SchoolLink,
  type ResourceIndex,
} from './source-index.ts'
import {
  baseFilter,
  facets,
  resources,
  chapterFile,
  searchIntent,
  type Resource,
} from './sources.ts'
import { addReading, accessScope } from './source-reading.ts'
import { putTrail } from './trail.ts'
import './sources.css'

type Change = (edit: (d: ResourceIndex) => ResourceIndex) => Promise<boolean>
function Register({
  close,
  change,
  added,
}: {
  close: () => void
  change: Change
  added: () => void
}) {
  const { notice } = useApp()
  const [form, update] = useState<SchoolLink>(() => ({
    id: crypto.randomUUID(),
    title: '',
    url: '',
    scope: '',
    stamp: day(),
    language: '中文',
    book: '',
    price: '校内许可',
  }))
  const patch = (part: Partial<SchoolLink>) => update({ ...form, ...part })
  return (
    <Modal title="登记校内入口" onClose={close}>
      <div className="stack">
        <p>
          只存网址和说明，不自动打开或上传。不要填写含学号、口令、邀请码的链接。此目录仅保留在当前设备，不随备份导出。
        </p>
        <Input label="资源名" value={form.title} max={100} set={(title) => patch({ title })} />
        <Input
          label="院校、班级或适用范围"
          value={form.scope}
          max={100}
          set={(scope) => patch({ scope })}
        />
        <Input
          label="官方入口"
          value={form.url}
          max={380}
          set={(url) => patch({ url: url.trim() })}
          placeholder="https://library.example.edu/catalog"
        />
        {form.url && !safeAddress(form.url) && (
          <small>
            请使用 HTTPS 英文域名和普通路径，去掉参数、锚点、登录信息，或填写学校官网首页。
          </small>
        )}
        <label className="field">
          访问条件
          <select
            aria-label="访问条件"
            value={form.price}
            onChange={(e) => patch({ price: e.target.value as SchoolLink['price'] })}
          >
            {conditions.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        </label>
        <label className="field">
          主要语言
          <select
            aria-label="主要语言"
            value={form.language}
            onChange={(e) => patch({ language: e.target.value as SchoolLink['language'] })}
          >
            {['中文', '英文', '其他'].map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        </label>
        <label className="field">
          相关学科
          <select
            aria-label="相关学科"
            value={form.book}
            onChange={(e) => patch({ book: e.target.value })}
          >
            <option value="">不指定</option>
            {subjects.map((b) => (
              <option key={b.id} value={b.id}>
                {b.name}
              </option>
            ))}
          </select>
        </label>
        <button
          className="primary"
          disabled={!safeAddress(form.url) || !form.scope.trim() || !form.title.trim()}
          onClick={async () => {
            if (await change((d) => saveLink(d, form))) {
              notice('已登记本机入口，尚未验证内容。')
              added()
              close()
            }
          }}
        >
          仅保存入口
        </button>
      </div>
    </Modal>
  )
}
function ReadingChoice({ row, close }: { row: Resource; close: () => void }) {
  const { lib, go, save, notice } = useApp()
  const [route, choose] = useState(''),
    [saving, setSaving] = useState(false)
  const items = lib.growth.items
  const selected = items.find((t) => t.id === route)
  const used = selected?.steps.some((step) => step.unit === row.id)
  const full = !!selected && selected.steps.length >= 40 && !used
  const held = lib.hand.papers.some(
    (p) => !p.finished && p.rows.some((r) => chapterId(r.id) === row.id),
  )
  const unavailable = !!route && !selected
  async function accept() {
    if (saving || full || unavailable || held) return
    if (used) {
      go('paths/' + route)
      return
    }
    setSaving(true)
    const next = addReading(row, selected)
    try {
      const ok = await save((x) => {
        const current = x.growth.items.find((item) => item.id === route)
        if (route && (!current || current.updated !== selected?.updated))
          throw Error('路线有变，请重新选择')
        if (
          x.hand.papers.some((p) => !p.finished && p.rows.some((r) => chapterId(r.id) === row.id))
        )
          throw Error('本章需先交卷')
        const actual = current ? addReading(row, current) : next
        return { ...x, growth: putTrail(x.growth, actual) }
      })
      if (ok) {
        notice(selected ? '已追加到路线末尾，请按需要安排日期。' : '已建短读路线')
        go('paths/' + next.id)
      }
    } finally {
      setSaving(false)
    }
  }
  return (
    <Modal title="核对资料与去向" onClose={close}>
      <div className="stack">
        <strong>
          {row.scope} · {row.title}
        </strong>
        <p>
          {row.price} · {row.language} · {row.access} · 约 {row.minutes} 分钟
        </p>
        <small>{accessScope(row, held)}</small>
        <label className="field">
          目标路线
          <select aria-label="目标路线" value={route} onChange={(e) => choose(e.target.value)}>
            <option value="">新建今日短读路线</option>
            {items.map((t, i) => (
              <option key={t.id} value={t.id}>
                {i + 1}. {t.goal} · {t.term}
              </option>
            ))}
          </select>
        </label>
        {selected && (
          <small>
            {used
              ? '路线已有本章，已保留原进度。'
              : full
                ? '这条路线已有 40 步，请换一条路线。'
                : '只追加本章，日期留待安排。原有步骤、日期和证明均保留。'}
          </small>
        )}
        <button
          className="primary"
          onClick={accept}
          disabled={saving || full || unavailable || held}
        >
          {used ? '查看已有步骤' : '核对后加入路线'}
        </button>
      </div>
    </Modal>
  )
}

export function Handout({ u }: { u: Unit }) {
  const { lib } = useApp()
  const held = lib.hand.papers.some(
    (p) => !p.finished && p.rows.some((x) => chapterId(x.id) === u.id),
  )
  return (
    <button
      className="link"
      disabled={held}
      onClick={() =>
        download(
          new Blob(['\uFEFF', chapterFile(u)], { type: 'text/plain;charset=utf-8' }),
          '拾问-' + u.topic + '.txt',
        )
      }
    >
      <Download />
      {held ? '交卷后再下载本章解析' : '下载讲义与解析 TXT'}
    </button>
  )
}
export default function SourceHub() {
  const { lib, save, go } = useApp()
  const [q, set] = useState(''),
    [filter, view] = useState(baseFilter),
    [editing, create] = useState(false),
    [limit, more] = useState(14)
  const [chosen, pick] = useState<Resource>()
  const index = lib.sourceIndex ?? blankIndex()
  const patch = (v: Partial<typeof baseFilter>) => {
    view({ ...filter, ...v })
    more(14)
  }
  const intent = searchIntent(q, filter)
  const held = new Set(
    lib.hand.papers.filter((p) => !p.finished).flatMap((p) => p.rows.map((r) => chapterId(r.id))),
  )
  const rows = resources(index, lib.entries, q, filter, held)
  const change: Change = (edit) =>
    save((l) => ({ ...l, sourceIndex: edit(l.sourceIndex ?? blankIndex()) }))
  function open(url: string) {
    const host = new URL(url).hostname
    if (
      confirm('将离开拾问前往 ' + host + '。访问会向对方网站发送请求。请核对域名、登录要求和费用。')
    )
      window.open(url, '_blank', 'noopener,noreferrer')
  }
  return (
    <div className="hub stack">
      <Title title="跨库找资料" back="resources" subtitle="搜本机目录 · 搜索词留在当前页面">
        <button className="outline" onClick={() => create(true)}>
          <Plus />
          校内入口
        </button>
      </Title>
      <label className="hub-search">
        <Search />
        <input
          aria-label="跨库关键词"
          type="search"
          value={q}
          onChange={(ev) => {
            set(ev.target.value)
            more(14)
          }}
          autoComplete="off"
          placeholder="如 回归入门、节拍、访谈"
          maxLength={80}
        />
      </label>
      <div className="hub-kind">
        {facets.map((t) => (
          <button key={t} aria-pressed={filter.type === t} onClick={() => patch({ type: t })}>
            {t}
          </button>
        ))}
      </div>
      <div className="hub-filters">
        {(
          [
            ['zh', '中文'],
            ['practice', '带练习'],
            ['save', '可下载'],
            ['ten', '十分钟内'],
            ['pin', '仅书签'],
          ] as const
        ).map(([k, t]) => (
          <label key={k}>
            <input
              type="checkbox"
              checked={intent.effective[k]}
              onChange={(e) => {
                if (intent.labels) set(intent.topic)
                patch({ ...intent.effective, [k]: e.target.checked })
              }}
            />
            {t}
          </label>
        ))}
      </div>
      <small>
        {intent.labels && <strong>搜索词已限定 · {intent.labels}。调整勾选会保留主题。 </strong>}
        {intent.effective.save && held.size > 0 && '可下载结果已排除尚未交卷的章节。 '}
        时长按每分钟 180 字加 1
        分钟估算，不含答题。外链只存入口，未收录第三方全文。个人资料在输入关键词或选择“个人”后列出。
      </small>
      <div className="spread">
        <b>找到 {rows.length} 条</b>
        <button
          className="link"
          onClick={() => {
            view(baseFilter)
            set('')
            more(14)
          }}
        >
          重置筛选
        </button>
      </div>
      {!rows.length && (
        <div className="stack">
          <p>
            {filter.type === '校内' && !index.links.length
              ? '还没有登记校内入口。用右上角保存本校图书馆或课程主页。'
              : '当前目录没有符合全部条件的条目。取消下载或时长限制，也可查看外部入口。'}
          </p>
          <button className="outline" onClick={() => go('recall')}>
            在原句、长文与字幕里找
          </button>
        </div>
      )}
      <div className="hub-items">
        {rows.slice(0, limit).map((r) => {
          const pinned = index.pins.includes(r.id)
          const issue = index.flags.find((x) => x.id === r.id)
          return (
            <article key={r.id} className="hub-item">
              <div className="hub-lead">
                <div>
                  <small>
                    {r.source} · {r.scope}
                  </small>
                  <h3>{r.title}</h3>
                </div>
                {r.entry ? null : (
                  <button
                    className="icon"
                    aria-label={(pinned ? '取消书签 ' : '加书签 ') + r.title}
                    aria-pressed={pinned}
                    onClick={() =>
                      change((d) => ({
                        ...d,
                        pins: d.pins.includes(r.id)
                          ? d.pins.filter((k) => k !== r.id)
                          : [...d.pins, r.id],
                      }))
                    }
                  >
                    <Star fill={pinned ? 'currentColor' : 'none'} />
                  </button>
                )}
              </div>
              <p>
                {r.language} · {r.price} · {r.access}
                {r.minutes ? ' · 约 ' + r.minutes + ' 分钟' : ''}
              </p>
              <small>{accessScope(r, held.has(r.id))}</small>
              {r.url && (
                <small>
                  {new URL(r.url).hostname} · {r.stamp}{' '}
                  {r.source === '外部' ? '核对入口' : '本人登记'}
                </small>
              )}
              {issue && (
                <strong>
                  本人标记 · {issue.label} · {issue.stamp}
                </strong>
              )}
              <div className="hub-actions">
                {r.unit ? (
                  <button className="link" onClick={() => go('reader/' + r.id)}>
                    读本章 <ArrowRight />
                  </button>
                ) : r.url ? (
                  <button className="link" onClick={() => open(r.url!)}>
                    访问入口 <ExternalLink />
                  </button>
                ) : (
                  <button className="link" onClick={() => go('item/' + r.entry)}>
                    查看本人原件 <ArrowRight />
                  </button>
                )}
                {r.unit && !held.has(r.id) && (
                  <button className="link" onClick={() => pick(r)}>
                    加入路线
                  </button>
                )}
                {r.book && (
                  <button className="link" onClick={() => go('paths/new-' + r.book)}>
                    规划该科路线
                  </button>
                )}
                {r.id === 'rprob5' && (
                  <button className="link" onClick={() => go('labs')}>
                    去做双时段观察
                  </button>
                )}
              </div>
              {r.url && (
                <details>
                  <summary>记录访问情况</summary>
                  <small>只在这台设备标记，不代表其他同学的访问权限。未提交给站点或学校。</small>
                  <div className="hub-actions">
                    {warnings.map((t) => (
                      <button
                        key={t}
                        className={issue?.label === t ? 'primary' : 'outline'}
                        onClick={() => change((d) => markLink(d, r.id, t))}
                      >
                        {t}
                      </button>
                    ))}
                    {issue && (
                      <button className="link" onClick={() => change((d) => markLink(d, r.id))}>
                        取消标记
                      </button>
                    )}
                    {r.source === '校内' && (
                      <button
                        className="link"
                        onClick={() => {
                          if (confirm('从本机移除此入口与标记？不影响校内原件。'))
                            void change((d) => unlistLink(d, r.id))
                        }}
                      >
                        移除入口
                      </button>
                    )}
                  </div>
                </details>
              )}
            </article>
          )
        })}
      </div>
      {limit < rows.length && (
        <button className="outline" onClick={() => more(limit + 14)}>
          再看 14 条
        </button>
      )}
      {chosen && <ReadingChoice row={chosen} close={() => pick(undefined)} />}
      {editing && (
        <Register
          close={() => create(false)}
          change={change}
          added={() => {
            set('')
            view({ ...baseFilter, type: '校内' })
            more(14)
          }}
        />
      )}
    </div>
  )
}
