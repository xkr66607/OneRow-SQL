import { Fragment, useEffect, useRef, useState } from 'react'
import { findFilmHits, jumpToHit, type FilmHit } from './film-search.ts'
import { FileVideo2, Film as FilmIcon, Play, Trash2, ArrowRight, CloudOff } from 'lucide-react'
import { Title, Banner, useApp, errorText } from './ui.tsx'
import { time, filmId, newFilm, putFilm, dropFilm, type Film } from './film.ts'
import { lengthOf, mediaKey, keepSource } from './local-track.ts'
import { stamp } from './model.ts'
import { Studio } from './screen.tsx'
import './cinema.css'

export function PickMovie({ link, done }: { link?: Film; done?: (source: Blob) => void }) {
  const { lib, save, go, notice } = useApp()
  const [retain, cache] = useState(false),
    [status, say] = useState(''),
    [err, fail] = useState('')
  const picker = useRef<HTMLInputElement>(null),
    active = useRef<AbortController | null>(null)
  useEffect(() => () => active.current?.abort(), [])
  async function insert(file: File) {
    if (active.current) return
    const ctrl = new AbortController()
    active.current = ctrl
    fail('')
    say('检查格式…')
    try {
      if (link && file.size !== link.bytes)
        throw Error('文件大小不符，请重新选择原文件。旧时间点没有变化。')
      const duration = await lengthOf(file)
      const digest = await mediaKey(file, ctrl.signal, (n) => say('核对文件 ' + n + '%'))
      if (ctrl.signal.aborted) return
      if (link) {
        if (file.size !== link.bytes || digest !== link.digest)
          throw Error('内容和原片不符，不能套用原来的时间点。')
        keepSource(link.id, file)
        done?.(file)
        notice('已核对原文件。当前窗口可播放。')
        return
      }
      const prev = lib.films.list.find((v) => v.digest === digest)
      if (prev) {
        keepSource(prev.id, file)
        go('film/' + prev.id)
        notice('已找到同一文件，接着上次的记录打开。')
        return
      }
      if (retain) {
        const free = await navigator.storage?.estimate?.()
        if (free?.quota && file.size > free.quota - (free.usage ?? 0))
          throw Error('浏览器空间不足。可取消保留媒体，只存进度和笔记。')
      }
      const row = newFilm(file.name, file.size, digest, duration, retain)
      if (ctrl.signal.aborted) return
      const ok = await save(
        (d) => {
          if (d.films.list.some((r) => r.digest === digest))
            throw Error('这份文件已有学习记录，请从列表打开。')
          if (d.films.list.length >= 120) throw Error('最多保留 120 份网课记录，请先整理旧课。')
          return { ...d, films: putFilm(d.films, row) }
        },
        retain ? new Map([[filmId(row.id), file.slice(0, file.size, file.type)]]) : undefined,
      )
      if (ok && !ctrl.signal.aborted) {
        keepSource(row.id, file)
        go('film/' + row.id)
      } else if (!ctrl.signal.aborted) fail('未能保存。请检查浏览器空间，或取消保留副本后重试。')
    } catch (err) {
      if (!ctrl.signal.aborted) fail(errorText(err))
    } finally {
      active.current = null
      say('')
    }
  }
  return (
    <section className={link ? 'attach-video' : 'film-import'}>
      <input
        ref={picker}
        type="file"
        hidden
        aria-label={link ? '重新选择原片' : '选择网课或作品文件'}
        accept="video/*,audio/*,.mp4,.webm,.m4a,.wav,.mp3"
        onChange={(v) => {
          const f = v.target.files?.[0]
          v.target.value = ''
          if (f) void insert(f)
        }}
      />
      {!link && (
        <>
          <div className="spread">
            <span className="cinema-kicker">本机学习　·　不上传</span>
            <CloudOff />
          </div>
          <h2>把一节课变成能反复练的片段</h2>
          <p>导入已获准使用的本地视频或音频。带字幕按句精听，没有字幕也能手标时间、转写普通话。</p>
          <label className="film-cache">
            <input type="checkbox" checked={retain} onChange={(e) => cache(e.target.checked)} />
            在这个浏览器保留媒体副本
          </label>
          <small>
            {retain
              ? '占用站点空间，其他能使用此浏览器的人可能看见。'
              : '默认只存文字和时间，下次打开需重选原片。'}{' '}
            加密备份不包含媒体文件。
          </small>
        </>
      )}
      <button
        disabled={!!status}
        className={link ? 'outline' : 'primary lime'}
        onClick={() => picker.current?.click()}
      >
        <FileVideo2 />
        {status || (link ? '重新关联原片' : '选本地文件')}
      </button>
      {!!status && (
        <button className="link" onClick={() => active.current?.abort()}>
          取消
        </button>
      )}
      {err && <Banner tone="warn">{err}</Banner>}
    </section>
  )
}

function TimeMatches({ film, query }: { film: Film; query: string }) {
  const { save, go } = useApp()
  const [limit, more] = useState(4)
  const hits = findFilmHits(film, query, limit + 1)
  async function open(hit: FilmHit) {
    const current = location.hash
    const ok = await save((lib) => ({
      ...lib,
      films: putFilm(lib.films, jumpToHit(film, hit), film.updated),
    }))
    if (ok && current === location.hash) go('film/' + film.id)
  }
  if (!hits.length) return null
  return (
    <div className="film-hits">
      {hits.slice(0, limit).map((h, i) => (
        <button key={i} onClick={() => open(h)}>
          <small>
            {time(h.start, true)} · {h.kind}
          </small>
          <span>{h.line}</span>
        </button>
      ))}
      {hits.length > limit && (
        <button className="link" onClick={() => more(limit + 6)}>
          更多匹配时间点
        </button>
      )}
    </div>
  )
}

function Shelf() {
  const { lib, go, save } = useApp()
  const [word, filter] = useState('')
  const list = lib.films.list.filter(
    (v) =>
      !word.trim() ||
      v.title.toLowerCase().includes(word.trim().toLowerCase()) ||
      !!findFilmHits(v, word, 1).length,
  )
  async function remove(f: Film) {
    if (
      !confirm(
        '从拾问移除「' +
          f.title +
          '」的本地副本、字幕、学习记录和涉及它的对照？磁盘上的原片与另存的个人疑问不会被删除。',
      )
    )
      return
    if (await save((d) => ({ ...d, films: dropFilm(d.films, f.id) }))) keepSource(f.id)
  }
  return (
    <>
      <Title title="网课与作品" subtitle="课程回看 · 口语与演示练习" back="today" />
      <div className="film-wall">
        <PickMovie />
        <section className="film-shelf">
          <div className="spread">
            <h2>本机记录</h2>
            <small>{list.length} 段</small>
          </div>
          {lib.films.list.length > 0 && (
            <input
              aria-label="检索视频和笔记"
              maxLength={100}
              placeholder="片名、字幕或片段笔记"
              value={word}
              onChange={(e) => filter(e.target.value)}
            />
          )}
          {list.map((f) => (
            <Fragment key={f.id}>
              <div className="film-index">
                <button onClick={() => go('film/' + f.id)}>
                  <Play />
                  <span>
                    <b>{f.title}</b>
                    <small>
                      {f.recovered && '恢复副本 · '}
                      {time(f.pos)} / {time(f.duration)}　{f.cues.length} 句字幕 · {f.notes.length}{' '}
                      处标记
                    </small>
                    <span className="film-progress">
                      <i style={{ width: (100 * f.pos) / f.duration + '%' }} />
                    </span>
                    <small>
                      {stamp(f.updated)}　{f.cached ? '本地副本' : '原文件在设备上'}
                    </small>
                  </span>
                </button>
                <button
                  aria-label={'移除网课 ' + f.title}
                  className="icon"
                  onClick={() => remove(f)}
                >
                  <Trash2 />
                </button>
              </div>
              {word.trim() && <TimeMatches key={word} film={f} query={word} />}
            </Fragment>
          ))}
          {!list.length && (
            <div className="film-empty">
              <FilmIcon />
              {word
                ? '没有匹配的片名、字幕或笔记。'
                : '还没存过片段。导入第一份材料，播放到困惑处时标记就好。'}
            </div>
          )}
          <button className="link" onClick={() => go('resources')}>
            没有视频？先读一份讲义 <ArrowRight />
          </button>
        </section>
      </div>
    </>
  )
}
export default function ScreenRoom() {
  const { lib, id, route, go } = useApp()
  if (route === 'films') return <Shelf />
  const film = lib.films.list.find((x) => x.id === id)
  return film ? (
    <Studio f={film} key={film.id} />
  ) : (
    <Banner>
      找不到本机记录。
      <button className="link" onClick={() => go('films')}>
        返回网课与作品
      </button>
    </Banner>
  )
}
