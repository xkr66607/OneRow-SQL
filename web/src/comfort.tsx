import { useSyncExternalStore } from 'react'
import './comfort.css'

type Choices = {
  large: boolean
  still: boolean
  feedback: boolean
  quiet: boolean
  reminder: number
}

const defaults: Choices = { large: false, still: false, feedback: false, quiet: false, reminder: 0 }
const key = 'shiwen.display.v1'
const watchers = new Set<() => void>()

function load(): Choices {
  try {
    const raw = JSON.parse(localStorage.getItem(key) ?? '{}')
    return {
      large: raw.large === true,
      still: raw.still === true,
      feedback: raw.feedback === true,
      quiet: raw.quiet === true,
      reminder: [1, 3, 5, 10].includes(raw.reminder) ? raw.reminder : 0,
    }
  } catch {
    return defaults
  }
}

let display = load()
let temporary = false
function apply() {
  const page = document.documentElement
  page.classList.toggle('sw-large', display.large)
  page.classList.toggle('sw-still', display.still)
  watchers.forEach((render) => render())
}
apply()
window.addEventListener('storage', (e) => {
  if (e.key && e.key !== key) return
  display = load()
  temporary = false
  apply()
})
window.addEventListener('click', (e) => {
  if (!display.feedback || !e.isTrusted || !e.detail || !navigator.vibrate) return
  if (!(e.target instanceof Element) || !e.target.closest('button:not(:disabled)')) return
  // Browser and system settings decide whether vibration is available.
  try {
    navigator.vibrate(8)
  } catch {
    // Feedback must never block a learning action.
  }
})

function subscribe(render: () => void) {
  watchers.add(render)
  return () => watchers.delete(render)
}
export function useComfort() {
  return useSyncExternalStore(subscribe, () => display)
}

export function rememberChoices(next?: Partial<Choices>) {
  display = next ? { ...display, ...next } : { ...defaults }
  temporary = false
  try {
    if (next) localStorage.setItem(key, JSON.stringify(display))
    else localStorage.removeItem(key)
  } catch {
    temporary = true
  }
  apply()
}

export function FocusReminder() {
  const prefs = useComfort()
  return (
    <label className="field">
      收尾提醒
      <select
        value={prefs.reminder}
        aria-label="收尾提醒"
        onChange={(event) => rememberChoices({ reminder: Number(event.target.value) })}
      >
        <option value={0}>关闭收尾提醒</option>
        {[1, 3, 5, 10].map((minutes) => (
          <option key={minutes} value={minutes}>
            还剩 {minutes} 分钟时
          </option>
        ))}
      </select>
      <small>{temporary ? '浏览器未允许保存，本次有效。' : '只在专注页面显示，可随时关闭。'}</small>
    </label>
  )
}

export function ComfortPanel() {
  const prefs = useComfort()
  function choice(name: Exclude<keyof Choices, 'reminder'>, title: string) {
    return (
      <label className="check">
        <input
          type="checkbox"
          checked={prefs[name]}
          onChange={(e) => rememberChoices({ [name]: e.target.checked })}
        />
        {title}
      </label>
    )
  }
  return (
    <details className="sheet sw-comfort">
      <summary>显示与操作偏好</summary>
      <div className="stack">
        {choice('large', '大号文字')}
        {choice('still', '减少动态效果')}
        {choice('quiet', '网课默认静音')}
        <small>网课导入字幕后，静音时仍可逐句阅读和校对。</small>
        {choice('feedback', '按钮轻触反馈')}
        <small>
          {typeof navigator.vibrate === 'function'
            ? '受设备与系统设置限制。'
            : '当前浏览器不支持振动，仍有按压状态。'}
        </small>
        <FocusReminder />
        <button className="link" onClick={() => rememberChoices()}>
          恢复默认并清除本机偏好
        </button>
        <small role="status">
          {temporary
            ? '当前只能临时使用，刷新会丢失更改。'
            : '仅保存在此浏览器，系统减少动效的设置仍生效。'}
        </small>
      </div>
    </details>
  )
}
