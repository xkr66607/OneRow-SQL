import { useEffect, useRef, useState } from 'react'
import {
  ArrowRight,
  BookOpen,
  ChevronRight,
  Clock3,
  Eye,
  FileText,
  GitCompareArrows,
  Lightbulb,
  Network,
  NotebookPen,
  RefreshCw,
  Sparkles,
  Waypoints,
} from 'lucide-react'
import { Banner, Input, Title, useApp } from './ui.tsx'
import { Coach } from './coach.tsx'
import { anchor, createProject, lookup, type Activity } from './studio.ts'
import { currentGuide, startGuide, storeGuide } from './guide.ts'
import ExperimentDoor from './experiment-door.tsx'
import { useProject } from './method-links.tsx'
import { location as position, sentences, stamp, type Entry } from './model.ts'
import {
  activity,
  currentTask,
  draftFor,
  matches,
  neighbors,
  newPiece,
  returnAfterPrior,
  switchGoal,
  writePiece,
  type DraftPiece,
  type Method,
  type Page,
} from './learning-desk.ts'
import { PlanOptions, StarStrip, TrackSelector, useTask } from './desk-navigation.tsx'

function WorkTools({ e, p, help }: { e: Entry; p: Page; help: () => Promise<boolean> }) {
  const { lib, go, edit } = useApp()
  const { add } = useProject()
  const [coach, show] = useState(false)
  const hasLine = !!sentences(e.text)[p.segment]
  const existing = e.guidance?.find(
    (g) => currentGuide(e, g) && g.checked === hasLine && g.segment === (hasLine ? p.segment : -1),
  )
  const guide = existing ?? {
    ...startGuide(e),
    checked: hasLine,
    segment: hasLine ? p.segment : -1,
  }
  const project = (kind: Activity) =>
    lib.projects.list.find(
      (x) =>
        !x.archived &&
        x.kind === kind &&
        x.origin?.id === e.id &&
        x.origin.segment === p.segment &&
        lookup(lib.entries, x.origin),
    )
  async function guideHere() {
    const hash = location.hash
    if (!(await help()) || location.hash !== hash) return
    if (!existing && !(await edit(e, (x) => storeGuide(x, guide)))) return
    if (location.hash === hash) go('guide/' + e.id + '/' + guide.id)
  }
  async function open(kind: Activity) {
    const prior = project(kind)
    if (prior) {
      go('project/' + prior.id)
      return
    }
    const pin = anchor(e, p.segment)
    const created = createProject(kind, '', '', pin)
    await add(
      kind === 'research' && hasLine
        ? { ...created, preview: [pin], sources: [{ ...pin, segment: 0 }] }
        : created,
    )
  }
  return (
    <section className="sw1-section">
      <h2>用这份材料继续</h2>
      <div className="sw1-tools">
        <button className="outline" onClick={() => show(true)}>
          <Sparkles />问 AI 教师
        </button>
        <button className="outline" onClick={() => void guideHere()}>
          <Lightbulb />
          分步辅导
        </button>
        <ExperimentDoor e={e} session={guide} attach={!existing} />
        <button className="outline" onClick={() => open('research')}>
          <GitCompareArrows />
          {project('research') ? '继续原文对读' : '对照原句'}
        </button>
        <button className="outline" onClick={() => open('skill')}>
          <Waypoints />
          {project('skill') ? '继续技能训练' : '对比两次尝试'}
        </button>
        <button className="outline" onClick={() => go('test/' + e.id)}>
          <NotebookPen />
          {e.draft ? '继续作答' : '自己试一次'}
        </button>
      </div>
      <small>只关联当前资料。学法草稿不随工具自动发送。问 AI 时可查看实际选段和服务渠道。</small>
      {coach && (
        <Coach
          entry={e}
          initialSegment={p.segment}
          openGuide={() => void guideHere()}
          close={() => show(false)}
        />
      )}
    </section>
  )
}

function WorkEditor({
  e,
  p,
  method,
  adjust,
}: {
  e: Entry
  p: Page
  method: Method
  adjust: () => void
}) {
  const { go, block, notice, lib } = useApp()
  const { modify, suggest, open } = useTask()
  const priors =
    method === 'prior'
      ? neighbors(lib, e.id).filter((x) => x.outgoing && x.edge.kind === 'prior')
      : []
  const advice = suggest(e, p)!
  const a = advice.action
  const rows = sentences(e.text)
  const [draft, set] = useState<DraftPiece>(() => draftFor(p, method) ?? newPiece(p, method))
  const [reading, reveal] = useState(false),
    [busy, lock] = useState(false)
  const [state, mark] = useState<'clean' | 'saving' | 'saved' | 'failed'>('clean')
  const attempts = useRef(0)
  const active = useRef(true)
  const committing = useRef(false)
  useEffect(() => {
    active.current = true
    return () => {
      active.current = false
      block('')
    }
  }, [block])
  const saveDraft = async (patch: Partial<DraftPiece>) => {
    if (committing.current) return false
    const next = { ...draft, ...patch, at: Date.now() }
    set(next)
    const seq = ++attempts.current
    mark('saving')
    block('本次输入尚未保存，离开可能丢失。')
    const ok = await modify(e, (page) => writePiece(page, next))
    if (seq === attempts.current && active.current) {
      mark(ok ? 'saved' : 'failed')
      block(ok ? '' : '草稿写入失败，离开可能丢失。')
    }
    return ok
  }
  async function withHelp() {
    return (draft.help && state === 'saved') || (await saveDraft({ help: true }))
  }
  async function finish(gap: boolean) {
    if (!draft.first.trim() || committing.current) return
    committing.current = true
    lock(true)
    const piece = { ...draft, at: Date.now() }
    const ok = await modify(e, (page) => writePiece(page, piece, gap))
    if (ok) {
      if (active.current) {
        set(newPiece(p, method))
        mark('clean')
        reveal(false)
        block('')
      }
      notice(gap ? '疑问已保留，可以回看前提。' : '尝试已记录，可在下方对照。')
    }
    lock(false)
    committing.current = false
  }
  const failed = state === 'failed'
  return (
    <>
      <section className="sw1-paper">
        <div className="sw1-time">
          <span>
            <Clock3 />约 {advice.minutes} 分钟
          </span>
          <button className="link" disabled={failed} onClick={adjust}>
            <RefreshCw />
            换个学法
          </button>
        </div>
        <h2>{advice.label}</h2>
        <p className="sw1-because">{advice.reason}</p>
        <p>{a.hint}</p>
        {priors.slice(0, 3).map(({ entry }) => (
          <button
            className="sw1-row sw1-revisit"
            disabled={failed}
            key={entry.id}
            onClick={() => open(entry)}
          >
            <BookOpen />
            <span>
              <small>去补先修</small>
              {entry.prompt}
            </span>
            <ChevronRight />
          </button>
        ))}
        {method === 'prior' && (
          <button className="link" onClick={() => go('stars/' + e.id)}>
            <Network />
            查看或关联先修
          </button>
        )}
        {!!rows.length && (
          <div className="sw1-source">
            <div className="sectionhead">
              <b>
                原文 S{p.segment + 1}　·　v{p.version}
              </b>
              <button
                className="link"
                onClick={async () => {
                  if (reading) {
                    reveal(false)
                    return
                  }
                  if (await withHelp()) reveal(true)
                }}
              >
                <Eye />
                {reading ? '收起原文' : '查看原文'}
              </button>
            </div>
            {reading ? (
              <>
                <p>{rows[p.segment]?.text ?? '原句不可用，请重新选择。'}</p>
                {rows.length > 1 && (
                  <label className="field">
                    <span>切换原句（分开保留草稿）</span>
                    <select
                      value={p.segment}
                      disabled={failed}
                      onChange={(event) => {
                        const segment = Number(event.currentTarget.value)
                        void modify(e, (current) => {
                          const next = { ...current, segment }
                          const piece = draftFor(next, method) ?? newPiece(next, method)
                          return writePiece(next, {
                            ...piece,
                            help: true,
                            at: Date.now(),
                          })
                        })
                      }}
                    >
                      {rows.map((line, i) => (
                        <option key={line.id} value={i}>
                          {line.id}　{line.text.slice(0, 38)}
                        </option>
                      ))}
                    </select>
                  </label>
                )}
              </>
            ) : (
              <small>先写自己的想法。展开后，这一步会注明看过材料。</small>
            )}
          </div>
        )}
        <Input
          label={a.first}
          value={draft.first}
          set={(first) => {
            void saveDraft({ first })
          }}
          multi={3}
          max={2000}
        />
        <Input
          label={a.second}
          value={draft.second}
          set={(second) => {
            void saveDraft({ second })
          }}
          multi={2}
          max={2000}
        />
        <div className="sw1-time">
          <small role="status">
            {state === 'saving'
              ? '正在保存…'
              : failed
                ? '本机写入失败'
                : state === 'saved' || draftFor(p, method)
                  ? '本机草稿已保存'
                  : '输入后自动保存到本机'}
          </small>
          <small>{draft.help ? '看过材料或使用帮助' : '个人练习，不自动评分'}</small>
        </div>
        {failed && (
          <button className="outline" onClick={() => saveDraft({})}>
            重试保存草稿
          </button>
        )}
        <div className="row wrap">
          <button
            className="primary"
            disabled={busy || !draft.first.trim() || failed}
            onClick={() => finish(false)}
          >
            记录这次尝试
            <ArrowRight />
          </button>
          <button
            className="outline"
            disabled={busy || !draft.first.trim() || failed}
            onClick={() => finish(true)}
          >
            还有疑问
          </button>
        </div>
      </section>
      <WorkTools e={e} p={p} help={withHelp} />
    </>
  )
}

function PreviousWork({ e, p }: { e: Entry; p: Page }) {
  const { modify } = useTask()
  const { go } = useApp()
  if (!p.rounds.length && !p.drafts.length && !e.attempts.length) return null
  return (
    <section className="sw1-section">
      <div className="sectionhead">
        <h2>我的尝试</h2>
        <button className="link" onClick={() => go('item/' + e.id)}>
          原件与作答 <ChevronRight />
        </button>
      </div>
      {p.drafts.map((r, i) => {
        const here = r.version === p.version && r.revision === p.revision
        return (
          <details key={'d' + i}>
            <summary>
              草稿 · {activity(r.method).name}
              {e.text ? '　S' + (r.segment + 1) : ''}
              {here ? '' : ' · 旧版'}
            </summary>
            <p>{r.first}</p>
            <p>{r.second}</p>
            {here && (
              <button
                className="link"
                onClick={() =>
                  modify(e, (x) => ({
                    ...x,
                    goal: r.goal,
                    segment: r.segment,
                    chosen: r.method,
                  }))
                }
              >
                继续这份草稿
              </button>
            )}
          </details>
        )
      })}
      {p.rounds.map((r, i) => (
        <details key={'r' + r.at + i}>
          <summary>
            {activity(r.method).name}　·　
            {r.gap ? '还有疑问' : r.help ? '有帮助' : '本人自述'}
          </summary>
          <small>
            {stamp(r.at)}　·　v{r.version}
            {e.text ? ' / S' + (r.segment + 1) : ''}　·　
            {r.help ? '参考过材料或提示' : '未核验'}
          </small>
          <p>{r.first}</p>
          <p>{r.second}</p>
        </details>
      ))}
      {e.attempts.length > 0 && (
        <button className="sw1-row" onClick={() => go('item/' + e.id)}>
          <FileText />
          查看 {e.attempts.length} 次正式作答和帮助记录
          <ChevronRight />
        </button>
      )}
    </section>
  )
}

export default function TaskPage() {
  const { id, lib, go } = useApp()
  const task = currentTask(lib, id)
  const { modify, suggest, open } = useTask()
  const parent = returnAfterPrior(lib, id)
  const [options, show] = useState(false)
  if (!task)
    return (
      <>
        <Title title="学习任务" back="today" />
        <Banner>记录不可用，或原任务正在独立作答。请先回到资料库核对。</Banner>
        <button className="primary" onClick={() => go('library')}>
          打开资料库
        </button>
      </>
    )
  const { entry: e, page: p } = task
  const valid = matches(p, e),
    advice = suggest(e, p)
  return (
    <div className="sw1-main">
      <Title title="学习任务" back="today">
        <button className="outline" onClick={() => go('stars/' + e.id)}>
          <Network />
          星图
        </button>
      </Title>
      <div className="sw1-grid">
        <div>
          <section className="sw1-intro">
            <div className="sw1-time">
              <small>
                {e.course}　·　
                {!e.media && e.text ? '原文 v' + e.version : position(e)}
              </small>
              <button className="link" onClick={() => go('item/' + e.id)}>
                <BookOpen />
                原资料
              </button>
            </div>
            {parent && (
              <button className="sw1-row sw1-revisit" onClick={() => open(parent)}>
                <BookOpen />
                <span>
                  <small>回原任务</small>
                  {parent.prompt}
                </span>
                <ChevronRight />
              </button>
            )}
            <h2>{e.prompt}</h2>
            {valid && (
              <TrackSelector
                value={p.goal}
                choose={(goal) => {
                  if (goal !== p.goal) void modify(e, (x) => switchGoal(x, goal))
                }}
              />
            )}
          </section>
          {!valid ? (
            <div className="sw1-paper">
              <h2>材料已更新</h2>
              <p>原记录属于旧版本。对照原资料后再继续，旧草稿和尝试会按原版本保留。</p>
              <button className="outline" onClick={() => go('item/' + e.id)}>
                核对原资料
              </button>
              <button className="primary" onClick={() => modify(e, (x) => x, true)}>
                使用当前版本
              </button>
            </div>
          ) : advice ? (
            <WorkEditor
              key={[
                e.id,
                p.version,
                p.revision,
                p.segment,
                p.goal,
                advice.action.id,
                p.rounds.length,
              ].join('-')}
              e={e}
              p={p}
              method={advice.action.id}
              adjust={() => show(true)}
            />
          ) : (
            <section className="sw1-paper">
              <h2>{p.paused ? '本任务已关闭推荐' : '今天已跳过建议'}</h2>
              <p>草稿和历史记录都在。你可以自己选学法，或只查看原资料。</p>
              <button className="outline" onClick={() => show(true)}>
                选择学法
              </button>
            </section>
          )}
        </div>
        <aside className="sw1-side">
          <StarStrip e={e} />
          <PreviousWork e={e} p={p} />
        </aside>
      </div>
      {options && <PlanOptions e={e} p={p} close={() => show(false)} />}
    </div>
  )
}
