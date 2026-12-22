import { useMemo, useRef, useState, useEffect, type RefObject } from 'react'
import { Play, Check, ArrowRight, Repeat } from 'lucide-react'
import { Modal, Banner, useApp, usePrevent } from './ui.tsx'
import { initial, stamp } from './model.ts'
import {
  chapters,
  chooseChapters,
  time,
  sumTime,
  overlaps,
  takeQuiz,
  spanLabel,
  type Take,
  type Film,
  type Pair,
} from './film.ts'
import { loadSource } from './local-track.ts'
import { PickMovie } from './films.tsx'
import type { Editor } from './screen.tsx'

export function PlanCuts({ e }: { e: Editor }) {
  const { notice } = useApp()
  const { f, seek, playList, update, src } = e
  const [kind, goal] = useState('全部'),
    [budget, bound] = useState('10'),
    [page, turn] = useState(0)
  const [title, rename] = useState('')
  const all = useMemo(() => chapters(f), [f.cues, f.duration, f.shift])
  const limit = /^\d{1,4}(\.\d)?$/.test(budget) ? Math.round(+budget * 60000) : 0
  const ok = limit > 0 && limit <= 86400000
  const target = useMemo(() => chooseChapters(all, kind, limit), [all, kind, limit])
  const [choices, pick] = useState<number[] | null>(null)
  const selected = choices ? all.filter((_, i) => choices.includes(i)) : target.selected
  const used = sumTime(selected)
  function toggle(index: number) {
    const indices = choices ?? selected.map((x) => all.indexOf(x))
    pick(indices.includes(index) ? indices.filter((i) => i !== index) : [...indices, index])
  }
  async function save() {
    if (!selected.length || selected.length > 600 || f.lists.length >= 50) {
      notice('一张清单可以选 1 到 600 段，每节课最多 50 张。')
      return
    }
    const name = title.trim() || kind + ' · ' + time(used)
    if (await update({ lists: [{ name, rows: selected }, ...f.lists] })) {
      notice('已存本机，清单保留原来时间点')
      rename('')
    }
  }
  return (
    <>
      <h3>我今天有多少时间？</h3>
      <div className="cut-query">
        <label>
          可用分钟
          <input
            value={budget}
            inputMode="decimal"
            onChange={(v) => {
              bound(v.target.value)
              pick(null)
            }}
            maxLength={6}
            aria-label="可用分钟"
          />
        </label>
        <label>
          重看范围
          <select
            aria-label="重看范围"
            value={kind}
            onChange={(v) => {
              goal(v.target.value)
              pick(null)
              turn(0)
            }}
          >
            {['全部', '例题', '推导', '讲解'].map((x) => (
              <option key={x}>{x}</option>
            ))}
          </select>
        </label>
      </div>
      <div className="scene-calc">
        <b>
          已选 {selected.length} 段 · {time(used)}
        </b>
        <small>
          {!ok
            ? '请填 0.1 到 1440 分钟。'
            : used > limit
              ? '手动添加后超出 ' + time(used - limit)
              : '按原速还余 ' + time(limit - used) + '，不截断下一段。'}{' '}
          共跳过 {all.length - selected.length} 段。
        </small>
        <small>按字幕中的标题词与时间划分。推导和例题可能要先看前一段定义，可手动勾选。</small>
      </div>
      <div className="row wrap">
        <button
          className="primary"
          disabled={!src || !selected.length}
          onClick={() => playList(selected)}
        >
          <Play />
          播放所选
        </button>
        {choices && (
          <button className="link" onClick={() => pick(null)}>
            恢复推荐
          </button>
        )}
      </div>
      <div className="scene-plan">
        {all.slice(page * 15, page * 15 + 15).map((c, i) => {
          const chosen = selected.includes(c)
          return (
            <div key={c.start} data-selected={chosen}>
              <label>
                <input type="checkbox" checked={chosen} onChange={() => toggle(i + page * 15)} />
                {c.name}
              </label>
              <button className="link" onClick={() => seek(c, !!src)}>
                {spanLabel(c)}　{c.kind}
              </button>
              <small>
                {chosen
                  ? (choices ? '手动选择 · ' : '已选 · ') + c.why
                  : choices
                    ? '手动跳过'
                    : kind !== '全部' && kind !== c.kind
                      ? '不在所选范围'
                      : '余下时间放不下整段'}
              </small>
            </div>
          )
        })}
      </div>
      {all.length > 15 && (
        <div className="spread">
          <button className="outline" disabled={!page} onClick={() => turn(page - 1)}>
            前 15 段
          </button>
          <button
            className="outline"
            disabled={page * 15 + 15 >= all.length}
            onClick={() => turn(page + 1)}
          >
            后 15 段
          </button>
        </div>
      )}
      <div className="row">
        <input
          value={title}
          maxLength={80}
          aria-label="清单名称"
          onChange={(x) => rename(x.target.value)}
          placeholder="保存这条学习顺序"
        />
        <button className="outline" disabled={!selected.length} onClick={save}>
          保存清单
        </button>
      </div>
      {f.lists.map((l, i) => (
        <div key={i} className="take-log">
          <b>{l.name}</b>
          <small>
            {l.rows.length} 段 · {time(sumTime(l.rows))}
          </small>
          <details>
            <summary>原始时间点</summary>
            {l.rows.map((r) => (
              <p key={r.start}>
                {spanLabel(r)}　{r.name}
              </p>
            ))}
          </details>
          <div className="spread">
            <button className="link" disabled={!src} onClick={() => playList(l.rows)}>
              按清单播放
            </button>
            <button
              className="link"
              onClick={() => {
                if (confirm('移除清单？原片不受影响。'))
                  void update({ lists: f.lists.filter((x) => x !== l) })
              }}
            >
              移除
            </button>
          </div>
        </div>
      ))}
    </>
  )
}

export function Notes({ e, test }: { e: Editor; test: (n: Take) => void }) {
  const { add, go, notice, lib } = useApp()
  const { f, rows, seek, update } = e
  const span = f.window,
    d = f.scratch
  const excerpt = rows
    .filter((r) => overlaps(span, r))
    .map((c) => c.text)
    .join(' ')
    .slice(0, 1200)
  function draft(patch: Partial<Film['scratch']>) {
    void update({ scratch: { ...d, ...patch } })
  }
  const ok =
    (d.question.trim() && d.answer.trim()) ||
    (d.note.trim() && !d.question.trim() && !d.answer.trim())
  const [busy, wait] = useState(false)
  const [page, turn] = useState(0)
  async function note() {
    if (busy || !ok) return
    if (f.notes.length >= 500) {
      notice('请先整理已有标记。每节课最多 500 处。')
      return
    }
    wait(true)
    const n: Take = {
      id: crypto.randomUUID(),
      at: Date.now(),
      ...span,
      note: d.note.trim(),
      question: d.question.trim(),
      answer: d.answer.trim(),
      practice: false,
      caption: excerpt,
      tries: [],
    }
    if (await update({ notes: [n, ...f.notes], scratch: { note: '', answer: '', question: '' } })) {
      notice('已存标记 · ' + time(n.start))
      turn(0)
    }
    wait(false)
  }
  async function capture(n: Take) {
    if (busy) return
    const prompt = n.note || n.question || '怎样理解这个片段？'
    const pin = { digest: f.digest, id: f.id, start: n.start, end: n.end }
    const prev = lib.entries.find(
      (e) =>
        !e.archived &&
        !e.local &&
        e.film?.id === f.id &&
        e.film.start === n.start &&
        e.prompt === prompt &&
        e.text === n.caption,
    )
    if (prev) {
      go('item/' + prev.id)
      return
    }
    const entry = initial(prompt, {
      course: '网课精听',
      text: n.caption,
      film: pin,
      sourceName: f.title + '　' + spanLabel(n),
    })
    wait(true)
    if (await add([entry])) go('item/' + entry.id)
    wait(false)
  }
  return (
    <>
      <div className="spread">
        <h3>{spanLabel(span)}</h3>
        <button
          className="link"
          onClick={() => {
            const t = e.now()
            seek({ start: Math.max(0, t - 12000), end: Math.min(f.duration, t + 3000) })
          }}
        >
          刚才没听懂
        </button>
      </div>
      {excerpt && <blockquote>{excerpt}</blockquote>}
      <label className="labtext">
        这段的疑问或笔记
        <textarea
          aria-label="片段笔记"
          rows={2}
          maxLength={1200}
          value={d.note}
          onChange={(x) => draft({ note: x.target.value })}
        />
      </label>
      <details open={!!d.question || !!d.answer || undefined}>
        <summary>在片段结束时插一道题</summary>
        <p>本人出题，按原词核对。不会将这次练习计为独立掌握。</p>
        <input
          aria-label="片段问题"
          placeholder="问题，不要把答案写在题里"
          maxLength={1200}
          value={d.question}
          onChange={(x) => draft({ question: x.target.value })}
        />
        <input
          aria-label="本人参考原词"
          placeholder="本人指定的原词或数字"
          maxLength={1200}
          value={d.answer}
          onChange={(x) => draft({ answer: x.target.value })}
        />
      </details>
      <button className="primary" disabled={busy || !ok} onClick={note}>
        保存片段标记
      </button>
      <small>
        做成个人疑问会另存这处文字及时间，不复制音视频。移除网课后，独立疑问仍在资料库中。
      </small>
      {f.notes.slice(page * 12, page * 12 + 12).map((n) => (
        <div className="take-log" key={n.id}>
          <div className="spread">
            <button className="link" onClick={() => seek(n, !!e.src)}>
              {spanLabel(n)}
            </button>
            <small>{stamp(n.at)}</small>
          </div>
          <p>{n.note}</p>
          {n.caption && <small>{n.caption}</small>}
          {!!n.caption &&
            rows
              .filter((r) => overlaps(n, r))
              .map((r) => r.text)
              .join(' ')
              .slice(0, 1200) !== n.caption && (
              <small>原字幕或时间已变，旧摘录和插题待核对。回听后重新标记。</small>
            )}
          {n.question && (
            <>
              <b>{n.question}</b>
              <button
                className="outline"
                onClick={() => {
                  e.pause()
                  test(n)
                }}
              >
                试答插题 · {n.tries.length} 次
              </button>
              {n.tries.length > 0 && (
                <details>
                  <summary>历次作答</summary>
                  {n.tries.map((v, i) => (
                    <p key={i}>
                      {v.reply} · {v.right ? '与原词相符' : '与原词不同'}
                    </p>
                  ))}
                </details>
              )}
            </>
          )}
          <div className="spread">
            <button className="link" disabled={busy} onClick={() => capture(n)}>
              转成个人疑问 <ArrowRight />
            </button>
            <button
              className="link"
              onClick={() => {
                if (confirm('移除这条标记和关联的插题作答？'))
                  void update({ notes: f.notes.filter((x) => x !== n) })
              }}
            >
              移除标记
            </button>
          </div>
        </div>
      ))}
      {f.notes.length > 12 && (
        <div className="spread">
          <button className="link" disabled={!page} onClick={() => turn(page - 1)}>
            上一页
          </button>
          <button
            className="link"
            disabled={page * 12 + 12 >= f.notes.length}
            onClick={() => turn(page + 1)}
          >
            下一页
          </button>
        </div>
      )}
    </>
  )
}

export function TestLine({ e, n, close }: { e: Editor; n: Take; close: () => void }) {
  const [draft, type] = useState(''),
    [result, reveal] = useState<Take>(),
    [busy, wait] = useState(false)
  const item = e.f.notes.find((r) => r.id === n.id)
  if (!item)
    return (
      <Modal title="标记已移除" onClose={close}>
        <p>未保存这次作答。</p>
      </Modal>
    )
  async function commit() {
    if (busy || !item || item.tries.length >= 100 || !draft.trim()) return
    wait(true)
    const answer = takeQuiz(item, draft)
    if (await e.update({ notes: e.f.notes.map((x) => (x === item ? answer : x)) })) reveal(answer)
    wait(false)
  }
  return (
    <Modal title={'片段插题 · ' + spanLabel(n)} onClose={close}>
      <h3>{n.question}</h3>
      {!result ? (
        <>
          <input
            aria-label="片段作答"
            value={draft}
            onChange={(x) => type(x.target.value)}
            maxLength={1200}
          />
          <div className="spread">
            <button className="link" onClick={close}>
              稍后再做
            </button>
            <button
              className="primary"
              onClick={commit}
              disabled={busy || !draft.trim() || item.tries.length >= 100}
            >
              核对本题
            </button>
          </div>
          {item.tries.length >= 100 && <Banner>已保留 100 次作答，可另建标记。</Banner>}
        </>
      ) : (
        <>
          <Banner>
            {result.tries.at(-1)?.right ? '与原词相符' : '和原词不同，请回到讲解复核。'}
          </Banner>
          <p>我的作答　{draft}</p>
          <p>本人参考　{n.answer}</p>
          <div className="spread">
            <button
              className="outline"
              onClick={() => {
                close()
                e.seek(n, !!e.src, true, n.id)
              }}
            >
              回听这段
            </button>
            <button
              className="link"
              onClick={() => {
                type('')
                reveal(undefined)
              }}
            >
              再试一次
            </button>
          </div>
        </>
      )}
    </Modal>
  )
}

function Partner({
  other,
  active,
  main,
  e,
  fresh,
}: {
  other: Film
  active?: Pair
  main: RefObject<HTMLVideoElement | null>
  e: Editor
  fresh: () => void
}) {
  const [file, hold] = useState<Blob | null>(null),
    [url, link] = useState('')
  const [a, setA] = useState(active?.a ?? e.f.window),
    [b, setB] = useState(active?.b ?? other.window)
  const [subject, name] = useState(active?.subject ?? ''),
    [conditions, note] = useState(active?.conditions ?? ''),
    [observed, see] = useState(active?.observed ?? ''),
    [next, todo] = useState(active?.next ?? '')
  const [same, agree] = useState(active?.comparable ?? false),
    [saved, tell] = useState(false),
    [playing, together] = useState(false)
  const secondary = useRef<HTMLVideoElement>(null)
  const { notice } = useApp()
  const dirty =
    subject !== (active?.subject ?? '') ||
    conditions !== (active?.conditions ?? '') ||
    observed !== (active?.observed ?? '') ||
    next !== (active?.next ?? '')
  usePrevent(!saved && dirty ? '还没有保存本次对照，确定离开？' : '')
  useEffect(() => {
    let live = true
    loadSource(other)
      .then((b) => {
        if (live) hold(b)
      })
      .catch(() => {
        if (live) hold(null)
      })
    return () => {
      live = false
    }
  }, [other.id])
  useEffect(() => {
    if (!file) return
    const target = URL.createObjectURL(file)
    link(target)
    return () => URL.revokeObjectURL(target)
  }, [file])
  useEffect(() => {
    const one = main.current,
      two = secondary.current
    if (!playing || !one || !two) return
    let live = true
    one.currentTime = a.start / 1000
    two.currentTime = b.start / 1000
    one.playbackRate = two.playbackRate = e.f.speed
    const playBoth = () =>
      Promise.all([one.play(), two.play()]).catch(() => {
        if (live) {
          notice('不能同时播放，请分别回听。')
          together(false)
        }
      })
    void playBoth()
    const tick = window.setInterval(() => {
      const left = one.currentTime * 1000 >= a.end - 40 || one.ended,
        right = two.currentTime * 1000 >= b.end - 40 || two.ended
      if (left) one.pause()
      if (right) two.pause()
      if (left && right) {
        one.currentTime = a.start / 1000
        two.currentTime = b.start / 1000
        void playBoth()
      }
    }, 40)
    return () => {
      live = false
      clearInterval(tick)
      one.pause()
      two.pause()
    }
  }, [playing, url, e.f.speed])
  const difference = b.end - b.start - (a.end - a.start)
  async function retain() {
    const pair: Pair = {
      id: crypto.randomUUID(),
      at: Date.now(),
      other: other.id,
      a,
      b,
      subject,
      observed,
      conditions,
      next,
      comparable: same,
    }
    if (e.f.studies.length >= 200) {
      notice('已保留 200 次，请先整理旧练习。')
      return
    }
    if (await e.update({ studies: [pair, ...e.f.studies] })) {
      tell(true)
      fresh()
      notice('已存两次片段与本人观察。')
    }
  }
  function pin(left: boolean) {
    if (!secondary.current || playing) return
    const now = Math.min(other.duration, Math.round(secondary.current.currentTime * 1000))
    const next = left
      ? { start: now, end: b.end > now ? b.end : other.duration }
      : { start: b.start < now ? b.start : 0, end: now }
    if (next.end - next.start < 200) {
      notice('至少选择 0.2 秒。')
      return
    }
    setB(next)
  }
  return (
    <>
      <div className="spread">
        <b>甲 · {spanLabel(a)}</b>
        <button disabled={playing} className="link" onClick={() => setA(e.f.window)}>
          用甲的当前区间
        </button>
      </div>
      {url ? (
        <video
          className="twin-screen"
          ref={secondary}
          src={url}
          aria-label="对照作品乙"
          muted
          playsInline
          controls
          onLoadedMetadata={(v) => {
            v.currentTarget.currentTime = b.start / 1000
          }}
        />
      ) : (
        <PickMovie link={other} done={hold} />
      )}
      <div className="spread">
        <b>乙 · {spanLabel(b)}</b>
        <div className="row">
          <button className="link" disabled={playing || !url} onClick={() => pin(true)}>
            乙起点
          </button>
          <button className="link" disabled={playing || !url} onClick={() => pin(false)}>
            乙终点
          </button>
        </div>
      </div>
      <button
        className="outline"
        disabled={!url || !e.src}
        onClick={async () => {
          if (playing) {
            together(false)
            return
          }
          e.pause()
          e.seek(a, false, false)
          together(true)
        }}
      >
        {playing ? (
          <>
            <Check />
            停止对照
          </>
        ) : (
          <>
            <Repeat />
            同时循环两段
          </>
        )}
      </button>
      <small>
        乙默认静音，可用播放器切换。分别从指定起点播放，较短的一段先暂停。浏览器播放存在延迟。
      </small>
      <p>
        区间时长 · 甲 {((a.end - a.start) / 1000).toFixed(2)} 秒，乙{' '}
        {((b.end - b.start) / 1000).toFixed(2)} 秒，相差 {Math.abs(difference / 1000).toFixed(2)}{' '}
        秒。
      </p>
      <label className="film-cache">
        <input type="checkbox" checked={same} onChange={(v) => agree(v.target.checked)} />
        已确认是同一段内容，条件可比
      </label>
      {!same && <Banner tone="warn">条件不同或尚未核对。时长差不能判断是否进步。</Banner>}
      <input
        aria-label="本次对照内容"
        placeholder="对齐哪一句或哪一小节"
        maxLength={1200}
        value={subject}
        onChange={(v) => name(v.target.value)}
      />
      <input
        aria-label="录制条件"
        placeholder="节拍、噪声、角度等"
        value={conditions}
        maxLength={1200}
        onChange={(v) => note(v.target.value)}
      />
      <textarea
        aria-label="本人观察"
        placeholder="我观察到的差异，不作自动评分"
        value={observed}
        maxLength={1200}
        onChange={(v) => see(v.target.value)}
      />
      <input
        aria-label="下一次只练"
        placeholder="下一次只练哪一步"
        value={next}
        maxLength={1200}
        onChange={(v) => todo(v.target.value)}
      />
      <button className="primary" disabled={!subject.trim() || !observed.trim()} onClick={retain}>
        保存本次对照
      </button>
    </>
  )
}

export function SideBySide({ e, main }: { e: Editor; main: RefObject<HTMLVideoElement | null> }) {
  const { lib, go } = useApp()
  const options = lib.films.list.filter((x) => x.id !== e.f.id && x.digest !== e.f.digest)
  const [id, pick] = useState(options[0]?.id || ''),
    [session, view] = useState<Pair>(),
    [cycle, clear] = useState(0)
  const partner = options.find((x) => x.id === id)
  function fresh() {
    view(undefined)
    clear(cycle + 1)
  }
  return (
    <>
      <h3>同一段，前后怎么变了？</h3>
      {options.length ? (
        <label className="labtext">
          选择另一份作品
          <select
            value={id}
            aria-label="选择另一份作品"
            onChange={(v) => {
              fresh()
              pick(v.target.value)
            }}
          >
            {options.map((v) => (
              <option key={v.id} value={v.id}>
                {v.title}
              </option>
            ))}
          </select>
        </label>
      ) : (
        <Banner>先从网课与作品导入第二次练习。建议录同一段内容，标出想比较的区间。</Banner>
      )}
      <button className="link" onClick={() => go('films')}>
        去导入另一份作品
      </button>
      {partner && (
        <Partner
          key={partner.id + cycle + (session?.id ?? '')}
          e={e}
          main={main}
          other={partner}
          active={session}
          fresh={fresh}
        />
      )}
      {e.f.studies.map((r) => (
        <div className="take-log" key={r.id}>
          <b>
            {r.subject} · {stamp(r.at)}
          </b>
          <small>
            甲 {spanLabel(r.a)}　乙 {spanLabel(r.b)} ·{' '}
            {r.comparable ? '本人认为可比' : '待核对条件'}
          </small>
          <p>自评　{r.observed}</p>
          <small>下次　{r.next}</small>
          <div className="spread">
            <button
              className="link"
              disabled={!options.some((v) => v.id === r.other)}
              onClick={() => {
                pick(r.other)
                view(r)
                e.seek(r.a)
              }}
            >
              回看两次练习
            </button>
            <button
              className="link"
              onClick={() => {
                if (confirm('移除这次对照？两份原片保留。'))
                  void e.update({ studies: e.f.studies.filter((v) => v.id !== r.id) })
              }}
            >
              移除对照
            </button>
          </div>
        </div>
      ))}
    </>
  )
}
