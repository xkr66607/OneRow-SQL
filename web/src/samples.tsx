import { useState } from 'react'
import {
  ArrowRight,
  ChartNoAxesCombined,
  CodeXml,
  BookOpenCheck,
  ChevronRight,
  Lightbulb,
  RotateCcw,
  Scale,
} from 'lucide-react'
import { Banner, Title, Input, useApp, Tile } from './ui.tsx'
import { growth, trials, ratioFeedback, evidence, sides } from './lab.ts'
function Compare({ stage }: { stage: number }) {
  const q = trials[stage]
  const [prior, change] = useState(q.values[0]),
    [last, modify] = useState(q.values[1])
  return (
    <section className="sheet stack">
      <div className="sectionhead">
        <h2>动手改一个条件</h2>
        <button
          className="link"
          onClick={() => {
            change(q.values[0])
            modify(q.values[1])
          }}
        >
          还原
        </button>
      </div>
      <small>
        固定{q.months[2]} {q.values[2]} {q.unit}。分别移动两条滑杆，对比哪一个结果改变了。
      </small>
      <label className="range">
        {q.months[0]}
        <input
          aria-label={q.months[0]}
          type="range"
          min={0}
          max={stage ? 660 : 220}
          value={prior}
          onChange={(e) => change(+e.target.value)}
        />
        <strong>{prior}</strong>
      </label>
      <label className="range">
        {q.months[1]}
        <input
          aria-label={q.months[1]}
          type="range"
          min={0}
          max={stage ? 660 : 220}
          value={last}
          onChange={(e) => modify(+e.target.value)}
        />
        <strong>{last}</strong>
      </label>
      {!stage && (
        <button className="outline" onClick={() => change(100)}>
          去年改为 100
        </button>
      )}
      <div className="comparison rates">
        <div>
          <small>环比 · 与上个月比</small>
          <strong>{growth(q.values[2], last)}</strong>
        </div>
        <div>
          <small>同比 · 与去年同期比</small>
          <strong>{growth(q.values[2], prior)}</strong>
        </div>
      </div>
    </section>
  )
}
function Ratio() {
  const [stage, select] = useState(0),
    [response, set] = useState(''),
    [why, write] = useState(''),
    [tip, show] = useState(false)
  const [sent, send] = useState(false),
    [skip, pass] = useState(false),
    [probe, ask] = useState(false),
    [expl, more] = useState(''),
    [follow, answer] = useState(false)
  const [before, remember] = useState('')
  const trial = trials[stage]
  const verdict = ratioFeedback(stage, response, follow ? expl : why, follow)
  const wait = verdict === 'probe' && !skip && !follow
  function reset(n: number) {
    select(n)
    set('')
    write('')
    show(false)
    send(false)
    pass(false)
    ask(false)
    more('')
    answer(false)
    window.scrollTo(0, 0)
  }
  return (
    <div className="reading stack">
      <div className="sheet stack">
        <small>统计学 · {stage ? '换题复测 · 图书馆' : '原题 · 课堂讲义'}</small>
        <h2 className="question">{trial.title}</h2>
        <div className="figures">
          {trial.months.map((label, i) => (
            <div key={i}>
              <small>{label}</small>
              <b>
                {trial.values[i]} <small>{trial.unit}</small>
              </b>
            </div>
          ))}
        </div>
        {!sent ? (
          <>
            <Input label="我的答案" value={response} set={set} placeholder="输入百分数" max={24} />
            <Input
              label="为什么用这个分母？"
              value={why}
              set={write}
              optional
              multi={2}
              placeholder="可以直接提交数字"
            />
            {tip && <Banner>本机提示 · {trial.hint}</Banner>}
            <div className="row wrap">
              <button className="primary" disabled={!response.trim()} onClick={() => send(true)}>
                提交作答 <ArrowRight />
              </button>
              <button className="textbutton" onClick={() => show(true)}>
                <Lightbulb />
                提示一步
              </button>
            </div>
          </>
        ) : (
          <>
            <Banner tone={verdict === 'reason' || verdict === 'wrong' ? 'warn' : 'info'}>
              {verdict === 'wrong'
                ? '再算一次。先用本月减去上月，然后除以上月。'
                : verdict === 'reason'
                  ? '数字正确，比较对象有误。环比看上个月，去年同月用来算同比。'
                  : verdict === 'clear'
                    ? '数字和比较依据都正确，无需追加追问。'
                    : skip
                      ? '已跳过追问，保留原答，不新增复习。'
                      : follow
                        ? '数字正确，理由仍需核实。可以用下方滑杆试试。'
                        : '数字答对了，还不能确定你比较的是哪个月。'}
            </Banner>
            {wait && (
              <>
                <h3>
                  {stage
                    ? '把去年 5 月改为 600 册，环比会变吗？'
                    : '把去年 3 月改为 100 件，环比会变吗？'}
                </h3>
                {probe && (
                  <Input label="说说比较依据" value={expl} set={more} multi={2} autoFocus />
                )}
                <div className="row wrap">
                  <button
                    className="primary"
                    disabled={probe && !expl.trim()}
                    onClick={() => (probe ? answer(true) : ask(true))}
                  >
                    {probe ? '提交解释' : '说说理由'}
                  </button>
                  <button className="textbutton" onClick={() => pass(true)}>
                    先跳过
                  </button>
                </div>
              </>
            )}
            <details>
              <summary>查看判断依据</summary>
              <p>
                原答 · {response} {why}
              </p>
              {follow && <p>补充 · {expl}</p>}
              <small>
                本机规则 · {tip ? '用过提示' : '未用提示'}
                。根据月份和比较对象核对，复杂说法可能识别不全。
              </small>
            </details>
            {!wait && stage === 1 && (
              <div className="comparison">
                <div>
                  <small>原题 · {before}</small>
                  <strong>销售量</strong>
                </div>
                <div>
                  <small>换题 · {tip ? '用过提示' : '未用提示'}</small>
                  <strong>借阅量</strong>
                </div>
              </div>
            )}
          </>
        )}
      </div>
      {sent && !wait && (
        <>
          <Compare stage={stage} />
          <div className="row wrap">
            <button
              className="primary"
              onClick={() => {
                remember(tip ? '用过提示' : '未用提示')
                reset(1 - stage)
              }}
            >
              {stage ? '重做原题' : '换一道题再试'}
              <ArrowRight />
            </button>
            <button className="outline" onClick={() => reset(stage)}>
              再试一次
            </button>
          </div>
        </>
      )}
    </div>
  )
}
function History() {
  const [ids, pick] = useState<string[]>([]),
    [relation, describe] = useState(''),
    [opinion, write] = useState(''),
    [limit, add] = useState(''),
    [sent, send] = useState(false)
  return (
    <div className="split">
      <section className="sheet stack">
        <h2>两篇报道，几份证据？</h2>
        <p>某地阅览室是否已向全城开放？逐句选择支持判断的材料。</p>
        {evidence.map(([id, line]) => (
          <label className="quote" key={id}>
            <input
              type="checkbox"
              checked={ids.includes(id)}
              onChange={(v) => {
                send(false)
                pick(v.target.checked ? [...ids, id] : ids.filter((s) => s !== id))
              }}
            />
            <span>{id}</span>
            {line}
          </label>
        ))}
        <small>虚构的历史教学材料</small>
      </section>
      <section className="sheet stack">
        <Input
          multi={2}
          label="哪些同源，哪些独立？"
          value={relation}
          set={(s) => {
            describe(s)
            send(false)
          }}
        />
        <Input
          multi={2}
          label="我的判断"
          value={opinion}
          set={(s) => {
            write(s)
            send(false)
          }}
        />
        <Input
          multi={2}
          label="还缺什么证据？"
          value={limit}
          set={(s) => {
            add(s)
            send(false)
          }}
        />
        <button
          className="primary"
          disabled={!ids.length || ![relation, limit, opinion].every((s) => s.trim())}
          onClick={() => send(true)}
        >
          提交作答
        </button>
        {sent && (
          <>
            <Banner>
              {['甲1', '乙1', '乙2'].every((id) => ids.includes(id))
                ? '已引用两处转述和独立采访。请检查有没有把同一封家书重复计数。'
                : '核对甲1、乙1和乙2的出处。两篇报道有一部分来自同一封家书。'}
              这里只核查引用关系，立场由你对照复核。
            </Banner>
            <details>
              <summary>看两份不同立场的例答</summary>
              {sides.map(([t, v]) => (
                <p key={t}>
                  <b>{t}</b> · {v}
                </p>
              ))}
            </details>
          </>
        )}
      </section>
    </div>
  )
}
function Fix() {
  const [changed, apply] = useState(false),
    [author, approve] = useState(false)
  return (
    <div className="reading stack">
      <div className="sheet stack">
        <h2>同一份勘误，三种后果</h2>
        <p>
          旧讲义把同比增长 32% 当成了环比答案。教师确认环比应使用今年 2 月作分母，正确答案是 10%。
        </p>
        <button className="primary" disabled={changed} onClick={() => apply(true)}>
          {changed ? '已应用示例勘误' : '确认勘误，查看影响'}
        </button>
      </div>
      {changed && (
        <>
          <section className="sheet stack">
            <h2>甲 · 误判已撤销，收藏仍在</h2>
            <Banner>
              这道题你原本就做对了。已取消 1
              次误判复习。你收藏过这道题，手动日期不变，后来独立通过的换题记录保留。
            </Banner>
            <details>
              <summary>查看判断依据</summary>
              <p>甲的答卷是 10%，分母是上个月。保留收藏和手动两个原因，只显示一条任务。</p>
            </details>
          </section>
          <section className="sheet stack">
            <h2>乙 · 只看过旧解释</h2>
            <p>没有答卷，掌握状态不变。引用旧句的报告要交给作者确认。</p>
            <blockquote>
              {author ? '报告中已更正为环比 10%。' : '报告原稿保留「环比 32%」，待作者复核。'}
            </blockquote>
            <button className="outline" disabled={author} onClick={() => approve(true)}>
              {author ? '作者已确认修改' : '以作者身份确认更正'}
            </button>
          </section>
          <section className="sheet stack">
            <h2>丙 · 做的是同比题</h2>
            <p>答案、成绩和复习计划都没变化。没有收到本次提醒。</p>
          </section>
          <button
            className="outline"
            onClick={() => {
              apply(false)
              approve(false)
            }}
          >
            <RotateCcw />
            重置示例
          </button>
        </>
      )}
    </div>
  )
}
function Python() {
  const [step, change] = useState(0),
    [response, set] = useState(''),
    [sent, send] = useState(false)
  const list = [3, 5, 2, 7]
  return (
    <div className="reading sheet stack">
      <h2>用跑步记录理解循环</h2>
      <p>四次跑步共积累了多少公里？先预测，再逐步查看变量的变化。</p>
      <pre>
        total = 0{'\n'}for km in [3, 5, 2, 7]:{'\n'} total += km{'\n'}print(total)
      </pre>
      <Input
        value={response}
        set={(v) => {
          set(v)
          send(false)
        }}
        label="最后一次输出什么？"
      />
      <button className="primary" disabled={!response.trim()} onClick={() => send(true)}>
        核对答案
      </button>
      {sent && (
        <Banner>
          {Number(response) === 17
            ? '结果正确，看看每次循环是否也和你想的一样。'
            : '记住 total 会保留上一次累加的结果。逐步查看循环。'}
        </Banner>
      )}
      <div className="figures">
        {list.map((x, i) => (
          <div className={i < step ? 'done' : ''} key={i}>
            <small>第 {i + 1} 次</small>
            <b>{x}</b>
          </div>
        ))}
      </div>
      <h3>total = {list.slice(0, step).reduce((a, b) => a + b, 0)}</h3>
      <div className="row">
        <button className="soft" disabled={!step} onClick={() => change(step - 1)}>
          上一步
        </button>
        <button className="soft" disabled={step === list.length} onClick={() => change(step + 1)}>
          下一步
        </button>
      </div>
    </div>
  )
}
export default function Samples() {
  const { go, id } = useApp()
  const cards = [
    {
      id: 'ratio',
      title: '两个 120，该用哪个？',
      desc: '统计学 · 结果相同，理由也相同吗？',
      icon: ChartNoAxesCombined,
      view: Ratio,
    },
    {
      id: 'history',
      title: '两篇报道，几份证据？',
      desc: '史料研读 · 逐句区分同源和独立线索',
      icon: Scale,
      view: History,
    },
    {
      id: 'fix',
      title: '答案改了，我还要复习吗？',
      desc: '资料勘误 · 同一份勘误，三种结果',
      icon: BookOpenCheck,
      view: Fix,
    },
    {
      id: 'python',
      title: '从生活中学 Python',
      desc: '编程入门 · 跟着跑步记录学循环',
      icon: CodeXml,
      view: Python,
    },
  ]
  const Scene = cards.find((v) => v.id === id)?.view
  return (
    <>
      <Title
        title="示例体验"
        subtitle="自编教学案例 · 离开即重置，不计入个人记录。"
        back={Scene ? 'examples' : 'today'}
      >
        <button className="outline" onClick={() => go('capture')}>
          用我的资料提问
        </button>
      </Title>
      {Scene ? (
        <Scene />
      ) : (
        <div className="split">
          {cards.map((c, i) => (
            <button key={c.id} className="sheet scene" onClick={() => go('examples/' + c.id)}>
              <Tile icon={c.icon} tone={['green', 'gold', 'lilac', 'blue'][i]} />
              <span className="labelpack">
                <strong>{c.title}</strong>
                <small>{c.desc}</small>
              </span>
              <ChevronRight />
            </button>
          ))}
        </div>
      )}
    </>
  )
}
