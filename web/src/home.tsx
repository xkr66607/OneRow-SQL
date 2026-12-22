import { currentGuide } from './guide.ts'
import { FocusLine, nextTasks } from './focus-line.tsx'
import { directory } from './syllabus-index.ts'
import { WorkbookDue } from './course-results.tsx'
import './today-focus.css'
import { units, edition } from './hand.ts'
import './study-start.css'
import { StepDue } from './step-try.tsx'
import { MyTools } from './toolbox.tsx'
import { LibraryNav, FirstLinks } from './bookmarks.tsx'
import { ProjectLink } from './method-links.tsx'
import { PrivateCueQueue } from './private-recall-view.tsx'
import { Feature, CourseReview, Pending, Timeline } from './campus.tsx'
import { useState, useEffect, useRef } from 'react'
import {
  ArrowRight,
  ArrowUpRight,
  Search,
  Plus,
  ChevronDown,
  ChevronLeft,
  ChevronRight,
  BookOpen,
  CalendarCheck2,
  History,
  Paperclip,
  Mic,
  Play,
  Pin,
  BookOpenCheck,
  ClipboardCheck,
  ScanLine,
  FilePenLine,
  PanelsTopLeft,
  BookMarked,
} from 'lucide-react'
import { TermRibbon } from './agenda.tsx'
import { CalendarDays, Route as PathIcon, Award } from 'lucide-react'
import { Modal, Plan, Row, Tile, Title, useApp } from './ui.tsx'
import {
  aidLabel,
  allCourses,
  day,
  due,
  dueOn,
  initial,
  location,
  nice,
  planLabels,
  resume,
  safeTitle,
  selfLabel,
  stamp,
  tasks,
  trackText,
  flaggedReply,
  needsReview,
  type Entry,
} from './model.ts'
const localeDay = (date: string) =>
  new Date(date + 'T12:00:00').toLocaleDateString('zh-CN', {
    month: 'long',
    day: 'numeric',
    weekday: 'long',
  })
export const accepts =
  'image/jpeg,image/png,image/webp,application/pdf,.txt,.md,text/plain,text/markdown'
function Calendar() {
  const { today, lib, go } = useApp()
  const [year, month] = today.split('-').map(Number)
  const [anchor, setAnchor] = useState(new Date(year, month - 1, 1)),
    [selected, select] = useState(today)
  useEffect(() => {
    select(today)
    setAnchor(new Date(year, month - 1, 1))
  }, [today])
  const y = anchor.getFullYear(),
    m = anchor.getMonth(),
    offset = (anchor.getDay() + 6) % 7
  const count = new Date(y, m + 1, 0).getDate(),
    n = Math.max(35, Math.ceil((count + offset) / 7) * 7)
  const days = Array.from({ length: n }, (_, i) => new Date(y, m, i + 1 - offset, 12))
  const dots = new Set(lib.entries.map(due)),
    studied = new Set(lib.entries.flatMap((e) => e.attempts.map((a) => day(a.at))))
  const dueItems = dueOn(lib.entries, selected, selected === today)
  function move(step: number) {
    const d = new Date(y, m + step, 1)
    setAnchor(d)
    select(day(d))
  }
  return (
    <div className="calendar sheet">
      <div className="sectionhead">
        <h2>学习日历</h2>
        <div className="row">
          <button className="icon" aria-label="上个月" onClick={() => move(-1)}>
            <ChevronLeft />
          </button>
          <button
            className="monthtitle"
            title="回到今天"
            onClick={() => {
              setAnchor(new Date(year, month - 1, 1))
              select(today)
            }}
          >
            {y} 年 {m + 1} 月
          </button>
          <button className="icon" aria-label="下个月" onClick={() => move(1)}>
            <ChevronRight />
          </button>
        </div>
      </div>
      <div className="monthgrid">
        {[...'一二三四五六日'].map((t) => (
          <small key={t}>{t}</small>
        ))}
        {days.map((d) => {
          const iso = day(d),
            active = studied.has(iso),
            task = dots.has(iso)
          return (
            <button
              key={iso}
              aria-label={iso + (task ? ' 有复习' : '') + (active ? ' 有作答' : '')}
              aria-pressed={iso === selected}
              className={[
                d.getMonth() !== m ? 'dim' : '',
                iso === today ? 'now' : '',
                task ? 'task' : '',
                active ? 'learned' : '',
              ].join(' ')}
              onClick={() => {
                select(iso)
                if (d.getMonth() !== m) setAnchor(new Date(d.getFullYear(), d.getMonth(), 1))
              }}
            >
              <span>{d.getDate()}</span>
            </button>
          )
        })}
      </div>
      <div className="legend">
        <span>
          <i />
          有作答
        </span>
        <span>
          <i />
          待复习
        </span>
        {selected !== today && (
          <button
            className="link"
            onClick={() => {
              select(today)
              setAnchor(new Date(year, month - 1, 1))
            }}
          >
            回到今天
          </button>
        )}
      </div>
      {selected !== today && (
        <div className="calendarselection">
          <div className="sectionhead">
            <strong>{nice(selected)}</strong>
            {selected >= today && (
              <button className="link" onClick={() => go('capture/' + selected)}>
                添加
              </button>
            )}
          </div>
          {dueItems.length === 0 && !studied.has(selected) && <small>当天暂无学习记录。</small>}
          {lib.entries
            .filter((e) => due(e) === selected || e.attempts.some((a) => day(a.at) === selected))
            .slice(0, 5)
            .map((e) => (
              <Row
                key={e.id}
                entry={e}
                compact
                detail={due(e) === selected ? '安排复习' : '有作答记录'}
              />
            ))}
        </div>
      )}
    </div>
  )
}
function Continue() {
  const { lib, go, library } = useApp()
  const e = resume(lib)
  const anchor = e?.guidance?.find((g) => currentGuide(e, g))
  const guiding =
    e &&
    anchor &&
    !anchor.done &&
    anchor.tried.trim() &&
    !e.draft?.response &&
    !e.draft?.why &&
    !e.draft?.variation &&
    !e.attempts.at(-1)?.dispute
  return (
    <section className="continue">
      <div className="sectionhead">
        <h2>继续上次</h2>
        <button className="link" onClick={() => library()}>
          资料库 <ChevronRight />
        </button>
      </div>
      {e ? (
        <div className="sheet continuecard">
          <button className="itemrow" onClick={() => go('item/' + e.id)}>
            <Tile icon={lib.pinned === e.id ? Pin : BookOpen} />
            <span className="labelpack">
              <strong>{safeTitle(e)}</strong>
              <small>
                {e.local ? '仅本机' : e.course + ' · ' + location(e)} · {stamp(e.updated)}
              </small>
            </span>
          </button>
          <button
            className="soft"
            onClick={() =>
              go((guiding ? 'guide/' : e.draft && !e.verify ? 'test/' : 'item/') + e.id)
            }
          >
            {e.verify ? '复核材料' : guiding ? '继续分步辅导' : e.draft ? '继续作答' : '继续学习'}
            <ArrowRight />
          </button>
        </div>
      ) : (
        <div className="resume-empty">
          <History />
          保存第一条疑问后，可以从这里接着学。
        </div>
      )}
    </section>
  )
}
function QuickNote() {
  const { lib, save, go, notice, openFile, library } = useApp()
  const [text, set] = useState(lib.quick),
    [course, choose] = useState(lib.quickCourse),
    [busy, working] = useState(false)
  const [last, stored] = useState(lib.quick)
  const [menu, show] = useState(false),
    [newCourse, setNew] = useState('')
  const file = useRef<HTMLInputElement>(null)
  const [err, setErr] = useState(false)
  useEffect(() => {
    if (busy || (text === lib.quick && course === lib.quickCourse)) return
    const t = window.setTimeout(async () => {
      const ok = await save((d) => ({ ...d, quick: text, quickCourse: course }))
      setErr(!ok)
      if (ok) stored(text)
    }, 280)
    return () => clearTimeout(t)
  }, [text, course, busy, save])
  async function submit() {
    if (!text.trim() || busy) return
    working(true)
    const e = initial(text.trim(), { course: course || '我的学习' })
    const ok = await save((d) => ({
      ...d,
      entries: [e, ...d.entries],
      resume: e.id,
      quick: '',
      quickCourse: '',
    }))
    if (ok) {
      notice('已存到资料库 · ' + e.course)
      go('item/' + e.id)
    } else working(false)
  }
  return (
    <section className={"quick"+(!text?" brief":"")}>
      <div className="sectionhead">
        <h2>随手记</h2>
        {!text && (
          <button className="link" onClick={() => library()}>
            我的资料 <ChevronRight />
          </button>
        )}
        {text && (
          <small>{err ? '草稿未保存' : last === text ? '已存本机草稿' : '保存草稿中…'}</small>
        )}
      </div>
      <div className="sheet notepad">
        <textarea
          aria-label="随手记下疑问"
          placeholder="随手记个问题，课后接着学"
          value={text}
          maxLength={1200}
          onChange={(e) => set(e.target.value)}
          rows={text?3:1}
          onKeyDown={(e) => {
            if (e.key === 'Enter' && (e.ctrlKey || e.metaKey)) void submit()
          }}
        />
        <div className="quickbar">
          <div className="row">
            <button className="ghost" onClick={() => show(true)}>
              <BookOpen />
              {course || '选择课程'}
              <ChevronDown />
            </button>
            <span className="vline" />
            <button
              className="icon"
              aria-label="附图片或文件"
              title="附图片或文件"
              onClick={() => file.current?.click()}
            >
              <Paperclip />
            </button>
            <input
              hidden
              ref={file}
              type="file"
              accept={accepts}
              onChange={async (x) => {
                const f = x.target.files?.[0]
                x.target.value = ''
                if (f && (await save((d) => ({ ...d, quick: text, quickCourse: course }))))
                  openFile(f)
              }}
            />
            <button
              className="icon"
              aria-label="录课堂"
              title="录课堂"
              onClick={() => go('record')}
            >
              <Mic />
            </button>
          </div>
          <button className="primary" onClick={submit} disabled={!text.trim() || busy}>
            保存疑问 <ArrowUpRight />
          </button>
        </div>
      </div>
      {menu && (
        <Modal title="选择课程" onClose={() => show(false)}>
          <div className="row wrap">
            {['', ...allCourses(lib)].map((c) => (
              <button
                key={c}
                className={course === c ? 'soft' : 'outline'}
                onClick={() => {
                  choose(c)
                  show(false)
                }}
              >
                {c || '不分类'}
              </button>
            ))}
          </div>
          <label className="field">
            <span>或输入新课程</span>
            <input value={newCourse} onChange={(e) => setNew(e.target.value)} maxLength={48} />
          </label>
          <button
            className="primary"
            disabled={!newCourse.trim()}
            onClick={() => {
              choose(newCourse.trim())
              show(false)
              setNew('')
            }}
          >
            使用此课程
          </button>
        </Modal>
      )}
    </section>
  )
}
const stepDrawing = new URL('./study-step.svg', import.meta.url).href
const introQuestion = '为什么这个定积分是零，面积却不为零？'

export function GetStarted({ drag }: { drag: boolean }) {
  const { openFile, add, go, lib } = useApp()
  const [sample, preview] = useState(false)
  const [busy, wait] = useState(false)
  const lesson = units.get('rcal7')
  async function beginSample() {
    if (!lesson || busy) return
    wait(true)
    const item = initial(introQuestion, {
      text: lesson.example,
      course: '高等数学',
      sourceName: '拾问 · ' + edition + ' / ' + lesson.topic + ' / 例题推演',
    })
    const prior = lib.entries.find(
      (e) =>
        !e.archived &&
        !e.local &&
        !e.verify &&
        e.text === item.text &&
        e.prompt === item.prompt &&
        e.course === item.course,
    )
    try {
      if (prior || (await add([item]))) go('guide/' + (prior?.id || item.id))
    } finally {
      wait(false)
    }
  }
  return (
    <section className="study-start">
      <img src={stepDrawing} alt="" width="192" height="178" />
      <h2>哪一步没听懂？</h2>
      <p>
        圈出原句，先看一步提示。
        <br />
        明天换道题，自己试一次。
      </p>
      <div className="study-start-actions">
        <button className="primary lime" aria-label="用我的资料提问" onClick={() => openFile()}>
          <ScanLine />
          {drag ? '松开导入' : '拍题或导入'}
        </button>
        {lesson && (
          <button className="link" onClick={() => preview(true)}>
            用例题试试 <ChevronRight />
          </button>
        )}
      </div>
      {sample && lesson && (
        <Modal title="用讲义试一次" onClose={() => preview(false)}>
          <small>高等数学 · {lesson.topic} · 自编讲义</small>
          <blockquote>{lesson.example}</blockquote>
          <h3>{introQuestion}</h3>
          <p>先写自己的想法，再看提示。只把这段原文和问题存到本机。你可以在下一步修改问题。</p>
          <button className="primary" disabled={busy} onClick={() => void beginSample()}>
            从这一步开始 <ArrowRight />
          </button>
          <button className="link" onClick={() => go('reader/' + lesson.id)}>
            先看整章讲义
          </button>
        </Modal>
      )}
    </section>
  )
}

import {useLatestVideo,RecentVideo} from './today-video.tsx'
export function Home() {
  const { lib, go, find, today, openFile, library, save } = useApp()
  const ready = dueOn(lib.entries, today)
  const [drag, setDrag] = useState(false)
  const video=useLatestVideo()
  const cards=nextTasks(lib,today,video)
  const current=cards[0]
  const n=lib.entries.filter(needsReview).length
  const topReview=current?.kind==='personalReview'?ready.find(e=>current.dest==='test/'+e.id):undefined
  const restReviews=ready.filter(e=>current?.dest.split('/')[1]!==e.id)
  const tasks=lib.study.layout==='tasks'
  const first=!current&&!lib.workbook.visits.length&&!lib.workbook.sheets.length&&!lib.entries.length&&!lib.workbook.focus.skip
  const offerShortCourse=first||(current?.kind==='video'&&cards.length===1&&!lib.entries.length&&!lib.workbook.visits.length&&!lib.workbook.sheets.length&&!lib.workbook.focus.skip)
  const focus=<FocusLine picks={cards}>
    {topReview?<section className="duepanel sheet"><Row entry={topReview} onClick={()=>go('test/'+topReview.id)} detail={topReview.draft?'继续作答':'今天到期 · 先独立试一次'}/></section>:
    current?.kind==='video'&&video?<RecentVideo video={video}/>:
    current?.kind==='personal'?<Continue/>:
    current?.kind==='pending'?<Pending/>:
    current?.kind==='course'?<Feature/>:
    current?.kind==='review'?<CourseReview full/>:
    current?.kind==='project'?<ProjectLink/>:null}
  </FocusLine>
  const personal = (
    <>
      {(restReviews.length > 0 || n > 0) && (
        <section className="duepanel sheet">
          <div className="sectionhead">
            <h2>个人复习</h2>
            <button className="link" onClick={() => go('review')}>
              全部 <ChevronRight />
            </button>
          </div>
          {restReviews.slice(0, 2).map((e) => (
            <Row
              key={e.id}
              entry={e}
              compact
              onClick={() => go('test/' + e.id)}
              detail="今天到期 · 独立自测"
            />
          ))}
          {n > 0 && (
            <button className="soft block" onClick={() => go('review/check')}>
              {n} 条资料待核实
              <ChevronRight />
            </button>
          )}
        </section>
      )}
    </>
  )
  const actions = (
    <div
      className={'study-actions' + (drag ? ' isdrag' : '')}
      onDragOver={(e) => {
        e.preventDefault()
        setDrag(true)
      }}
      onDragLeave={(e) => {
        if (!e.currentTarget.contains(e.relatedTarget as Node)) setDrag(false)
      }}
      onDrop={(e) => {
        e.preventDefault()
        setDrag(false)
        const f = e.dataTransfer.files[0]
        if (f) openFile(f)
      }}
    >
      {first && <GetStarted drag={drag} />}
      <div className="paths">
        <button aria-label="找课程学" onClick={() => go('courses')}>
          <span>
            <BookOpenCheck />
          </span>
          <b>找课程学</b>
          <small>{directory.length} 门 · 按章学</small>
        </button>
        {first ? (
          <button aria-label="录课堂并标记疑问" onClick={() => go('record')}>
            <span>
              <Mic />
            </span>
            <b>录课堂</b>
            <small>录像 · 录音 · 标疑</small>
          </button>
        ) : (
          <button aria-label="用我的资料提问" onClick={() => openFile()}>
            <span>
              <ScanLine />
            </span>
            <b>{drag ? '松开导入' : '拍照提问'}</b>
            <small>也可导入讲义</small>
          </button>
        )}
        <button aria-label="考前练习" onClick={() => go('courses/exams')}>
          <span>
            <ClipboardCheck />
          </span>
          <b>考前练习</b>
          <small>章节 · 期中 · 期末</small>
        </button>
      </div>
    </div>
  )
  return (
    <>
      <header className="heading welcome home-title">
        <div className="row titleline">
          <h1>
            {lib.nickname ? lib.nickname + '，' : ''}
            {first ? '今天学什么？' : '今天接着学'}
          </h1>
          <button
            className="date day-access"
            aria-label="打开学习日程"
            onClick={() => go('agenda')}
          >
            <CalendarDays />
            {localeDay(today)}
          </button>
        </div>
        <button className="searchbtn" aria-label="搜索课程和资料" onClick={find}>
          <Search />
          搜课程、工具或资料<kbd>Ctrl K</kbd>
        </button>
      </header>
      <div className="homegrid dashboard">
        <div className="maincol">
          {focus}
          <StepDue show={current?.kind==='due'}/>
          {actions}
          {lib.workbook.joins.some(j=>j.active)&&<button className="sw-return-line" onClick={()=>go('courses/joined')}><BookOpenCheck size={18}/>我在学 · {lib.workbook.joins.filter(j=>j.active).length} 门<ChevronRight size={16}/></button>}
          {video&&current?.kind!=='video'&&lib.workbook.focus.skip!=='video/'+video.id&&<button className="sw-return-line" onClick={()=>go('record/mark-'+video.marks[0].id)}><Mic size={18}/>本机录像 · 标了 {video.marks.length} 处<ChevronRight size={16}/></button>}
          {first&&!tasks&&<Feature/>}
          <QuickNote />
          {offerShortCourse && (first ? tasks : !tasks) && <Feature/>}
          <MyTools />
          <FirstLinks />
          {!first&&offerShortCourse&&tasks&&<Feature/>}
          <TermRibbon/>
          {personal}
        </div>
        <div className="sidecol">
          {current?.kind!=='project'&&<ProjectLink/>}
          {current?.kind!=='review'&&<CourseReview/>}
          <section className="sheet shortcuts">
            <div className="sectionhead">
              <h2>我的学习</h2>
              <button className="link" onClick={() => go('activity')}>
                足迹 <ChevronRight />
              </button>
            </div>
            <div className="utilgrid">
              <button onClick={() => go('agenda')}>
                <CalendarDays />
                学习日程
              </button>
              <button onClick={() => go('paths')}>
                <PathIcon />
                学习路线
              </button>
              <button onClick={() => go('portfolio')}>
                <Award />
                成长档案
              </button>
              <button onClick={() => library()}>
                <BookMarked />
                资料库
              </button>
              <button onClick={() => go('record')}>
                <Mic />
                录课堂
              </button>
              <button onClick={() => go(lib.workbook.sheets.length?'workbook':'history/wrong')}>
                <FilePenLine />
                错题本
              </button>
              <button onClick={() => go('review')}>
                <CalendarCheck2 />
                复习计划
              </button>
            </div>
          </section>
          <button
            className="viewmode"
            onClick={() =>
              save((d) => ({ ...d, study: { ...d.study, layout: tasks ? 'subjects' : 'tasks' } }))
            }
          >
            <PanelsTopLeft />
            首页布局 · {tasks ? '任务优先' : '课程优先'}
            <span>切换为{tasks ? '课程' : '任务'}优先</span>
          </button>
        </div>
      </div>
    </>
  )
}

export function LibraryPage() {
  const { lib, activeCourse, library, openFile, go } = useApp()
  const [revealed, toggleTitles] = useState(false)
  const [filter, tab] = useState('所有资料'),
    [q, set] = useState(''),
    [ordering, order] = useState('recent')
  const filtered = lib.entries
    .filter(
      (e) =>
        (!activeCourse || (!e.local && (e.course === activeCourse || e.courseLinks?.includes(activeCourse)))) &&
        (filter === '已存档' ? e.archived : !e.archived) &&
        (filter !== '收藏' || e.favorite) &&
        (filter !== '含附件' || e.media) &&
        (filter !== '录音' || e.kind === 'audio') &&
        (filter !== '安卓导入' || !!e.phone) &&
        trackText(e).includes(q.trim().toLowerCase()),
    )
    .sort((a, b) => (ordering === 'created' ? b.created - a.created : b.updated - a.updated))
  return (
    <>
      <Title title="资料库" subtitle="按课程、原句或文件名找回每条疑问">
        <button className="outline" onClick={() => go('volumes')}>
          长文书架
        </button>
        <button className="primary" onClick={() => openFile()}>
          <Plus />
          新建疑问
        </button>
      </Title>
      <LibraryNav personal />
      <button className="outline" onClick={() => go('recall')}>
        <Search /> 跨资料找原句 · 问旧笔记
      </button>
      <div className="sheet stack">
        <div className="filters">
          <label className="searchline">
            <Search />
            <input
              aria-label="搜索疑问和资料"
              placeholder="搜索疑问、原文和笔记"
              value={q}
              onChange={(e) => set(e.target.value)}
            />
          </label>
          <select
            aria-label="筛选课程"
            value={activeCourse}
            onChange={(e) => library(e.target.value)}
          >
            <option value="">全部课程</option>
            {allCourses(lib).map((c) => (
              <option key={c}>{c}</option>
            ))}
          </select>
          <select aria-label="排序" value={ordering} onChange={(e) => order(e.target.value)}>
            <option value="recent">最近更新</option>
            <option value="created">最近创建</option>
          </select>
        </div>
        <div className="tabs">
          {[
            '所有资料',
            '收藏',
            '含附件',
            '录音',
            ...(lib.entries.some((e) => e.phone) ? ['安卓导入'] : []),
            '已存档',
          ].map((t) => (
            <button key={t} aria-pressed={filter === t} onClick={() => tab(t)}>
              {t}
            </button>
          ))}
        </div>
        {filtered.some((e) => e.local) && (
          <div className="row wrap">
            <small>仅本机的疑问默认隐藏标题。</small>
            <button
              className="link"
              aria-pressed={revealed}
              onClick={() => toggleTitles(!revealed)}
            >
              {revealed ? '重新隐藏标题' : '在本页显示标题'}
            </button>
          </div>
        )}
        <div>
          {filtered.map((e) => (
            <Row key={e.id} entry={e} showPrivate={revealed} />
          ))}
          {!filtered.length && (
            <div className="emptybox">
              <Tile icon={LibraryBigIcon} />
              <h2>{!lib.entries.length ? '从一份自己的资料开始' : '这里还没有匹配的资料'}</h2>
              <p>
                {!lib.entries.length
                  ? '照片、PDF、录音标记和文字疑问都会保存在这里。'
                  : '切换课程或清空关键词后再试。'}
              </p>
              <button
                className="soft"
                onClick={() => {
                  if (!lib.entries.length) openFile()
                  else {
                    tab('所有资料')
                    set('')
                    library()
                  }
                }}
              >
                {!lib.entries.length ? '添加第一份资料' : '清空筛选'}
              </button>
            </div>
          )}
        </div>
        <small>共 {filtered.length} 条 · 保存在当前浏览器</small>
      </div>
    </>
  )
}
const LibraryBigIcon = BookMarked
export function Review() {
  const { lib, today, id, go } = useApp()
  const [tab, set] = useState(id === 'check' ? '待核实' : '今天到期'),
    [plan, show] = useState<Entry>()
  const items = lib.entries.filter((e) => !e.archived)
  const back = dueOn(items, today)
  const groups: Record<string, Entry[]> = {
    今天到期: back,
    之后再练: items.filter((e) => due(e) > today).sort((a, b) => due(a).localeCompare(due(b))),
    借助过提示: items.filter((e) => e.attempts.length && e.attempts.at(-1)?.help !== 'none'),
    待核实: items.filter(needsReview),
    未设日期: items.filter((e) => !due(e) && !e.verify && !e.attempts.at(-1)?.dispute),
  }
  return (
    <>
      <Title
        title="复习计划"
        subtitle={'个人资料有 ' + back.length + ' 条到期，先独立作答，交卷后再查看原文。'}
      >
        <button
          className="primary"
          onClick={() => go(back.length ? 'test/' + back[0].id : 'capture/' + today)}
        >
          {back.length ? <Play /> : <Plus />}
          {back.length ? '开始复习' : '新建复习'}
        </button>
      </Title>
      <div className="spread">
        <button className="link" onClick={() => go('changes')}>
          我的勘误 · {lib.entries.filter((e) => e.revisions.length).length} 道题 <ChevronRight />
        </button>
        <button className="link" onClick={() => go('labs')}>
          我的实验 <ChevronRight />
        </button>
      </div>
      <div className="study-tasks">
        <WorkbookDue/>
        <CourseReview full />
        <ProjectLink reviewOnly />
        <PrivateCueQueue />
        <details className="dailyplan">
          <summary>个人资料复习日历</summary>
          <Calendar />
        </details>
      </div>
      <div className="sheet stack">
        <h2>个人资料</h2>
        <div className="tabs">
          {Object.entries(groups).map(([g, es]) => (
            <button key={g} aria-pressed={tab === g} onClick={() => set(g)}>
              {g} {es.length}
            </button>
          ))}
        </div>
        <div>
          {groups[tab].map((e) => (
            <div className="reviewrow" key={e.id}>
              <Row
                entry={e}
                compact
                detail={
                  e.verify || e.attempts.at(-1)?.dispute
                    ? '等待核实，提醒已暂停'
                    : tab === '待核实' && flaggedReply(e)
                      ? '模型回答存疑，原有安排不变'
                      : tasks(e)
                          .map(([k, d]) => planLabels[k] + ' · ' + nice(d))
                          .join(' / ') || '未设日期'
                }
              />
              <div className="row">
                {e.verify || e.attempts.at(-1)?.dispute || (tab === '待核实' && flaggedReply(e)) ? (
                  <button className="soft" onClick={() => go('item/' + e.id)}>
                    去复核
                  </button>
                ) : (
                  <>
                    <button className="textbutton" onClick={() => show(e)}>
                      {due(e) ? '改期' : '安排日期'}
                    </button>
                    <button className="soft" onClick={() => go('test/' + e.id)}>
                      {e.draft ? '继续作答' : '独立自测'}
                    </button>
                  </>
                )}
              </div>
            </div>
          ))}
          {!groups[tab].length && (
            <div className="emptybox">
              <Tile icon={CalendarCheck2} />
              <h2>这里暂时没有任务</h2>
              <p>在自己的疑问里选择日期，或打开资料库按需练习。</p>
              <button className="soft" onClick={() => go('library')}>
                去资料库
              </button>
            </div>
          )}
        </div>
      </div>
      {plan && <Plan entry={plan} close={() => show(undefined)} />}
    </>
  )
}
export function ActivityPage() {
  const { lib, go } = useApp()
  const list = lib.entries
    .flatMap((e) => e.attempts.map((a) => ({ e, a })))
    .sort((a, b) => b.a.at - a.a.at)
  const stats = [
    ['有作答的天数', new Set(list.map((r) => day(r.a.at))).size],
    ['未使用提示', list.filter((r) => r.a.help === 'none').length],
    ['换题作答', list.filter((r) => r.a.variation).length],
  ]
  return (
    <>
      <Title title="学习足迹" subtitle="未用提示只描述过程，隔日换题单独记录。" />
      {lib.study.records.length > 0 && (
        <section className="sheet recent">
          <div className="sectionhead">
            <h2>课程答卷</h2>
            <button className="link" onClick={() => go('history')}>
              全部记录 <ChevronRight />
            </button>
          </div>
          <Timeline take={3} />
        </section>
      )}
      <h2 className="personal-title">个人资料自测</h2>
      <div className="stats">
        {stats.map(([s, n]) => (
          <div className="sheet" key={s}>
            <small>{s}</small>
            <h2>{n}</h2>
          </div>
        ))}
      </div>
      <div className="sheet">
        <h2>作答记录</h2>
        {list.map(({ e, a }) => (
          <Row
            key={a.id}
            entry={e}
            onClick={() => go('item/' + e.id)}
            compact
            detail={[
              stamp(a.at),
              a.variation ? '换题' : '原题',
              aidLabel[a.help],
              a.dispute ? '待核实' : selfLabel[a.self],
            ].join(' · ')}
          />
        ))}
        {!list.length && <p className="empty">还没有个人答卷。试做示例不会改变这里的记录。</p>}
      </div>
    </>
  )
}
