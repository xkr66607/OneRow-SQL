import { useState } from 'react'
import { selectedWord, type Word } from './retrieval.ts'

// A student can choose a term missing from the automatic list without copying private material.
export function WordSpan({ text, use }: { text: string; use: (gap: Word) => void }) {
  const [word, select] = useState<Word>()
  const [invalid, warn] = useState(false)
  function pick(field: HTMLTextAreaElement) {
    const t = selectedWord(text, field.selectionStart, field.selectionEnd)
    warn(!t && field.selectionStart !== field.selectionEnd)
    select(t)
  }
  return (
    <div className="word-span">
      <small>长按或拖选一段原词，最多 120 个字符。也可直接点下方建议词。</small>
      <textarea
        aria-label="在原句里划词"
        readOnly
        spellCheck={false}
        rows={Math.max(2, Math.min(7, Math.ceil(text.length / 16)))}
        value={text}
        onSelect={(event) => pick(event.currentTarget)}
        onKeyUp={(event) => pick(event.currentTarget)}
        onPointerUp={(event) => pick(event.currentTarget)}
      />
      {word ? (
        <button className="soft" onClick={() => use(word)}>遮住所选词</button>
      ) : invalid ? (
        <small role="status">请只选关键词，留一点上下文。</small>
      ) : null}
    </div>
  )
}
