import { useState } from 'react'
import { Camera, Download, RotateCcw } from 'lucide-react'
import type { Desk } from './project-course-page.tsx'
import { download, Input, Modal } from './ui.tsx'
import { type Frame, light, photoComparison, photoWork, today } from './project-course.ts'
import { photoFrame } from './project-course-store.ts'

function Picture({ label, f, set }: { label: string; f: Frame; set: (next: Frame) => void }) {
  const axes = ['x', 'y'] as const
  return (
    <>
      <button
        className="pj-photo"
        aria-label={'标记' + label + '的主体位置'}
        onClick={(e) => {
          if (!e.detail) {
            set({ ...f, x: 50, y: 50 })
            return
          }
          const rect = e.currentTarget.getBoundingClientRect()
          const percent = (a: number, b: number) =>
            Math.round(Math.min(100, Math.max(0, (100 * a) / b)))
          set({
            ...f,
            x: percent(e.clientX - rect.left, rect.width),
            y: percent(e.clientY - rect.top, rect.height),
          })
        }}
      >
        <img src={f.jpeg} alt={label + '，点击标记主体'} />
        {f.x >= 0 && <i style={{ left: f.x + '%', top: f.y + '%' }} />}
      </button>
      {f.x >= 0 ? (
        <p>{light(f).description}</p>
      ) : (
        <small>点按照片标出双眼之间或主体中心，也可用下面的滑杆。</small>
      )}
      <div className="pj-pair">
        {axes.map((key) => (
          <label key={key} className="field">
            {key === 'x' ? '横向' : '纵向'}位置
            <input
              aria-label={label + (key === 'x' ? '横向' : '纵向')}
              type="range"
              min="0"
              max="100"
              value={f[key] === -1 ? 50 : f[key]}
              onChange={(e) =>
                set({
                  ...f,
                  x: Math.max(f.x, 0) === f.x ? f.x : 50,
                  y: f.y === -1 ? 50 : f.y,
                  [key]: Number(e.target.value),
                })
              }
            />
          </label>
        ))}
      </div>
    </>
  )
}
export function PortraitDesk({ c, save }: Desk) {
  const [a, first] = useState(c.a),
    [b, second] = useState(c.b)
  const draft = c.photoDraft?.stage === c.stage ? c.photoDraft : undefined
  const [comparable, compare] = useState(draft?.comparable || false)
  const [reverse, order] = useState(c.reverse || false)
  const [name, title] = useState(draft?.name || '')
  const [note, write] = useState(draft?.note || '')
  const [problem, warn] = useState('')
  const [busy, working] = useState(false)
  const [pending, ask] = useState<{ key: 'a' | 'b'; frame: Frame }>()
  const final = c.stage === 2
  const pair = a && b && c.stage !== 0 && a.x >= 0 && b.x >= 0
  const keys: ('a' | 'b')[] = c.stage === 0 ? ['a'] : final && reverse ? ['b', 'a'] : ['a', 'b']
  function update(key: 'a' | 'b', f: Frame) {
    if (key === 'a') first(f)
    else second(f)
    compare(false)
    warn('')
  }
  async function read(key: 'a' | 'b', file?: File) {
    if (!file) return
    working(true)
    warn('')
    try {
      const frame = await photoFrame(file)
      if ((key === 'a' ? b : a)?.jpeg === frame.jpeg)
        throw Error('这两版相同。请重新拍摄并换一张。')
      if (key === 'a' ? a : b) ask({ key, frame })
      else update(key, frame)
    } catch (e) {
      warn((e as Error).message)
    } finally {
      working(false)
    }
  }
  async function store(hand: boolean) {
    try {
      if (!a && !b) throw Error('请先选一张授权照片。')
      const next = { ...c, a, b, reverse, photoDraft: { stage: c.stage, name, note, comparable } }
      const saved = hand ? photoWork(next, note, today(), comparable, name, reverse) : next
      if (await save(saved, hand)) {
        warn('')
        if (hand) {
          write('')
          title('')
          compare(false)
        }
      }
    } catch (e) {
      warn((e as Error).message)
    }
  }
  const modified =
    c.a !== a ||
    c.b !== b ||
    !!c.reverse !== reverse ||
    (draft?.name || '') !== name ||
    (draft?.note || '') !== note ||
    !!draft?.comparable !== comparable
  return (
    <>
      <section className="pj-module">
        <h3>{final ? '把两张照片排成一组' : '给自己的照片定位'}</h3>
        <p>
          只用本人拍摄并获同意的照片。保存的是去除定位和文件信息的本机预览，最长边 1024
          像素。没有人脸识别。
        </p>
        <small>
          JPG、PNG 或 WebP · 16 MB 以内。照片草稿包含当前选点和说明，交作业后保留缩略图供回查。
        </small>
        {final && (
          <label>
            <input type="checkbox" checked={reverse} onChange={(e) => order(e.target.checked)} />{' '}
            让第二版排在前面
          </label>
        )}
        <div className={keys.length === 1 ? 'pj-one' : 'pj-pair'}>
          {keys.map((key) => {
            const f = key === 'a' ? a : b
            const label = key === 'a' ? '第一版' : '第二版'
            return (
              <section key={key} className="pj-frame">
                <b>
                  {key.toUpperCase()} / {label}
                </b>
                {f && <Picture f={f} set={(v) => update(key, v)} label={label} />}
                <label className="pj-file">
                  <Camera /> {f ? '更换' : '选择'}
                  {label}
                  <input
                    type="file"
                    accept="image/jpeg,image/png,image/webp"
                    disabled={busy}
                    aria-label={'选择' + label}
                    onChange={(e) => {
                      void read(key, e.target.files?.[0])
                      e.target.value = ''
                    }}
                  />
                </label>
                {f && final && (
                  <button
                    className="link"
                    onClick={() => {
                      const bytes = Uint8Array.from(atob(f.jpeg.split(',')[1]), (s) =>
                        s.charCodeAt(0),
                      )
                      download(
                        new Blob([bytes], { type: 'image/jpeg' }),
                        '组照-' + (keys.indexOf(key) + 1) + '.jpg',
                      )
                    }}
                  >
                    <Download /> 另存本张预览
                  </button>
                )}
              </section>
            )
          })}
        </div>
        <div className="row wrap">
          <button className="outline" disabled={!modified || busy} onClick={() => store(false)}>
            保存照片草稿
          </button>
          <button
            className="link"
            disabled={!modified}
            onClick={() => {
              first(c.a)
              second(c.b)
              order(c.reverse || false)
              title(draft?.name || '')
              write(draft?.note || '')
              compare(draft?.comparable || false)
              warn('')
            }}
          >
            <RotateCcw /> 恢复上次保存
          </button>
        </div>
        <small>
          {modified ? '改动尚未保存。' : '当前照片已与本机草稿一致。'} 局部亮度取标记附近最多 5 × 5
          格，整图缩为 24 × 24 格。数值 0 至 255，受曝光和背景影响。
        </small>
      </section>
      {pair && (
        <section className="pj-module">
          <h3>第二版改变了什么？</h3>
          <label>
            <input
              type="checkbox"
              checked={comparable}
              onChange={(e) => compare(e.target.checked)}
            />{' '}
            机位、主体位置与曝光已核对，两处标记可比
          </label>
          <p className="pj-note">{photoComparison(a!, b!, comparable)}</p>
        </section>
      )}
      <section className="pj-module">
        {final && <Input label="组照名字" value={name} set={title} max={80} />}
        <Input
          label="我的取舍"
          value={note}
          set={write}
          multi={3}
          placeholder={c.stage ? '控制了哪些条件？这次保留哪种光线？' : '主体放在哪里？为什么？'}
        />
        {problem && (
          <p role="alert" className="pj-alert">
            {problem}
          </p>
        )}
        <button className="primary" disabled={busy} onClick={() => store(true)}>
          {final ? '保存组照与说明' : '提交本节作品'}
        </button>
      </section>
      {pending && (
        <Modal title="更换这张照片？" onClose={() => ask(undefined)}>
          <p>保存后这张旧预览会被替代，已交作品的缩略图、文字与测量记录保留。原文件不受影响。</p>
          <button
            className="primary"
            onClick={() => {
              update(pending.key, pending.frame)
              ask(undefined)
            }}
          >
            确认更换
          </button>
        </Modal>
      )}
    </>
  )
}
