import { amountMessage, missingAmount } from '../../server/learning/evidence.mjs'
import { useState, useEffect, useRef } from 'react'
import { authorise, settle, type Receipt } from './privacy.ts'
import { nearby, drillFrom } from './catalog.ts'
import { Match } from './campus.tsx'
import { ModelAllowance } from './model-allowance.tsx'
import { Send } from 'lucide-react'
import { ModelLink } from './model-link.tsx'
import { localProvider } from './step-check.ts'
import { StepCheck } from './step-try.tsx'
import type { Session } from './guide.ts'
import { ask, modes, targetName, type ResponseData } from './service.ts'
import { matchingBases, localContrast } from './comparison.ts'
import {
  sentences,
  begin,
  withHelp,
  reviewAnswer,
  type Entry,
  type Mode,
  type Transfer,
} from './model.ts'
import { Banner, Modal, Input, errorText, useApp, Spinner } from './ui.tsx'

export function TransferForm({
  entry: e,
  close,
  proposed,
}: {
  entry: Entry
  close: () => void
  proposed?: Transfer
}) {
  const { edit, notice } = useApp()
  const [p, setP] = useState(proposed?.prompt || e.transfer?.prompt || ''),
    [f, setF] = useState(proposed?.focus || e.transfer?.focus || ''),
    [k, setK] = useState(proposed?.key || e.transfer?.key || '')
  const [ok, check] = useState(false)
  const [round, setRound] = useState(0)
  const [authorship, origin] = useState(proposed?.source || e.transfer?.source || 'me')
  const example = localContrast(e, round)
  const topic = nearby(e.prompt, e.text)?.t
  function vary() {
    if (!example) return
    if (
      (p || f || k) &&
      !window.confirm('将替换本窗口的题目、条件和参考思路，保存前不会影响已关联的换题。继续吗？')
    )
      return
    setP(example.prompt)
    setF(example.focus)
    setK(example.key)
    origin('rule')
    setRound(round + 1)
    check(false)
  }
  return (
    <Modal title="准备一道换题" onClose={close}>
      <small>保留原来想学会的内容，换一个对象、条件或场景。作答前只展示新问题。</small>
      {topic && (
        <button
          className="outline"
          onClick={() => {
            if ((p || f || k) && !window.confirm('用内置综合题替换草稿？保存前不会影响原题。'))
              return
            const x = drillFrom(topic)
            setP(x.prompt)
            setF(x.focus)
            setK(x.key)
            origin('course')
            check(false)
          }}
        >
          用「{topic.title}」的配套变式
        </button>
      )}
      {authorship === 'course' && (
        <small>来自拾问自编短课，待学科复核。这里会显示参考依据，盲测请先从课程页进入练习。</small>
      )}
      {example && (
        <Banner>
          原材料中上月和去年同月的数量相同，算对数字仍可能选错分母。
          <br />
          <button className="link" onClick={vary}>
            {round ? '再换一组条件' : '用本机规则生成不同基数的换题'}
          </button>
        </Banner>
      )}
      {authorship === 'rule' && (
        <small>规则生成的练习数据。请核对月份、单位与计算结果，可自行改题。</small>
      )}
      <Input
        label="新情境与问题"
        value={p}
        set={(v) => {
          setP(v)
          check(false)
        }}
        multi={3}
      />
      {matchingBases(p, e.prompt) && (
        <Banner tone="warn">
          本机检查 ·
          上月和去年同月的数值相同，选错分母也可能算对。可以改一个基数并复算参考，或保留题目、要求解释比较依据。
        </Banner>
      )}
      <Input
        label="要检验的条件"
        placeholder="例如 哪个条件改变后，原先的结论不再成立？"
        value={f}
        set={(v) => {
          setF(v)
          check(false)
        }}
        max={320}
      />
      <Input
        label="核对后的参考思路"
        value={k}
        set={(v) => {
          setK(v)
          check(false)
        }}
        multi={3}
      />
      <label className="toggle">
        <input type="checkbox" checked={ok} onChange={(v) => check(v.target.checked)} />
        我已核对题目、条件和参考思路，题面没有泄露答案
      </label>
      {e.draft?.variation && <Banner tone="warn">先完成当前换题草稿，再修改关联。</Banner>}
      <button
        className="primary"
        disabled={
          !ok ||
          !f.trim() ||
          !p.trim() ||
          !k.trim() ||
          p.trim() === e.prompt.trim() ||
          e.draft?.variation
        }
        onClick={async () => {
          if (
            await edit(e, (x) => ({
              ...x,
              transfer: {
                prompt: p.trim(),
                focus: f.trim(),
                key: k.trim(),
                source: authorship,
                lesson: authorship === 'course' ? topic?.id : undefined,
              },
            }))
          ) {
            notice('已关联。原题作答和换题答卷分开记录。')
            close()
          }
        }}
      >
        关联到这条疑问
      </button>
    </Modal>
  )
}
export function ChatReview({
  entry: e,
  chat: c,
  response = false,
}: {
  entry: Entry
  chat: Entry['chat'][number]
  response?: boolean
}) {
  const { edit, notice } = useApp()
  const [busy, wait] = useState(false)
  const [note, write] = useState(c.comment ?? '')
  const [editing, show] = useState(false)
  const changed = !!c.version && c.version !== e.version
  async function mark(pending: boolean) {
    if (busy || e.local) return
    wait(true)
    const ok = await edit(e, (item) => reviewAnswer(item, c.at, pending, note))
    wait(false)
    if (ok) {
      show(false)
      notice(
        pending
          ? '已加入「复习计划 → 待核实」。原有安排不变。'
          : '已结束这条核实，保留原回答和备注。',
      )
    }
  }
  return (
    <>
      <div className={response ? 'evidence-split' : 'stack'}>
        <div>
          <h3>
            {c.provider === localProvider
              ? '本机提示'
              : c.provider === '网关规则辅导 · 模型提示未采用'
                ? '规则提示'
                : c.provider === '网关规则换题'
                  ? '换题检查'
                  : '模型回答'}
          </h3>
          <p className="prose">{c.answer}</p>
        </div>
        <div>
          <h3>当时引用的原句</h3>
          {c.source ? (
            <blockquote className="prose">{c.source}</blockquote>
          ) : (
            <Banner tone="warn">模型没有给出可核对的原句。</Banner>
          )}
        </div>
      </div>
      <small>
        {changed
          ? '材料版本已更新，请对照最新原文。'
          : '请核对回答是否能从原句推出，特别是数字、条件和因果关系。'}
      </small>
      {c.pending && <Banner tone="warn">这条回答待核实。保留原始记录，复习安排不变。</Banner>}
      {c.probe && <StepCheck entry={e} chat={c} />}
      {!editing && c.comment && <p className="prose">核对备注 · {c.comment}</p>}
      {editing ? (
        <>
          <Input
            label="想核对的地方"
            optional
            multi={2}
            value={note}
            set={write}
            max={500}
            placeholder="哪一句缺少依据？可以留给老师或自己确认。"
          />
          <div className="row wrap">
            <button className="primary" disabled={busy} onClick={() => mark(true)}>
              {c.pending ? '保存核对备注' : '加入待核实'}
            </button>
            <button
              className="textbutton"
              disabled={busy}
              onClick={() => {
                show(false)
                write(c.comment ?? '')
              }}
            >
              取消
            </button>
          </div>
        </>
      ) : (
        <div className="row wrap">
          <button className="link" onClick={() => show(true)}>
            {c.pending ? '编辑核对备注' : '这条回答存疑'}
          </button>
          {c.pending && (
            <button className="outline" disabled={busy} onClick={() => mark(false)}>
              结束核实
            </button>
          )}
        </div>
      )}
    </>
  )
}

import { MemoryChoice, useChoices } from './companion-panel.tsx'
import { withStyle, type Reminder } from './companion.ts'
import { deviceMemory } from './storage.ts'
type CoachProps = { entry: Entry; close: () => void; step?: Session; initialSegment?: number; openGuide?: () => void }

export function Coach(props: CoachProps) {
  const { entry, step } = props
  // A pending selection belongs to this material and this attempt only.
  const scope = [entry.id, entry.version, entry.sourceRevision, step?.id].join('/')
  return <CoachForm key={scope} {...props} />
}

function CoachForm({ entry: e, close, step, initialSegment, openGuide }: CoachProps) {
  const { server, go, edit, save } = useApp()
  const source = sentences(e.text)
  const [picked, set] = useState<string[]>(() =>
      step?.checked && source[step.segment]
        ? [source[step.segment].id]
        : initialSegment!==undefined ? (source[initialSegment]?[source[initialSegment].id]:[]) : source.slice(0, step ? 2 : 1).map((s) => s.id),
    ),
    [mode, select] = useState<Mode>(step ? 'diagnose' : 'hint')
  const [attempt, tryStep] = useState(step?.tried ?? '')
  const check = mode === 'diagnose'
  const [q, question] = useState(step?.question ?? e.prompt.slice(0, 600)),
    [confirm, review] = useState(false)
  const [answer, result] = useState<ResponseData & { at: number }>(),
    [error, fail] = useState(''),
    [stage, wait] = useState<'' | 'asking' | 'saving'>('')
  const busy = !!stage
  const current = answer && e.chat.find((c) => c.at === answer.at)
  const ctrl = useRef<AbortController | null>(null)
  const [proposal, propose] = useState<Transfer>()
  const selected = source.filter((v) => picked.includes(v.id))
  const [preference, choose] = useState<Reminder>()
  const choices = useChoices(e)
  const invalid =
    !!preference &&
    !choices.some(
      ({ reminder: r }) =>
        r.id === preference.id &&
        r.saved === preference.saved &&
        r.style === preference.style &&
        r.note === preference.note,
    )
  const outgoing = withStyle(q, invalid ? undefined : preference)
  useEffect(() => {
    if (invalid) {
      choose(undefined)
      review(false)
      fail('这条记忆已修改、关闭或撤回。请重新核对发送范围。')
    }
  }, [invalid])
  const gap = missingAmount({ mode, question: q, sources: selected })
  const previousServer = useRef(server)
  useEffect(() => {
    const previous = previousServer.current
    previousServer.current = server
    if (
      previous &&
      (previous.account !== server?.account ||
        previous.token !== server?.token ||
        previous.url !== server?.url)
    ) {
      ctrl.current?.abort()
      close()
    }
  }, [server, close])
  function stop() {
    if (stage === 'asking') ctrl.current?.abort()
  }
  function cancel() {
    ctrl.current?.abort()
    close()
  }
  useEffect(() => () => ctrl.current?.abort(), [])
  async function send() {
    if (
      !server ||
      e.local ||
      e.verify ||
      e.archived ||
      !confirm ||
      invalid ||
      outgoing.length > 600 ||
      gap ||
      busy ||
      ctrl.current ||
      (check && !attempt.trim())
    )
      return
    wait('asking')
    fail('')
    const ac = new AbortController()
    ctrl.current = ac
    let submitted = false
    const timer = window.setTimeout(() => ac.abort('timeout'), 90000)
    const ticket: Receipt = {
      id: crypto.randomUUID(),
      entry: e.id,
      at: Date.now(),
      version: e.version,
      dest: server.url,
      refs: selected.map((v) => v.id),
      mode,
      state: 'started',
    }
    let final: Receipt['state'] = 'lost'
    try {
      if (!(await save((d) => authorise(d, e, ticket))))
        throw Error('发送前复核失败，没有发出请求。请重新选择。')
      if (ac.signal.aborted) return
      if (preference) {
        const fresh = await deviceMemory()
        if (
          !fresh.enabled ||
          !fresh.rows.some(
            (r) =>
              r.id === preference.id &&
              r.saved === preference.saved &&
              r.style === preference.style &&
              r.note === preference.note,
          )
        ) {
          review(false)
          choose(undefined)
          throw Error('记忆已更改，这次没有发送。')
        }
        if (ac.signal.aborted) return
      }
      submitted = true
      const response = await ask(
        server,
        mode,
        outgoing,
        selected,
        ac.signal,
        check ? attempt : undefined,
      )
      if (ac.signal.aborted) return
      window.clearTimeout(timer)
      final = 'ok'
      wait('saving')
      const chat = {
        at: Math.max(Date.now(), (e.chat.at(-1)?.at ?? 0) + 1),
        version: e.version,
        question: q,
        answer: response.answer,
        source: selected
          .filter((x) => response.citations.includes(x.id))
          .map((s) => s.id + ' ' + s.text)
          .join('\n'),
        provider: response.provider,
        ...(check && response.next && response.reference && response.citations.length
          ? {
              probe: {
                prompt: response.next,
                reference: response.reference,
                calculation: response.calculation,
                revision: e.sourceRevision ?? 1,
              },
            }
          : {}),
      }
      if (
        !(await edit(e, (x) => ({
          ...x,
          chat: [...x.chat, chat],
          draft:
            mode === 'transfer'
              ? x.draft
              : withHelp(x.draft ?? begin(x, false), mode === 'hint' || check ? 'hint' : 'read'),
        })))
      )
        throw Error('资料有变化。请核对当前版本后再试。')
      result({ ...response, at: chat.at })
    } catch (err) {
      if (!ac.signal.aborted) {
        const message =
          err instanceof TypeError
            ? '未连接到网关。检查网络、服务地址和站点授权，或改用本机提示。'
            : errorText(err)
        fail(
          submitted && final !== 'ok'
            ? message + ' 问题和选句保留在本页。重试前可核对剩余次数。'
            : message,
        )
      }
    } finally {
      window.clearTimeout(timer)
      const stopped = ac.signal.aborted && final !== 'ok'
      if (stopped) {
        const reason = ac.signal.reason === 'timeout' ? '等待超时。' : '已停止等待。'
        fail(
          reason +
            (submitted ? '网关可能已收到请求并计次。' : '尚未提交给网关。') +
            '问题和选句保留在本页，不会自动重发。',
        )
      }
      await save((d) => settle(d, ticket.id, stopped ? 'cancelled' : final))
      ctrl.current = null
      wait('')
    }
  }
  if (proposal) return <TransferForm entry={e} close={close} proposed={proposal} />
  return (
    <Modal title={step ? '让 AI 看这一步' : '结合原文问 AI'} onClose={cancel} wide>
      {!step && !busy && !e.verify && !e.archived && !answer && !confirm && (
        <button
          className="primary"
          onClick={() => {
            cancel()
            if (openGuide) openGuide()
            else go('guide/' + e.id)
          }}
        >
          本机分步辅导 · 不用配置
        </button>
      )}
      {!step &&
        (!server || !source.length || e.local || error) &&
        !e.draft?.variation &&
        e.kind !== 'cover' &&
        e.kind !== 'cloze' && (
          <Match
            entry={e}
            open={() =>
              edit(e, (x) => ({ ...x, draft: withHelp(x.draft ?? begin(x, false), 'read') }))
            }
          />
        )}

      {e.local ? (
        <Banner>这条资料仅限本机，不能发给模型。</Banner>
      ) : !server ? (
        <>
          <Banner>还没有连接模型。疑问已在本地保存，可先用本机提示和内置短课。</Banner>
          <ModelLink compact />
          <button className="outline" onClick={() => go('studio')}>
            用学习账号连接团队模型
          </button>
          {step && (
            <button className="primary" onClick={cancel}>
              回到本机提示
            </button>
          )}
          <button className="outline" onClick={() => go('settings/' + e.id)}>
            查看模型设置
          </button>
        </>
      ) : !source.length ? (
        <Banner>没有可发送的原句。请先在详情里补充材料文字，不会发送图片或录音。</Banner>
      ) : answer && current ? (
        <>
          <span className="pill">
            {answer.provider === '网关规则换题'
              ? '网关规则换题 · 使用虚构数据'
              : answer.provider.startsWith('网关规则')
                ? answer.provider
                : '模型生成 · ' + answer.provider}
          </span>
          <ChatReview entry={e} chat={current} response />
          {!check && !current.pending && current.source && answer.next && answer.reference && (
            <>
              <h3>待核对的练习草稿</h3>
              <p>{answer.next}</p>
              <p>参考思路 · {answer.reference}</p>
              <button
                className="primary"
                onClick={() =>
                  propose({
                    prompt: answer.next,
                    key: answer.reference,
                    focus: answer.answer,
                    source: answer.provider === '网关规则换题' ? 'rule' : 'model',
                  })
                }
              >
                检查并关联换题
              </button>
            </>
          )}
          <button className="outline" onClick={close}>
            {step ? '回到分步辅导' : '回到疑问'}
          </button>
        </>
      ) : (
        <>
          {!confirm ? (
            <>
              <ModelLink compact />
              {error && <Banner tone="bad">{error}</Banner>}
              <div className="tabs step-tabs">
                {(['diagnose', 'hint', 'explain', 'transfer'] as Mode[]).map((t) => (
                  <button aria-pressed={mode === t} key={t} onClick={() => select(t)}>
                    {modes[t]}
                  </button>
                ))}
              </div>
              <MemoryChoice
                entry={e}
                chosen={preference}
                apply={(r) => {
                  choose(r)
                  fail('')
                }}
              />
              {outgoing.length > 600 && (
                <Banner tone="bad">附加讲法后超过 600 字。请精简问题或取消本次使用。</Banner>
              )}
              <Input label="要问的问题" multi={2} value={q} set={question} max={600} />
              {check && (
                <>
                  <Input
                    label="我刚才试了这一步"
                    multi={2}
                    max={900}
                    value={attempt}
                    set={tryStep}
                    placeholder="把你的判断、算式或疑点写在这里"
                  />
                  <small>
                    只看这一步和你选的原文，给一条提示和一道新题。可以先不看题，明天再做。
                  </small>
                </>
              )}
              <strong>选择 1 至 4 句材料</strong>
              <div className="quotes">
                {source.map((s) => (
                  <label className="quote" key={s.id}>
                    <input
                      type="checkbox"
                      checked={picked.includes(s.id)}
                      disabled={!picked.includes(s.id) && picked.length === 4}
                      onChange={(v) =>
                        set((old) =>
                          v.target.checked ? [...old, s.id] : old.filter((id) => id !== s.id),
                        )
                      }
                    />
                    <span>{s.id}</span>
                    <span className="source-quote">{s.text}</span>
                  </label>
                ))}
              </div>
              <button
                className="primary"
                disabled={
                  !q.trim() ||
                  invalid ||
                  outgoing.length > 600 ||
                  !picked.length ||
                  (check && !attempt.trim())
                }
                onClick={() => review(true)}
              >
                预览发送范围
              </button>
            </>
          ) : (
            <>
              <span className="pill">{modes[mode]}</span>
              <strong className="prose">{outgoing}</strong>
              {check && (
                <div className="step-preview">
                  <small>我的尝试 · 本次将发送</small>
                  <p className="prose">{attempt.trim()}</p>
                </div>
              )}
              {selected.map((s) => (
                <blockquote key={s.id}>
                  {s.id} {s.text}
                </blockquote>
              ))}
              <Banner>
                {targetName(server.info) || '自建网关 · 模型未核对'} · {server.url}
                {'\n'}
                仅发送本次问题、{check ? '尝试、' : ''}所选原句和请求类型。
                {server.info?.provider === 'DeepSeek'
                  ? '文字将发往 DeepSeek，可能产生费用。'
                  : server.info?.provider === 'Ollama'
                    ? '由网关的 Ollama 处理。'
                    : '网关可能转交给模型服务商并计费。'}
                收到回答后会留下帮助记录，不会改写成绩。
              </Banner>
              <ModelAllowance server={server} busy={busy} />
              {error && <Banner tone="bad">{error}</Banner>}
              {gap && <Banner tone="bad">{amountMessage}</Banner>}
              <div className="row wrap">
                <button className="primary" disabled={busy || gap || invalid} onClick={send}>
                  {busy ? <Spinner /> : <Send />}
                  {stage === 'saving' ? '正在保存…' : busy ? '等待模型…' : '确认本次发送'}
                </button>
                <button
                  className="outline"
                  disabled={busy}
                  onClick={() => {
                    fail('')
                    review(false)
                  }}
                >
                  修改范围
                </button>
                {stage !== 'saving' && (
                  <button className="textbutton" onClick={busy ? stop : cancel}>
                    {busy ? '停止请求' : step && error ? '回到本机提示' : '先不用'}
                  </button>
                )}
              </div>
            </>
          )}
        </>
      )}
    </Modal>
  )
}
