import { useEffect, useRef, useState } from 'react'
import {
  ArrowRight,
  BookOpen,
  Camera,
  Check,
  CalendarDays,
  ChevronRight,
  Download,
  Lightbulb,
  NotebookPen,
  Pause,
  Play,
  RotateCcw,
  Table2,
  Trash2,
} from 'lucide-react'
import { Input, Title, Modal, useApp, download } from './ui.tsx'
import { localWorkspaceOwner } from './studio.tsx'
import { projectZip } from './project-course-export.ts'
import { openBook, saveBook, type DeviceBook } from './project-course-store.ts'
import {
  type Kind,
  type Handin,
  type Course,
  type Plan,
  type Library,
  createCourse,
  goalKind,
  kinds,
  names,
  goals,
  lessons,
  later,
  schedule,
  move,
  usingHint,
  written,
  today,
  newWork,
} from './project-course.ts'
import { LedgerDesk, RunTrace } from './project-course-ledger.tsx'
import { parseSheet, report } from './project-course-table.ts'
import { PortraitDesk } from './project-course-portrait.tsx'
import './project-course.css'

import {onSpaceExit} from './local-space.ts'
let incoming = ''
onSpaceExit(()=>{incoming=''})
export function openProjectGoal(goal: string) {
  incoming = goal
}

export function ProjectLink() {
  const { go } = useApp()
  return (
    <button className="pj-link" onClick={() => go('paths/works')}>
      <span>
        <strong>带着自己的材料开课</strong>
        <small>Python 费用月报 · 手机人像组照</small>
      </span>
      <ArrowRight />
    </button>
  )
}
export type Desk = {
  c: Course
  save: (next: Course, submitted?: boolean) => Promise<boolean>
}
export function ProjectCourse() {
  const { notice } = useApp()
  const [book, load] = useState<DeviceBook>()
  const [kind, select] = useState<Kind>()
  const [input, type] = useState(incoming)
  const [problem, warn] = useState('')
  const [busy, lock] = useState(false)
  const [remove, ask] = useState<Kind>()
  const [review, sent] = useState(false)
  const [refresh, again] = useState(0)
  const locked = useRef(false)
  const owner = localWorkspaceOwner()
  useEffect(() => {
    let keep = true
    incoming = ''
    load(undefined)
    warn('')
    select(undefined)
    openBook(owner)
      .then((b) => {
        if (keep && localWorkspaceOwner() === owner) load(b)
      })
      .catch(() => {
        if (keep)
          warn(
            '未能读取本机作业。请使用 HTTPS 或本机页面，并允许浏览器使用 IndexedDB。原作业未覆盖。',
          )
      })
    return () => {
      keep = false
    }
  }, [owner, refresh])
  const chosen = goalKind(input)
  const c = kind && book?.owner === owner ? book.library[kind] : undefined
  async function update(library: Library) {
    if (!book || locked.current) return false
    locked.current = true
    lock(true)
    warn('')
    try {
      const b = await saveBook(book, library, localWorkspaceOwner)
      load(b)
      return true
    } catch (e) {
      warn((e as Error).message)
      notice((e as Error).message)
      return false
    } finally {
      lock(false)
      locked.current = false
    }
  }
  async function start(k: Kind) {
    if (!book) return
    if (!book.library[k]) {
      const goal = k === chosen ? input : goals[k]
      if (
        !(await update({
          ...book.library,
          [k]: createCourse(k, goal, today()),
        }))
      )
        return
    }
    select(k)
    sent(false)
  }
  async function save(next: Course, submitted = false) {
    const ok = await update({ ...book?.library, [next.kind]: next })
    if (ok && submitted) sent(true)
    return ok
  }
  const back = () => {
    select(undefined)
    sent(false)
    type('')
  }
  return (
    <section className="pj">
      <Title title={c ? names[c.kind] : '带着自己的材料开课'} back={c ? undefined : 'paths'}>
        {c && (
          <button className="link" onClick={back}>
            两门课
          </button>
        )}
      </Title>
      {problem && (
        <p role="alert" className="pj-alert">
          {problem}{' '}
          <button className="link" onClick={() => again(refresh + 1)}>
            重新读取
          </button>
        </p>
      )}
      {!book && !problem && <p role="status">正打开本机作业…</p>}
      {book && (
        <fieldset className="pj-page" disabled={busy}>
          {c ? (
            <Classroom key={c.kind + ':' + c.stage} c={c} save={save} remove={() => ask(c.kind)} />
          ) : (
            <>
              <header className="pj-lead">
                <small>三节实作课 / 我的第一份作品</small>
                <h2>今天，你想做出什么？</h2>
                <Input
                  label="一句话学习目标"
                  set={type}
                  value={input}
                  max={140}
                  placeholder={goals.ledger}
                />
                {chosen ? (
                  <button className="primary lime" onClick={() => start(chosen)}>
                    {book.library[chosen] ? '接着学' : '现在开课'} · {names[chosen]} <ArrowRight />
                  </button>
                ) : (
                  <p>
                    {input.trim()
                      ? '暂时只支持费用表与人像两类实作，可返回学习路线自定义其他目标。'
                      : '说出你想学的技能和每天有几分钟，或直接选课。'}
                  </p>
                )}
              </header>
              <div className="pj-pair">
                {kinds.map((k, i) => {
                  const entry = book.library[k]
                  return (
                    <section key={k} className={'pj-option pj-' + k}>
                      <small>
                        0{i + 1} /{' '}
                        {entry
                          ? '上次学到第 ' + (entry.stage + 1) + ' 节'
                          : k === 'ledger'
                            ? '可用脱敏表或练习表'
                            : '需自备授权照片'}
                      </small>
                      <h2>{names[k]}</h2>
                      {k === 'ledger' ? <Table2 /> : <Camera />}
                      <p>{entry?.plan.goal || goals[k]}</p>
                      <ol>
                        {lessons[k].map((t) => (
                          <li key={t.title}>{t.title}</li>
                        ))}
                      </ol>
                      <button className="primary" onClick={() => start(k)}>
                        {entry ? '继续' : '开始'}
                        {k === 'ledger' ? '月报课' : '摄影课'} <ArrowRight />
                      </button>
                      {entry && (
                        <button className="link" onClick={() => ask(k)}>
                          删除本机课程
                        </button>
                      )}
                    </section>
                  )
                })}
              </div>
              <small>
                {owner === 'device'
                  ? '未登录 · 此浏览器的访客共用本机作品。'
                  : '按当前服务与登录账号分开保存，退出后仍在本机。'}{' '}
                只保存在本浏览器，加密后不参与同步。清除站点数据会丢失作业，公共设备请在用完后删除。
              </small>
            </>
          )}
        </fieldset>
      )}
      {remove && (
        <Modal title="删除这门课的本机作业？" onClose={() => ask(undefined)}>
          <p>
            {names[remove]}
            的材料、运行记录、照片、计划与成果会一起删除。原文件与另存的副本不受影响。
          </p>
          <button
            className="primary danger"
            disabled={busy}
            onClick={async () => {
              const library = { ...book?.library }
              delete library[remove]
              if (await update(library)) {
                ask(undefined)
                back()
                notice('已从本机删除这一门课。')
              }
            }}
          >
            确认删除本课
          </button>
        </Modal>
      )}
      {review && c?.work[0] && (
        <Modal title="作品已留在本机" onClose={() => sent(false)}>
          <b>{c.work[0].name}</b>
          <small>{c.work[0].help}</small>
          <p>{c.work[0].next}</p>
          {c.stage < 2 && (
            <button
              className="primary"
              onClick={async () => {
                if (await save(move(c, c.stage + 1))) sent(false)
              }}
            >
              进入下一节 <ChevronRight />
            </button>
          )}
          <button className="outline" onClick={() => sent(false)}>
            留在这里复查
          </button>
        </Modal>
      )}
    </section>
  )
}
function Classroom({ c, save, remove }: Desk & { remove: () => void }) {
  const [tab, setTab] = useState('')
  const lesson = lessons[c.kind][c.stage]
  const dates = schedule(c, c.plan)
  const paused = c.plan.start > today()
  const hint = c.hints.includes(c.stage)
  const open = async (id: string) => {
    if (id === 'help' && !hint && !(await save(usingHint(c)))) return
    setTab(id)
  }
  useEffect(() => {
    document.querySelector('.pj')?.scrollIntoView({ block: 'start' })
  }, [c.stage])
  const close = () => setTab('')
  return (
    <div className="pj-class">
      <header className="pj-head">
        <small>
          第 {c.stage + 1} / 3 节 · {c.plan.minutes} 分钟 / 天 · {dates[c.stage]}
        </small>
        <h2>{lesson.title}</h2>
        <p>{lesson.brief}</p>
        <div className="row wrap">
          <button onClick={() => open('plan')}>
            <CalendarDays /> 调整计划
          </button>
          <button onClick={() => open('work')}>
            <NotebookPen /> 我的作品 {c.work.length}
          </button>
        </div>
      </header>
      <aside className="pj-side">
        <p>{c.plan.goal}</p>
        <ol>
          {lessons[c.kind].map((l, i) => (
            <li key={l.title}>
              <button
                aria-current={c.stage === i ? 'step' : undefined}
                onClick={() => save(move(c, i))}
              >
                <strong>{i + 1}</strong>{' '}
                <span>
                  {l.title}
                  <small>{dates[i]}</small>
                </span>
              </button>
            </li>
          ))}
        </ol>
        <button className="link" onClick={() => open('skip')}>
          这节已会，跳过
        </button>
        <button className="outline" onClick={() => open('mini')}>
          只有八分钟
        </button>
        <button className="link" onClick={remove}>
          <Trash2 /> 删除本机课程
        </button>
      </aside>
      <div className="pj-studio">
        {paused ? (
          <section className="pj-module">
            <h2>课程已暂停至 {c.plan.start}</h2>
            <p>材料和记录仍在，可调整日期或先做八分钟练习。</p>
            <button className="primary" onClick={() => open('plan')}>
              预览恢复安排
            </button>
          </section>
        ) : (
          <>
            <div className="pj-book">
              <span>
                <BookOpen /> {c.plan.resource || lesson.read}
              </span>
              <button className="link" onClick={() => open('help')}>
                <Lightbulb /> {hint ? '再看提示' : '查看示范与提示'}
              </button>
              <small>
                {c.plan.resource
                  ? '自选教材备注，外部资料请自行打开。'
                  : '本机短讲 · 免费 · 不联网'}{' '}
                打开示范会记录为看过提示。
              </small>
            </div>
            {c.kind === 'ledger' ? (
              <LedgerDesk c={c} save={save} />
            ) : (
              <PortraitDesk c={c} save={save} />
            )}
          </>
        )}
      </div>
      {tab === 'help' && (
        <Modal title={lesson.read} onClose={close}>
          <p>{lesson.demo}</p>
          {c.kind === 'ledger' && (
            <pre className="pj-code">
              {'import csv\nwith open("ledger.csv", encoding="utf-8-sig", newline="") as f:\n    records = list(csv.DictReader(f))\n# 原列名按你的表头调整\nprint(records[0]["金额"])\n\n# 使用本课已清洗的 rows\nsum(r["cents"] for r in rows if ' +
                (c.stage ? 'r["month"] == "2026-04"' : 'r["category"] == "交通"') +
                ')'}
            </pre>
          )}
          <button className="primary" onClick={close}>
            回到原处练习
          </button>
        </Modal>
      )}
      {tab === 'plan' && <EditPlan c={c} save={save} close={close} />}
      {tab === 'skip' && (
        <Modal title="跳过这节？" onClose={close}>
          <p>
            已交作品保留，不把跳过计作掌握。之后点这节课即可回来。
            {c.stage === 0 && ' 后续仍需起步表或第一张照片。'}
          </p>
          <button
            className="primary"
            onClick={async () => {
              if (await save(move(c, c.stage + 1, true))) close()
            }}
          >
            确认跳过
          </button>
        </Modal>
      )}
      {tab === 'mini' && <Mini c={c} save={save} close={close} />}
      {tab === 'work' && (
        <Modal title="本机作品" onClose={close}>
          {!c.work.length && <p>交一次作业后，就能在这里复看自己的口径、依据和改进建议。</p>}
          {c.work.map((w, i) => (
            <details className="pj-module" key={c.work.length + '-' + i}>
              <summary>
                {w.date} · {w.name}
              </summary>
              {!!w.previews?.length && (
                <div className="pj-photos">
                  {w.previews.map((pic, j) => (
                    <img key={j} src={pic} alt={'交卷时第 ' + (j + 1) + ' 张缩略图'} />
                  ))}
                </div>
              )}
              <pre className="pj-text">{written(w)}</pre>
              {w.source && <ReviewTrace source={w.source} />}
              <small>
                明文记录不附原表或照片。说明、类别与计算结果仍可能含个人信息，分享前请自行检查。
              </small>
              <button
                className="outline"
                onClick={() =>
                  download(
                    new Blob([written(w)], {
                      type: 'text/plain;charset=utf-8',
                    }),
                    '学习记录.txt',
                  )
                }
              >
                <Download /> 另存明文记录
              </button>
              {(w.source || !!w.previews?.length) && (
                <>
                  <small>
                    作品包包含这一版的学习记录和{w.source ? '交卷原表全文' : '交卷缩略图'}
                    ，未加密。请核对隐私和授权，另存的副本需自行保管。
                  </small>
                  <button
                    className="outline"
                    onClick={() => {
                      const data = w.source ? '交卷原表全文（包含未计入的行）' : '交卷照片缩略图'
                      if (
                        window.confirm(
                          '另存未加密作品包？\n将包含本版学习记录和' +
                            data +
                            '。仅供本人保存，请勿当作脱敏档案转发。',
                        )
                      ) {
                        download(
                          new Blob([projectZip(w)], { type: 'application/zip' }),
                          '实作课作品.zip',
                        )
                      }
                    }}
                  >
                    <Download /> 另存含材料的作品包
                  </button>
                </>
              )}
              <button
                className="link danger"
                onClick={() => {
                  if (
                    confirm(
                      '删除这一版作品和它的本机快照？正在练习的材料、其他版本和另存副本不受影响。',
                    )
                  )
                    void save({ ...c, work: c.work.filter((_, index) => index !== i) })
                }}
              >
                删除这一版作品
              </button>
            </details>
          ))}
        </Modal>
      )}
    </div>
  )
}

function ReviewTrace({ source }: { source: NonNullable<Handin['source']> }) {
  const [open, set] = useState(false)
  return (
    <>
      <button className="link" onClick={() => set(!open)}>
        {open ? '收起交卷原表' : '按交卷原表逐行回放'}
      </button>
      {open && <SavedTrace source={source} />}
    </>
  )
}
function SavedTrace({ source }: { source: NonNullable<Handin['source']> }) {
  const grid = parseSheet(source.raw)
  return <RunTrace grid={grid} result={report(grid, source.task)} />
}

type Pop = Desk & { close: () => void }
function EditPlan({ c, save, close }: Pop) {
  const [plan, set] = useState<Plan>(c.plan)
  const [minutes, write] = useState(String(plan.minutes))
  const edit = (v: Partial<Plan>) => set({ ...plan, ...v })
  let warning = '',
    preview: string[] = []
  const updated = {
    ...plan,
    minutes: Number(minutes),
    resource: plan.resource.trim(),
    goal: plan.goal.trim(),
  }
  try {
    preview = schedule(c, updated)
  } catch (e) {
    warning = (e as Error).message
  }
  const dates = schedule(c, c.plan)
  const summary = (p: Plan) =>
    p.start + ' 起 · ' + p.minutes + ' 分钟 / 天 · ' + p.goal + ' · ' + (p.resource || '本机短讲')
  return (
    <Modal title="调整计划" onClose={close}>
      <Input label="调整目标" set={(goal) => edit({ goal })} value={plan.goal} max={140} />
      <Input
        label="改用教材或视频"
        set={(resource) => edit({ resource })}
        value={plan.resource}
        max={140}
        placeholder="本人教材名、页码或视频时间点"
        help="留空则使用各节免费短讲。这里只改选材备注，不打开外链。"
      />
      <Input label="每天几分钟" value={minutes} set={write} max={3} />
      <Input type="date" label="从哪天继续" value={plan.start} set={(start) => edit({ start })} />
      <div className="row wrap">
        <button className="soft" onClick={() => edit({ start: later(today(), 7) })}>
          <Pause /> 暂停一周
        </button>
        <button className="outline" onClick={() => edit({ start: today() })}>
          <Play /> 今天继续
        </button>
      </div>
      {warning ? (
        <p role="alert">{warning}</p>
      ) : (
        <section className="pj-module">
          <h3>预览本课日程</h3>
          {lessons[c.kind].map((t, i) => (
            <p key={i}>
              {t.title}　{dates[i]} → {preview[i]}
            </p>
          ))}
          <small>只重排未完成的实作课，不写入系统日历。已交作品保留原目标与选材。</small>
        </section>
      )}
      {!!c.history.length && (
        <details>
          <summary>之前的计划</summary>
          {c.history.map((v, i) => (
            <p key={i}>{v}</p>
          ))}
        </details>
      )}
      <button
        className="primary"
        disabled={!!warning}
        onClick={async () => {
          if (
            await save({
              ...c,
              plan: updated,
              history: [summary(c.plan), ...c.history],
            })
          )
            close()
        }}
      >
        <Check /> 确认调整
      </button>
    </Modal>
  )
}
function Mini({ c, save, close }: Pop) {
  const [guess, write] = useState('')
  const [feedback, tell] = useState('')
  const finance = c.kind === 'ledger'
  const question = finance
    ? '同号同内容的 21 元支出有两行，另有 4 元退款。只留一次支出，净额多少元？'
    : '照片高 1200 像素。若眼睛在上方三分线，距离顶边多少像素？'
  const reason = finance
    ? '只算一次支出，再扣退款。21 − 4 = 17 元。'
    : '从顶边量，1200 ÷ 3 = 400 像素。'
  return (
    <Modal title="八分钟练习" onClose={close}>
      <p>{question}</p>
      <Input label="我的数字答案" value={guess} set={write} max={24} />
      {feedback ? (
        <>
          <p role="status">{feedback}</p>
          <button className="primary" onClick={close}>
            回到原项目
          </button>
        </>
      ) : (
        <button
          className="primary"
          disabled={!guess.trim()}
          onClick={async () => {
            const ok = Number(guess) === (finance ? 17 : 400)
            const result = (ok ? '这次相符。' : '再核对一步。') + reason
            const next = newWork(
              c,
              '八分钟练习',
              question,
              guess,
              '内置小练习，不计作独立作品',
              result,
              today(),
            )
            next.work[0].stage = -1
            if (await save({ ...next, skipped: c.skipped })) tell(result)
          }}
        >
          <RotateCcw /> 核对并保存
        </button>
      )}
    </Modal>
  )
}
