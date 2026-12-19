import { type Cue, type Span } from './film.ts'
import { media } from './storage.ts'
import { filmId, type Film } from './film.ts'

// Small memory footprint: hash 2 MiB leaves and the ordered list of leaf digests.
// It identifies the same file even when the user changes its name.
export async function mediaKey(blob: Blob, signal?: AbortSignal, progress?: (x: number) => void) {
  if (!blob.size || blob.size > 4 * 1024 ** 3) throw Error('请选择不超过 4 GiB 的非空本地文件。')
  if (!crypto.subtle) throw Error('请在 HTTPS 或本机预览里使用文件校验。')
  const bytes = 2 * 1024 * 1024,
    leaf = new Uint8Array(Math.ceil(blob.size / bytes) * 32)
  for (let i = 0; i < blob.size; i += bytes) {
    signal?.throwIfAborted()
    const chunk = await blob.slice(i, i + bytes).arrayBuffer()
    leaf.set(new Uint8Array(await crypto.subtle.digest('SHA-256', chunk)), (i / bytes) * 32)
    progress?.(Math.min(100, Math.round(((i + chunk.byteLength) * 100) / blob.size)))
  }
  return [...new Uint8Array(await crypto.subtle.digest('SHA-256', leaf))]
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('')
}
export function lengthOf(blob: Blob) {
  return new Promise<number>((ok, no) => {
    const v = document.createElement('video')
    const url = URL.createObjectURL(blob)
    const timeout = setTimeout(invalid, 18000)
    function dispose() {
      clearTimeout(timeout)
      v.onerror = null
      v.onloadedmetadata = null
      v.onseeked = null
      v.removeAttribute('src')
      v.load()
      URL.revokeObjectURL(url)
    }
    function invalid() {
      dispose()
      no(Error('不能读取时长。请换一个浏览器支持的本地 MP4、WebM 或音频文件（0.3 秒至 24 小时）。'))
    }
    function done() {
      const duration = Math.floor(v.duration * 1000)
      if (!Number.isFinite(duration) || duration < 300 || duration > 86400000) return invalid()
      dispose()
      ok(duration)
    }
    v.preload = 'metadata'
    v.onerror = invalid
    v.onloadedmetadata = () => {
      if (!Number.isFinite(v.duration)) {
        v.onseeked = done
        v.currentTime = 86401
      } else done()
    }
    v.src = url
  })
}
const held = new Map<string, Blob>()
export function keepSource(id: string, blob?: Blob) {
  if (blob) {
    held.set(id, blob)
    while (held.size > 6) held.delete([...held.keys()][0])
  } else held.delete(id)
}
export async function loadSource(f: Film) {
  if (held.has(f.id)) return held.get(f.id)!
  if (f.cached) return media(filmId(f.id))
  return null
}

type Word = { start: number; end: number; word: string; conf: number }
export function groupWords(words: Word[], window: Span): Cue[] {
  const rows: Cue[] = []
  let group: Word[] = []
  function seal() {
    const a = group[0],
      b = group.at(-1)
    if (!a || !b) return
    const start = Math.max(window.start, window.start + Math.round(a.start * 1000)),
      end = Math.min(window.end, window.start + Math.round(b.end * 1000))
    const text = group
      .map((w) => w.word)
      .join(' ')
      .replace(/([\u3400-\u9fff])\s+(?=[\u3400-\u9fff])/g, '$1')
      .trim()
    if (end > start && text) rows.push({ start, end, text, source: 'asr', corrected: false })
    group = []
  }
  for (const w of words) {
    if (!Number.isFinite(w.start) || !Number.isFinite(w.end) || w.end < w.start || !w.word.trim())
      continue
    if (
      group.length &&
      (w.start - group.at(-1)!.end >= 0.56 || w.end - group[0].start > 6.8 || group.length >= 23)
    )
      seal()
    group.push(w)
  }
  seal()
  return rows
}

// Decode on the client and consume the audio in small blocks. Vosk receives
// one block per acknowledgement, so decoding a long lecture cannot build
// an unbounded queue of samples in the worker.
export async function transcribe(
  blob: Blob,
  span: Span,
  signal: AbortSignal,
  report: (value: number) => void,
) {
  if (span.end <= span.start || span.end - span.start > 600000)
    throw Error('每次可转写最多十分钟，请先标记需要的片段。')
  signal.throwIfAborted()
  const { Input, BlobSource, ALL_FORMATS, AudioBufferSink } = await import('mediabunny')
  const input = new Input({ formats: ALL_FORMATS, source: new BlobSource(blob) })
  let worker: Worker | undefined
  try {
    const track = await input.getPrimaryAudioTrack()
    if (!track || !(await track.canDecode()))
      throw Error('本浏览器没有可用的音轨解码器。仍可导入字幕或手写。')
    const stream = new AudioBufferSink(track)
    worker = new Worker(new URL('pack/local-speech.js', document.baseURI).href)
    const words: Word[] = []
    const call = (kind: 'init' | 'audio' | 'flush', samples?: Float32Array<ArrayBuffer>) =>
      new Promise<void>((yes, no) => {
        signal.throwIfAborted()
        const w = worker!
        const timer = setTimeout(() => fail('转写超时。请换一段较短的片段试试。'), 90000)
        function cancel() {
          done()
          no(new DOMException('取消', 'AbortError'))
        }
        function done() {
          clearTimeout(timer)
          w.onmessage = null
          w.onerror = null
          signal.removeEventListener('abort', cancel)
        }
        function fail(reason: string) {
          done()
          no(Error(reason))
        }
        signal.addEventListener('abort', cancel, { once: true })
        const error = '未能启动本机转写。请联网准备完整离线包，或改用 SRT / VTT。'
        w.onerror = () => fail(error)
        w.onmessage = ({ data }) => {
          if (data.type === 'error') fail(error)
          else if (data.type === 'words') words.push(...data.words)
          else if (data.type === 'ready' || data.type === 'end') {
            done()
            yes()
          }
        }
        w.postMessage({ type: kind, samples }, samples ? [samples.buffer] : [])
      })
    await call('init')
    const low = span.start / 1000,
      high = span.end / 1000
    const max = (span.end - span.start) * 16
    let audio = new Float32Array(32000),
      sent = 0,
      fill = 0,
      heard = false
    async function send() {
      if (!fill) return
      await call('audio', fill === audio.length ? audio : audio.slice(0, fill))
      sent += fill
      fill = 0
      audio = new Float32Array(32000)
      report(Math.min(99, Math.round((100 * sent) / max)))
    }
    for await (const { buffer, timestamp, duration } of stream.buffers(low, high)) {
      signal.throwIfAborted()
      const channels = Array.from({ length: buffer.numberOfChannels }, (_, i) =>
        buffer.getChannelData(i),
      )
      const start = Math.max(0, Math.round((timestamp - low) * 16000))
      const end = Math.min(max, Math.round((timestamp + duration - low) * 16000))
      while (sent + fill < end) {
        const n = sent + fill
        if (n >= start) {
          const index = Math.min(
            buffer.length - 1,
            Math.max(0, Math.round((n / 16000 + low - timestamp) * buffer.sampleRate)),
          )
          let value = 0
          for (const ch of channels) value += ch[index]
          audio[fill] = value / Math.max(1, channels.length)
          if (Math.abs(audio[fill]) > 0.001) heard = true
        }
        fill++
        if (fill === audio.length) await send()
      }
    }
    await send()
    if (!heard) throw Error('这段没有明显声音，请换一段或手写字幕。')
    await call('flush')
    const cues = groupWords(words, span)
    if (!cues.length) throw Error('没有听清普通话。这段仍可以手工补字或导入字幕。')
    report(100)
    return cues
  } finally {
    worker?.terminate()
    input.dispose()
  }
}
