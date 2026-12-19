import { useEffect, useState } from 'react'
import {
  ArrowRight,
  BookOpen,
  Check,
  ChevronRight,
  Download,
  ExternalLink,
  FilePenLine,
  Play,
  Plus,
  Search,
  Timer,
} from 'lucide-react'
import { Title, Modal, useApp, download, Banner } from './ui.tsx'
import { day, initial, stamp } from './model.ts'
import { ResourceSearch } from './bookmarks.tsx'
import { Reminder, CourseRow, Pending, SearchCourses, useStudy } from './campus.tsx'
import {
  catalog,
  topicBy,
  bookBy,
  ownerOf,
  countOf,
  orderIn,
  scopeNotice,
  type Course,
  type Topic,
} from './catalog.ts'
import {
  clearReading,
  consult,
  evidence,
  firstTry,
  join,
  journalOf,
  touch,
  wrong,
} from './study.ts'
import { Glyph, Lab } from './visuals.tsx'
import { MethodPicker, ProjectLink } from './method-links.tsx'
import { Carry } from './carry.tsx'
import { Exam, Solve, History, ResultPage } from './exams.tsx'

const totalMins = (c: Course) => c.lessons.reduce((i, t) => i + t.minutes, 0)
function Books() {
  const { go, s } = useStudy()
  const [q, filter] = useState('')
  const [mine, limit] = useState(false)
  const books = catalog.filter((c) => !mine || s.joined.includes(c.id))
  return (
    <>
      <Title title="公共课程" subtitle="直接学一节，或按自己的范围组卷。" back="today">
        <button className="primary" onClick={() => go('exam/linear')}>
          <Timer />
          考前练习
        </button>
      </Title>
      <Pending />
      <div className="homegrid">
        <div className="sheet stack booklist">
          <label className="subject-search">
            <Search />
            <input
              type="search"
              aria-label="查找公共课程"
              value={q}
              onChange={(e) => filter(e.target.value)}
              placeholder="搜课程或难点，比如「线程栈」"
            />
          </label>
          {q.trim() ? (
            <>
              <SearchCourses value={q} />
              <ResourceSearch value={q} close={() => filter('')} />
            </>
          ) : (
            <>
              <div className="seg">
                <button aria-pressed={!mine} onClick={() => limit(false)}>
                  全部课程 · {catalog.length}
                </button>
                <button aria-pressed={mine} onClick={() => limit(true)}>
                  已加入 · {s.joined.length}
                </button>
              </div>
              <div>
                {books.map((c) => (
                  <CourseRow c={c} key={c.id} detail />
                ))}
              </div>
              {!books.length && (
                <div>
                  <p>还没加入课程。进入课程目录即可收藏，个人进度始终单独保存。</p>
                  <button className="link" onClick={() => limit(false)}>
                    浏览全部
                  </button>
                </div>
              )}
            </>
          )}
        </div>
        <aside className="sidecol">
          {!q.trim() && (
            <>
              <section className="sheet stack">
                <h2>从哪儿开始？</h2>
                <p>新生可以从线性代数的七个主题开始。其他四门各有两节入门课，随时可以换课。</p>
                <button className="soft" onClick={() => go('course/linear')}>
                  看线代目录 <ArrowRight />
                </button>
                <button className="outline" onClick={() => go('history')}>
                  我的答卷与错题
                </button>
              </section>
              <ProjectLink />
            </>
          )}
          <section className="sheet stack">
            <h2>自己的课件</h2>
            <p>课堂笔记、照片与录音只进个人资料库。公开课程不会收录这些内容。</p>
            <button className="outline" onClick={() => go('library')}>
              打开资料库
            </button>
          </section>
        </aside>
      </div>
    </>
  )
}
function Source({ c }: { c: Course }) {
  function quick() {
    const text = [
      '# 拾问 · ' + c.name + '速查',
      c.edition + ' · 自编试学版，待学科复核',
      c.scope,
      ...c.lessons.map((t) =>
        [
          '## ' + t.title,
          t.guide,
          ...t.steps.map((p, i) => i + 1 + '. ' + p),
          '易错点　' + t.trap,
        ].join('\n\n'),
      ),
      '## 查阅入口',
      ...c.sources.map((s) => '* [' + s.title + '](' + s.url + ')'),
    ].join('\n\n')
    download(
      new Blob([text], { type: 'text/markdown;charset=utf-8' }),
      '拾问-' + c.name + '-速查-' + c.edition + '.md',
    )
  }
  const size = Math.ceil(new Blob([JSON.stringify(c, null, 2) + '\n']).size / 1024)
  return (
    <section className="sheet stack course-source">
      <h2>这门课包含什么</h2>
      <p>{c.scope}</p>
      <div>
        <strong>建议先会</strong>
        <p>{c.pre}</p>
      </div>
      <small>
        拾问项目组自编 · AI 辅助起草 · 待学科教师复核。模拟题仅供自测，不是真题或学校考试通知。
      </small>
      <details>
        <summary>查阅依据与内容版本</summary>
        <small>
          {c.edition} · {c.checked} 整理 · 内置数据约 {size}{' '}
          KiB（解压后）。以下站外资料仅提供链接，访问需要联网。
        </small>
        {c.sources.map((item) => (
          <a key={item.url} href={item.url} target="_blank" rel="noreferrer">
            {item.title}
            <ExternalLink size={15} />
          </a>
        ))}
      </details>
      <button className="outline" onClick={quick}>
        <Download />
        下载速查表
      </button>
    </section>
  )
}
function Book({ c }: { c: Course }) {
  const { go, s, change, enter, start, notice } = useStudy()
  const member = s.joined.includes(c.id)
  const [leaving, leave] = useState(false)
  const recent = topicBy(s.journals.find((j) => ownerOf(j.topic)?.id === c.id)?.topic ?? '')
  const count = c.lessons.filter((t) => !!firstTry(s, t.id)).length
  async function toggle() {
    if (await change((old) => join(old, c.id, !member))) {
      leave(false)
      notice(member ? '已退出课程，保留笔记、答卷和错题。' : '已加入我的课程。')
    }
  }
  return (
    <>
      <Title
        title={c.name}
        back="courses"
        subtitle={
          c.level +
          ' · ' +
          c.lessons.length +
          ' 节 · 约 ' +
          totalMins(c) +
          ' 分钟 · ' +
          countOf(c) +
          ' 道题'
        }
      >
        <button className="outline" onClick={() => (member ? leave(true) : toggle())}>
          {member ? <Check /> : <Plus />}
          {member ? '已加入 · 退出' : '加入我的课程'}
        </button>
      </Title>
      <Pending />
      <div className="homegrid">
        <div className="maincol">
          <div className="sheet book-intro stack">
            <div className="row">
              <Glyph id={c.id} />
              <h2>{c.intro}</h2>
            </div>
            <div className="row wrap">
              <button className="primary" onClick={() => enter(recent || c.lessons[0])}>
                <Play />
                {recent ? '继续学习' : '从头学'}
              </button>
              <button className="soft" onClick={() => start(recent || c.lessons[0])}>
                {s.session ? '继续答卷' : '直接练一题'}
              </button>
              <button className="outline" onClick={() => go('exam/' + c.id)}>
                <Timer />
                考前练习
              </button>
            </div>
          </div>
          <section className="sheet chapters">
            <div className="sectionhead">
              <h2>课程目录</h2>
              <small>
                已练 {count} / {c.lessons.length} 节
              </small>
            </div>
            {c.lessons.map((t) => (
              <button className="chapter" key={t.id} onClick={() => enter(t)}>
                <span className="chapter-number">{orderIn(c, t)}</span>
                <span className="chapcopy">
                  <b>{t.title}</b>
                  <small>{t.objective}</small>
                  <small>
                    {t.minutes} 分钟 · {t.questions.length} 道题 <em>{evidence(s, t)}</em>
                  </small>
                </span>
                <ChevronRight />
              </button>
            ))}
          </section>
        </div>
        <div className="sidecol">
          <Source c={c} />
          <Carry c={c} />
          <button className="queueitem sheet" onClick={() => go('history/wrong')}>
            <FilePenLine />
            <span>
              <b>我的错题本</b>
              <small>本科目 {wrong(s, c).length} 题待补练</small>
            </span>
            <ChevronRight />
          </button>
        </div>
      </div>
      {leaving && (
        <Modal title="退出这门课？" onClose={() => leave(false)}>
          <p>停止本课的隔日提醒，保留个人笔记、答卷和错题。之后可以重新加入。</p>
          <div className="row">
            <button className="outline" onClick={() => leave(false)}>
              取消
            </button>
            <button className="primary" onClick={toggle}>
              退出课程
            </button>
          </div>
        </Modal>
      )}
    </>
  )
}
function Notebook({ t }: { t: Topic }) {
  const { s, change } = useStudy()
  const { add, go } = useApp()
  const j = journalOf(s, t)
  const [text, write] = useState(j.note)
  const [error, fail] = useState(false)
  const [deleting, remove] = useState(false)
  const c = ownerOf(t.id)
  const open = t.id === 'soc2'
  async function store() {
    if (j.note === text) return true
    const ok = await change((old) => touch(old, t, { note: text }))
    fail(!ok)
    return ok
  }
  useEffect(() => {
    if (j.note === text || error) return
    const timer = window.setTimeout(() => void store(), 320)
    return () => clearTimeout(timer)
  }, [text, j.note, error])
  async function ask() {
    if (!(await store())) return
    const e = initial(text.trim() || t.guide, {
      course: c.name,
      kind: 'excerpt',
      text: t.steps.join('\n'),
      sourceName: '拾问 · ' + c.name + ' · ' + orderIn(c, t) + ' ' + t.title + ' · ' + c.edition,
      local: true,
    })
    if (await add([e])) go('item/' + e.id)
  }
  return (
    <section className="sheet notebook stack">
      <div className="sectionhead">
        <h2>{open ? '写一段有依据的判断' : '这一节的笔记'}</h2>
        <MethodPicker topic={t} before={store} />
      </div>
      {open && <p>请用两份公报写一段话。哪些结论能下，哪些需要额外材料？</p>}
      <textarea
        rows={Math.min(10, Math.max(4, text.split(/\r\n?|\n/).length + 1))}
        aria-label="本节笔记"
        maxLength={1800}
        placeholder={open ? '判断、证据、反例、仍需的资料…' : '先写下预测，或者记一个疑问…'}
        value={text}
        onChange={(e) => {
          fail(false)
          write(e.target.value)
        }}
        onBlur={store}
      />
      {j.updated > 0 && (
        <button className="link danger" disabled={j.note !== text} onClick={() => remove(true)}>
          清除笔记和阅读位置
        </button>
      )}
      {deleting && (
        <Modal title="清除这节课的笔记和阅读位置？" onClose={() => remove(false)}>
          <p>
            一并清除预测和实验参数。答卷、项目、复测安排和已导出的文件保留。本机将跳过较早备份中这节课的笔记。
          </p>
          <div className="row">
            <button className="outline" onClick={() => remove(false)}>
              取消
            </button>
            <button
              className="primary danger"
              onClick={async () => {
                if (await change((old) => clearReading(old, t.id))) {
                  write('')
                  remove(false)
                  go('today')
                }
              }}
            >
              确认清除
            </button>
          </div>
        </Modal>
      )}
      <small role="status">
        {error
          ? '未保存，请重试'
          : text !== j.note
            ? '保存中…'
            : text
              ? '笔记已存到本机'
              : '仅保存在此浏览器'}
      </small>
      {error && (
        <button className="outline" onClick={store}>
          重试保存
        </button>
      )}
      {open && (
        <details>
          <summary>用四个标准自查</summary>
          <ol>
            {[
              '说清同口径、同地域、两个年末。',
              '引用两组数并正确计算差值和单位。',
              '给一个也能解释变化的其他原因。',
              '说明还需什么证据才能判断因果。',
            ].map((line) => (
              <li key={line}>{line}</li>
            ))}
          </ol>
          <p>
            每项 1
            分，自查不计入客观题。只写“城镇人口增加了，所以某政策有效”，既缺原数，也没有排除其他原因。
          </p>
          <p>
            参考写法　全国城镇常住人口由 2024 年末 94,350 万人增至 2025 年末 95,380 万人，增加 1,030
            万人。自然增长和区划调整也可能影响总数，仅凭两年总量难以分离政策效果，需补充可比地区与时段的对照。
          </p>
        </details>
      )}
      <button className="outline" disabled={text.trim().length > 600} onClick={ask}>
        <FilePenLine />
        带到个人资料库提问
      </button>
      <small>
        {text.trim().length > 600
          ? '疑问超过 600 字，请先精简。'
          : '复制本节三段讲义和这条疑问。默认仅本机，不发送给模型。'}
      </small>
    </section>
  )
}
function Reader({ t }: { t: Topic }) {
  const { s, change, start, enter, go } = useStudy()
  const c = ownerOf(t.id),
    j = journalOf(s, t)
  const step = j.step,
    attempt = firstTry(s, t.id)
  useEffect(() => {
    if (step !== 2 && attempt) void change((old) => consult(old, [t.id], day()))
  }, [step, t.id])
  const next = c.lessons[c.lessons.findIndex((x) => x.id === t.id) + 1]
  async function turn(n: number) {
    if (await change((old) => touch(old, t, { step: n })))
      document.querySelector('.reading-tabs')?.scrollIntoView({ block: 'nearest' })
  }
  function record(values: number[]) {
    void change((old) => {
      const mark = journalOf(old, t)
      const found =
        t.id === 'lin1' && values[0] === 1 ? (values[1] === 2 ? 1 : values[1] === 3 ? 2 : 0) : 0
      return touch(old, t, { values, seenCases: mark.seenCases | found })
    })
  }
  const guess = (prediction: 'never' | 'compare') =>
    void change((old) => touch(old, t, { prediction }))
  const [spot, focus] = useState<{ point: number }>()
  const contrast = (b: number) => focus({ point: b })
  return (
    <>
      <Title
        title={t.title}
        subtitle={c.name + ' · 第 ' + orderIn(c, t) + ' 节 · 约 ' + t.minutes + ' 分钟'}
        back={'course/' + c.id}
      >
        <button className="outline" onClick={() => go('course/' + c.id)}>
          <BookOpen />
          课程目录
        </button>
      </Title>
      <Pending />
      <div className="homegrid reader">
        <div className="maincol">
          <div className="reading-tabs seg">
            {['先试一试', '分步讲义', '自己做'].map((label, i) => (
              <button key={label} aria-pressed={step === i} onClick={() => turn(i)}>
                {i + 1}　{label}
              </button>
            ))}
          </div>
          {step === 0 ? (
            <>
              <section className="study-lead">
                <h2>{t.objective}</h2>
                <p>先猜一猜　{t.guide}</p>
              </section>
              {t.id === 'lin1' && (
                <div className="prediction stack">
                  <h3>如果 a = 1，就一定无解吗？</h3>
                  <div className="row wrap">
                    <button
                      className="outline"
                      aria-pressed={j.prediction === 'never'}
                      onClick={() => guess('never')}
                    >
                      一定无解
                    </button>
                    <button
                      className="outline"
                      aria-pressed={j.prediction === 'compare'}
                      onClick={() => guess('compare')}
                    >
                      还得看 b
                    </button>
                  </div>
                  {j.prediction !== 'none' && (
                    <>
                      <div className="row wrap">
                        {[2, 3].map((b) => (
                          <button className="soft" key={b} onClick={() => contrast(b)}>
                            {(j.seenCases & (b === 2 ? 1 : 2)) !== 0 && <Check />}试 a = 1，b = {b}
                          </button>
                        ))}
                      </div>
                      <p role="status">
                        {j.seenCases === 3
                          ? (j.prediction === 'never'
                              ? 'b = 2 是反例。'
                              : '你的预测经得住这两次检验。') +
                            '同样是 a = 1，b = 2 时两式相同，b = 3 时两式矛盾。试着用相减说明原因。'
                          : '保持 a 不变，分别试两次。这一步不计分。'}
                      </p>
                    </>
                  )}
                </div>
              )}
              <Lab key={t.id} contrast={spot} topic={t} values={j.values} change={record} />
              <div className="row wrap">
                <button className="primary" onClick={() => turn(1)}>
                  看分步讲义 <ArrowRight />
                </button>
                <button className="outline" onClick={() => turn(2)}>
                  直接练习
                </button>
              </div>
            </>
          ) : step === 1 ? (
            <section className="sheet reading stack">
              <p className="chapterlead">{t.guide}</p>
              {t.steps.map((line, i) => (
                <div key={i} className="paragraph">
                  <span>{'0' + (i + 1)}</span>
                  <p>{line}</p>
                </div>
              ))}
              <h2>对照两个例子</h2>
              {t.examples.map((line, i) => (
                <div key={i} className="example">
                  <small>例 {i + 1}</small>
                  <p>{line}</p>
                </div>
              ))}
              <div className="fallacy">
                <strong>容易混淆的地方</strong>
                <p>{t.trap}</p>
              </div>
              <small>拾问自编 · {c.edition} · 待学科复核</small>
              <div className="row wrap">
                <button className="outline" onClick={() => turn(0)}>
                  回到实验
                </button>
                <button className="primary" onClick={() => turn(2)}>
                  自己做一道 <ArrowRight />
                </button>
              </div>
            </section>
          ) : (
            <section className="sheet stack drill">
              <h2>{attempt ? evidence(s, t) : '不看讲义，试着判断'}</h2>
              <p>{t.title} · 作答前可以请求提示。提交后再看解析，下一天会安排不同情境的题。</p>
              {attempt && (
                <button className="queueitem" onClick={() => go('result/' + attempt.batch)}>
                  <span>
                    <b>查看上次作答</b>
                    <small>
                      {stamp(attempt.at)} · {attempt.help ? '借助提示' : '未用提示'}
                    </small>
                  </span>
                  <ArrowRight />
                </button>
              )}
              <div className="row wrap">
                <button className="primary" onClick={() => start(t)}>
                  <Play />
                  {s.session ? '继续答卷' : attempt ? '再做一题' : '开始独立练习'}
                </button>
                <button className="outline" onClick={() => go('exam/' + t.id)}>
                  本节组卷
                </button>
                {next && attempt && (
                  <button className="link" onClick={() => enter(next)}>
                    下一节 <ChevronRight />
                  </button>
                )}
              </div>
            </section>
          )}
        </div>
        <div className="sidecol">
          <Notebook t={t} />
          {attempt && <Reminder t={t} />}
          <details className="reader-info">
            <summary>范围、来源与速查表</summary>
            <Source c={c} />
          </details>
          <small>{scopeNotice(c)} 学习时长与阅读次数不作为掌握依据。</small>
        </div>
      </div>
    </>
  )
}
export default function Academy() {
  const { id, route, go } = useApp()
  const c = bookBy(id),
    t = topicBy(id)
  switch (route) {
    case 'courses':
      return <Books />
    case 'course':
      if (c) return <Book c={c} />
      break
    case 'learn':
      if (t) return <Reader key={t.id} t={t} />
      break
    case 'exam':
      if (c || t) return <Exam c={c ?? ownerOf(id)} topic={t} />
      break
    case 'solve':
      return <Solve />
    case 'result':
      return <ResultPage batch={id} />
    case 'history':
      return <History />
  }
  return (
    <>
      <Banner>这节课在当前版本中不可用，原有作答保留在记录里。</Banner>
      <button className="outline" onClick={() => go('courses')}>
        回课程目录
      </button>
    </>
  )
}
