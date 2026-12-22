import { generationOf, subscribeSpace } from './local-space.ts'
import { Component, type ReactNode, useState, useEffect, useRef, useCallback, lazy, Suspense, useSyncExternalStore } from 'react'
import { createRoot } from 'react-dom/client'
import './comfort.tsx'
import {
  CalendarCheck2,
  CalendarDays,
  LayoutGrid,
  ChevronRight,
  House,
  BookOpen,
  Waypoints,
  LibraryBig,
  Mic,
  Plus,
  Search,
  Settings2,
  WifiOff,
  LockKeyhole,
  GraduationCap,
  X,
  PlayCircle,
  Activity,
} from 'lucide-react'
import { allCourses, day, fresh, dueOn, trackText, type Entry, type Library } from './model.ts'
import { load, commit, Conflict, type Uploads } from './storage.ts'
import { Context, Modal, Row, Spinner, useApp, errorText, Input, type Change } from './ui.tsx'
import { Home, LibraryPage, Review, ActivityPage } from './home.tsx'
import type { Server } from './service.ts'
import Finder, { CourseMatches } from './course-finder.tsx'
import { infoOf } from './syllabus-index.ts'
import { shelfPath } from './syllabus-search.ts'
import { follow } from './workbook.ts'
import { SearchCourses, AutoFinish } from './campus.tsx'
import { recalls } from './study.ts'
import { bookBy } from './catalog.ts'
import './style.css'
import './academy.css'
import './workshop.css'
import './atelier.css'
import './bookcase.css'
import Toolbox, { FindTool } from './toolbox.tsx'
import './guided.css'
import { ResourceSearch } from './bookmarks.tsx'
import { ReturnPoint } from './method-links.tsx'
const Semester = lazy(()=>import('./semester.tsx'))
const InkPage = lazy(() => import('./ink-page.tsx'))
const SourceHub = lazy(() => import('./source-hub.tsx'))
const Locker = lazy(() => import('./locker-page.tsx'))
const Recall = lazy(() => import('./recall-page.tsx'))
const Volumes = lazy(() => import('./volume-page.tsx'))
const StudioPage = lazy(() => import('./studio.tsx'))
const DegreesPage = lazy(() => import('./degree-page.tsx'))
const Pathway = lazy(() => import('./pathway.tsx'))
import Agenda from './agenda.tsx'
const ScreenRoom = lazy(() => import('./films.tsx'))
const Guided = lazy(() => import('./guided.tsx'))
const Handbook = lazy(() => import('./handbook.tsx'))
const Changes = lazy(() => import('./changes.tsx'))
const Labs = lazy(() => import('./bench.tsx'))
const Workshop = lazy(() => import('./workshop.tsx'))
const Academy = lazy(() => import('./academy.tsx'))
const Capture = lazy(() => import('./capture.tsx'))
const Detail = lazy(() => import('./detail.tsx'))
const Practice = lazy(() => import('./practice.tsx'))
const Samples = lazy(() => import('./samples.tsx'))
const Settings = lazy(() => import('./settings.tsx'))
const Lecture = lazy(() => import('./lecture.tsx'))
const titles: Record<string, string> = {
  sources: '跨库找资料',
  locker: '本机保密夹',
  recall: '找回原句',
  ink: '推导草稿',
  volumes: '长文书架',
  volume: '阅读台',
  studio: '共读室',
  room: '共读室',
  devices: '账号与设备',
  pads: '私人接力',
  degree: '选课与学分',
  paths: '学习路线',
  portfolio: '成长档案',
  preclass: '五分钟预习',
  agenda: '学习日程',
  films: '网课与作品',
  film: '精听与练习',
  tools: '全部工具',
  today: '今日学习',
  changes: '我的勘误',
  labs: '我的实验',
  lab: '实验记录',
  guide: '分步辅导',
  resources: '公共资料',
  reader: '专题讲义',
  paper: '模拟与练习',
  papers: '我的卷夹',
  projects: '学习项目',
  project: '项目记录',
  manuscript: '研究与写作',
  courses: '找课',
  shorts: '互动短课',
  semester: '按章学习',
  assess: '自编卷与课程考核',
  sitting: '正在作答',
  marked: '核对答案',
  trial: '再试一题',
  workbook: '答卷与错题',
  course: '课程目录',
  learn: '互动学习',
  solve: '独立练习',
  exam: '考前练习',
  result: '答卷回顾',
  history: '答卷与错题',
  library: '资料库',
  review: '复习计划',
  capture: '用我的资料提问',
  item: '疑问详情',
  test: '独立作答',
  settings: '设置',
  examples: '示例体验',
  record: '课堂录音',
  activity: '学习足迹',
}
function current() {
  const hash = location.hash.slice(1).replace(/^\//, '')
  return Object.hasOwn(titles, hash.split('/')[0]) ? hash : 'today'
}
function SearchBox({ close }: { close: () => void }) {
  const { lib, go } = useApp()
  const [text, set] = useState('')
  const filtered = lib.entries
    .filter(
      (e) =>
        !e.local &&
        !e.archived &&
        (!text.trim() || trackText(e).includes(text.trim().toLowerCase())),
    )
    .slice(0, 25)
  return (
    <Modal title="搜索课程和资料" onClose={close}>
      <input
        type="search"
        autoFocus
        placeholder="搜课程、工具名、原句或文件名"
        aria-label="输入搜索内容"
        value={text}
        onChange={(x) => set(x.target.value)}
      />
      <FindTool text={text} close={close} />
      <CourseMatches value={text} close={close}/>
      <SearchCourses value={text} close={close} />
      <ResourceSearch value={text} close={close} />
      <strong>
        我的资料 <small>· 仅限本机</small>
      </strong>
      <div>
        {filtered.map((e) => (
          <Row
            key={e.id}
            entry={e}
            compact
            onClick={() => {
              close()
              go('item/' + e.id)
            }}
          />
        ))}
        {!filtered.length && (
          <p className="empty">
            {lib.entries.length ? '没有找到，试试材料中的原句。' : '保存疑问后，就能从这里找回。'}
          </p>
        )}
      </div>
    </Modal>
  )
}
function Rail() {
  const { lib, route, today, go, save, library, activeCourse, openFile, notice } = useApp()
  const [adding, set] = useState(false),
    [name, setName] = useState('')
  const items = [
    { icon: House, id: 'today' },
    { icon: BookOpen, id: 'courses' },
    { icon: LibraryBig, id: 'library' },
    { icon: BookOpen, id: 'resources' },
    { icon: Waypoints, id: 'projects' },
    { icon: CalendarCheck2, id: 'review' },
    { icon: CalendarDays, id: 'agenda' },
    { icon: Mic, id: 'record' },
    { icon: PlayCircle, id: 'films' },
    { icon: Activity, id: 'activity' },
  ]
  const tasks = dueOn(lib.entries, today).length + recalls(lib.study, today).length+follow(lib.workbook).filter(f=>!f.paused&&f.due<=today).length
  const active =
    route === 'film'
      ? 'films'
      : route === 'project' || route === 'manuscript'
        ? 'projects'
        : ['shorts','semester','assess','trial','sitting','marked','workbook','course', 'learn', 'solve', 'exam', 'result', 'history'].includes(route)
          ? 'courses'
          : route
  const courses = allCourses(lib)
  async function submit() {
    const s = name.trim()
    if (!s || courses.includes(s)) {
      notice('请输入一个新课程名')
      return
    }
    if (await save((d) => ({ ...d, courses: [...d.courses, s] }))) {
      set(false)
      setName('')
      library(s)
    }
  }
  return (
    <>
      <aside className="rail">
        <button className="wordmark" onClick={() => go('today')}>
          <img src="./mark.svg" alt="" />
          <span>拾问</span>
          <small>SHIWEN</small>
        </button>
        <nav>
          <button
            className="tool-link"
            aria-current={route === 'tools' ? 'page' : undefined}
            onClick={() => go('tools')}
          >
            <LayoutGrid />
            全部工具
            <ChevronRight />
          </button>
          {items.map(({ icon: Icon, id }) => (
            <button
              key={id}
              aria-current={
                active === id && (id !== 'library' || !activeCourse) ? 'page' : undefined
              }
              onClick={() => (id === 'library' ? library() : go(id))}
            >
              <Icon />
              {titles[id]}
              {id === 'review' && tasks > 0 && <span className="count">{tasks}</span>}
            </button>
          ))}
        </nav>
        <div className="courses">
          <div className="railsub">
            <span>我的课程</span>
            <button className="icon" aria-label="添加课程" onClick={() => set(true)}>
              <Plus />
            </button>
          </div>
          {Array.from(new Set(lib.workbook.joins.filter(x=>x.active).map(x=>x.course))).map(id=>infoOf(id)&&<button className="course" key={id} onClick={()=>go(shelfPath(id))}><BookOpen/>{infoOf(id)!.title}</button>)}
          {lib.study.joined.map(
            (id) =>
              bookBy(id) && (
                <button className="course" key={id} onClick={() => go('course/' + id)}>
                  <BookOpen />
                  {bookBy(id)?.name}
                </button>
              ),
          )}
          {courses.map((c, i) => (
            <button
              key={c}
              onClick={() => library(c)}
              className={route === 'library' && activeCourse === c ? 'course selected' : 'course'}
            >
              <span className={'dot d' + (i % 5)} />
              <span>{c}</span>
            </button>
          ))}
          {!courses.length && !lib.study.joined.length && !lib.workbook.joins.some(x=>x.active) && (
            <button className="addcourse" onClick={() => go('courses')}>
              <Plus />
              选择公共课
            </button>
          )}
        </div>
        <nav className="railfoot">
          <button
            aria-current={route === 'examples' ? 'page' : undefined}
            onClick={() => go('examples')}
          >
            <PlayCircle />
            示例体验
          </button>
          <button
            aria-current={route === 'settings' ? 'page' : undefined}
            onClick={() => go('settings')}
          >
            <Settings2 />
            设置与隐私
          </button>
        </nav>
        <button className="personal" onClick={() => go('settings')}>
          <span className="avatar">
            <GraduationCap />
          </span>
          <span className="labelpack">
            <strong>{lib.nickname || '我的空间'}</strong>
            <small>
              <LockKeyhole size={12} />
              本机存储
            </small>
          </span>
        </button>
      </aside>
      <nav className="bottom">
        {[
          { id: 'today', icon: House, text: '今日' },
          { id: 'courses', icon: BookOpen, text: '找课' },
          { id: 'library', icon: LibraryBig, text: '资料' },
          { id: 'review', icon: CalendarCheck2, text: '复习' },
          { id: 'settings', icon: Settings2, text: '我的' },
        ].map(({ id, icon: Icon, text }) => (
          <button
            key={id}
            className={id === 'library' ? 'stack-tab' : ''}
            aria-current={active === id ? 'page' : undefined}
            onClick={() => (id === 'library' ? library() : id === 'capture' ? openFile() : go(id))}
          >
            <Icon />
            {text}
          </button>
        ))}
      </nav>
      {adding && (
        <Modal title="添加课程" onClose={() => set(false)}>
          <Input
            label="课程名称"
            value={name}
            set={setName}
            max={48}
            autoFocus
            placeholder="例如 植物生理学"
          />
          <button className="primary" onClick={submit} disabled={!name.trim()}>
            创建课程
          </button>
        </Modal>
      )}
    </>
  )
}
// A failed route import must leave the rail and local library accessible.
// Browsers retain a rejected module import for the rest of this document.
class PageRecovery extends Component<{
  title: string
  online: boolean
  home: () => void
  children: ReactNode
}> {
  state = { failed: false }
  static getDerivedStateFromError() {
    return { failed: true }
  }

  render() {
    if (!this.state.failed) return this.props.children
    const { title, online, home } = this.props
    const canReload = online || !!navigator.serviceWorker?.controller
    return (
      <section className="sheet" role="alert">
        <h2>暂时打不开「{title}」</h2>
        <p className="muted">
          {canReload
            ? '页面可能没有加载完整。可以重新加载，或先回到今日学习。'
            : '当前离线。请先回到今日学习，联网后再重试。'}
          请保留浏览器中的站点数据，以免丢失已保存的笔记。
        </p>
        <div className="row" style={{ flexWrap: 'wrap' }}>
          <button className="primary" disabled={!canReload} onClick={() => location.reload()}>
            重新加载本页
          </button>
          <button className="ghost" onClick={home}>回到今日学习</button>
        </div>
      </section>
    )
  }
}

function Workspace() {
  const { route, id, lib, go } = useApp()
  const e = lib.entries.find((x) => x.id === id)
  switch (route) {
    case 'sources':
      return <SourceHub />
    case 'locker':
      return <Locker />
    case 'recall':
      return <Recall />
    case 'tools':
      return <Toolbox />
    case 'resources':
    case 'reader':
    case 'paper':
    case 'papers':
      return <Handbook />
    case 'changes':
      return <Changes />
    case 'labs':
    case 'lab':
      return <Labs />
    case 'manuscript':
    case 'projects':
    case 'project':
      return <Workshop />
    case 'courses':
      return <Finder/>
    case 'semester':
    case 'assess':
    case 'sitting':
    case 'marked':
    case 'trial':
    case 'workbook':
      return <Semester/>
    case 'shorts':
    case 'course':
    case 'learn':
    case 'solve':
    case 'exam':
    case 'result':
    case 'history':
      return <Academy />
    case 'capture':
      return <Capture />
    case 'library':
      return <LibraryPage />
    case 'review':
      return <Review />
    case 'activity':
      return <ActivityPage />
    case 'examples':
      return <Samples />
    case 'ink':
      return e ? <InkPage entry={e} /> : <LibraryPage />
    case 'volumes':
    case 'volume':
      return <Volumes />
    case 'studio':
    case 'room':
    case 'pads':
    case 'devices':
      return <StudioPage />
    case 'degree':
      return <DegreesPage />
    case 'paths':
    case 'portfolio':
    case 'preclass':
      return <Pathway />
    case 'agenda':
      return <Agenda />
    case 'films':
    case 'film':
      return <ScreenRoom />
    case 'record':
      return <Lecture />
    case 'settings':
      return <Settings />
    case 'guide':
    case 'item':
    case 'test':
      return e ? (
        route === 'guide' ? (
          <Guided entry={e} key={e.id} />
        ) : route === 'item' ? (
          <Detail entry={e} />
        ) : (
          <Practice entry={e} />
        )
      ) : (
        <div className="sheet stack">
          <h2>这条记录不在当前学习库</h2>
          <p>请核对登录账号和学习库。记录也可能已删除或保存在另一台设备上。</p>
          <button className="primary" onClick={() => go('library')}>
            回到资料库
          </button>
        </div>
      )
    default:
      return <Home />
  }
}
function App({ epoch }: { epoch: number }) {
  const [lib, setLib] = useState<Library>(fresh),
    [ready, setReady] = useState(false),
    [failure, setFailure] = useState(false)
  const [path, setPath] = useState(current),
    [course, setCourse] = useState(''),
    [search, searching] = useState(false)
  const [creating, create] = useState<File | null>(null),
    [server, connect] = useState<Server | null>(null)
  const [today, setToday] = useState(day()),
    [online, setOnline] = useState(navigator.onLine),
    [toast, setToast] = useState('')
  const state = useRef(lib),
    guard = useRef(''),
    timer = useRef<number>(0),
    queue = useRef(Promise.resolve<boolean>(true))
  const block = useCallback((msg: string) => {
    guard.current = msg
  }, [])
  const [route, id = ''] = path.split('/')
  const notice = useCallback((msg: string) => {
    window.clearTimeout(timer.current)
    setToast(msg)
    timer.current = window.setTimeout(() => setToast(''), 4200)
  }, [])
  const save: Change = useCallback(
    (fn, files) => {
      const act = async () => {
        if (epoch !== generationOf()) return false
        try {
          const old = state.current
          const next = fn(old)
          if (next === old) return true
          const stored = await commit(old, next, files)
          if (epoch !== generationOf()) return false
          state.current = stored
          setLib(stored)
          return true
        } catch (err) {
          if (epoch !== generationOf()) return false
          if (err instanceof Conflict) {
            try {
              const latest = await load()
              state.current = latest
              setLib(latest)
            } catch {
              setFailure(true)
            }
          }
          notice(errorText(err))
          return false
        }
      }
      return (queue.current = queue.current.then(act, act))
    },
    [notice, epoch],
  )
  function edit(e: Entry, fn: (v: Entry) => Entry) {
    return save((d) => {
      const match = d.entries.find((x) => x.id === e.id)
      if (!match || match.version !== e.version || match.updated !== e.updated)
        throw Error('资料已变化，请先刷新并核对内容。')
      const changed = { ...fn(match), updated: Math.max(Date.now(), match.updated + 1) }
      if (!changed.local || changed.archived || changed.text !== match.text)
        delete changed.inkReturn
      if (
        changed.text !== match.text ||
        changed.local !== match.local ||
        changed.archived !== match.archived
      )
        changed.sourceRevision = (match.sourceRevision ?? 1) + 1
      return { ...d, entries: [changed, ...d.entries.filter((x) => x.id !== e.id)], resume: e.id }
    })
  }
  function add(items: Entry[], files?: Uploads) {
    return save(
      (d) => ({ ...d, entries: [...items, ...d.entries], resume: items[0]?.id || d.resume }),
      files,
    )
  }
  function go(target: string) {
    if (target === path) return true
    if (guard.current && !window.confirm(guard.current)) return false
    guard.current = ''
    if (!target.startsWith('library') && !target.startsWith('capture')) setCourse('')
    if (!target.startsWith('capture')) create(null)
    history.pushState(null, '', '#/' + target)
    setPath(target)
    return true
  }
  function openFile(f?: File) {
    if (go('capture')) create(f || null)
  }
  function library(filter = '') {
    if (go('library')) setCourse(filter)
  }
  useEffect(() => {
    load()
      .then((d) => {
        state.current = d
        setLib(d)
        setReady(true)
      })
      .catch(() => setFailure(true))
    const update = () => {
      setToday(day())
      setOnline(navigator.onLine)
    }
    const key = (e: KeyboardEvent) => {
      if (
        (e.ctrlKey || e.metaKey) &&
        e.key.toLowerCase() === 'k' &&
        !document.querySelector('dialog[open]')
      ) {
        e.preventDefault()
        searching(true)
      }
    }
    const leaving = (e: BeforeUnloadEvent) => {
      if (guard.current) {
        e.preventDefault()
        e.returnValue = true
      }
    }
    const interval = setInterval(update, 30000)
    window.addEventListener('focus', update)
    window.addEventListener('online', update)
    window.addEventListener('offline', update)
    window.addEventListener('keydown', key)
    window.addEventListener('beforeunload', leaving)
    return () => {
      clearInterval(interval)
      window.removeEventListener('focus', update)
      window.removeEventListener('online', update)
      window.removeEventListener('offline', update)
      window.removeEventListener('keydown', key)
      window.removeEventListener('beforeunload', leaving)
    }
  }, [])
  useEffect(() => {
    const changed = () => {
      if (path === current()) return
      if (guard.current && !window.confirm(guard.current)) {
        history.pushState(null, '', '#/' + path)
        return
      }
      guard.current = ''
      create(null)
      setCourse('')
      searching(false)
      setPath(current())
    }
    window.addEventListener('hashchange', changed)
    document.title = '拾问 · ' + titles[route]
    window.scrollTo(0, 0)
    return () => window.removeEventListener('hashchange', changed)
  }, [path, route])
  if (failure)
    return (
      <div className="boot">
        <h2>无法打开本地资料库</h2>
        <p>请检查浏览器存储权限。保留当前站点数据，避免原件丢失。</p>
        <button className="primary" onClick={() => location.reload()}>
          重试
        </button>
      </div>
    )
  if (!ready)
    return (
      <div className="boot">
        <Spinner /> 正在打开本地资料库…
      </div>
    )
  return (
    <Context.Provider
      value={{
        lib,
        route,
        id,
        go,
        notice,
        save,
        edit,
        add,
        server,
        connect,
        today,
        creating,
        openFile,
        block,
        activeCourse: course,
        library,
        find: () => searching(true),
      }}
    >
      <AutoFinish />
      <Rail />
      <main>
        <div className="wrapmain">
          <div className="mobilebrand">
            <button className="wordmark" onClick={() => go('today')}>
              <img src="./mark.svg" alt="" />
              拾问
            </button>
            <div className="row">
              <button className="show-tools" aria-label="全部工具" onClick={() => go('tools')}>
                <LayoutGrid />
                工具
              </button>
              <button className="icon" aria-label="搜索" onClick={() => searching(true)}>
                <Search />
              </button>
              <button className="icon" aria-label="录课堂" onClick={() => go('record')}>
                <Mic />
              </button>
            </div>
          </div>
          {!online && (
            <div className="offline">
              <WifiOff />
              离线使用中 · 新资料留在当前浏览器
            </div>
          )}
          <PageRecovery
            key={route === 'manuscript' ? route + '/' + id : path}
            title={titles[route]}
            online={online}
            home={() => go('today')}
          >
            <Suspense
              fallback={
                <div className="boot">
                  <Spinner /> 正在准备页面
                </div>
              }
            >
              <ReturnPoint />
              <Workspace />
            </Suspense>
          </PageRecovery>
        </div>
      </main>
      {search && <SearchBox close={() => searching(false)} />}
      {toast && (
        <button role="status" className="toast" onClick={() => setToast('')}>
          {toast}
          <X size={16} />
        </button>
      )}
    </Context.Provider>
  )
}
function SessionRoot() {
  const epoch = useSyncExternalStore(subscribeSpace, generationOf)
  return <App key={epoch} epoch={epoch} />
}
createRoot(document.querySelector('#root')!).render(<SessionRoot />)
if (import.meta.env.PROD && 'serviceWorker' in navigator)
  navigator.serviceWorker.register('./sw.js', { scope: './' }).catch(() => {})
