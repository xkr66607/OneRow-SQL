import { useMemo, useState, useLayoutEffect } from 'react'
import {
  ArrowRight,
  Bookmark,
  Check,
  ChevronRight,
  Clock3,
  FilePenLine,
  GraduationCap,
  History,
  Search,
  WifiOff,
  X,
} from 'lucide-react'
import { useApp } from './ui.tsx'
import { directory, groups, infoOf } from './syllabus-index.ts'
import { findLessons, joined, readCount, shelfPath, sizeOf } from './syllabus-search.ts'
import { recent } from './workbook.ts'
import type { CourseInfo } from './syllabus-types.ts'
import { SearchCourses } from './campus.tsx'
import { NoticeLookup } from './exam-notice.tsx'
import { scopeQuestion } from './catalog.ts'
import { ResourceSearch } from './bookmarks.tsx'
import './course-finder.css'

import subjectMarks from '../../resources/subject-marks.json'
import { ChevronDown } from 'lucide-react'

export function Cover({ info, small = false }: { info: CourseInfo; small?: boolean }) {
  const i = Math.max(0, groups.indexOf(info.group))
  const mark = subjectMarks[info.id as keyof typeof subjectMarks]
  return (
    <div
      className={'sw-spine sw-family-' + i + (small ? ' mini' : '')}
      style={{ backgroundColor: mark?.ink }}
      aria-hidden="true"
    >
      <span>{mark?.sign || info.title.slice(0, 1)}</span>
      {mark && (
        <svg
          viewBox="0 0 114 80"
          fill="none"
          stroke="currentColor"
          strokeWidth="3.2"
          strokeLinecap="round"
          strokeLinejoin="round"
        >
          <path d={mark.path} />
        </svg>
      )}
    </div>
  )
}
export function CourseMatches({
  value,
  close,
  limit = 7,
}: {
  value: string
  close?: () => void
  limit?: number
}) {
  const {
    lib: { workbook: w },
    go,
  } = useApp()
  const matches = useMemo(() => findLessons(directory, w, value), [w, value])
  const [more, expand] = useState(false)
  if (!value.trim()) return null
  return (
    <div className="sw-matches">
      {scopeQuestion(value) && <NoticeLookup key={value} close={close} />}
      <div className="sectionhead">
        <strong>按章学习与考核</strong>
        <small>{matches.length} 项</small>
      </div>
      {!matches.length && <p>未匹配公开目录或本机答卷。可搜教材书号、章名或别名。</p>}
      {matches.slice(0, more ? 100 : limit).map((m) => (
        <button
          key={m.path}
          onClick={() => {
            close?.()
            go(m.path)
          }}
        >
          <span>{m.group}</span>
          <span>
            <b>{m.label}</b>
            <small>{m.detail}</small>
          </span>
          <ChevronRight size={16} />
        </button>
      ))}
      {matches.length > limit && !more && (
        <button className="link" onClick={() => expand(true)}>
          展开更多匹配
        </button>
      )}
      {more && matches.length > 100 && <small>先显示前 100 项，可再补上课程名。</small>}
    </div>
  )
}
function CourseLine({ c, assessment }: { c: CourseInfo; assessment: boolean }) {
  const {
    lib: { workbook: w },
    go,
  } = useApp()
  const n = readCount(w, c)
  const seen = recent(w.visits.filter((x) => x.course === c.id && x.version === c.version))
  const first = c.editions[0]
  const reference =
    c.editions.length > 1 && c.editions.every((v) => v.edition === first.edition)
      ? first.edition + ' · ' + c.editions.length + ' 册'
      : [first?.title === c.title ? '' : first?.title, first?.edition].filter(Boolean).join(' ') +
        (c.editions.length > 1 ? ' 等 ' + c.editions.length + ' 份' : '')
  const path = assessment ? 'assess/' + c.id : shelfPath(c.id)
  return (
    <article className="sw-course">
      <button
        className="sw-open"
        onClick={() => go(path)}
        aria-label={(assessment ? '选择考核 · ' : '查看目录 · ') + c.title}
      >
        <Cover info={c} />
        <span className="sw-label">
          <small>
            {c.group}
            {joined(w, c.id)?.active && (
              <span className="sw-joined">
                <Check size={12} />
                在学
              </span>
            )}
          </small>
          <strong>{c.title}</strong>
          <span className="sw-meta">
            {c.chapters.length} 章 · {sizeOf(c)} 节 · {c.exams.length} 份考核
          </span>
        </span>
        <ChevronRight size={18} />
      </button>
      <div className="sw-course-baseline">
        <span>
          {assessment
            ? c.exams
                .map((e) => e.title)
                .slice(0, 2)
                .join(' / ')
            : seen
              ? '已读 ' + n + ' / ' + sizeOf(c) + ' 节'
              : reference}
        </span>
        {seen && !assessment && (
          <button className="link" onClick={() => go(shelfPath(c.id, seen.lesson))}>
            续读 {seen.lesson}
            <ArrowRight size={16} />
          </button>
        )}
      </div>
      {n > 0 && (
        <div
          className="sw-rail-progress"
          role="progressbar"
          aria-label={'已读 ' + n + ' 节'}
          aria-valuemax={sizeOf(c)}
          aria-valuenow={n}
        >
          <i style={{ width: (100 * n) / sizeOf(c) + '%' }} />
        </div>
      )}
    </article>
  )
}
import { onSpaceExit } from './local-space.ts'
let stop = { query: '', mode: '全部', y: 0 }
onSpaceExit(() => {
  stop = { query: '', mode: '全部', y: 0 }
})
export default function Finder() {
  const {
    id,
    lib: { workbook: w },
    go,
  } = useApp()
  const exam = id === 'exams'
  const [q, setQ] = useState(id === 'joined' ? '' : stop.query)
  const [section, choose] = useState(id === 'joined' ? '在学' : stop.mode)
  const [expanded, showGroups] = useState(false)
  const pending = w.drafts.filter((d) => infoOf(d.course))
  const group = ['全部', '在学', ...groups]
  const active = directory.filter((c) => joined(w, c.id)?.active)
  const books =
    section === '在学' ? active : directory.filter((c) => section === '全部' || c.group === section)
  useLayoutEffect(() => {
    const y = stop.y
    const raf = requestAnimationFrame(() => window.scrollTo({ top: y, behavior: 'instant' }))
    const pos = () => {
      stop.y = window.scrollY
    }
    window.addEventListener('scroll', pos, { passive: true })
    return () => {
      cancelAnimationFrame(raf)
      window.removeEventListener('scroll', pos)
    }
  }, [])
  function filter(text: string) {
    stop.query = text
    stop.y = 0
    setQ(text)
  }
  return (
    <section className="sw-finder">
      <header className="heading">
        <div>
          <h1>{exam ? '考前练习' : '找一门课'}</h1>
          <p>
            {exam
              ? '选择自编卷或按范围组卷，作答后再对照解析。'
              : '公开大纲 · 原创讲解与练习 · 无需登录'}
          </p>
        </div>
        <div className="row">
          <button className="outline" onClick={() => go('workbook')}>
            <History size={17} />
            答卷与错题
          </button>
          <button className="primary" onClick={() => go(exam ? 'courses' : 'courses/exams')}>
            {exam ? <GraduationCap /> : <FilePenLine />}
            {exam ? '按章学习' : '考前练习'}
          </button>
        </div>
      </header>
      <div className="sw-omni">
        <Search size={21} />
        <input
          type="search"
          aria-label="查找公共课程"
          placeholder="搜课程、教材、知识点或试卷"
          value={q}
          onChange={(e) => filter(e.target.value)}
        />
        {q ? (
          <button aria-label="清空搜索" className="icon" onClick={() => filter('')}>
            <X />
          </button>
        ) : (
          <small>{directory.length} 门</small>
        )}
      </div>
      {q.trim() ? (
        <div className="sw-finder-search">
          <CourseMatches value={q} limit={25} />
          <details open>
            <summary>互动短课与复习专题</summary>
            <SearchCourses value={q} />
            <ResourceSearch value={q} close={() => filter('')} />
          </details>
        </div>
      ) : (
        <>
          {pending.length > 0 && (
            <button className="sw-return-line" onClick={() => go('sitting/' + recent(pending)!.id)}>
              <Clock3 size={18} />
              续答 · {recent(pending)!.name}
              <ChevronRight size={16} />
            </button>
          )}
          <div className="sw-subject-bar">
            <div
              className={'sw-choices' + (expanded ? ' expanded' : '')}
              role="group"
              aria-label="学科范围"
              id="course-groups"
            >
              {group.map((g) => (
                <button
                  key={g}
                  aria-pressed={g === section}
                  onClick={() => {
                    choose(g)
                    stop.mode = g
                    stop.y = 0
                    if (expanded && groups.some((x) => x === g)) {
                      showGroups(false)
                      requestAnimationFrame(() =>
                        document
                          .querySelector<HTMLButtonElement>('.sw-show-groups')
                          ?.focus({ preventScroll: true }),
                      )
                    }
                  }}
                >
                  {g}
                  {g === '在学' ? ' ' + active.length : ''}
                </button>
              ))}
            </div>
            <button
              className="sw-show-groups"
              data-active={groups.some((g) => g === section)}
              aria-expanded={expanded}
              aria-controls="course-groups"
              aria-label={expanded ? '收起学科' : '展开全部学科'}
              onClick={() => showGroups(!expanded)}
            >
              <span>{groups.some((g) => g === section) ? section : '按学科筛选'}</span>
              <ChevronDown size={18} />
            </button>
          </div>
          <div className="sw-course-grid">
            {books.map((c) => (
              <CourseLine key={c.id} c={c} assessment={exam} />
            ))}
            {!books.length && (
              <div className="sw-no-book">
                <Bookmark />
                <h2>还没加入课程</h2>
                <p>从目录直接读一节，加入后可以在这里找到它。退出仍保留笔记和答卷。</p>
                <button
                  className="primary"
                  onClick={() => {
                    choose('全部')
                    stop.mode = '全部'
                  }}
                >
                  浏览全部
                </button>
              </div>
            )}
          </div>
        </>
      )}
      <div className="sw-related">
        <button onClick={() => go(exam ? 'exam/linear' : 'shorts')}>
          <b>{exam ? '短课组卷' : '互动短课'}</b>
          <span>5 科 · 15 节</span>
          <ChevronRight />
        </button>
        <button onClick={() => go('resources')}>
          <b>复习专题</b>
          <span>讲义与自测</span>
          <ChevronRight />
        </button>
        <button onClick={() => go('sources')}>
          <b>校内与外部资源</b>
          <span>来源与访问权限</span>
          <ChevronRight />
        </button>
      </div>
      <p className="sw-access">
        <WifiOff size={15} />
        正文、练习和解析随网页离线缓存。教材只提供题录与合法入口，课程未获教师审定。
      </p>
    </section>
  )
}
