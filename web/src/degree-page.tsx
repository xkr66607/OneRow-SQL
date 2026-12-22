import { useRef, useState } from 'react'
import {
  ArrowRight,
  ChevronRight,
  Download,
  FileText,
  LockKeyhole,
  School,
  UnlockKeyhole,
} from 'lucide-react'
import { Title, Banner, Modal, Input, download, useApp, usePrevent } from './ui.tsx'
import {
  type Degree,
  type DegreeProof,
  joinedProofs,
  retainedProofs,
  type Offering,
  alternative,
  carryGrades,
  clearDegree,
  common,
  keepDegree,
  parseDegree,
  pts,
  rank,
  startDegree,
} from './degree.ts'
import { DegreePdf } from './degree-pdf.tsx'
import { DegreeChooser } from './degree-chooser.tsx'
import './degree.css'

const sheets = [
  ['rules', '培养要求', '必修,28.5,培养方案第3页', '类别，所需学分，依据'],
  [
    'earned',
    '已修成绩',
    'M1,微积分,3,必修,已确认,成绩单第2页',
    '代码，课程，学分，类别，状态，依据，认定代码（选填）',
  ],
  [
    'offers',
    '学期开课',
    'S1,统计学,3,必修,张老师,周一08:00-09:40单,本部,M1,报告,开课表3页,可选,抽样+编程,甲班 B102',
    '代码，课程，学分，类别，教师，时段，校区，先修代码，考核，依据，开放状态，章节（选填），班号及地点（选填）',
  ],
] as const
type Sheet = (typeof sheets)[number][0]
function name(d: Degree) {
  return d.school + ' · ' + d.cohort + ' · ' + d.major + ' · ' + d.term
}
function SubjectSelect({
  items,
  current,
  change,
  title,
}: {
  items: Offering[]
  current: string
  change: (k: string) => void
  title: string
}) {
  return (
    <label className="field">
      {title}
      <select aria-label={title} value={current} onChange={(e) => change(e.target.value)}>
        {items.map((x) => (
          <option key={x.id} value={x.id}>
            {x.label} · {x.teacher} {x.section} · {x.code}
          </option>
        ))}
      </select>
    </label>
  )
}
function DegreeForm({ v, close, fork = false }: { v: Degree; close: () => void; fork?: boolean }) {
  const { save, notice, block, go } = useApp()
  const [origin] = useState(v)
  const [d, write] = useState<Degree>(() =>
    fork
      ? {
          ...v,
          id: crypto.randomUUID(),
          locked: [],
          pdf: [],
          earned: '',
          offers: '',
          rules: '',
          term: '',
        }
      : v,
  )
  const [tab, choose] = useState<Sheet>('rules'),
    [busy, wait] = useState(false),
    [err, say] = useState('')
  const [_, label, placeholder, names] = sheets.find((x) => x[0] === tab)!
  const report = parseDegree(d)
  const ok =
    d.school.trim() &&
    d.major.trim() &&
    d.term.trim() &&
    d.cohort.trim() &&
    (report.rules.length > 0 || report.offers.length > 0 || report.credits.length > 0) &&
    !report.errors.length
  const [dirty, edited] = useState(false)
  usePrevent(dirty ? '这份个人方案还没保存。离开并放弃修改吗？' : '')
  function set(part: Partial<Degree>) {
    edited(true)
    write((previous) => ({ ...previous, ...part }))
    say('')
  }
  const last = useRef<number>(0)
  function change(value: string) {
    last.current++
    set({ [tab]: value })
  }
  async function read(file?: File) {
    if (!file) return
    const token = ++last.current
    try {
      if (file.size > 90003) throw Error()
      const value = new TextDecoder('utf-8', { fatal: true })
        .decode(await file.arrayBuffer())
        .replace(/\r\n?/g, '\n')
      if (!value.trim() || value.includes('\0') || value.length > 30000) throw Error()
      if (token === last.current) {
        const body = [d[tab].trimEnd(), value.trimEnd()].filter(Boolean).join('\n')
        if (body.length > 30000) throw Error()
        change(body)
      }
    } catch {
      say('请选 UTF-8 的 TXT、CSV 或 TSV，每类合并后不超过三万字。')
    }
  }
  async function finish() {
    if (!ok || busy) return
    wait(true)
    const next = {
      ...d,
      pdf: retainedProofs(origin, d),
      locked: d.locked.filter((id) => report.offers.some((x) => x.id === id && !x.enrolled)),
    }
    const good = await save((s) => {
      if (fork && s.degrees.list.find((p) => p.id === origin.id)?.updated !== origin.updated)
        throw Error('原方案已有变更，请重新打开核对。')
      return { ...s, degrees: keepDegree(s.degrees, next) }
    })
    if (good) {
      block('')
      notice('已保存个人方案，未向学校提交')
      close()
      go('degree/' + next.id)
    } else wait(false)
  }
  return (
    <Modal
      wide
      title={fork ? '新建另一届或方向' : '核对本人方案'}
      onClose={() => {
        if (!dirty || window.confirm('放弃尚未保存的方案？')) {
          block('')
          close()
        }
      }}
    >
      <div className="stack degree-edit">
        {fork && (
          <Banner>
            只带入学校和方向信息，原方案不变。转专业可复制旧成绩，清空旧认定代码，逐项等待学校确认。
          </Banner>
        )}
        {fork && origin.earned.trim() && !d.earned.trim() && (
          <button
            className="outline"
            disabled={busy}
            onClick={() => {
              last.current++
              const old = carryGrades(origin)
              if (old.length > 30000) {
                say('带入后成绩超过三万字，请分批核对。')
                return
              }
              set({ earned: old })
              choose('earned')
            }}
          >
            转专业 · 带入待核成绩
          </button>
        )}
        <div className="degree-fields">
          {(
            [
              ['school', '学校'],
              ['alias', '校名别称'],
              ['cohort', '入学届别'],
              ['major', '专业与方向'],
              ['campus', '校区'],
              ['term', '目标学期'],
            ] as const
          ).map(([k, label]) => (
            <Input key={k} label={label} value={d[k]} set={(s) => set({ [k]: s })} max={120} />
          ))}
        </div>
        <DegreeChooser d={d} change={set} />
        <div className="seat-tabs">
          {sheets.map(([k, name]) => (
            <button key={k} aria-pressed={k === tab} onClick={() => choose(k)}>
              {name}
            </button>
          ))}
        </div>
        <p>
          每行一条，按下列顺序从表格粘贴，或用逗号分列。个人方案和成绩文本随加密学习库同步，仅支持同平台恢复。导入文件本身不随方案上传。请先去掉姓名和学号。
        </p>
        <small>{names}</small>
        <Input
          label={label + '数据'}
          value={d[tab]}
          set={change}
          multi={6}
          max={30000}
          placeholder={placeholder}
        />
        {tab === 'earned' && (
          <small>
            只计入状态为“已确认”、有依据且类别明确的学分。重修和已获互认的课程使用同一认定代码，尚未确认的标“待核实”。
          </small>
        )}
        {tab === 'offers' && (
          <small>
            开放状态填“可选”。按本人录取单填写“已录取”并附依据，自动占用上课时间，不计已修学分。无先修填
            -，多项用 + 隔开。
            <br />
            例如周一08:00-09:40单[1-16;停3/7]+周日10:00-11:00[3] 表示 1 到 16 周单周上课，第 3、7
            周停课，第 3 周周日补课。省略周次表示整学期。
          </small>
        )}
        <details>
          <summary>按列填一行</summary>
          <Cells
            key={tab}
            names={names}
            append={(line) => change([d[tab].trimEnd(), line].filter(Boolean).join('\n'))}
          />
        </details>
        <label className="field">
          从文件追加到{label}
          <input
            aria-label={'从文件追加到' + label}
            type="file"
            accept=".txt,.tsv,.csv"
            onChange={(ev) => {
              void read(ev.target.files?.[0])
              ev.target.value = ''
            }}
          />
        </label>
        <button
          className="link"
          onClick={() =>
            download(
              new Blob(
                [
                  '#' +
                    names.replaceAll('，', '\t') +
                    '\n#' +
                    placeholder.replaceAll(',', '\t') +
                    '\n',
                ],
                { type: 'text/tab-separated-values;charset=utf-8' },
              ),
              '拾问-' + label + '-空表.tsv',
            )
          }
        >
          <Download />
          下载本页空表
        </button>
        <small>
          编辑届别、校区、学校、专业或学期会清除本方案的原件页码关联，改动原行则只解除相应行的关联。支持简单
          CSV 和制表符，单元格内不要再用逗号、制表符或换行。每类最多 400 行。以 #
          开头的说明行会被忽略。
        </small>
        {err && <Banner tone="warn">{err}</Banner>}
        {report.errors.slice(0, 4).map((x) => (
          <Banner key={x} tone="warn">
            {x}
          </Banner>
        ))}
        {report.warnings.map((v) => (
          <small key={v}>{v}</small>
        ))}
        <strong>
          要求 {report.rules.length} 类 · 成绩 {report.credits.length} 条 · 班级{' '}
          {report.offers.length} 个
        </strong>
        <button className="primary" disabled={busy || !ok} onClick={finish}>
          保存个人方案
        </button>
      </div>
    </Modal>
  )
}
function Cells({ names, append }: { names: string; append: (row: string) => void }) {
  const cols = names.split('，')
  const [v, type] = useState(cols.map(() => ''))
  return (
    <>
      <div className="degree-fields">
        {cols.map((x, i) => (
          <Input
            label={'填 ' + x}
            key={x}
            value={v[i]}
            set={(value) => type(v.map((s, j) => (i === j ? value : s)))}
            max={160}
          />
        ))}
      </div>
      <button
        className="outline"
        disabled={!v[0].trim() || v.some((x) => /[\t\r\n]/.test(x))}
        onClick={() => {
          append(v.join('\t'))
          type(cols.map(() => ''))
        }}
      >
        添到表中
      </button>
    </>
  )
}
function Compare({ d, rows }: { d: Degree; rows: Offering[] }) {
  const { lib } = useApp()
  const choices = lib.degrees.list.filter((t) => t.id !== d.id && parseDegree(t).offers.length)
  const [other, pick] = useState(''),
    [a, first] = useState(''),
    [b, second] = useState('')
  if (!rows.length || !choices.length)
    return <Banner>两份个人方案各有至少一门开课记录后，可以对比章节。成绩与日程保持分开。</Banner>
  const right = choices.find((x) => x.id === other) || choices[0]
  const theirs = parseDegree(right).offers
  const p = rows.find((x) => x.id === a) || rows[0],
    q = theirs.find((x) => x.id === b) || theirs[0]
  const delta = common(p, q)
  return (
    <div className="stack">
      <h2>只比课程覆盖，不换算学分</h2>
      <p>{name(d)}</p>
      <SubjectSelect items={rows} current={p.id} change={first} title="本方案课程" />
      <label className="field">
        另一份方案
        <select
          aria-label="另一份方案"
          value={right.id}
          onChange={(e) => {
            pick(e.target.value)
            second('')
          }}
        >
          {choices.map((x) => (
            <option key={x.id} value={x.id}>
              {name(x)}
            </option>
          ))}
        </select>
      </label>
      <SubjectSelect items={theirs} current={q.id} change={second} title="对方课程" />
      <h3>共同章节</h3>
      <p>{delta.shared.join('、') || '没有同名章节，请核对大纲。'}</p>
      <div className="degree-fields">
        {[p, q].map((x, i) => (
          <article className="scope-note" key={i}>
            <b>
              {x.label} · {x.teacher}
              {x.section ? ' · ' + x.section : ''}
            </b>
            <p>独有　{(i ? delta.right : delta.left).join('、') || '未列出'}</p>
            <small>
              考核 {x.exam || '待核'} · 依据 {x.source || '待补'}
            </small>
          </article>
        ))}
      </div>
      <small>仅按本人提供的章节名称匹配。内容深度、实验要求和可否互认，请向学校核实。</small>
    </div>
  )
}

function SourceRow({
  name,
  row,
  d,
  sheet,
  source,
  change,
}: {
  name: string
  row: number
  d: Degree
  sheet: Sheet
  source: string
  change: (p: Partial<Degree>) => Promise<boolean>
}) {
  const [open, view] = useState(false)
  const ref = d.pdf?.find((p) => p.sheet === sheet && p.row === row)
  const line = d[sheet].split(/\r?\n/)[row - 1] || ''
  async function set(proof?: DegreeProof) {
    if (await change({ pdf: joinedProofs(d, sheet, row, proof) })) view(false)
  }
  return (
    <details className="degree-source">
      <summary>
        核对{name}第 {row} 行
      </summary>
      <p>{line}</p>
      <small>
        {ref
          ? '已记住本人核对的 PDF 第 ' + ref.page + ' 页，每次查看请重选原件。'
          : '导入原行。请按所填页码或条目对照学校原件。'}
      </small>
      <button className="link" onClick={() => view(true)}>
        打开{name}第 {row} 行 PDF 核对
      </button>
      {open && (
        <DegreePdf
          key={d.id + '-' + d.updated}
          title={name + '第 ' + row + ' 行'}
          line={line}
          sheet={sheet}
          row={row}
          source={source}
          reference={ref}
          change={set}
          close={() => view(false)}
        />
      )}
    </details>
  )
}

function Audit({ d }: { d: Degree }) {
  const { go, save, notice } = useApp()
  const [tab, view] = useState('学分核对')
  const [editing, form] = useState(''),
    [search, type] = useState(d.focus)
  const [pending, set] = useState(false),
    [limit, more] = useState(30)
  const [fixed, only] = useState(false),
    [preview, pick] = useState<string[]>([])
  const report = parseDegree(d)
  const rows = rank(d, report)
  const valid = rows.filter((r) => !r.lock && !r.x.enrolled && r.why.length === 0)
  const admitted = rows.filter((r) => r.x.enrolled)
  const pendingApproval = report.credits.filter((x) => x.form !== '已确认')
  const [waitingOnly, onlyWaiting] = useState(false)
  const marks = waitingOnly ? pendingApproval : report.credits
  async function change(patch: Partial<Degree>) {
    if (pending) return false
    set(true)
    const ok = await save((s) => ({
      ...s,
      degrees: keepDegree(s.degrees, { ...d, ...patch }),
    }))
    set(false)
    return ok
  }
  function close() {
    form('')
  }
  function plan() {
    const keys = alternative(d, report)
    pick(keys)
    form('plan')
  }
  return (
    <section className="stack">
      <header className="degree-title">
        <small>
          {d.school}　/　{d.campus || '未定校区'}　/　{d.cohort}
        </small>
        <h2>
          {d.major} · {d.term}
        </h2>
        <div className="row wrap">
          <button onClick={() => form('edit')}>修正本方案</button>
          <button onClick={() => form('fork')}>另一届或方向</button>
        </div>
      </header>
      <div className="seat-tabs">
        {['学分核对', '选课推演', '跨校对照'].map((x) => (
          <button
            key={x}
            aria-pressed={tab === x}
            onClick={() => {
              view(x)
              more(30)
            }}
          >
            {x}
          </button>
        ))}
      </div>
      {report.errors.map((x, i) => (
        <Banner key={i} tone="warn">
          {x}
        </Banner>
      ))}
      {report.warnings.map((x, i) => (
        <small key={i}>{x}</small>
      ))}
      {tab === '学分核对' ? (
        <>
          {report.rules.map((r) => (
            <div key={r.group} className="credit-row">
              <div className="spread">
                <b>
                  {r.group} · {pts(r.got)} / {pts(r.required)} 学分
                </b>
                <span>差 {pts(r.missing)} 学分</span>
              </div>
              <progress value={Math.min(r.got, r.required)} max={r.required || 1} />
              <small>
                要求第 {r.row} 行 · {r.source}
              </small>
              <SourceRow
                name="要求"
                row={r.row}
                d={d}
                sheet="rules"
                source={r.source}
                change={change}
              />
            </div>
          ))}
          <h3>
            列入计算 {report.credits.filter((x) => x.accepted).length} 条 · 待核或重复{' '}
            {report.credits.filter((x) => !x.accepted).length} 条
          </h3>
          {(pendingApproval.length > 0 || waitingOnly) && (
            <label className="check">
              <input
                type="checkbox"
                checked={waitingOnly}
                onChange={(e) => {
                  onlyWaiting(e.target.checked)
                  more(30)
                }}
              />
              只看待校方确认 {pendingApproval.length} 条 · 均未计入
            </label>
          )}
          {marks.slice(0, limit).map((y) => (
            <article className="degree-mark" key={y.row}>
              <small>
                成绩第 {y.row} 行 · {y.code}
                {y.key !== y.code ? ' → ' + y.key : ''}　{y.group}
              </small>
              <b>
                {y.label}　{pts(y.value)} 学分
              </b>
              <span className={y.accepted ? 'good' : 'warn'}>
                {y.flags.join(' · ') || '已按本人提供的依据计入'}
              </span>
              <small>{y.source || '缺少依据'}</small>
              <SourceRow
                name="成绩"
                row={y.row}
                d={d}
                sheet="earned"
                source={y.source}
                change={change}
              />
            </article>
          ))}
          {marks.length > limit && (
            <button className="link" onClick={() => more(limit + 30)}>
              再看 30 条
            </button>
          )}
          <small>
            相同认定代码和学分类别只计一次，跨组或学分数不一致则先不计。差额只反映已填要求，毕业与互认请以学校答复为准。
          </small>
        </>
      ) : tab === '选课推演' ? (
        <>
          <div className="task-part">
            <Input label="兴趣或目标" value={search} set={type} max={120} placeholder="抽样 编程" />
            <button
              className="outline"
              disabled={pending}
              onClick={() => change({ focus: search })}
            >
              重新排序
            </button>
          </div>
          <p>
            按本人录取记录占用 {admitted.length}{' '}
            门。固定只表示拟选，试排按冲突、兴趣和待补学分排列。
          </p>
          {d.focus !== search && <small>先重新排序，应用新兴趣。</small>}
          <div className="spread">
            <label className="check">
              <input type="checkbox" checked={fixed} onChange={(e) => only(e.target.checked)} />
              仅看固定 {d.locked.length} 门
            </label>
            <button
              className="primary"
              disabled={!rows.length || pending || d.focus !== search}
              onClick={plan}
            >
              试排组合
            </button>
          </div>
          {!valid.length && rows.some((v) => !v.lock && !v.x.enrolled) && (
            <Banner tone="warn">
              没有可直接加的班级。先看排在前面的待核条件，或松开已固定班次。
            </Banner>
          )}
          {!rows.length && <Banner>还没有开课表。在“修正本方案”里补上学期开课。</Banner>}
          <div className="offering-list">
            {rows
              .filter((v) => !fixed || v.lock)
              .slice(0, limit)
              .map(({ x, lock, why, interest, useful }) => (
                <article className={'offer-cell' + (lock ? ' pinned' : '')} key={x.id}>
                  <div className="spread">
                    <h3>
                      {x.label} · {x.teacher}
                      {x.section ? ' · ' + x.section : ''}
                    </h3>
                    {x.enrolled ? (
                      <strong className="good">本人录取记录</strong>
                    ) : (
                      <button
                        className="link"
                        aria-label={(
                          (lock ? '松开' : '固定') +
                          x.label +
                          ' ' +
                          x.teacher +
                          ' ' +
                          x.section
                        ).trim()}
                        disabled={pending || (!lock && d.locked.length >= 150)}
                        onClick={async () => {
                          if (
                            await change({
                              locked: lock
                                ? d.locked.filter((v) => v !== x.id)
                                : [...d.locked, x.id],
                            })
                          )
                            notice(lock ? '已松开固定' : '已加入个人拟选，未提交选课。')
                        }}
                      >
                        {lock ? (
                          <>
                            <UnlockKeyhole />
                            松开
                          </>
                        ) : (
                          <>
                            <LockKeyhole />
                            固定
                          </>
                        )}
                      </button>
                    )}
                  </div>
                  <small>
                    {x.code} · {x.group} · {pts(x.value)} 学分
                  </small>
                  <p>
                    {x.when || '未定时间'}　{x.campus}　{x.exam}　{x.status || '开放待核'}
                  </p>
                  <strong className={why.length ? 'warn' : 'good'}>
                    {why.length
                      ? why.join(' · ')
                      : [interest ? '匹配兴趣' : '已填条件无冲突', useful ? '对应类别尚缺学分' : '']
                          .filter(Boolean)
                          .join(' · ')}
                  </strong>
                  <small>
                    先修 {x.requires.join('、') || '未列'}　/　{d.term}　/　第 {x.row} 行 ·{' '}
                    {x.source}
                  </small>
                  <SourceRow
                    name="开课"
                    row={x.row}
                    d={d}
                    sheet="offers"
                    source={x.source}
                    change={change}
                  />
                </article>
              ))}
          </div>
          {rows.filter((q) => !fixed || q.lock).length > limit && (
            <button className="link" onClick={() => more(limit + 30)}>
              再看 30 条
            </button>
          )}
          <small>
            录取仅根据本人填写的记录判断，未查询余量、考场或跨校区通勤，未向学校提交。单双周以所填学期为准。
          </small>
        </>
      ) : (
        <Compare d={d} rows={report.offers} />
      )}
      <button className="link" onClick={() => form('remove')}>
        移除本方案
      </button>
      {editing === 'remove' && (
        <Modal title="移除本方案及成绩记录？" onClose={close}>
          <p>{name(d)}。其他届别、个人日程与已导出文件不动。</p>
          <button
            className="primary"
            onClick={async () => {
              if (
                await save((s) => ({
                  ...s,
                  degrees: clearDegree(s.degrees, d.id),
                }))
              )
                go('degree')
            }}
          >
            确认移除
          </button>
        </Modal>
      )}
      {(editing === 'edit' || editing === 'fork') && (
        <DegreeForm v={d} fork={editing === 'fork'} close={close} />
      )}
      {editing === 'plan' && (
        <Modal title="保留固定，尝试补足" onClose={close}>
          <p>
            先保留 {d.locked.length} 门，新建议{' '}
            {preview.filter((v) => !d.locked.includes(v)).length}{' '}
            门。优先匹配兴趣与差额，顺次选择，不保证最优。
          </p>
          {admitted.map(({ x }) => (
            <p key={x.id}>
              本人录取记录　{x.label} · {x.teacher} {x.section}　{x.when}
            </p>
          ))}
          {rows
            .filter((v) => preview.includes(v.x.id))
            .map((v) => (
              <p key={v.x.id}>
                {v.lock ? '保留' : '新增'}　{v.x.label} · {v.x.teacher} {v.x.section}　{v.x.when}
                {v.why.length ? '　需核对 ' + v.why.join('、') : ''}
              </p>
            ))}
          <button
            className="primary"
            disabled={pending || !preview.some((v) => !d.locked.includes(v))}
            onClick={async () => {
              if (await change({ locked: preview })) close()
            }}
          >
            存为拟选组合
          </button>
        </Modal>
      )}
    </section>
  )
}
export default function DegreesPage() {
  const { go, lib, id } = useApp()
  const [open, form] = useState(false),
    [query, type] = useState('')
  const d = lib.degrees.list.find((d) => d.id === id)
  const list = lib.degrees.list.filter((x) =>
    (name(x) + ' ' + x.alias + ' ' + x.campus).toLowerCase().includes(query.trim().toLowerCase()),
  )
  return (
    <div className="degree-page">
      <Title title={d ? '我的培养方案' : '选课与学分'} back={d ? 'degree' : 'agenda'} />
      {d ? (
        <Audit key={d.id} d={d} />
      ) : (
        <section className="stack">
          <div className="degree-start">
            <School />
            <h2>换专业，哪些课能沿用？</h2>
            <p>
              把不同届别、专业方向分开核对。先看学分缺口，再固定想选的课，找时间、先修和校区冲突。
            </p>
            <button className="primary" onClick={() => form(true)}>
              添加个人方案 <ArrowRight />
            </button>
          </div>
          {!!lib.degrees.list.length && (
            <Input label="按校名、简称或方向查找" value={query} set={type} max={120} />
          )}
          {list.map((v) => (
            <button className="degree-link" key={v.id} onClick={() => go('degree/' + v.id)}>
              <FileText />
              <span>{name(v)}</span>
              <ChevronRight />
            </button>
          ))}
          {!!lib.degrees.list.length && !list.length && (
            <Banner>没有匹配项，请检查学校别称或届别。</Banner>
          )}
          <small>
            个人方案和成绩文本随加密学习库同步，仅支持同平台恢复。导入文件本身不随方案上传。请先去掉姓名和学号。请按学校最新通知校对，不能代替正式教务审核。
          </small>
          {open && <DegreeForm v={startDegree()} close={() => form(false)} />}
        </section>
      )}
    </div>
  )
}
