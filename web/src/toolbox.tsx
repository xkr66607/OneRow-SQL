import { useState } from 'react'
import {
  LockKeyhole,
  Pin,
  ChevronRight,
  Search,
  X,
  LayoutGrid,
  BookOpenCheck,
  LibraryBig,
  Route,
  Sunrise,
  ScanLine,
  Mic,
  PenTool,
  FolderOpen,
  BookOpenText,
  Clapperboard,
  GitCompareArrows,
  Users,
  FlaskConical,
  Files,
  ClipboardCheck,
  CalendarCheck2,
  Diff,
  CalendarDays,
  ListChecks,
  Timer,
  GraduationCap,
  Award,
  ChartNoAxesCombined,
  Settings2,
  Lightbulb,
} from 'lucide-react'
import { Title, useApp } from './ui.tsx'
import tools from '../../resources/tools.json'
import './toolbox.css'

const icons = {
  LockKeyhole,
  Search,
  BookOpenCheck,
  LibraryBig,
  Route,
  Sunrise,
  ScanLine,
  Mic,
  PenTool,
  FolderOpen,
  BookOpenText,
  Clapperboard,
  GitCompareArrows,
  Users,
  FlaskConical,
  Files,
  ClipboardCheck,
  CalendarCheck2,
  Diff,
  CalendarDays,
  ListChecks,
  Timer,
  GraduationCap,
  Award,
  ChartNoAxesCombined,
  Settings2,
  Lightbulb,
}
const groups = Array.from(new Set(tools.map((x) => x.group)))
function matches(raw: string) {
  const keys = raw.trim().normalize('NFKC').toLowerCase().split(/\s+/)
  return tools
    .filter((t) => {
      const value = [t.title, t.description, t.words, t.group].join(' ').toLowerCase()
      return keys.every((k) => value.includes(k))
    })
    .sort((l, r) => Number(r.title.includes(raw.trim())) - Number(l.title.includes(raw.trim())))
}
export function FindTool({ text, close }: { text: string; close: () => void }) {
  const { go } = useApp()
  const list = matches(text).slice(0, 5)
  if (!text.trim() || !list.length) return null
  return (
    <section className="quicktools">
      <strong>相关工具</strong>
      <div>
        {list.map((t) => {
          const Icon = icons[t.icon as keyof typeof icons]
          return (
            <button
              key={t.route}
              onClick={() => {
                close()
                go(t.route)
              }}
            >
              <Icon />
              {t.title}
            </button>
          )
        })}
      </div>
    </section>
  )
}
export function MyTools() {
  const { lib, go } = useApp()
  const pins = (lib.toolPins ?? [])
    .flatMap((route) => tools.filter((t) => t.route === route))
    .slice(0, 3)
  if (!pins.length) return null
  return (
    <nav className="favs" aria-label="固定到今日">
      {pins.map((t) => {
        const Icon = icons[t.icon as keyof typeof icons]
        return (
          <button key={t.route} onClick={() => go(t.route)}>
            <Icon />
            {t.title}
          </button>
        )
      })}
      <button className="link" onClick={() => go('tools')} aria-label="调整常用工具">
        <LayoutGrid />
      </button>
    </nav>
  )
}
export default function Toolbox() {
  const { lib, go, notice, save } = useApp()
  const [q, input] = useState(''),
    [section, show] = useState('')
  const list = matches(q)
  const pinned = lib.toolPins ?? []
  const [pending, lock] = useState(false)
  async function pin(route: string) {
    if (pending) return
    const active = pinned.includes(route)
    if (!active && pinned.length >= 3) {
      notice('最多固定三个工具。先取消一个即可更换。')
      return
    }
    lock(true)
    try {
      const ok = await save((d) => {
        const prior = d.toolPins ?? []
        if (prior.includes(route) !== active || (!active && prior.length >= 3))
          throw Error('常用工具有变化，请重新选择。')
        return { ...d, toolPins: active ? prior.filter((k) => k !== route) : [...prior, route] }
      })
      if (ok) notice(active ? '已从今日移除' : '已固定到今日')
    } finally {
      lock(false)
    }
  }
  const results = list.filter((t) => !section || t.group === section)
  return (
    <>
      <Title back="today" title="全部工具" subtitle="点图钉把常用的三项放到今日页" />
      <div className="tool-shelf">
        <div className="tool-navigator">
          <label>
            <Search />
            <input
              placeholder="如 转写、学分、论文"
              aria-label="查找工具"
              type="search"
              value={q}
              onChange={(e) => {
                input(e.target.value)
                show('')
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter' && !e.nativeEvent.isComposing && results.length === 1)
                  go(results[0].route)
              }}
            />
            {q && (
              <button className="icon" aria-label="清空工具搜索" onClick={() => input('')}>
                <X />
              </button>
            )}
          </label>
          <nav aria-label="工具分组">
            {['', ...groups].map((k) => (
              <button
                aria-pressed={section === k}
                key={k}
                onClick={() => {
                  show(k)
                  input('')
                }}
              >
                {k || '全部'}
              </button>
            ))}
          </nav>
        </div>
        <div className="tool-bands">
          {groups.map((name, i) => {
            const rows = results.filter((t) => t.group === name)
            return rows.length ? (
              <section key={name} data-band={i}>
                <h2>
                  <span aria-hidden="true">0{i + 1}</span> {name}
                </h2>
                <div>
                  {rows.map((t) => {
                    const Icon = icons[t.icon as keyof typeof icons],
                      chosen = pinned.includes(t.route)
                    return (
                      <div className="tool-leaf" key={t.route}>
                        <button
                          className="tool-open"
                          aria-label={t.title}
                          onClick={() => go(t.route)}
                        >
                          <Icon />
                          <span>
                            <strong>{t.title}</strong>
                            <small>{t.description}</small>
                          </span>
                          <ChevronRight />
                        </button>
                        <button
                          aria-label={(chosen ? '取消固定' : '固定到今日') + t.title}
                          aria-pressed={chosen}
                          disabled={pending}
                          onClick={() => pin(t.route)}
                          className="tool-pin"
                        >
                          <Pin />
                        </button>
                      </div>
                    )
                  })}
                </div>
              </section>
            ) : null
          })}
          {!results.length && (
            <div className="stack">
              <h2>没有匹配的工具</h2>
              <p>可以搜想做的事，比如“听课”“时间冲突”或“论文”。</p>
              <button
                className="outline"
                onClick={() => {
                  show('')
                  input('')
                }}
              >
                查看全部
              </button>
            </div>
          )}
        </div>
      </div>
    </>
  )
}
