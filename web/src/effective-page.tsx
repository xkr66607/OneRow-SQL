import { useEffect, useMemo, useState } from 'react'
import { load, revisionChannel } from './storage.ts'
import { Banner, Input, Modal, useApp } from './ui.tsx'
import { baseDate, type Todo } from './term.ts'
import {
  applyChoice,
  changedPhrases,
  editError,
  editionOn,
  linesOf,
  recordRule,
  ruleSources,
  ruleState,
  sameScope,
  scopeTag,
  sourceKey,
  type EffectiveRule,
  type RuleEdition,
  type RuleSource,
  type RuleState,
} from './effective.ts'
import './effective.css'

const dateStamp = (at: number) => new Date(at).toLocaleString('zh-CN', { hour12: false })
const emptySource = (): RuleEdition => ({
  source: '',
  kind: 'card',
  version: '',
  line: 0,
  published: '',
  since: '',
})
const describe = (t: Todo) => t.date + ' · ' + t.course + ' · ' + t.kind + ' · ' + t.title
const labelOf = (j: RuleState['jobs'][number]) =>
  j.edition === 'old'
    ? '本项仍适用旧版'
    : j.live?.action === 'new'
      ? '本项已选新版'
      : j.live?.action === 'old'
        ? '本项已选沿用旧版'
        : j.live?.action === 'later'
          ? '稍后核对 · ' + dateStamp(j.live.until)
          : j.notify
            ? '规则待核对'
            : '未选择版本'

function RuleText({ state }: { state: RuleState }) {
  const { before, after, r } = state
  const delta = before && after ? changedPhrases(before.text, after.text) : undefined
  const { go } = useApp()
  return (
    <div className="rule-pair">
      {(
        [
          ['旧版', before, r.before],
          ['新版', after, r.after],
        ] as const
      ).map(([name, piece, edition], i) => (
        <article key={name} className={'rule-quote ' + (i ? 'fresh' : 'prior')}>
          <strong>
            {name} · {edition.since} 生效
          </strong>
          <small>{edition.published} 发布</small>
          {piece ? (
            <>
              <p>
                {delta ? (
                  <>
                    {delta.prefix}
                    <mark>{i ? delta.fresh : delta.old}</mark>
                    {delta.suffix}
                  </>
                ) : (
                  piece.text
                )}
              </p>
              <small>
                第 {edition.line + 1} 段 · {dateStamp(piece.source.at)} 记录
              </small>
              <button type="button" className="link" onClick={() => go(piece.source.route)}>
                {piece.source.title.slice(0, 80)} ↗
              </button>
            </>
          ) : (
            <small>此版原件不可用，不再显示原句。</small>
          )}
        </article>
      ))}
    </div>
  )
}

function SelectEdition({
  value,
  set,
  name,
  sources,
  locked,
}: {
  value: RuleEdition
  set: (p: Partial<RuleEdition>) => void
  name: string
  sources: RuleSource[]
  locked: boolean
}) {
  const [find, search] = useState('')
  const selected = sources.find((s) => sourceKey(s) === sourceKey(value))
  const rows = useMemo(() => (selected ? linesOf(selected.text) : []), [selected])
  const available = sources.filter(
    (s) =>
      s === selected || (s.title + ' ' + s.text).toLowerCase().includes(find.trim().toLowerCase()),
  )
  return (
    <fieldset className="rule-fields">
      <legend>{name}</legend>
      {!locked && sources.length > 12 && (
        <Input label={'查找' + name + '材料或通知'} value={find} set={search} max={90} />
      )}
      <label className="field">
        {name}来源
        <select
          aria-label={name + '来源'}
          value={selected ? sourceKey(selected) : ''}
          disabled={locked}
          onChange={(e) => {
            const s = sources.find((x) => sourceKey(x) === e.target.value)
            set(s ? { source: s.source, kind: s.kind, version: s.version, line: 0 } : emptySource())
          }}
        >
          <option value="">选择一条普通资料或文字通知</option>
          {available.map((s) => (
            <option key={sourceKey(s)} value={sourceKey(s)}>
              {s.title.slice(0, 72)} · {dateStamp(s.at)}
            </option>
          ))}
        </select>
      </label>
      {rows.length > 1 && (
        <label className="field">
          {name}依据段落
          <select
            aria-label={name + '依据段落'}
            value={value.line}
            disabled={locked}
            onChange={(e) => set({ line: Number(e.target.value) })}
          >
            {rows.map((v, i) => (
              <option key={i} value={i}>
                第 {i + 1} 段 · {v.slice(0, 60)}
              </option>
            ))}
          </select>
        </label>
      )}
      {selected && <p>{rows[value.line]}</p>}
      <div className="rule-pair">
        <Input
          label={name + '发布日期'}
          type="date"
          value={value.published}
          set={(published) => set({ published })}
        />
        <Input
          label={name + '生效日'}
          type="date"
          value={value.since}
          set={(since) => set({ since })}
        />
      </div>
    </fieldset>
  )
}

function EditRule({
  previous,
  sources,
  today,
  save,
  back,
  busy,
}: {
  previous?: EffectiveRule
  sources: RuleSource[]
  today: string
  save: (rule: EffectiveRule) => void
  back: () => void
  busy: boolean
}) {
  const { lib } = useApp()
  const term = lib.term
  const [record, fill] = useState<EffectiveRule>(
    () =>
      previous ?? {
        id: crypto.randomUUID(),
        before: emptySource(),
        after: emptySource(),
        through: '',
        anchor: '',
        scopeTag: 0,
        targets: [],
        whole: false,
        verified: Date.now(),
        updated: Date.now(),
        paused: false,
        enabled: true,
        decisions: [],
      },
  )
  const [agree, checked] = useState(false)
  function update(changes: Partial<EffectiveRule>) {
    checked(false)
    fill({ ...record, ...changes })
  }
  const anchor = term.tasks.find((t) => t.id === record.anchor && scopeTag(t) === record.scopeTag)
  const group = term.tasks
    .filter((t) => anchor && sameScope(anchor, t))
    .sort((a, b) => a.date.localeCompare(b.date))
  const invalid = editError(record, term, sources, today)
  const preview = invalid
    ? undefined
    : ruleState(
        { ...record, enabled: true, paused: false, decisions: [] },
        term,
        sources,
        today,
        Date.now(),
      )
  return (
    <>
      <p>
        先把两版原文放入资料，或使用手动拆过的文字通知。点选要对照的句子，发布日期以发布方标注为准。
      </p>
      <SelectEdition
        value={record.before}
        set={(v) => update({ before: { ...record.before, ...v } })}
        sources={sources}
        name="旧版"
        locked={!!previous}
      />
      <SelectEdition
        value={record.after}
        set={(v) => update({ after: { ...record.after, ...v } })}
        sources={sources}
        name="新版"
        locked={!!previous}
      />
      <h3>哪些安排受影响</h3>
      <label className="field">
        范围基准任务
        <select
          aria-label="范围基准任务"
          value={anchor?.id ?? ''}
          onChange={(e) => {
            const id = e.target.value
            const t = term.tasks.find((x) => x.id === id)
            update({
              anchor: id,
              scopeTag: t ? scopeTag(t) : 0,
              targets: id ? [id] : [],
              whole: false,
            })
          }}
        >
          <option value="">按一条已有安排的课程与类型限定</option>
          {term.tasks.map((t) => (
            <option key={t.id} value={t.id}>
              {describe(t).slice(0, 105)}
            </option>
          ))}
        </select>
      </label>
      {anchor && (
        <>
          <small>
            只含 {anchor.course} 的“{anchor.kind}”。同名课程请核对班级和学期，默认只跟进勾选项。
          </small>
          <label className="check">
            <input
              type="checkbox"
              checked={record.whole}
              onChange={(e) => update({ whole: e.target.checked })}
            />
            本范围全部适用，包括后来新增的安排
          </label>
          {!record.whole && (
            <div className="rule-targets">
              {group.map((t) => (
                <label className="check" key={t.id}>
                  <input
                    aria-label={'适用 ' + t.title + ' ' + t.date}
                    type="checkbox"
                    checked={record.targets.includes(t.id)}
                    onChange={(e) =>
                      update({
                        targets: e.target.checked
                          ? [...record.targets, t.id]
                          : record.targets.filter((id) => id !== t.id),
                      })
                    }
                  />
                  {t.date} · {t.title}
                  {t.closed || t.done ? ' · 已结束' : ''}
                </label>
              ))}
            </div>
          )}
        </>
      )}
      <Input
        label="适用截止日"
        optional
        type="date"
        value={record.through}
        set={(through) => update({ through })}
      />
      {previous && <Banner>更正后按新日期重新核对每项选择。原通知、日程和来源不会被改写。</Banner>}
      {invalid ? (
        <small role="status">{invalid}</small>
      ) : (
        preview && (
          <>
            <RuleText state={preview} />
            <strong>生效后仍未到期的相关安排 · {preview.affected.length} 项</strong>
            {preview.affected.map(({ t }) => (
              <small key={t.id}>
                {t.date} · {t.title}
              </small>
            ))}
          </>
        )
      )}
      <label className="check">
        <input type="checkbox" checked={agree} onChange={(e) => checked(e.target.checked)} />
        我已逐句核对发布者、日期和适用范围
      </label>
      <button
        className="primary"
        disabled={busy || !agree || !!invalid}
        onClick={() =>
          save({
            ...record,
            decisions: [],
            targets: record.whole ? [] : record.targets,
            verified: Date.now(),
            updated: Date.now(),
          })
        }
      >
        {previous ? '确认更正并重算' : '保存本机追踪'}
      </button>
      <button className="link" onClick={back}>
        放弃编辑
      </button>
    </>
  )
}

export function EffectivePanel({ task, now }: { task?: Todo; now: number }) {
  const { lib, save, go } = useApp()
  const term = lib.term,
    today = baseDate(now)
  const [view, open] = useState('')
  const [chosen, pick] = useState('')
  const [date, lookup] = useState(today)
  const [busy, wait] = useState(false)
  const [message, say] = useState('')
  const records = term.effective
  const needed = !!records?.length || !!view
  const [blocked, block] = useState(0)
  useEffect(() => {
    if (!needed) return
    const bc = revisionChannel()
    let live = true
    const refresh = () => {
      if (document.hidden) return
      load()
        .then((data) => {
          if (live && data.rev > lib.rev) block(data.rev)
        })
        .catch(() => {
          if (live) block(Number.MAX_SAFE_INTEGER)
        })
    }
    if (bc)
      bc.onmessage = (event) => {
        if (live && event.data > lib.rev) block(event.data)
      }
    window.addEventListener('focus', refresh)
    document.addEventListener('visibilitychange', refresh)
    refresh()
    return () => {
      live = false
      bc?.close()
      window.removeEventListener('focus', refresh)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [needed, lib.rev])
  const sources = useMemo(
    () => (needed ? ruleSources(lib.entries, term.tasks) : []),
    [needed, lib.entries, term.tasks],
  )
  const states = useMemo(
    () => (records ?? []).map((r) => ruleState(r, term, sources, today, now)),
    [records, term, sources, today, now],
  )
  const selected = states.find((s) => s.r.id === chosen)
  const pending = new Set(states.flatMap((s) => s.pending.map(({ t }) => t.id))).size
  function move(to: string, id = '') {
    say('')
    pick(id)
    open(to)
  }
  async function change(
    prior: EffectiveRule | undefined,
    fn: (live: RuleState | undefined) => EffectiveRule | null,
    validate = false,
  ) {
    if (busy) return
    wait(true)
    say('')
    try {
      let id = ''
      const ok = await save((current) => {
        const sources = ruleSources(current.entries, current.term.tasks)
        const next = fn(
          prior ? ruleState(prior, current.term, sources, baseDate(), Date.now()) : undefined,
        )
        id = next?.id ?? ''
        if (validate && next) {
          const error = editError(next, current.term, sources, baseDate())
          if (error) throw Error(error)
        }
        return { ...current, term: recordRule(current.term, prior, next) }
      })
      if (ok) move(id ? 'detail' : 'list', id)
      else say('日程或依据已变动，请重新核对。')
    } catch (e) {
      say(e instanceof Error ? e.message : '无法保存，请重新核对。')
    } finally {
      wait(false)
    }
  }
  const r = selected?.r
  const edition = r && editionOn(r, date)
  const history =
    edition === 'new' ? selected?.after : edition === 'old' ? selected?.before : undefined
  const related = task
    ? states.flatMap((s) => {
        const job = s.jobs.find((j) => j.t.id === task.id)
        if (!job || s.inactive || (!job.live && !job.notify && job.edition === 'new')) return []
        return [{ s, job }]
      })
    : []
  if (blocked > lib.rev)
    return (
      <Banner tone="warn">资料或日程可能已变化，已隐藏旧规则。请重新打开当前学习空间核对。</Banner>
    )
  if (task && !related.length && !view) return null
  return (
    <>
      {task ? (
        related.map(({ s, job }) => (
          <div key={s.r.id} className="rule-line">
            <span>
              {labelOf(job)} · {s.r.after.since} 生效
            </span>
            <button
              className="link"
              onClick={() => {
                lookup(task.date)
                move('detail', s.r.id)
              }}
            >
              查看适用版本
            </button>
          </div>
        ))
      ) : (
        <div className="rule-line">
          <button
            className="link"
            onClick={() => {
              lookup(today)
              move('list')
            }}
          >
            规则变更
          </button>
          {pending > 0 ? <b>待核对 {pending} 项</b> : <small>按生效日核对课程要求</small>}
        </div>
      )}
      {view && (
        <Modal
          wide
          title={
            view === 'new'
              ? '登记新旧规则'
              : view === 'edit'
                ? '更正日期与范围'
                : view === 'remove'
                  ? '删除这条追踪？'
                  : '规则变更'
          }
          onClose={() => move('')}
        >
          {message && <Banner tone="warn">{message}</Banner>}
          {view === 'new' || (view === 'edit' && r) ? (
            <EditRule
              previous={view === 'edit' ? r : undefined}
              sources={sources}
              today={today}
              busy={busy}
              save={(draft) => change(view === 'edit' ? r : undefined, () => draft, true)}
              back={() => move(r ? 'detail' : 'list', r?.id)}
            />
          ) : view === 'remove' && r ? (
            <>
              <p>移除本机版本指针、适用范围与选择。原始资料、通知和任务不会被删除。</p>
              <button className="primary" disabled={busy} onClick={() => change(r, () => null)}>
                确认删除追踪
              </button>
              <button className="link" onClick={() => move('detail', r.id)}>
                取消
              </button>
            </>
          ) : view === 'detail' && selected && r ? (
            <>
              <button className="link" onClick={() => move('list')}>
                全部追踪
              </button>
              <h3>
                {selected.anchor
                  ? selected.anchor.course + ' · ' + selected.anchor.kind
                  : '范围已失效'}
              </h3>
              <small>
                {r.whole ? '同课程同类型全部安排' : '只跟进选中的安排'}
                {r.through ? ' · 截至 ' + r.through : ''}
              </small>
              <small>
                上次本人核验 {dateStamp(r.verified)} · {selected.inactive || '本机追踪中'}
              </small>
              <RuleText state={selected} />
              <Input label="按日期查版本" type="date" value={date} set={lookup} />
              <div className="rule-history">
                <strong>
                  {edition
                    ? edition === 'new'
                      ? '这天适用新版'
                      : '这天适用旧版'
                    : '日期不在已登记的适用期内'}
                </strong>
                {edition && <p>{history?.text ?? '原件不可用，请重新核验。'}</p>}
              </div>
              {!selected.inactive && (
                <>
                  <h3>受影响的未来任务 · {selected.affected.length} 项</h3>
                  <small>
                    选择只记录本项采用哪版，不改原文或截止日。稍后核对最多推迟一天，并在截止前恢复。
                  </small>
                  {selected.affected.map((j) => (
                    <article className="rule-job" key={j.t.id}>
                      <button className="link" onClick={() => go('agenda/' + j.t.id)}>
                        {j.t.date} · {j.t.title} ↗
                      </button>
                      <b>{labelOf(j)}</b>
                      <div className="row wrap">
                        {(j.live
                          ? ([['undo', '重新选择']] as const)
                          : ([
                              ['new', '本项用新版'],
                              ['old', '本项沿用旧版'],
                              ['later', '稍后核对'],
                            ] as const)
                        ).map(([action, title]) => (
                          <button
                            className="outline"
                            key={action}
                            disabled={busy}
                            onClick={() =>
                              change(r, (s) => applyChoice(s!, j.t, action, Date.now()))
                            }
                          >
                            {title}
                          </button>
                        ))}
                      </div>
                    </article>
                  ))}
                </>
              )}
              <div className="row wrap">
                {selected.before && selected.after && (
                  <button className="link" onClick={() => move('edit', r.id)}>
                    更正日期与范围
                  </button>
                )}
                {!selected.error && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() =>
                      change(
                        r,
                        () => ({
                          ...r,
                          paused: !r.paused,
                          verified: r.paused ? Date.now() : r.verified,
                          updated: Date.now(),
                        }),
                        r.paused,
                      )
                    }
                  >
                    {r.paused ? '已核对来源，恢复' : '暂停来源'}
                  </button>
                )}
                {(r.enabled || !selected.error) && (
                  <button
                    className="link"
                    disabled={busy}
                    onClick={() =>
                      change(
                        r,
                        () => ({ ...r, enabled: !r.enabled, updated: Date.now() }),
                        !r.enabled,
                      )
                    }
                  >
                    {r.enabled ? '退订本规则' : '重新订阅'}
                  </button>
                )}
                <button className="link" onClick={() => move('remove', r.id)}>
                  删除追踪
                </button>
              </div>
            </>
          ) : (
            <>
              <p>核对自己保存的两版校规、考纲或通知。在本机日程提示受影响的待办，不联网抓取。</p>
              <button
                className="primary"
                disabled={!sources.length || !term.tasks.length || states.length >= 48}
                onClick={() => move('new')}
              >
                登记新旧规则
              </button>
              {!sources.length && <p>请先在资料中保存原文，或通过“拆通知”添加文字通知。</p>}
              {!term.tasks.length && (
                <button className="link" onClick={() => go('agenda/notice')}>
                  先登记一条日程
                </button>
              )}
              {states.length >= 48 && <small>已达 48 条，请先清理不再需要的追踪。</small>}
              {states.map((s) => (
                <article className="rule-job" key={s.r.id}>
                  <strong>
                    {s.anchor ? s.anchor.course + ' · ' + s.anchor.kind : '范围已失效'}
                  </strong>
                  <small>
                    {s.r.after.since} 生效 · {s.inactive || '待核对 ' + s.pending.length + ' 项'}
                  </small>
                  <button className="link" onClick={() => move('detail', s.r.id)}>
                    对照版本与任务
                  </button>
                </article>
              ))}
            </>
          )}
        </Modal>
      )}
    </>
  )
}
