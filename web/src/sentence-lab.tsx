import { useState, useRef, useEffect } from 'react'
import {
  ChevronRight,
  ChevronLeft,
  Bookmark,
  BookOpen,
  Languages,
  Volume2,
  Check,
} from 'lucide-react'
import { Modal, Input, Banner, useApp } from './ui.tsx'
import { ModelAllowance } from './model-allowance.tsx'
import { ask, targetName } from './service.ts'
import {
  atLine,
  locator,
  word,
  descend,
  links,
  suggestTerms,
  glossary,
  associated,
  original,
  mark,
  blankMark,
  equals,
  type Memo,
  type Volume,
} from './edition.ts'
import type { ReaderProps, Revise } from './volume-tools.tsx'

function SayLine({ line, active }: { line: string; active: boolean }) {
  const [playing, toggle] = useState(false),
    [msg, say] = useState('')
  const ref = useRef<SpeechSynthesisUtterance | null>(null)
  const stop = () => {
    if (ref.current) window.speechSynthesis?.cancel()
    ref.current = null
    toggle(false)
  }
  useEffect(
    () => () => {
      if (ref.current) window.speechSynthesis?.cancel()
    },
    [],
  )
  useEffect(() => {
    if (!active) stop()
  }, [active])
  function start() {
    if (playing) {
      stop()
      return
    }
    const code = /[\u4e00-\u9fff]/u.test(line) ? 'zh' : 'en'
    const local = window.speechSynthesis
      ?.getVoices()
      .find((v) => v.localService && v.lang.toLowerCase().startsWith(code))
    if (!local) {
      say('本机没有可用的离线语音，不会切换到网络语音。')
      return
    }
    say('')
    const u = new SpeechSynthesisUtterance(line)
    u.lang = local.lang
    u.voice = local
    u.rate = 0.94
    ref.current = u
    u.onend = () => {
      toggle(false)
      ref.current = null
    }
    u.onerror = () => {
      if (ref.current === u) {
        toggle(false)
        say('朗读已停止。')
        ref.current = null
      }
    }
    window.speechSynthesis.speak(u)
    toggle(true)
  }
  return (
    <>
      <button className="link" disabled={!active} onClick={start}>
        <Volume2 />
        {playing ? '停止朗读' : '本机朗读'}
      </button>
      {msg && <small role="status">{msg}</small>}
    </>
  )
}

function Translate({
  b,
  revise,
  close,
  save,
}: {
  b: Volume
  revise: Revise
  close: () => void
  save: (s: string, provider: string) => void
}) {
  const { server, lib } = useApp()
  const [busy, wait] = useState(false),
    [error, warn] = useState(''),
    [output, got] = useState<{ answer: string; provider: string } | null>(null)
  const signal = useRef<AbortController | null>(null)
  const line = atLine(b).t
  const latest = useRef(lib)
  latest.current = lib
  useEffect(() => () => signal.current?.abort(), [])
  if (!server || b.lock)
    return (
      <Modal title="对照译文" onClose={close}>
        <p>仅在本书允许外发且已设置个人网关时提供逐句翻译。可用本机术语卡或手动写译文。</p>
      </Modal>
    )
  const service = server.url
  const question = '将 S1 译成简体中文，保留否定、数值、单位和符号。只写译文。'
  function valid() {
    const book = latest.current.volumes.list.find((v) => v.id === b.id)
    return book && !book.lock && equals(book.now, b.now) && atLine(book).t === line
  }
  async function translate() {
    if (!server || !valid() || busy) return
    wait(true)
    warn('')
    const at = Date.now()
    const controller = new AbortController()
    signal.current = controller
    let ok = false
    const timer = setTimeout(() => controller.abort(), 90000)
    try {
      const permitted = await revise((v) => {
        if (v.lock || !equals(v.now, b.now) || atLine(v).t !== line) throw Error('资料状态改变。')
        return {
          ...v,
          receipts: [{ at, from: b.now, service, status: '待返回' as const }, ...v.receipts].slice(
            0,
            2000,
          ),
        }
      })
      if (!permitted || controller.signal.aborted || !valid()) return
      const answer = await ask(
        server,
        'translate',
        question,
        [{ id: 'S1', text: line }],
        controller.signal,
      )
      if (!valid() || answer.citations.length !== 1 || answer.citations[0] !== 'S1')
        throw Error('没有获得可核对的译文。')
      got({ answer: answer.answer, provider: answer.provider })
      ok = true
    } catch (e) {
      warn(controller.signal.aborted ? '请求中断。已发送的片段无法撤回。' : (e as Error).message)
    } finally {
      clearTimeout(timer)
      wait(false)
      if (valid())
        await revise((v) => ({
          ...v,
          receipts: v.receipts.map((r) =>
            r.at === at ? { ...r, status: ok ? '已返回' : '未取得译文' } : r,
          ),
        }))
    }
  }
  return (
    <Modal title="只翻译这句" onClose={close}>
      <div className="stack">
        <blockquote className="ink-quote">{line}</blockquote>
        <small>
          发往 {service}，由网关选择模型。只发送上面这句、编号
          S1、翻译模式和以下要求，不含全书或笔记。{targetName(server.info) || '模型未核对'}。
          {server.info?.provider !== 'Ollama' && '可能产生外部模型费用。'}
        </small>
        <p>{question}</p>
        {!output && <ModelAllowance server={server} busy={busy} />}
        {!output ? (
          <button className="primary" disabled={busy} onClick={translate}>
            {busy ? '正在翻译' : '同意发送这句'}
          </button>
        ) : (
          <>
            <p>{output.answer}</p>
            <small>{output.provider} · 机器译文请核对术语及公式。</small>
            <button
              className="primary"
              onClick={() => {
                save(output.answer, output.provider)
                close()
              }}
            >
              填入对照栏
            </button>
          </>
        )}
        {error && <Banner tone="warn">{error}</Banner>}
      </div>
    </Modal>
  )
}
export function Lexicon({ b, revise }: { b: Volume; revise: Revise }) {
  const card = word(b.trail.at(-1)!)
  const { notice } = useApp()
  if (!card) return null
  const v = card
  const saved = original(b)?.terms.includes(card.id) ?? false
  const back = () => revise((x) => ({ ...x, trail: x.trail.slice(0, -1) }))
  const start = () => revise((x) => ({ ...x, trail: [] }))
  return (
    <Modal key={v.id} title={v.name} onClose={back}>
      <div className="stack">
        <div className="ink-chain">
          <BookOpen />
          原句
          {b.trail.map((k) => (
            <span key={k}> / {word(k)?.name}</span>
          ))}
        </div>
        <small>
          {v.subject} · {v.en} · 拾问本机概念卡
        </small>
        <h3>{v.explain}</h3>
        <div className="ink-paper">{v.example}</div>
        <details>
          <summary>试一题　{v.question}</summary>
          <p>{v.answer}</p>
        </details>
        {links(v.id).length > 0 && (
          <div className="row wrap">
            {links(v.id).map((t) => (
              <button
                key={t.id}
                className="outline"
                onClick={() => revise((x) => descend(x, t.id))}
              >
                先弄懂{t.name}
                <ChevronRight />
              </button>
            ))}
          </div>
        )}
        <button
          className="link"
          onClick={async () => {
            const ok = await revise((x) => {
              const m = original(x) || blankMark(x.now)
              return mark(x, {
                ...m,
                terms: saved ? m.terms.filter((k) => k !== v.id) : [...m.terms, v.id],
              })
            })
            if (ok) notice(saved ? '已取消收录' : '已随原句存入术语表')
          }}
        >
          <Bookmark />
          {saved ? '从本句术语移除' : '收进本句术语表'}
        </button>
        {b.trail.length > 1 && (
          <button className="primary" onClick={back}>
            <ChevronLeft />
            返回{word(b.trail.at(-2)!)?.name}
          </button>
        )}
        <button className="outline" onClick={start}>
          回到这句原文
        </button>
      </div>
    </Modal>
  )
}

export function ReadAside({
  b,
  revise,
  open,
  before,
}: { before: (save: (() => Promise<boolean>) | null) => void } & ReaderProps) {
  const old = original(b)
  const [x, change] = useState<Memo>(() => old || blankMark(b.now))
  const [pending, edit] = useState(false),
    [trans, prompt] = useState(false)
  const [q, type] = useState(''),
    [show, expand] = useState(false)
  const [busy, wait] = useState(false)
  const lock = useRef(false)
  const { notice, block } = useApp()
  const line = atLine(b).t
  const related = suggestTerms(line)
  const matches = q.trim()
    ? glossary.filter((t) =>
        (t.name + t.en + t.subject).toLowerCase().includes(q.trim().toLowerCase()),
      )
    : glossary
  const latest = useRef(x)
  latest.current = x
  useEffect(() => {
    if (!pending && !busy && old) change(old)
  }, [old, pending, busy])
  function set(p: Partial<Memo>) {
    change((x) => ({ ...x, ...p }))
    edit(true)
    block('这句批注尚未保存。离开会丢失输入。')
  }
  async function save() {
    if (!pending) return true
    if (lock.current) return false
    wait(true)
    lock.current = true
    try {
      const success = await revise((v) => {
        if (!equals(v.now, b.now)) throw Error('阅读位置已变更。')
        const terms = original(v)?.terms || []
        return mark(v, { ...x, terms })
      })
      if (success && latest.current === x) {
        block('')
        edit(false)
        return true
      }
      return false
    } finally {
      wait(false)
      lock.current = false
    }
  }
  useEffect(() => {
    before(save)
    const h = pending ? setTimeout(() => void save(), 850) : undefined
    return () => {
      clearTimeout(h)
      before(null)
    }
  })
  useEffect(() => () => block(''), [block])
  const start = async (id: string) => {
    if (await save()) await revise((v) => descend(v, id))
  }
  return (
    <aside className="ink-aside stack" aria-label="句旁笔记">
      <div className="spread">
        <h2>第 {b.now.i + 1} 句</h2>
        {!pending && old && (
          <small>
            <Check size={15} /> 已保存
          </small>
        )}
      </div>
      <blockquote className="ink-quote">{line}</blockquote>
      <div className="row wrap">
        <SayLine line={line} active={!b.lock} />
        <button className="link" disabled={b.lock} onClick={() => prompt(true)}>
          <Languages />
          翻译这句
        </button>
      </div>
      {b.lock && (
        <small>本书默认关闭朗读、联网翻译和导出。如需使用，请先在本书设置核对权限。</small>
      )}
      {related.length > 0 && (
        <div className="row wrap">
          {related.slice(0, 6).map((t) => (
            <button className="ink-term" key={t.id} onClick={() => start(t.id)}>
              {t.name} · {t.en}
            </button>
          ))}
        </div>
      )}
      <button className="link" onClick={() => expand(!show)}>
        {show ? '收起概念卡' : '找前置概念'} · {glossary.length}
      </button>
      {show && (
        <>
          <Input label="按中文、英文或学科查词" max={80} value={q} set={type} />
          <div className="ink-matches">
            {matches.map((t) => (
              <button key={t.id} className="ink-result" onClick={() => start(t.id)}>
                {t.name} · {t.en} <small>{t.subject}</small>
              </button>
            ))}
          </div>
          {!matches.length && <small>本机还没有这张卡。可以先把术语写到疑问里。</small>}
        </>
      )}
      <Input
        label="我的疑问"
        value={x.ask}
        max={480}
        set={(ask) => set({ ask })}
        placeholder="卡在哪个词或哪一步？"
      />
      <Input
        label="句旁批注"
        value={x.note}
        max={1800}
        multi={3}
        set={(note) => set({ note })}
        placeholder="依据、条件或想补的实验"
      />
      <Input
        label="对照译文"
        value={x.translation}
        multi={2}
        max={1600}
        set={(translation) => set({ translation, provider: translation ? '本人校对' : '' })}
        placeholder="自己翻译，或核对机器译文"
      />
      {x.translation && <small>译文记录 · {x.provider || '本人'}</small>}
      <button
        className="primary"
        disabled={busy}
        onClick={async () => {
          if (await save()) notice('已保存本句')
        }}
      >
        保存本句
      </button>
      {pending && <small role="status">保存中…</small>}
      {associated(b).map((m) => (
        <section className="ink-paper stack" key={m.id}>
          <small>关联的旧批注 · {locator(b, m.source)}</small>
          <p>{m.note || m.ask || '有术语或译文'}</p>
          <button className="link" onClick={() => open(m.source)}>
            回旧版原句
          </button>
        </section>
      ))}
      {trans && (
        <Translate
          b={b}
          revise={revise}
          close={() => prompt(false)}
          save={(translation, provider) => set({ translation, provider })}
        />
      )}
    </aside>
  )
}
