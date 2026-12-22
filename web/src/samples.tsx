import { useState } from 'react'
import {
  ChartNoAxesCombined,
  CodeXml,
  BookOpenCheck,
  ChevronRight,
  RotateCcw,
  Scale,
} from 'lucide-react'
import { Banner, Title, useApp, Tile } from './ui.tsx'
import { evidence, sides } from './lab.ts'
import { useProject } from './method-links.tsx'
import { createProject } from './studio.ts'
import { ConsoleLab } from './bench.tsx'
import { GetStarted } from './home.tsx'
function Ratio() {
  return <ConsoleLab example="ratio" />
}
const scope = [
  ['开门时间', '不能证明谁获准进入。'],
  ['作者对未来的设想', '评论不能当成已经发生的事实。'],
  ['同一封家书的转述', '没有增加一份独立见证。'],
  ['3 月 4 日有持工牌者入内', '不能证明已经向全市开放。'],
]
function History() {
  const { go } = useApp()
  const { add } = useProject()
  const [picked, pick] = useState<number[]>([])
  const [common, group] = useState(false)
  const [single, separate] = useState(false)
  const [hint, say] = useState('')
  const [answer, write] = useState('')
  const [sent, send] = useState(false)
  const latest = picked.at(-1)
  function select(i: number) {
    if (common && [0, 2].includes(i)) group(false)
    if (single && i === 3) separate(false)
    pick(picked.includes(i) ? picked.filter((x) => x !== i) : [...picked, i])
    say('')
    send(false)
  }
  function pair() {
    if (!picked.includes(0) || !picked.includes(2)) {
      say('先找出两篇报道都提到的那封家书。评论和采访有别的来源。')
      return
    }
    group(true)
    say('甲 1 和乙 1 引的是同一封信，只记一份上游证据。')
  }
  function third() {
    if (!picked.includes(3)) {
      say('哪一句来自记者直接询问的见证者？')
      return
    }
    separate(true)
    say('采访另列。即使有两条线索，也要检查覆盖的人群。')
  }
  return (
    <>
      <section className="news-desk">
        <div className="spread">
          <small>史料练习　/　虚构报刊</small>
          <button className="link" onClick={() => add(createProject('research'))}>
            换我的两篇材料 <ChevronRight />
          </button>
        </div>
        <h2>阅览室已经向全城开放了吗？</h2>
        <p>先点选两句出自同一封信的报道，再找独立采访。</p>
        <div className="news-spread">
          {['甲报', '乙报'].map((name, n) => (
            <article key={name}>
              <h3>
                {name} <small>{n ? '地方纪事' : '厂区通讯'}</small>
              </h3>
              {evidence.slice(n * 2, n * 2 + 2).map(([code, line], k) => {
                const i = n * 2 + k
                return (
                  <button
                    key={code}
                    className="news-line"
                    aria-label={code + ' ' + line}
                    aria-pressed={picked.includes(i)}
                    onClick={() => select(i)}
                  >
                    <sup>{code}</sup>
                    {line}
                    {common && (i === 0 || i === 2) ? (
                      <b> 同一封信</b>
                    ) : single && i === 3 ? (
                      <b> 另列采访</b>
                    ) : null}
                  </button>
                )
              })}
            </article>
          ))}
        </div>
        {latest !== undefined && (
          <div className="under-note" aria-live="polite">
            <strong>{evidence[latest][0]} · 可支持</strong> {scope[latest][0]}。<br />
            <b>边界</b>　{scope[latest][1]}
          </div>
        )}
        <div className="row wrap">
          <button className="primary" onClick={pair} disabled={picked.length < 2 || common}>
            {common ? '已关联家书' : '标出共同出处'}
          </button>
          <button className="outline" onClick={third} disabled={!picked.length || single}>
            {single ? '已另列' : '单列独立采访'}
          </button>
        </div>
        {hint && <p role="status">{hint}</p>}
        <div className="evidence-counter">
          <span>家书转述　{common ? '2 句 → 1 个出处' : '待标记'}</span>
          <span>单独采访　{single ? '1 份' : '待标记'}</span>
        </div>
        {common && single && (
          <div className="stack">
            <label className="labtext">
              还缺什么证据？
              <input
                maxLength={240}
                value={answer}
                placeholder="还要查哪一份记录？"
                onChange={(e) => {
                  write(e.target.value)
                  send(false)
                }}
              />
            </label>
            <button className="outline" onClick={() => send(true)} disabled={!answer.trim()}>
              提交作答
            </button>
            {sent && (
              <>
                <p>你提出了「{answer}」。试着对照准入对象和适用日期，自行判断它能否回答问题。</p>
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
          </div>
        )}
      </section>
      <button className="link" onClick={() => go('projects')}>
        继续以前的对读 <ChevronRight />
      </button>
    </>
  )
}
function Fix() {
  const { go } = useApp()
  const [changed, apply] = useState(false),
    [author, approve] = useState(false)
  return (
    <div className="reading stack">
      <div className="sheet stack">
        <button className="link" onClick={() => go('changes')}>
          查看我的勘误 <ChevronRight />
        </button>
        <h2>同一份勘误，三种后果</h2>
        <div className="delta">
          <div>
            <small>旧参考</small>
            <del>32%</del>
          </div>
          →
          <div>
            <small>修订后</small>
            <ins>10%</ins>
          </div>
        </div>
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
  return <ConsoleLab example="trace" />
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
        title={
          id === 'python'
            ? '循环求和'
            : id === 'ratio'
              ? '同比与环比'
              : id === 'history'
                ? '原文对读'
                : id === 'fix'
                  ? '更正影响'
                  : '示例体验'
        }
        subtitle={Scene ? '自编示例 · 离开即重置' : '确认后，分步例题会存为自己的疑问。下方四个演示不计入个人记录。'}
        back={Scene ? 'examples' : 'today'}
      >
        <button className="outline" onClick={() => go('labs')}>
          我的实验
        </button>
      </Title>
      {!Scene && <GetStarted drag={false} />}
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
