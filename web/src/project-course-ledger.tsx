import { useMemo, useState } from 'react'
import {
  ArrowRight,
  ChevronLeft,
  ChevronRight,
  Download,
  FileUp,
  Play,
  RotateCcw,
} from 'lucide-react'
import type { Desk } from './project-course-page.tsx'
import { Input, download, Modal } from './ui.tsx'
import {
  makeSheet,
  workbook,
  changeSheet,
  runTrial,
  sheetDraft,
  saveSheetDraft,
  ledgerWork,
  type Sheet,
  today,
  usingHint,
  vsPrevious,
} from './project-course.ts'
import {
  type Grid,
  type Task,
  type Run,
  sampleSheet,
  secondSheet,
  parseSheet,
  report,
  columnKeys,
  money,
  labels,
  readMoney,
  hintExpression,
  sheetLimit,
  oneChange,
  pythonLesson,
} from './project-course-table.ts'

export function LedgerDesk({ c, save }: Desk) {
  const s = workbook(c)
  const [adding, add] = useState(!s)
  const [raw, write] = useState('')
  const [problem, warn] = useState('')
  const [loading, wait] = useState(false)
  const [candidate, preview] = useState<Sheet>()
  const later = c.stage === 2
  async function read(file?: File) {
    if (!file) return
    warn('')
    wait(true)
    try {
      if (file.size > sheetLimit * 4) throw Error()
      const contents = new TextDecoder('utf-8', { fatal: true }).decode(await file.arrayBuffer())
      parseSheet(contents)
      write(contents)
    } catch (e) {
      warn(
        e instanceof TypeError || !(e as Error).message
          ? '请选择 12 万字以内的 UTF-8 CSV 或 TSV。工作簿请先另存 CSV。'
          : (e as Error).message,
      )
    } finally {
      wait(false)
    }
  }
  async function insert(sheet: Sheet) {
    const next = changeSheet(c, sheet)
    if (await save(next)) {
      add(false)
      preview(undefined)
      write('')
      warn('')
    }
  }
  function install() {
    try {
      const next = makeSheet(raw)
      if (s) preview(next)
      else void insert(next)
    } catch (e) {
      warn((e as Error).message)
    }
  }
  if (adding || !s)
    return (
      <section className="pj-module">
        <h3>{later ? '换一张新表' : '从自己的表开始'}</h3>
        {later && <p>请保留第一张表，第二张至少换一个列名，并含重复、退款或异常行。</p>}
        <p>
          先删掉姓名、卡号与联系方式。保留一行表头，用逗号、分号或制表符分隔。日期用年、月、日，金额最多两位小数。一次
          1000 条以内。
        </p>
        <label className="pj-file">
          <FileUp /> 选择本机 CSV / TSV
          <input
            type="file"
            disabled={loading}
            aria-label="选择脱敏表"
            accept=".csv,.tsv,.txt,text/csv,text/plain"
            onChange={(e) => {
              void read(e.target.files?.[0])
              e.target.value = ''
            }}
          />
        </label>
        <Input
          label="粘贴或修改表格"
          value={raw}
          set={(v) => {
            write(v)
            warn('')
          }}
          placeholder={'日期,类别,金额\n2026-05-01,交通,12'}
          max={sheetLimit + 1}
          multi={5}
        />
        <small>文件需 UTF-8，最多 12 万字、32 列。Excel 请先另存 CSV，不执行宏或公式。</small>
        {problem && (
          <p role="alert" className="pj-alert">
            {problem}
          </p>
        )}
        <div className="row wrap">
          <button className="primary" disabled={!raw.trim() || loading} onClick={install}>
            读取表格 <ArrowRight />
          </button>
          <button
            className="outline"
            disabled={loading}
            onClick={() => {
              write(later ? secondSheet : sampleSheet)
              warn('')
            }}
          >
            用练习表
          </button>
          {s && (
            <button
              className="link"
              onClick={() => {
                add(false)
                write('')
                warn('')
              }}
            >
              取消
            </button>
          )}
        </div>
        {candidate && (
          <Modal title="覆盖当前表的草稿？" onClose={() => preview(undefined)}>
            <p>这一张表和它的逐步运行记录会被替换。已交作品及交卷时的原表保留。</p>
            <button className="primary" onClick={() => insert(candidate)}>
              确认换表
            </button>
          </Modal>
        )}
      </section>
    )
  return (
    <Calculate
      c={c}
      save={save}
      s={s}
      replace={() => {
        write(s.raw)
        add(true)
      }}
    />
  )
}

function Calculate({ c, save, s, replace }: Desk & { s: Sheet; replace: () => void }) {
  const grid = useMemo(() => parseSheet(s.raw), [s.raw])
  const saved = sheetDraft(s, c.stage)
  const [task, edit] = useState<Task>(saved?.task ?? s.task)
  const [prediction, guess] = useState(saved?.prediction ?? '')
  const [note, write] = useState(saved?.note ?? '')
  const clean =
    !!saved &&
    saved.prediction === prediction &&
    saved.note === note &&
    JSON.stringify(saved.task) === JSON.stringify(task)
  async function remember() {
    if (await save(saveSheetDraft(c, { task, prediction, note }))) warn('')
  }
  const [problem, warn] = useState('')
  const [running, submit] = useState(false)
  const [converted, convert] = useState(false)
  const trial = s.runs[s.current]
  const result = useMemo(() => (trial ? report(grid, trial.task) : undefined), [grid, trial])
  const stale =
    trial?.stage !== c.stage ||
    prediction.trim().length > 0 ||
    JSON.stringify(task) !== JSON.stringify(trial?.task)
  function patch(p: Partial<Task>) {
    if (p.columns) convert(false)
    edit({ ...task, ...p })
    warn('')
  }
  async function replay(i: number) {
    if (i < 0 || i >= s.runs.length) return
    const old = s.runs[i]
    const prior = changeSheet(c, { ...s, task: old.task, current: i })
    if (
      await save(
        saveSheetDraft(prior, note.trim() ? { task: old.task, prediction: '', note } : undefined),
      )
    ) {
      edit(old.task)
      guess('')
      warn('')
    }
  }
  async function run() {
    try {
      const { course } = runTrial(c, task, prediction)
      if (
        await save(note.trim() ? saveSheetDraft(course, { task, prediction: '', note }) : course)
      ) {
        guess('')
        warn('')
        submit(false)
      }
    } catch (e) {
      warn((e as Error).message)
      submit(false)
    }
  }
  async function handIn() {
    try {
      const next = ledgerWork(c, note, today())
      if (await save(next, true)) {
        write('')
        warn('')
      }
    } catch (e) {
      warn((e as Error).message)
      submit(true)
    }
  }
  const fill = async () => {
    try {
      const expression = hintExpression(grid, task, c.stage)
      if (await save(usingHint(c))) patch({ expression })
    } catch (e) {
      warn((e as Error).message)
      submit(false)
    }
  }
  const peek = grid.rows.filter((r) => r.data.some(Boolean)).slice(0, 2)
  const values = peek.map((r) => r.data[grid.headers.indexOf(task.columns.amount)] || '')
  return (
    <>
      <section className="pj-module">
        <div className="spread">
          <h3>01　核对原表</h3>
          <button className="link" onClick={replace}>
            修改或换表
          </button>
        </div>
        <small>
          {s.sample ? '内置练习表' : '自带材料'} · {grid.rows.length} 条原始记录 · 行号沿用原文件
        </small>
        <details>
          <summary>查看原始表格</summary>
          <pre className="pj-text">{s.raw}</pre>
        </details>
        <div className="pj-fields">
          {columnKeys.map((k) => (
            <label key={k} className="field">
              {labels[k]}
              <select
                aria-label={labels[k]}
                value={task.columns[k]}
                onChange={(e) => patch({ columns: { ...task.columns, [k]: e.target.value } })}
              >
                <option value="">未选择</option>
                {grid.headers.map((h) => (
                  <option key={h}>{h}</option>
                ))}
              </select>
            </label>
          ))}
        </div>
        <details>
          <summary>处理规则与支持的格式</summary>
          <p>
            日期可用 YYYY-MM-DD、YYYY/M/D 或 YYYY.M.D。金额单位元，保留到分。允许前置
            ¥、负号和规范千位逗号。含逗号金额在 CSV 中要加双引号。
          </p>
          <p>
            凭证号相同但内容不同则整组待核。未选凭证号时，整行相同才算重复。方向可填支出、付、付款、消费、报销、退款、退、退费等。未选方向时，退款请写负数。坏行单列，不补零。
          </p>
        </details>
        {c.stage === 0 && values.length === 2 && values.every((v) => readMoney(v) !== null) && (
          <div className="pj-note">
            <strong>这两格为什么加错了？</strong>
            <p>
              只取第 {peek[0].line}、{peek[1].line} 行金额。这里暂不筛选、去重或抵扣。
            </p>
            <code>
              {converted
                ? values.map(readMoney).join(' + ') +
                  ' = ' +
                  (readMoney(values[0])! + readMoney(values[1])!) +
                  ' 分'
                : values.map((v) => JSON.stringify(v)).join(' + ') +
                  ' = ' +
                  JSON.stringify(values.join(''))}
            </code>
            <p>
              {converted
                ? '按整数分相加，得到 ' +
                  money(readMoney(values[0])! + readMoney(values[1])!) +
                  ' 元。'
                : '从 CSV 读到的两段文本会被拼接。'}
            </p>
            <button className="outline" onClick={() => convert(!converted)}>
              {converted ? '再试文本相加' : '改成整数分相加'}
            </button>
          </div>
        )}
        <label>
          <input
            type="checkbox"
            checked={task.merge}
            onChange={(e) => patch({ merge: e.target.checked })}
          />{' '}
          重复记录仅留第一条
        </label>
        <label>
          <input
            type="checkbox"
            checked={task.reimburse}
            onChange={(e) => patch({ reimburse: e.target.checked })}
          />{' '}
          退款按负值抵扣
        </label>
        <small>切换开关可做对照。整月交付要求两项都启用。</small>
      </section>
      <section className="pj-module">
        <h3>02　先预测，再运行</h3>
        {c.stage >= 1 && (
          <Input
            label="核对月份"
            value={task.target}
            set={(target) => patch({ target })}
            placeholder="YYYY-MM"
            help="只用于核对作业，不代替筛选代码。"
            max={7}
          />
        )}
        <p>
          {c.stage
            ? '用 month 或 date 选择目标月份，覆盖所有类别。'
            : '用 category 选一个类别，算费用总额。'}
        </p>
        <div className="pj-code">
          <code>sum(r["cents"] for r in rows if </code>
          <textarea
            aria-label="Python 筛选条件"
            value={task.expression}
            maxLength={350}
            spellCheck={false}
            placeholder="True"
            rows={2}
            onChange={(e) => patch({ expression: e.target.value })}
          />
          <code>)　# 结果单位为分</code>
        </div>
        <small>
          本机只解释上面这个表达式。可写 r["month"]、r["category"]、r["date"] 或 r["cents"]，用
          ==、!=、&lt;、&gt;、&lt;=、&gt;= 比较，and 串联。留空按 True。无通用 Python 运行时。
        </small>
        <button className="link" onClick={fill}>
          按这张表给一条提示
        </button>
        <Input
          label="预测合计（元）"
          set={(v) => {
            guess(v)
            warn('')
          }}
          value={prediction}
          max={18}
          placeholder="试着先心算"
        />
        {problem && !running && (
          <p role="alert" className="pj-alert">
            {problem}
          </p>
        )}
        <div className="row wrap">
          <button className="primary" onClick={run}>
            <Play /> 运行并保存
          </button>
          <button className="outline" disabled={clean} onClick={remember}>
            保存编程草稿
          </button>
          {trial && (
            <button className="link" onClick={() => replay(s.current)}>
              <RotateCcw /> 还原已运行条件
            </button>
          )}
        </div>
        <small>
          {clean
            ? '本节条件、预测和说明已保存在本机。'
            : '未运行也可先保存本节草稿。换表会清除这张表的草稿。'}
        </small>
      </section>
      {trial && result && (
        <>
          <section className="pj-module">
            <div className="spread">
              <h3>03　核对每一步</h3>
              <select
                aria-label="回放第几次"
                value={s.current}
                onChange={(e) => replay(Number(e.target.value))}
              >
                {s.runs.map((r, i) => (
                  <option key={i} value={i}>
                    第 {i + 1} 次 · 第 {r.stage + 1} 节
                  </option>
                ))}
              </select>
            </div>
            {stale && (
              <p className="pj-alert">
                {trial.stage !== c.stage
                  ? '以下来自另一节。请在本节重新预测并运行。'
                  : '条件或预测已修改。以下仍是上次记录，请先重新运行。'}
              </p>
            )}
            <pre className="pj-text">{trial.task.expression || 'True'}</pre>
            <small>
              {trial.task.merge ? '去重' : '保留重复'} ·{' '}
              {trial.task.reimburse ? '退款记负' : '沿用原符号'} · 预测 {trial.prediction} 元
            </small>
            <strong className="pj-total">¥ {money(result.total)}</strong>
            <p>
              {result.proof.length} 条原始记录 → {result.good} 条可用 → {result.chosen} 条计入。
              {readMoney(trial.prediction) === result.total
                ? '与预测相符。'
                : '与预测相差 ' + money(result.total - readMoney(trial.prediction)!) + ' 元。'}
            </p>
            {s.current > 0 && (
              <div className="pj-note">
                <b>
                  {s.runs[s.current - 1].stage !== trial.stage
                    ? '上次是另一节的结果'
                    : oneChange(s.runs[s.current - 1].task, trial.task)
                      ? '只改了' + oneChange(s.runs[s.current - 1].task, trial.task)
                      : '没有形成单项对照'}
                </b>
                <p>
                  对比第 {s.current} 次　{vsPrevious(s, s.current, result)}
                </p>
              </div>
            )}
            {trial.stage > 0 && result.missing && <p className="pj-alert">{result.missing}</p>}
            <RunTrace key={s.current} grid={grid} result={result} />
            <details>
              <summary>分类结果 · {result.parts.length} 组</summary>
              {result.parts.map((p, i) => (
                <p className="spread" key={i}>
                  <span>
                    {p.month} · {p.category} × {p.count}
                  </span>
                  <b>{money(p.cents)} 元</b>
                </p>
              ))}
            </details>
            <details>
              <summary>在自己的 Python 中复算</summary>
              <p>只导出清洗后的有效行、原行号和筛选代码。明文含本机资料，请勿公开。</p>
              <button
                className="outline"
                onClick={() =>
                  download(
                    new Blob([pythonLesson(result, trial.task)], {
                      type: 'text/plain',
                    }),
                    '复算月报.py',
                  )
                }
              >
                <Download /> 另存复算脚本
              </button>
            </details>
          </section>
          <section className="pj-module">
            <h3>04　交出你的口径</h3>
            {c.stage === 1 && (
              <small>
                本节要连续运行两次，保持月份和列对应不变，只改一项条件。最后恢复到整月净支出。
              </small>
            )}
            <Input
              label="说明依据"
              value={note}
              set={write}
              multi={3}
              placeholder="哪个月、怎样判断重复、哪行没有计入？"
            />
            {running && problem && (
              <p role="alert" className="pj-alert">
                {problem}
              </p>
            )}
            <button className="primary" disabled={stale} onClick={handIn}>
              提交本节作品
            </button>
            <button className="link" disabled={clean} onClick={remember}>
              保存依据到草稿
            </button>
            <small>提交后，交卷时的原表与计算条件随作品留在本机。另存文字记录不会附带原表。</small>
          </section>
        </>
      )}
    </>
  )
}
export function RunTrace({ grid, result }: { grid: Grid; result: Run }) {
  const [index, point] = useState(0)
  const p = result.proof[index]
  const changed = result.proof.findIndex((t) => t.flag)
  return (
    <section className="pj-trace">
      <div className="row wrap">
        <button className="outline" disabled={!index} onClick={() => point(index - 1)}>
          <ChevronLeft /> 上一步
        </button>
        <button
          className="outline"
          disabled={index >= result.proof.length - 1}
          onClick={() => point(index + 1)}
        >
          下一步 <ChevronRight />
        </button>
        {changed >= 0 && (
          <button className="link" onClick={() => point(changed)}>
            第一条待核记录
          </button>
        )}
        <button className="link" onClick={() => point(0)}>
          重放
        </button>
      </div>
      <label className="field">
        原始行号
        <select aria-label="原始行号" value={index} onChange={(e) => point(Number(e.target.value))}>
          {result.proof.map((r, i) => (
            <option value={i} key={i}>
              第 {r.source.line} 行 · {r.why}
            </option>
          ))}
        </select>
      </label>
      <p>
        {p.source.data
          .map((v, i) => (grid.headers[i] || '多余列') + ' = ' + (v || '空'))
          .join(' / ')}
      </p>
      <b>
        {p.row && p.row.date + ' · ' + p.row.category + ' · ' + p.row.cents + ' 分 → '}
        {p.why}
      </b>
      <p>累计 {money(p.total)} 元</p>
    </section>
  )
}
