import { useEffect, useMemo, useState } from 'react'
import { Search } from 'lucide-react'
import dataUrl from '../../resources/degree-directory.json?url'
import { Banner, Input } from './ui.tsx'
import { type Degree } from './degree.ts'
import {
  type Target,
  type DegreeDirectory,
  degreeDirectory,
  lookupDirectory,
  chosenName,
} from './degree-directory.ts'

export function DegreeChooser({
  d,
  change,
}: {
  d: Degree
  change: (part: Partial<Degree>) => void
}) {
  const [target, choose] = useState<Target>()
  return (
    <>
      <div className="row wrap">
        {(['school', 'major'] as const).map((k) => (
          <button
            key={k}
            className="outline"
            aria-pressed={target === k}
            onClick={() => choose(k === target ? undefined : k)}
          >
            <Search />
            {k === 'school' ? '查院校目录' : '查专业目录'}
          </button>
        ))}
      </div>
      {target && (
        <DirectorySearch
          key={JSON.stringify([target, d[target], d.alias])}
          target={target}
          d={d}
          close={() => choose(undefined)}
          apply={(part) => {
            change(part)
            choose(undefined)
          }}
        />
      )}
    </>
  )
}

function DirectorySearch({
  d,
  target,
  close,
  apply,
}: {
  d: Degree
  target: Target
  close: () => void
  apply: (part: Partial<Degree>) => void
}) {
  const school = target === 'school'
  const [data, put] = useState<DegreeDirectory>()
  const [issue, say] = useState(false)
  const [query, find] = useState(school ? d.school || d.alias : d.major.split('（')[0])
  const [level, filter] = useState('')
  const [limit, more] = useState(6)
  const [selected, pick] = useState('')
  const [keep, retain] = useState(false)
  useEffect(() => {
    const abort = new AbortController()
    fetch(dataUrl, { signal: abort.signal, credentials: 'omit' })
      .then(async (res) => {
        if (!res.ok) throw Error()
        return degreeDirectory.parse(await res.json())
      })
      .then((g) => {
        if (!abort.signal.aborted) put(g)
      })
      .catch(() => {
        if (!abort.signal.aborted) say(true)
      })
    return () => abort.abort()
  }, [])
  const matches = useMemo(
    () => (data ? lookupDirectory(data, target, query, level) : []),
    [data, target, query, level],
  )
  const selectedRow = matches.find((x) => x.code === selected)
  const groups = data?.groups.filter((g) => g.kind === target) ?? []
  function reset() {
    more(6)
    pick('')
    retain(false)
  }
  const former = d[target].trim()
  const suggested = selectedRow ? chosenName(selectedRow) : ''
  const alias = [d.alias.trim(), former].filter((x, i, v) => x && v.indexOf(x) === i).join(' ')
  const keepable = school ? former !== suggested && !!alias : !!former && former !== suggested
  const save = keep && keepable
  const value = school ? suggested : suggested + (save ? ' · ' + former : '')
  const valid = value.length <= 120 && (!save || !school || alias.length <= 120)
  return (
    <section className="degree-directory">
      <div className="spread">
        <h3>{school ? '核对院校' : '核对专业与层次'}</h3>
        <button className="link" onClick={close}>
          收起目录
        </button>
      </div>
      <small>
        按教育部公开目录在本机查询。
        {school ? '名单未含港澳台。' : '只核对名称和层次，无法据此推断某校开设该专业。'}
        没有匹配项也可以直接手填。
      </small>
      {issue ? (
        <Banner>无法加载本机目录。请直接使用上方表单填写。</Banner>
      ) : !data ? (
        <p role="status">正在打开目录…</p>
      ) : (
        <>
          <Input
            label={school ? '搜索校名或学校标识码' : '搜索专业名或专业代码'}
            value={query}
            max={120}
            set={(v) => {
              find(v)
              reset()
            }}
          />
          <label className="field">
            筛选办学或专业层次
            <select
              aria-label="筛选办学或专业层次"
              value={level}
              onChange={(e) => {
                filter(e.target.value)
                reset()
              }}
            >
              <option value="">全部层次</option>
              {[...new Set(groups.flatMap((g) => g.rows.map((x) => x[2])))].map((k) => (
                <option key={k}>{k}</option>
              ))}
            </select>
          </label>
          <small role="status">
            {matches.length} 个候选 · 共收录 {groups.reduce((n, g) => n + g.rows.length, 0)} 条
          </small>
          {matches.length === 0 && (
            <p>请改查正式名称、完整代码或名称中的关键字。异名和方向请自己核对。</p>
          )}
          {matches.slice(0, limit).map((item) => (
            <div key={item.code}>
              <button
                className="degree-choice"
                aria-label={'核对 ' + item.name + ' ' + item.code}
                aria-pressed={item.code === selected}
                onClick={() => {
                  pick(item.code === selected ? '' : item.code)
                  retain(false)
                }}
              >
                <b>{item.name}</b>
                <span>
                  {item.code}　{item.level}
                </span>
                <small>
                  {item.reason} · {item.group.edition}
                  {item.legacy ? ' · 原代码 ' + item.legacy : ''}
                </small>
                {item.relation && <small>{item.relation}</small>}
              </button>
              {item === selectedRow && (
                <div className="degree-confirm stack">
                  <small>准备将「{school ? '学校' : '专业与方向'}」填为</small>
                  <b>{value}</b>
                  <small>
                    <a href={item.group.link} target="_blank" rel="noreferrer">
                      核对《{item.group.name}》 · {item.group.edition} ↗
                    </a>
                  </small>
                  {item.relation && item.group.prior && (
                    <small>
                      原专业可能对应多个现行类别，不能据此互认学分。
                      <a href={item.group.prior.link} target="_blank" rel="noreferrer">
                        核对《{item.group.prior.name}》 · {item.group.prior.edition} ↗
                      </a>
                    </small>
                  )}
                  {keepable && (
                    <>
                      <small>现有内容　{school ? alias : former}</small>
                      {school && d.alias.trim() && (
                        <small>换校会清空原别称。请仅在确认同校时保留。</small>
                      )}
                      <label className="check">
                        <input
                          type="checkbox"
                          checked={save}
                          onChange={(e) => retain(e.target.checked)}
                        />
                        {school
                          ? '我确认是同一学校，保留原名为别称'
                          : '我确认属于此专业，保留原方向'}
                      </label>
                    </>
                  )}
                  {!valid && <small>合并后超过 120 字，请先缩短原内容。</small>}
                  <button
                    className="primary"
                    disabled={!valid}
                    onClick={() =>
                      apply(
                        school
                          ? {
                              school: value,
                              alias: former === suggested ? d.alias : save ? alias : '',
                            }
                          : { major: value },
                      )
                    }
                  >
                    {school ? '确认使用这个校名' : '确认使用这个专业'}
                  </button>
                </div>
              )}
            </div>
          ))}
          {limit < matches.length && (
            <button className="link" onClick={() => more(limit + 12)}>
              再看 12 条
            </button>
          )}
          <details>
            <summary>范围与时间</summary>
            {groups.map((g) => (
              <p key={g.id}>
                <a href={g.link} target="_blank" rel="noreferrer">
                  {g.name} ↗
                </a>{' '}
                · {g.edition} · {g.rows.length} 条
              </p>
            ))}
            <small>
              目录快照仅供检索。简称按字序提出候选，不直接合并。不同年份的更名、招生、班级和学分均需本人另核。
            </small>
          </details>
        </>
      )}
    </section>
  )
}
