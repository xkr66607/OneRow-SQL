import { useMemo, useRef, useState } from 'react'
import {
  ArrowRight,
  BookOpen,
  ChevronDown,
  ChevronUp,
  Check,
  Search,
  GraduationCap,
} from 'lucide-react'
import { useApp, Banner, Title, usePrevent, Modal } from './ui.tsx'
import { type Entry, begin, withHelp, sentences, stamp } from './model.ts'
import {
  methods,
  checkWords,
  candidates,
  suggested,
  askDirection,
  startGuide,
  storeGuide,
  currentGuide,
  basic,
  type Session,
} from './guide.ts'
import { localPractice, makePractice, localProvider, examples } from './step-check.ts'
import { StepCheck } from './step-try.tsx'
import { NoticeLookup } from './exam-notice.tsx'
import ExperimentDoor from './experiment-door.tsx'
import {returnPoint,selectReturnPoint} from './ink-return.ts'
import { Coach } from './coach.tsx'
import { scopeQuestion } from './catalog.ts'
import { probe } from './probe.ts'
import { units } from './hand.ts'

function Evidence({
  source,
  s,
  select,
  close,
}: {
  source: ReturnType<typeof sentences>
  s: Session
  select: (i: number) => void
  close: () => void
}) {
  const [q, filter] = useState('')
  const [page, turn] = useState(0)
  const hits = useMemo(
    () =>
      source
        .map((v, i) => ({ ...v, i }))
        .filter((v) => !q || v.text.includes(q.trim()) || v.id === q.trim().toUpperCase()),
    [q, source],
  )
  const likely = useMemo(
    () => candidates(source, s.question + ' ' + s.tried),
    [source, s.question, s.tried],
  )
  const pick = (index: number) => (
    <button
      key={index}
      aria-pressed={s.segment === index}
      className="cite-line"
      onClick={() => {
        select(index)
        close()
      }}
    >
      <strong>{source[index].id}</strong> {source[index].text}
    </button>
  )
  return (
    <Modal title="选一句作依据" onClose={close} wide>
      <label className="book-search">
        <Search />
        <input
          aria-label="按原句或编号查找"
          value={q}
          maxLength={100}
          onChange={(e) => {
            turn(0)
            filter(e.target.value)
          }}
          placeholder="按原句或编号查找"
        />
      </label>
      {!q && (
        <section className="guide-picks">
          <h3>按用词找回</h3>
          {likely.length ? (
            likely.map((v) => pick(v.i))
          ) : (
            <p>没有找到直接相关的词。请自己选一句，或先补充材料。</p>
          )}
        </section>
      )}
      <h3>
        {q ? '检索结果' : '全部原句'} · {hits.length}
      </h3>
      {hits.slice(page * 12, page * 12 + 12).map((v) => pick(v.i))}
      {hits.length > 12 && (
        <div className="spread">
          <button className="outline" disabled={!page} onClick={() => turn(page - 1)}>
            上一页
          </button>
          <small>第 {page + 1} 页</small>
          <button
            className="outline"
            disabled={(page + 1) * 12 >= hits.length}
            onClick={() => turn(page + 1)}
          >
            下一页
          </button>
        </div>
      )}
    </Modal>
  )
}

import { MemoryChoice } from './companion-panel.tsx'
export default function Guided({ entry: e }: { entry: Entry }) {
  const { go, save, edit, lib } = useApp()
  const point=e.inkReturn && e.local ? returnPoint(lib.entries,e.id) : undefined
  const prior = e.guidance ?? []
  const [s, set] = useState(() => {
    const requested = location.hash.split('/')[3]
    return prior.find((v)=>v.id===requested && currentGuide(e,v)) ?? prior.find((v) => currentGuide(e, v)) ?? startGuide(e)
  })
  const latest = useRef(s),
    cursor = useRef(e.updated),
    failed = useRef(false)
  const [status, say] = useState('')
  const [library, show] = useState(false),
    [picker, choose] = useState(false),
    [history, log] = useState(false)
  const [brief, temp] = useState(false)
  const [showMath, toggleMath] = useState(s.verify)
  const [evidence, open] = useState(false)
  const [explain, toggle] = useState(false)
  const [stepCoach, openCoach] = useState<Session>()
  const source = useMemo(() => sentences(e.text), [e.text])
  const line = s.checked ? source[s.segment] : undefined
  const scope = scopeQuestion(s.question)
  const ranked = useMemo(
    () => (scope ? [] : suggested(s.question, s.tried, line?.text ?? '')),
    [scope, s.question, s.tried, line],
  )
  const practice = scope || (s.pick && s.pick !== 'topic') ? undefined : localPractice(e, s, source)
  const [review, showReview] = useState(false)
  const [making, setMaking] = useState(false)
  const previous = e.chat.find((c) => c.probe?.guide === s.id && c.provider === localProvider)
  async function exercise() {
    if (!practice || making || brief || !valid || failed.current || e.local) return
    setMaking(true)
    try {
      if (previous || (await edit(e, (x) => makePractice(x, s, source)))) showReview(true)
    } finally {
      setMaking(false)
    }
  }
  const uncertain = !practice && !s.pick && askDirection(ranked)
  const m = practice
    ? { ...basic, ...examples[practice.topic] }
    : (methods.find((v) => v.unit === s.pick) ??
      (uncertain || s.pick === basic.unit + '-default' ? basic : (ranked[0]?.m ?? basic)))
  const valid = currentGuide(e, s) && !e.attempts.at(-1)?.dispute
  const maths = s.verify ? probe(s.test) : null
  const has = prior.some((v) => v.id === s.id)
  usePrevent(
    failed.current
      ? '辅导记录尚未写入。确定离开？'
      : brief && !!(s.tried || s.own || s.next)
        ? '临时讨论离开后会清空。确定离开？'
        : '',
  )
  async function change(patch: Partial<Session>, aid?: 'hint' | 'read') {
    const now = { ...latest.current, ...patch, at: Math.max(Date.now(), latest.current.at + 1) }
    latest.current = now
    set(now)
    if (failed.current) return false
    if (brief) {
      say('临时讨论 · 退出清空')
      return true
    }
    say('保存中…')
    const ok = await save((old) => {
      const item = old.entries.find((v) => v.id === e.id)
      if (failed.current || !item || item.updated !== cursor.current)
        throw Error('另一窗口改动过资料，请先保留你的输入。')
      const entry = storeGuide(item, now)
      if (aid) entry.draft = withHelp(item.draft ?? begin(item, false), aid)
      entry.updated = cursor.current = Math.max(item.updated + 1, now.at)
      return {
        ...old,
        entries: [entry, ...old.entries.filter((x) => x.id !== entry.id)],
        resume: entry.id,
      }
    })
    if (!ok) {
      failed.current = true
      say('未保存')
    } else if (latest.current === now) say('已存本机')
    return ok
  }
  function reset(v = startGuide(e), once = false) {
    if ((brief || failed.current) && !confirm('将离开本次讨论，尚未保存的文字不会保留。继续吗？'))
      return
    latest.current = v
    cursor.current = e.updated
    failed.current = false
    say('')
    temp(once)
    set(v)
    log(false)
    choose(false)
    toggle(false)
    open(false)
    window.scrollTo(0, 0)
  }
  const useKey = (key: string) => {
    choose(false)
    void change({ pick: key, step: 0, contrast: false, compare: false, shared: false, done: false })
  }
  const pin = practice ? 'topic' : s.pick || (m === basic ? basic.unit + '-default' : m.unit)
  const hints = practice ? practice.guidance.slice(1) : [m.first, m.second, m.method]
  const label = ['只给一步提示', '再给一个线索', '展开完整思路']
  const jump = () => {
    if (!brief) go('item/' + e.id)
  }
  const clear = async () => {
    if (!confirm('删除这一轮的输入与讨论？已记录的提示使用情况会保留。')) return
    if (
      await save((d) => {
        const here = d.entries.find((v) => v.id === e.id)
        if (!here || here.updated !== cursor.current) throw Error('当前资料已变更，请重新打开。')
        cursor.current = Math.max(here.updated + 1, Date.now())
        return {
          ...d,
          entries: d.entries.map((x) =>
            x.id === e.id
              ? {
                  ...x,
                  updated: cursor.current,
                  guidance: x.guidance?.filter((v) => v.id !== s.id),
                }
              : x,
          ),
        }
      })
    ) {
      const fresh = startGuide(e)
      latest.current = fresh
      set(fresh)
      say('已删除本轮')
      log(false)
    }
  }
  return (
    <section className="guided">
      <Title
        title="分步辅导"
        back={'item/' + e.id}
        subtitle={'本机运行 · 仅这份资料 · v' + e.version}
      >
        <button className="outline" onClick={() => log(!history)}>
          历次 · {prior.length}
        </button>
      </Title>
      {e.inkReturn && e.local && !brief && (point ? <button className="link" disabled={status==='保存中…'||failed.current} onClick={async()=>{
       if(await save(d=>selectReturnPoint(d,e.id,point.owner.id)))go('ink/'+point.owner.id)
      }}>回到原稿这一步</button> : <small>原稿已变更或不可用，保留这份已确认的副本。</small>)}
      {history && (
        <section className="guide-log">
          <div className="spread">
            <strong>我的讨论</strong>
            <button className="link" onClick={() => reset()}>
              另开一轮
            </button>
          </div>
          {prior.map((v) => (
            <button className="queueitem" onClick={() => reset(v)} key={v.id}>
              <span>
                {v.question || '未命名问题'}
                <small>
                  {stamp(v.at)} ·{' '}
                  {currentGuide(e, v)
                    ? v.done
                      ? '已复述'
                      : '上次进行到第 ' + v.step + ' 步'
                    : '原文已变更'}{' '}
                  {v.next}
                </small>
              </span>
            </button>
          ))}
        </section>
      )}
      <div className="spread guide-meta">
        <small role="status">
          {status || (brief ? '临时讨论 · 不写入记录' : '随输入保存 · 不发送至网关')}
        </small>
        {!brief && !has && (
          <button className="link" onClick={() => reset(startGuide(e), true)}>
            临时讨论
          </button>
        )}
        {brief && (
          <button className="link" onClick={() => reset()}>
            回到普通讨论
          </button>
        )}
        {has && (
          <button className="link" onClick={clear}>
            删除本轮
          </button>
        )}
      </div>
      {failed.current && <Banner tone="bad">本轮未写入。请先复制下面的草稿，再重新打开。</Banner>}
      {!valid ? (
        <>
          <Banner tone="warn">当前依据已变更或仍待核实，先核实材料。旧位置不再引用。</Banner>
          <p>{s.question}</p>
          <p>{s.own}</p>
          <p>{s.next}</p>
          <button className="outline" onClick={jump} disabled={brief}>
            返回资料
          </button>
        </>
      ) : (
        <>
          {brief && (
            <Banner>本轮文字和提示不写入学习记录，不参与自测评价。要独立自测，请换一道题。</Banner>
          )}
          <div className="guide-grid">
            <div className="guide-paper">
              <div className="spread">
                <h2>我想问</h2>
                {has && (
                  <button className="link" onClick={() => reset(startGuide(e, ''))}>
                    新问题
                  </button>
                )}
              </div>
              <textarea
                aria-label="辅导问题"
                rows={2}
                maxLength={600}
                value={s.question}
                placeholder="用自己的话说清卡在哪里"
                readOnly={!!(s.step || s.own || s.contrast || s.compare)}
                onChange={(x) => void change({ question: x.target.value, pick: '' })}
              />
              {scope && (
                <Banner tone="warn">
                  本机无法确认本班考查内容。请核对班级、老师、学期和正式通知。
                </Banner>
              )}
              {scope && <NoticeLookup key={s.id}/>}
              <div className="spread">
                <small>{line ? '本人选取 · ' + line.id : '不会自动引用整篇材料'}</small>
                {source.length > 0 ? (
                  <button
                    className="link"
                    onClick={() => {
                      if (!valid) return
                      void change({}, 'read')
                      show(true)
                    }}
                  >
                    <BookOpen />
                    {line ? '换一句' : '找原文依据'}
                  </button>
                ) : (
                  <button className="link" onClick={jump} disabled={brief}>
                    回去补充原文
                  </button>
                )}
              </div>
              {!line && practice && (
                <div className="step-excerpts">
                  <small>本机提示依据 · {source.length > 2 ? '先取前两句，可换选' : '原句'}</small>
                  <p>{practice.source}</p>
                </div>
              )}
              {line && (
                <div className="guide-original">
                  <button className="cite-line" aria-pressed onClick={() => open(!evidence)}>
                    <strong>{line.id}</strong> {line.text}
                  </button>
                  {evidence && (
                    <div>
                      <small>
                        原文位置 · v{e.version} · {s.segment + 1} / {source.length}
                      </small>
                      {source.slice(Math.max(0, s.segment - 1), s.segment + 2).map((v) => (
                        <p key={v.id} aria-current={v.id === line.id ? 'location' : undefined}>
                          {v.id}　{v.text}
                        </p>
                      ))}
                    </div>
                  )}
                  <button className="link" onClick={() => open(!evidence)}>
                    {evidence ? '收起上下文' : '定位原句与上下文'}
                  </button>
                </div>
              )}
              <label className="labtext">
                已经试到哪一步？
                <textarea
                  rows={2}
                  aria-label="我试到哪一步"
                  maxLength={900}
                  placeholder="说说已有的判断或卡住的那一步"
                  value={s.tried}
                  onChange={(x) => void change({ tried: x.target.value })}
                />
              </label>
              {!brief &&
                !e.local &&
                valid &&
                s.tried.trim() &&
                s.question.trim() &&
                source.length > 0 && (
                  <button
                    className="outline step-action"
                    disabled={status === '保存中…' || failed.current}
                    onClick={() => openCoach(s)}
                  >
                    让 AI 看这一步 <ArrowRight size={16} />
                  </button>
                )}
            </div>
            <div className="guide-blackboard">
              <div className="spread">
                <small>
                  {practice
                    ? '根据原句 · 本机引导'
                    : s.pick
                      ? '当前思路'
                      : uncertain
                        ? '先核对方向'
                        : ranked.length
                          ? '本机推荐'
                          : '暂未匹配到专项方法'}
                </small>
                <button className="link" onClick={() => choose(!picker)}>
                  换个思路 <ChevronDown />
                </button>
              </div>
              <h2>{practice ? practice.guidance[0] : m.label}</h2>
              {picker && (
                <div className="toolstrip">
                  {[...methods, basic].map((o) => (
                    <button
                      key={o.label}
                      aria-pressed={o === m}
                      onClick={() => useKey(o === basic ? basic.unit + '-default' : o.unit)}
                    >
                      {o.label}
                    </button>
                  ))}
                </div>
              )}
              {uncertain && !picker && (
                <>
                  <small>现在线索还不够。可选一个方向，或先用下面的通用提示。</small>
                  <div className="toolstrip">
                    {ranked.map((r) => (
                      <button key={r.m.unit} onClick={() => useKey(r.m.unit)}>
                        试试{r.m.label}
                      </button>
                    ))}
                  </div>
                </>
              )}
              {!practice && !s.pick && !uncertain && ranked[0] && (
                <small>识别到 {ranked[0].cues.join('、')}，可以手动改。</small>
              )}
              {!brief&&!!s.tried.trim()&&valid&&<MemoryChoice local entry={e} apply={r=>{
                if(r?.style==='analogy')void change({compare:true,pick:pin},'read')
                if(r?.style==='contrast')void change({contrast:true,pick:pin},'read')
                if(r?.style==='steps')void change({step:Math.max(1,s.step),pick:pin},'hint')
              }}/>}
              {!s.tried.trim() && s.step === 0 && <p>先写一步。我会留住后面的线索。</p>}
              {hints.slice(0, s.step).map((v, i) => (
                <div className="guide-line" key={i}>
                  <small>0{i + 1}</small>
                  <p>{v}</p>
                </div>
              ))}
              {practice && s.step > 0 && !!s.tried.trim() && !brief && !e.local && valid && has && (
                <button
                  className="outline"
                  disabled={making || status === '保存中…' || failed.current}
                  onClick={() => void exercise()}
                >
                  {previous ? '查看这道换题' : '换个情境试试'} <ArrowRight size={16} />
                </button>
              )}
              {s.step > 0 &&
                !brief &&
                valid &&
                has &&
                !failed.current &&
                status !== '保存中…' && <ExperimentDoor e={e} session={s} />}
              {s.step < 3 && (
                <button
                  className="primary"
                  disabled={!s.question.trim() || !s.tried.trim()}
                  onClick={() =>
                    void change({ step: s.step + 1, pick: pin }, s.step === 2 ? 'read' : 'hint')
                  }
                >
                  {label[s.step]}
                  <ArrowRight />
                </button>
              )}
              <div className="row wrap">
                <button
                  className="link"
                  onClick={() => void change({ contrast: !s.contrast, pick: pin }, 'read')}
                >
                  {s.contrast ? '收起反例' : '举一个反例'}
                </button>
                <button
                  className="link"
                  onClick={() => void change({ compare: !s.compare, pick: pin }, 'read')}
                >
                  {s.compare ? '收起类比' : '换个讲法'}
                </button>
              </div>
              {s.contrast && (
                <p className="guide-contrast">
                  <b>另举一例</b>
                  {m.contrast}
                </p>
              )}
              {s.compare && (
                <p className="guide-contrast">
                  <b>类比和边界</b>
                  {m.analogy}
                </p>
              )}
              {(s.step > 1 || s.contrast || s.compare) && (
                <button
                  className="link"
                  onClick={async () => {
                    if (await change({ pick: pin }, 'read')) go('reader/' + m.unit)
                  }}
                  disabled={brief}
                >
                  自编讲义 · {units.get(m.unit)?.topic} <ArrowRight />
                </button>
              )}
              <small>例子来自拾问自编方法库，不能用来证明你的原文。</small>
            </div>
          </div>
          <details
            className="guide-tools"
            open={showMath}
            onToggle={(e) => toggleMath(e.currentTarget.open)}
          >
            <summary>检验等式 · 找一个不相等的值</summary>
            <p>这里只尝试寻找不相等的值，不求方程的解。候选值仍须符合题目条件。括号写清分母。</p>
            <div className="row">
              <input
                value={s.test}
                maxLength={100}
                aria-label="要检查的等式"
                placeholder="(x+1)^2=x^2+1"
                onChange={(x) => void change({ test: x.target.value, verify: false })}
              />
              <button
                className="outline"
                disabled={!s.test.trim()}
                onClick={() => void change({ verify: true }, 'read')}
              >
                代入试算
              </button>
            </div>
            {maths && (
              <p role="status">
                <b>{maths.title}　</b>
                {maths.detail}
              </p>
            )}
          </details>
          <section className="guide-talk">
            <div className="spread">
              <h2>
                <GraduationCap /> 换你来讲
              </h2>
              <small>自查 · 不判分</small>
            </div>
            <p>{m.next}</p>
            <textarea
              maxLength={1800}
              rows={3}
              value={s.own}
              aria-label="我的复述"
              placeholder="讲给同学听，试着交代条件和依据"
              onChange={(x) =>
                void change({ own: x.target.value, pick: pin, shared: false, done: false })
              }
            />
            {!s.shared ? (
              <button
                className="outline"
                disabled={!s.own.trim()}
                onClick={() => void change({ shared: true, pick: pin }, 'hint')}
              >
                帮我检查遗漏
              </button>
            ) : (
              <div className="guide-echo">
                <p>
                  你提到“{s.own.slice(0, 100)}
                  {s.own.length > 100 ? '…' : ''}”。这些是按词语查找的线索，请自行核对逻辑。
                </p>
                <div className="row wrap">
                  {checkWords(m, s.own).map((v) => (
                    <span key={v.label}>
                      {v.used ? '已提到 ' + v.used : '检查是否交代 ' + v.label}
                    </span>
                  ))}
                </div>
                <input
                  aria-label="还要核实什么"
                  value={s.next}
                  maxLength={600}
                  placeholder="待核实的地方（选填）"
                  onChange={(x) => void change({ next: x.target.value, done: false })}
                />
                <div className="spread">
                  <button
                    className="primary"
                    onClick={() => void change({ done: true })}
                    disabled={s.done}
                  >
                    {s.done ? (
                      <>
                        <Check />
                        已复述
                      </>
                    ) : (
                      '完成本轮复述'
                    )}
                  </button>
                  {!brief && s.done && (
                    <button className="link" onClick={() => go('test/' + e.id)}>
                      回原题再试 <ArrowRight />
                    </button>
                  )}
                </div>
              </div>
            )}
          </section>
          <button className="link" onClick={() => toggle(!explain)}>
            本机如何选择思路？{explain ? <ChevronUp /> : <ChevronDown />}
          </button>
          {explain && (
            <p>
              结合学科术语和 216 条自编问法做邻近匹配，在 12
              种学习方法里推荐一种。只检查提到的词与有限数值，不会验证整段推理。想用模型时，写下你的尝试，点「让
              AI 看这一步」，先核对内容再发送。
            </p>
          )}
          {review && previous && !e.local && valid && !brief && (
            <Modal
              title="本机换题"
              onClose={() => {
                cursor.current = e.updated
                showReview(false)
              }}
            >
              <small>{localProvider}</small>
              <StepCheck entry={e} chat={previous} />
              <button className="link" onClick={() => go('today')}>
                回到今日
              </button>
            </Modal>
          )}
          {stepCoach && !brief && valid && !e.local && (
            <Coach
              entry={e}
              step={stepCoach}
              close={() => {
                cursor.current = e.updated
                openCoach(undefined)
              }}
            />
          )}
          {library && (
            <Evidence
              source={source}
              s={s}
              select={(i) => void change({ segment: i, checked: true }, 'read')}
              close={() => show(false)}
            />
          )}
        </>
      )}
    </section>
  )
}
