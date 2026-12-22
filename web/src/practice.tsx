import { useState, useRef, useEffect } from 'react'
import { Lightbulb, Check, Clock3, Eye, ArrowRight, CalendarDays, RotateCcw } from 'lucide-react'
import {
  aidLabel,
  newId,
  begin,
  hasSecond,
  hint,
  reflect,
  resultLabel,
  stamp,
  submit,
  withHelp,
  type Entry,
  type Draft,
  type Mark,
} from './model.ts'
import { Banner, Input, Modal, Plan, Title, errorText, useApp, usePrevent } from './ui.tsx'
import { Original } from './media.tsx'
import { AnswerCapture } from './answer-capture.tsx'
import { AnswerRecord, MistakeEditor } from './answer-record.tsx'
import { inheritHelp, photoKey, readyToSend } from './answer-evidence.ts'
export default function Practice({ entry: e }: { entry: Entry }) {
  const { edit, save, go, block, notice } = useApp()
  const [pending, setPending] = useState(false)
  const [d, set] = useState<Draft>(() => e.draft ?? begin(e))
  const [finished, finish] = useState(''),
    [evidence, explain] = useState(false),
    [showHint, reveal] = useState(false)
  const [modal, show] = useState(''),
    [objection, object] = useState(''),
    [busy, wait] = useState(false)
  const [rewrite, rehearse] = useState<string | null>(null)
  const [status, check] = useState<'start' | 'match' | 'miss'>('start')
  const [dirty, change] = useState(false)
  const result = e.attempts.find((a) => a.id === finished),
    back = 'item/' + e.id
  const [autosave, auto] = useState('')
  const timer = useRef(0)
  const revision = useRef(0)
  const [writing, setWriting] = useState(false)
  usePrevent(!finished && (dirty || pending) ? '答卷或附图、口述草稿尚未保存。确认离开？' : '')
  function update(next: Draft) {
    revision.current++
    set(next)
    change(true)
    auto('正在保存草稿…')
  }
  async function saveDraft() {
    window.clearTimeout(timer.current)
    // Typing while IndexedDB is committing must not mark a newer draft as saved.
    const snapshot = revision.current
    setWriting(true)
    const ok = await edit(e, (x) => ({ ...x, draft: inheritHelp(x, d) }))
    setWriting(false)
    if (revision.current !== snapshot) return false
    if (ok) {
      change(false)
      auto('草稿已存到本机')
    } else auto('草稿未保存')
    return ok
  }
  useEffect(() => {
    if (!dirty || finished || busy || writing) return
    timer.current = window.setTimeout(() => {
      void saveDraft()
    }, 800)
    return () => window.clearTimeout(timer.current)
  }, [d, finished, busy, e.updated])
  // An immediately closed tab must not turn a viewed hint into an unassisted attempt.
  async function assist(level: 'hint' | 'read') {
    if (writing || busy || finished || pending) return
    window.clearTimeout(timer.current)
    wait(true)
    const next = withHelp(inheritHelp(e, d), level)
    const snapshot = ++revision.current
    const ok = await edit(e, (x) => ({ ...x, draft: next }))
    if (ok) {
      if (revision.current === snapshot) {
        set(next)
        change(false)
        auto('草稿已存到本机')
      } else {
        set((current) => ({ ...current, help: next.help, initialAnswer: next.initialAnswer }))
      }
      if (level === 'hint') reveal(true)
      else explain(true)
      show('')
    }
    wait(false)
  }
  async function attach(picture: Blob | null, response: string) {
    if (writing || busy || finished) return false
    window.clearTimeout(timer.current)
    wait(true)
    const artwork = picture ? newId() : undefined
    const next = { ...inheritHelp(e, d), response, artwork, detached: undefined }
    const snapshot = ++revision.current
    const ok = await save((s) => {
      const item = s.entries.find((row) => row.id === e.id)
      if (!item || item.version !== e.version || item.updated !== e.updated ||
          item.archived || item.verify || item.attempts.at(-1)?.dispute)
        throw Error('资料已变化，请回到疑问核对。')
      const changed = { ...item, draft: next, updated: Math.max(Date.now(), item.updated + 1) }
      return { ...s, entries: [changed, ...s.entries.filter((x) => x.id !== e.id)], resume: e.id }
    }, picture && artwork ? new Map([[photoKey(artwork), picture]]) : undefined)
    if (ok) {
      if (revision.current === snapshot) {
        set(next)
        change(false)
        auto('草稿已存到本机')
      } else {
        set((current) => ({ ...current, artwork, detached: undefined }))
      }
    }
    wait(false)
    return ok
  }
  async function send() {
    if (!readyToSend(e, d) || busy || writing || pending) return
    window.clearTimeout(timer.current)
    wait(true)
    try {
      const saved = submit(e, d)
      if (await edit(e, () => saved)) {
        block('')
        change(false)
        finish(saved.attempts.at(-1)!.id)
        window.scrollTo(0, 0)
      }
    } catch (err) {
      notice(errorText(err))
    } finally {
      wait(false)
    }
  }
  if (result) {
    const cloze =
      e.kind === 'cloze' &&
      !e.archived &&
      !e.verify &&
      !result.dispute &&
      !result.variation &&
      result.version === e.version &&
      !result.changed &&
      !!result.reference &&
      result.id === e.attempts.at(-1)?.id
    const before = e.attempts.at(-2)
    const previous =
      cloze &&
      before &&
      !before.dispute &&
      !before.changed &&
      !before.variation &&
      before.version === e.version &&
      before.verdict === 'retry' &&
      before.prompt === result.prompt
        ? before
        : null
    const canTry = cloze && result.verdict === 'retry'
    if (canTry && rewrite !== null) {
      return (
        <div className="reading">
          <section className="sheet stack">
            <h2>当场订正</h2>
            <p className="prose">{result.prompt}</p>
            <small>只练这一次，不改原答、复习时间或独立作答记录。</small>
            <Input
              label="重新写下原词"
              value={rewrite}
              set={(text) => {
                rehearse(text)
                check('start')
              }}
              multi={2}
            />
            {status === 'miss' && <Banner tone="warn">仍有差别。请检查大小写和词中空格。</Banner>}
            <button
              className="primary"
              disabled={!rewrite.trim()}
              onClick={() => {
                if (rewrite.trim() === result.reference.trim()) {
                  check('match')
                  rehearse(null)
                } else check('miss')
              }}
            >
              核对订正
            </button>
            <button className="link" onClick={() => rehearse(null)}>
              返回本次反馈
            </button>
          </section>
        </div>
      )
    }
    const reference = result.reference || e.text
    return (
      <div className="reading">
        <Title title="作答反馈" back={back} />
        <section className="sheet stack">
          <div className="row">
            <small>
              {result.variation ? '换题' : '原题'} · {aidLabel[result.help]}
            </small>
          </div>
          <h2 className="question">
            {result.dispute ? '已暂停判断，等待核实' : resultLabel[result.verdict]}
          </h2>
          {result.changed && <Banner>参考已有更正，请查看当时的判断记录。</Banner>}
          {previous ? (
            <>
              <h3>对照上次错误</h3>
              <div className="comparison">
                <div>
                  <small>上次写成 · {stamp(previous.at)}</small>
                  <strong>{aidLabel[previous.help]}</strong>
                  <p className="prose">{previous.response}</p>
                </div>
                <div>
                  <small>本次作答 · {stamp(result.at)}</small>
                  <strong>{aidLabel[result.help]}</strong>
                  <p className="prose">{result.response}</p>
                </div>
              </div>
            </>
          ) : (
            <>
              <h3>我的作答</h3>
              <p className="prose">{result.response || (result.artwork ? "手写解答见附图。" : "这次未填写文字。")}</p>
            </>
          )}
          {result.why && <p>理由 · {result.why}</p>}
          {reference && (
            <>
              <h3>{result.reference ? '参考思路' : '材料原文'}</h3>
              <blockquote>{reference}</blockquote>
            </>
          )}
          <AnswerRecord entry={e} answer={result} current />
          {result.dispute && <p>我的异议 · {result.dispute}</p>}
          {!result.dispute && (result.verdict === 'retry' || result.self === 'retry' || result.mistake) && (
            <MistakeEditor entry={e} answer={result} />
          )}
          {canTry &&
            (status === 'match' ? (
              <Banner>本次订正相符。首次答卷和复习安排未改。</Banner>
            ) : (
              <button
                className="outline"
                onClick={() => {
                  check('start')
                  rehearse('')
                  window.scrollTo(0, 0)
                }}
              >
                遮住原词再写一次
              </button>
            ))}
          {e.media && !result.variation && e.kind === 'cover' && <Original m={e.media} />}
          {result.verdict === 'open' && !reference && (
            <p>没有写入参考答案。可以从疑问详情对照原件或补充参考。</p>
          )}
          <details>
            <summary>查看判断依据</summary>
            <p>{result.prompt}</p>
            <p>
              {stamp(result.at)} · 第 {result.version} 版
            </p>
            <p>
              {result.verdict === 'open'
                ? '开放问题由本人对照原文自评，系统不推断成绩。'
                : '本机只比较答案框与原词，忽略首尾空格。理由和附图未自动判分。'}
              {result.help === 'none' ? '未在此次作答中使用帮助。' : '已保留帮助情况。'}
            </p>
          </details>
          {result.variation && e.attempts.some((a) => !a.variation) && (
            <div className="comparison">
              {[[...e.attempts].reverse().find((a) => !a.variation)!, result].map((a) => (
                <div key={a.id}>
                  <small>
                    {a.variation ? '换题' : '上次原题'} · {stamp(a.at)}
                  </small>
                  <strong>{aidLabel[a.help]}</strong>
                  <p>{a.response}</p>
                </div>
              ))}
            </div>
          )}
          {!result.dispute && (
            <>
              <h3>现在感觉如何？</h3>
              <div className="tabs">
                {(
                  [
                    ['pass', '理解了'],
                    ['retry', '还想再练'],
                    ['open', '暂不判断'],
                  ] as [Mark, string][]
                ).map(([k, v]) => (
                  <button
                    key={k}
                    aria-pressed={result.self === k}
                    onClick={() => edit(e, (x) => reflect(x, k))}
                  >
                    {v}
                  </button>
                ))}
              </div>
              {(e.due.wrong || e.due.aid || e.due.practice) && (
                <Banner>已根据本次情况安排复习。可调整日期或停止提醒。</Banner>
              )}
              <button className="link" onClick={() => show('dispute')}>
                反馈有误？写下异议
              </button>
            </>
          )}
          <div className="row wrap">
            <button className="primary" onClick={() => go(back)}>
              回到疑问 <ArrowRight />
            </button>
            <button className="outline" onClick={() => show('plan')}>
              <CalendarDays />
              安排复习
            </button>
          </div>
        </section>
        {modal === 'plan' && <Plan entry={e} close={() => show('')} />}
        {modal === 'dispute' && (
          <Modal title="记录异议" onClose={() => show('')}>
            <Input value={objection} set={object} label="我的说明" multi={3} />
            <button
              className="primary"
              disabled={!objection.trim()}
              onClick={async () => {
                if (
                  await edit(e, (x) => ({
                    ...x,
                    attempts: x.attempts.map((a) =>
                      a.id === result.id ? { ...a, dispute: objection } : a,
                    ),
                  }))
                ) {
                  show('')
                  notice('已列入待核实，提醒暂停')
                }
              }}
            >
              标为待核实
            </button>
          </Modal>
        )}
      </div>
    )
  }
  if (e.archived || e.verify || e.attempts.at(-1)?.dispute)
    return (
      <div className="sheet stack">
        <p>本条已存档或正在核实，暂不安排答题。</p>
        <button className="outline" onClick={() => go(back)}>
          查看材料
        </button>
      </div>
    )
  return (
    <div className="reading">
      <Title title="独立作答" back={back} />
      <section className="sheet stack">
        <div className="sectionhead">
          <span className="pill">
            {e.course} · {d.variation ? '换题' : '原题'}
          </span>
          <small>{aidLabel[d.help]}</small>
        </div>
        <h2 className="question">{d.prompt}</h2>
        {e.kind === 'cover' && e.media && !d.variation && (
          <Original m={e.media} covered={!evidence} />
        )}
        {hasSecond(e) && !pending && !busy && !e.draft && !dirty && !showHint && !evidence && (
          <button className="link" onClick={() => set(begin(e, !d.variation))}>
            <RotateCcw />
            {d.variation ? '本次重做原题' : '改做换题'}
          </button>
        )}
        <Input
          label="我的答案"
          max={2000}
          value={d.response}
          set={(response) => update({ ...d, response })}
          multi={3}
          placeholder="先写下自己的想法…"
        />
        <Input
          label="为什么这样答？"
          optional
          value={d.why}
          set={(why) => update({ ...d, why })}
          multi={2}
          placeholder="记录依据，方便以后找回自己的思路"
        />
        <AnswerCapture key={d.opened} entry={e} draft={d} update={update} attach={attach}
          disabled={busy || writing} setPending={setPending} />
        <div className="row wrap">
          <button
            className="textbutton"
            disabled={pending || busy || writing}
            onClick={() => assist('hint')}
          >
            <Lightbulb />
            提示一步
          </button>
          <button className="textbutton" disabled={pending || busy} onClick={() => show('help')}>
            <Eye />
            {d.variation ? '查看参考思路' : '对照原文'}
          </button>
        </div>
        {showHint && <Banner>本机提示 · {hint(e, d.variation)}</Banner>}
        {evidence && (
          <>
            <blockquote>
              {d.variation
                ? e.transfer?.key
                : e.text || e.term || '没有文字依据，回到疑问后可补充。'}
            </blockquote>
            {e.media && !d.variation && e.kind !== 'cover' && <Original m={e.media} />}
          </>
        )}
        <hr />
        <div className="row wrap">
          <button
            className="primary"
            disabled={!readyToSend(e, d) || pending || busy || writing}
            onClick={send}
          >
            <Check />
            提交作答
          </button>
          <button
            className="outline"
            disabled={pending || busy || writing}
            onClick={async () => {
              wait(true)
              if (await saveDraft()) {
                block('')
                go('today')
                notice('草稿已保存，回到「继续上次」续答')
              } else wait(false)
            }}
          >
            <Clock3 />
            稍后继续
          </button>
          <small>{pending ? '请先确认或放弃这次口述或附图。' : autosave}</small>
        </div>
      </section>
      {modal === 'help' && (
        <Modal title="查看后会留下帮助记录" onClose={() => show('')}>
          <p>保留这份作答。下一次换题可以再独立试试。</p>
          <div className="row">
            <button
              className="primary"
              disabled={pending || busy || writing}
              onClick={() => assist('read')}
            >
              查看
            </button>
            <button className="outline" onClick={() => show('')}>
              再想想
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
