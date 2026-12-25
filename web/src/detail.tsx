import { TaskEntry } from './desk-navigation.tsx'
import { Timeline } from './timeline.tsx'
import { AnswerRecord } from './answer-record.tsx'
import { useState, useEffect, useRef } from 'react'
import { relayOpen, relayPage } from './paper-relay.ts'
import { RelayDesk, useRelayNote } from './paper-relay-view.tsx'
import {
  ArrowRight,
  CalendarDays,
  Ellipsis,
  Lightbulb,
  LockKeyhole,
  Pin,
  Play,
  RefreshCw,
  Sparkles,
  Star,
  Trash2,
} from 'lucide-react'
import { spanLabel, type GuidePin, putFilm } from './film.ts'
import { Original } from './media.tsx'
import { RelatedCourses } from './picture-recall.tsx'
import { VideoOrigin } from './class-video-origin.tsx'
import { lookup } from './studio.ts'
import { descendants, parentIds, usableSources } from './lineage.ts'
import { MethodPicker, PassageActions } from './method-links.tsx'
import { Match } from './campus.tsx'
import { Coach, TransferForm, ChatReview } from './coach.tsx'
import { Banner, Input, Modal, Plan, Title, errorText, useApp } from './ui.tsx'
import {
  aidLabel,
  begin,
  day,
  hasSecond,
  hint,
  kinds,
  location,
  nice,
  planLabels,
  previewCorrection,
  resultLabel,
  selfLabel,
  sentences,
  stamp,
  tasks,
  withHelp,
  type Entry,
} from './model.ts'

import { DiffSlip } from './changes.tsx'
function Correct({ entry: e, close }: { entry: Entry; close: () => void }) {
  const { edit, notice } = useApp()
  const [value, set] = useState(''),
    [reason, explain] = useState(''),
    [preview, show] = useState<Entry>(),
    [error, fail] = useState('')
  function check() {
    try {
      show(previewCorrection(e, value, reason))
      fail('')
    } catch (err) {
      fail(errorText(err))
    }
  }
  return (
    <Modal title="更正参考答案" onClose={close}>
      {preview ? (
        <>
          <DiffSlip entry={preview} rev={preview.revisions.at(-1)!} preview />
          <p>只处理这条疑问。旧答、原来用过的提示、其他材料和手动计划都保留。</p>

          <div className="row wrap">
            <button
              className="primary"
              onClick={async () => {
                if (await edit(e, () => preview)) {
                  close()
                  notice('更正已保存，原始作答仍可查阅')
                }
              }}
            >
              确认更正
            </button>
            <button className="outline" onClick={() => show(undefined)}>
              返回修改
            </button>
          </div>
        </>
      ) : (
        <>
          <p>当前参考 · {e.term || '还没有参考答案'}</p>
          <Input
            label="更正后的参考"
            value={value}
            set={set}
            multi={2}
            max={e.kind === 'cloze' ? 80 : 1600}
          />
          <Input
            label="更正依据"
            value={reason}
            set={explain}
            multi={2}
            placeholder="例如 教师更正了哪一行、哪一项数据…"
          />
          {e.kind === 'cloze' && <small>只支持单一位置的原词更正。原始图片或 PDF 保持不变。</small>}
          {error && <Banner tone="bad">{error}</Banner>}
          <button
            className="primary"
            disabled={!value.trim() || !reason.trim() || e.term === value.trim()}
            onClick={check}
          >
            预览影响
          </button>
        </>
      )}
    </Modal>
  )
}
function ClipBack({ pin }: { pin: GuidePin }) {
  const { lib, go, save } = useApp()
  const row = lib.films.list.find(
    (v) => v.id === pin.id && v.digest === pin.digest && pin.end <= v.duration,
  )
  return row ? (
    <button
      className="link"
      onClick={async () => {
        const target = {
          ...row,
          updated: Math.max(row.updated + 1, Date.now()),
          pos: pin.start,
          pause: true,
          loop: false,
          window: { start: pin.start, end: pin.end },
        }
        if (await save((d) => ({ ...d, films: putFilm(d.films, target, row.updated) })))
          go('film/' + row.id)
      }}
    >
      返回网课片段 · {spanLabel(pin)} <ArrowRight />
    </button>
  ) : (
    <small>原片记录已移除。这里只保留当时的摘录。</small>
  )
}
import { MemoryAtSource } from './companion-panel.tsx'
export default function Detail({ entry: e }: { entry: Entry }) {
  const { lib, go, save, edit, notice } = useApp()
  const [modal, show] = useState(''),
    [note, write] = useState(e.note),
    [text, source] = useState(e.text)
  const noteField = useRef<HTMLTextAreaElement>(null)
  const relay = useRelayNote(e, note, write)
  const [reveal, setReveal] = useState(false),
    [tip, showTip] = useState(false)
  const close = () => show('')
  const pinned = e.id === lib.pinned,
    has = e.attempts.length > 0
  const last = e.attempts.at(-1)
  const latest = e.revisions.at(-1)
  const target = lib.projects.backPin
  const focused = target && lib.projects.returnTo && lookup([e], target) ? target.segment : -1
  const help = e.kind === 'cloze' || e.kind === 'cover' || !!e.draft
  const active = !e.archived && !e.verify && !last?.dispute
  useEffect(() => {
    if (e.id !== lib.resume && !e.archived) void save((d) => ({ ...d, resume: e.id }))
  }, [e.id])
  async function assistance(kind: 'read' | 'hint') {
    if (!active) return true
    const draft = withHelp(e.draft ?? begin(e, false), kind)
    return edit(e, (x) => ({ ...x, draft }))
  }
  const actions = (
    <div className="row wrap">
      {active ? (
        <>
          <button className="primary" onClick={() => go('test/' + e.id)}>
            <Play />
            {e.draft ? '继续作答' : !has ? '先自己试试' : hasSecond(e) ? '换题再试' : '再次自测'}
          </button>
          <button
            className="outline"
            onClick={async () => {
              if (tip || (await assistance('hint'))) showTip(!tip)
            }}
          >
            <Lightbulb />
            {tip ? '收起提示' : '提示一步'}
          </button>
          <button className="outline" onClick={() => show('ai')}>
            <Sparkles />问 AI
          </button>
        </>
      ) : e.archived ? (
        <button className="primary" onClick={() => edit(e, (x) => ({ ...x, archived: false }))}>
          恢复到学习中
        </button>
      ) : (
        <button className="primary" onClick={() => show('verify')}>
          复核记录
        </button>
      )}
    </div>
  )
  return (
    <>
      <Title title={e.archived ? '存档详情' : '疑问详情'} back="library">
        <button
          className={'icon' + (pinned ? ' on' : '')}
          title="固定到今日"
          aria-label={pinned ? '取消固定' : '固定到今日'}
          aria-pressed={pinned}
          disabled={e.archived}
          onClick={async () => {
            if (await save((d) => ({ ...d, pinned: pinned ? '' : e.id })))
              notice(pinned ? '已取消固定' : '已固定在今日的「继续上次」')
          }}
        >
          <Pin />
        </button>
        <button
          className={'icon' + (e.favorite ? ' on' : '')}
          aria-label={e.favorite ? '取消收藏' : '收藏'}
          aria-pressed={e.favorite}
          onClick={() =>
            edit(e, (x) => ({
              ...x,
              favorite: !x.favorite,
              due: { ...x.due, star: x.favorite ? '' : x.due.star },
            }))
          }
        >
          <Star />
        </button>
        <button className="outline" onClick={() => show('manage')}>
          <Ellipsis />
          管理
        </button>
      </Title>
      {note===e.note&&text===e.text&&<TaskEntry e={e}/>}
      <div className="workgrid">
        <div className="stack">
          <section className="sheet stack">
            <div className="row wrap">
              <span className="pill">{e.course}</span>
              <small>
                {kinds[e.kind]} · {stamp(e.created)}
              </small>
              {e.local && (
                <small className="row">
                  <LockKeyhole size={13} />
                  仅本机
                </small>
              )}
            </div>
            <h2 className="question">{e.prompt}</h2>
            <RelatedCourses entry={e} key={e.id} />
            {active && (
              <button className="guide-door" onClick={() => go('guide/' + e.id)}>
                <Sparkles />
                <span>
                  {e.guidance?.length ? '继续分步辅导' : '分步辅导'}
                  <small>本机 · 找依据、验算、举反例</small>
                </span>
                <ArrowRight />
              </button>
            )}
            {latest && (
              <>
                <Banner>{latest.impact}</Banner>
                <button className="link" onClick={() => go('changes/' + e.id)}>
                  查看原答和更正前后 <ArrowRight />
                </button>
              </>
            )}
            {(e.verify || last?.dispute) && (
              <Banner tone="warn">此题提醒已暂停，核实后再恢复。{last?.dispute}</Banner>
            )}
            {!e.local && e.chat.some((c) => c.pending) && (
              <button
                className="link"
                onClick={() =>
                  document.getElementById('coach-history')?.scrollIntoView({ block: 'start' })
                }
              >
                有模型回答待核实，查看引用
              </button>
            )}
            {actions}
            {tip && <Banner>{hint(e, e.draft?.variation)}</Banner>}
            {active && !e.draft?.variation && e.kind !== 'cover' && e.kind !== 'cloze' && (
              <Match entry={e} open={() => assistance('read')} />
            )}
            {e.draft && (
              <small>这次作答 · {aidLabel[e.draft.help]}。保存草稿后，可从首页继续。</small>
            )}
          </section>
          <section className="sheet stack">
            <div className="sectionhead">
              <h2>当时的材料</h2>
              <small>{location(e)}</small>
            </div>
            {help && !reveal && active ? (
              <>
                <p>为了让你能独立作答，原文和旧依据暂时收起。展开会记录这次看过原文。</p>
                <button
                  className="soft"
                  onClick={async () => {
                    if (await assistance('read')) setReveal(true)
                  }}
                >
                  查看原文
                </button>
              </>
            ) : (
              <>
                {e.lecture && active && <Timeline key={e.id} e={e} />}
                {active && e.sourceName.startsWith('课堂视频 · ') && (
                  <VideoOrigin key={e.id} entry={e.id} />
                )}
                {e.film && <ClipBack pin={e.film} />}
                {e.media && <Original m={e.media} entry={active ? e : undefined} />}
                {active &&
                  !help &&
                  (e.ink || e.media?.kind === 'image' || e.media?.kind === 'pdf') && (
                    <button className="outline" onClick={() => go('ink/' + e.id)}>
                      {e.ink ? '继续推导草稿 · ' + e.ink.total + ' 页' : '在原页标注与推导'}
                    </button>
                  )}
                {e.text &&
                  (focused < 0 ? (
                    <blockquote>{e.text}</blockquote>
                  ) : (
                    <blockquote>
                      {sentences(e.text).map((s, i) =>
                        i === focused ? (
                          <mark className="origin-line" key={s.id}>
                            {s.id} {s.text}
                          </mark>
                        ) : (
                          <span key={s.id}>{s.text} </span>
                        ),
                      )}
                    </blockquote>
                  ))}
                {active && e.text && (
                  <PassageActions
                    entry={e}
                    segment={Math.max(focused, 0)}
                    before={async () => !relay.conflict && (note === e.note || (await edit(e, (x) => ({ ...x, note }))))}
                  />
                )}
                {!e.media && !e.text && <p>这条疑问还没有原材料。可以补上原文，方便以后找回。</p>}
                {!e.media && !e.film && e.text && <small>本条保存了文字，没有可回跳的原图。</small>}
                {e.kind !== 'cloze' && (
                  <button
                    className="link"
                    onClick={() => {
                      source(e.text)
                      show('append')
                    }}
                  >
                    {e.text ? '补充新原句' : '添加原文'}
                  </button>
                )}
                {help && active && (
                  <button className="link" onClick={() => setReveal(false)}>
                    收起原文
                  </button>
                )}
              </>
            )}
          </section>
          <section className="sheet stack">
            <div className="sectionhead">
              <h2>我的笔记</h2>
              <MethodPicker
                entry={e}
                before={async () => !relay.conflict && (note === e.note || (await edit(e, (x) => ({ ...x, note }))))}
              />
            </div>
            {relayOpen(e) && !lib.blocked.includes(e.id) && (
              <RelayDesk key={e.id + '/' + e.version} entry={e} note={note} write={write}
                focus={() => noteField.current?.focus()} />
            )}
            {relay.control}
            <textarea
              ref={noteField}
              placeholder="把这一处用自己的话说清楚…"
              maxLength={relayPage(e) ? 8000 : 30000}
              aria-label="我的笔记"
              rows={4}
              value={note}
              onChange={(t) => write(t.target.value)}
            />
            <button
              className="soft"
              disabled={note === e.note || relay.conflict}
              onClick={async () => {
                if (await edit(e, (x) => ({ ...x, note }))) notice('笔记已保存')
              }}
            >
              保存笔记
            </button>
            <MemoryAtSource entry={e} dirty={e.note !== note} />
          </section>
          {e.phone && (
            <section className="sheet stack">
              <h2>安卓文字记录</h2>
              <small>
                手机端原件未带入。
                {e.phone.history ? '下列历史仅供回看，不计入网页作答。' : '手机与网页各自保存。'}
              </small>
              {e.phone.history && (
                <details>
                  <summary>手机上的作答、修订与安排</summary>
                  <p className="prose">{e.phone.history}</p>
                </details>
              )}
            </section>
          )}
          {!e.local && e.chat.length > 0 && (
            <section className="sheet stack">
              <h2 id="coach-history">问答记录</h2>
              {[...e.chat].reverse().map((c) => (
                <details key={c.at} open={c.pending || undefined}>
                  <summary>
                    {c.pending ? '待核实 · ' : ''}
                    {c.question} · {stamp(c.at)}
                  </summary>
                  <div className="stack">
                    <small>
                      {c.provider.startsWith('网关规则') || c.provider.startsWith('本机出题')
                        ? c.provider
                        : '模型生成 · ' + c.provider}
                    </small>
                    <ChatReview entry={e} chat={c} />
                  </div>
                </details>
              ))}
            </section>
          )}
          {e.revisions.length > 0 && (
            <section className="sheet stack">
              <h2>更正依据</h2>
              {[...e.revisions].reverse().map((r, i) => (
                <details key={r.at}>
                  <summary>
                    第 {e.version - i} 版 · {stamp(r.at)}
                  </summary>
                  <p>
                    {r.before} → {r.after}
                  </p>
                  <p>{r.reason}</p>
                  <p>{r.impact}</p>
                  {r.original && <blockquote>{r.original}</blockquote>}
                </details>
              ))}
            </section>
          )}
        </div>
        <div className="stack">
          <section className="sheet stack">
            <div className="sectionhead">
              <h2>复习安排</h2>
              {!e.archived && (
                <button className="link" onClick={() => show('plan')}>
                  <CalendarDays />
                  改期
                </button>
              )}
            </div>
            {tasks(e).map(([k, d]) => (
              <div key={k} className="sectionhead">
                <span>{planLabels[k]}</span>
                <b>{nice(d)}</b>
              </div>
            ))}
            {!tasks(e).length && (
              <p>{e.archived ? '存档内容不进入复习。' : '这条疑问还没有安排日期。'}</p>
            )}
            {active && (
              <>
                <button
                  className="soft block"
                  onClick={async () => {
                    const d = new Date()
                    d.setDate(d.getDate() + 1)
                    if (await edit(e, (x) => ({ ...x, due: { ...x.due, manual: day(d) } })))
                      notice('已加入明天的复习')
                  }}
                >
                  <CalendarDays />
                  加入明天
                </button>
                <hr />
                <h3>{e.transfer ? '已准备一道换题' : '想检验自己是否理解？'}</h3>
                <small>
                  {e.transfer
                    ? '完成原题后可以独立换题，答卷分开保存。'
                    : '把原题换个情境。可自己写，也可让模型先起草。'}
                </small>
                <button className="outline block" onClick={() => show('transfer')}>
                  <RefreshCw />
                  {e.transfer ? '查看或调整换题' : '准备一道换题'}
                </button>
              </>
            )}
          </section>
          <section className="sheet stack">
            <div className="sectionhead">
              <h2>作答记录</h2>
              <span className="pill">{e.attempts.length} 次</span>
            </div>
            {!has && <p>提交后可在这里比较原题和换题时用了哪些帮助。</p>}
            {[...e.attempts].reverse().map((a) => (
              <details className="attempt" key={a.id}>
                <summary>
                  {a.variation ? '换题' : '原题'} · {aidLabel[a.help]}
                  <small>
                    {stamp(a.at)} · {a.dispute ? '待核实' : selfLabel[a.self]}
                  </small>
                </summary>
                <p>{a.prompt}</p>
                <p>{a.response}</p>
                {a.why && <p>理由 · {a.why}</p>}
                <AnswerRecord entry={e} answer={a} />
                {a.variation && a.reference && <p>当时的换题参考 · {a.reference}</p>}
                <p>
                  {a.changed ? '更正后 · ' : ''}
                  {resultLabel[a.verdict]}
                </p>
                {a.dispute && <p>异议 · {a.dispute}</p>}
              </details>
            ))}
          </section>
          <button className="link" onClick={() => show('correct')}>
            老师更正了答案？核对影响 <ArrowRight />
          </button>
        </div>
      </div>
      {modal === 'ai' && <Coach entry={e} close={close} />}
      {modal === 'transfer' && <TransferForm entry={e} close={close} />}
      {modal === 'plan' && <Plan entry={e} close={close} />}
      {modal === 'correct' && <Correct entry={e} close={close} />}
      {modal === 'append' && (
        <Modal title="补充材料原句" onClose={close}>
          <Input
            label="材料原文"
            value={text}
            set={source}
            multi={6}
            max={30000}
            help="用于补充上下文。若参考本身改变，请单独更正答案。"
          />
          <button
            className="primary"
            disabled={!text.trim()}
            onClick={async () => {
              if (await edit(e, (x) => ({ ...x, text }))) close()
            }}
          >
            保存材料
          </button>
        </Modal>
      )}
      {modal === 'verify' && (
        <Modal title="复核记录" onClose={close}>
          <p>{last?.dispute || '参考已更正。请先核对题面、原答和新参考是否仍然对应。'}</p>
          <blockquote>
            {last?.response} · {e.term || '无固定参考'}
          </blockquote>
          <button className="outline" onClick={() => show('correct')}>
            再次更正
          </button>
          <button
            className="primary"
            onClick={async () => {
              if (
                await edit(e, (x) => ({
                  ...x,
                  verify: false,
                  attempts: x.attempts.map((a) =>
                    a.id === last?.id
                      ? { ...a, remarks: a.remarks + ' 已复核 ' + a.dispute, dispute: '' }
                      : a,
                  ),
                }))
              )
                close()
            }}
          >
            已核实，恢复原计划
          </button>
        </Modal>
      )}
      {modal === 'manage' && (
        <Modal title="管理这条疑问" onClose={close}>
          <p>
            {e.course} · 创建于 {stamp(e.created)}
          </p>
          <button
            className="outline"
            onClick={async () => {
              if (e.local) {
                const parent = parentIds(e)
                const owners = usableSources(lib.entries)
                if ([...parent].some((id) => !owners.has(id))) {
                  notice('上游资料仍受限或待核对，请先处理原件。')
                  return
                }
                if (
                  (parent.size || descendants(lib.entries, e.id).size) &&
                  !confirm(
                    '解除这条资料的本机限制？之后可用于引用或同步，发送给模型仍须逐次确认。其他受保护的副本需单独解除。',
                  )
                )
                  return
              }
              if (await edit(e, (x) => ({ ...x, local: !x.local }))) close()
            }}
          >
            {e.local ? '允许按次确认 AI 发送' : '设为仅本机，禁止发送给 AI'}
          </button>
          {(parentIds(e).size > 0 || descendants(lib.entries, e.id).size > 0) && (
            <small>限制原件时，关联副本也会限制在本机。以后需逐份确认解除。</small>
          )}
          {e.chat.length > 0 && (
            <small>
              设为仅本机后，问答历史会隐藏并保留在本机。再次允许后可查看历史，发送仍需逐次确认。
            </small>
          )}
          <button className="outline" onClick={() => show('correct')}>
            更正参考答案
          </button>
          <button
            className="outline"
            onClick={async () => {
              if (await edit(e, (x) => ({ ...x, archived: !x.archived }))) close()
            }}
          >
            {e.archived ? '恢复到学习中' : '存档并暂停复习'}
          </button>
          {e.draft && (
            <button className="textbutton" onClick={() => show('discard')}>
              放弃本次草稿
            </button>
          )}
          <button className="textbutton danger" onClick={() => show('delete')}>
            <Trash2 />
            删除这条记录
          </button>
        </Modal>
      )}
      {modal === 'discard' && (
        <Modal title="放弃本次作答？" onClose={close}>
          <p>会移除本次未提交的文字和提示状态。先前已提交的答卷仍保留。</p>
          <button
            className="primary danger"
            onClick={async () => {
              if (await edit(e, (x) => ({ ...x, draft: null }))) {
                showTip(false)
                setReveal(false)
                close()
              }
            }}
          >
            确认放弃
          </button>
        </Modal>
      )}
      {modal === 'delete' && (
        <Modal title="确认删除？" onClose={close}>
          <p>
            本条疑问、答卷和最后一份引用的附件将从浏览器移除。本机保留无正文的编号，用于阻止旧备份重新导入。其他设备和已导出的副本不受影响。
          </p>
          <div className="row">
            <button className="outline" onClick={close}>
              取消
            </button>
            <button
              className="primary danger"
              onClick={async () => {
                if (
                  await save((d) => ({
                    ...d,
                    entries: d.entries.filter((x) => x.id !== e.id),
                    blocked: [...new Set([...d.blocked, e.id])],
                    receipts: d.receipts.filter((x) => x.entry !== e.id),
                    pinned: d.pinned === e.id ? '' : d.pinned,
                    resume: d.resume === e.id ? '' : d.resume,
                  }))
                ) {
                  go('library')
                  notice('已从本机删除')
                }
              }}
            >
              确认删除
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}
