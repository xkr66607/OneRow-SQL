import {
  AUDIO_RATE,
  VIDEO_LIMIT,
  VIDEO_RATE,
  VIDEO_RESERVE,
  freshVideo,
  newPoint,
  sceneChanged,
  videoDuration,
  type ClassVideo,
  type Topic,
  type VideoPoint,
  type VideoPart,
} from './class-video-core.ts'
import { editVideo, lockRecorder, readClassVideo, saveVideo } from './class-video-store.ts'

export function recordMime(audio: boolean) {
  if (typeof MediaRecorder === 'undefined' || !navigator.mediaDevices?.getUserMedia)
    return undefined
  return [
    audio ? 'video/webm;codecs=vp8,opus' : 'video/webm;codecs=vp8',
    'video/webm',
    'video/mp4',
  ].find((m) => MediaRecorder.isTypeSupported?.(m))
}
export async function freeSpace() {
  try {
    const info = await navigator.storage?.estimate?.()
    if (info?.quota !== undefined && info.usage !== undefined)
      return Math.max(0, info.quota - info.usage)
  } catch {
    /* Some browsers hide quota in private mode. */
  }
}
export function frameCanvas(video: HTMLVideoElement, maxWidth = 1600) {
  if (video.readyState < 2 || !video.videoWidth || !video.videoHeight)
    throw Error('这帧还看不清，等画面稳定后重选。')
  const c = document.createElement('canvas')
  c.width = Math.min(video.videoWidth, maxWidth)
  c.height = Math.max(1, Math.round((video.videoHeight * c.width) / video.videoWidth))
  c.getContext('2d')!.drawImage(video, 0, 0, c.width, c.height)
  return c
}
export function jpeg(c: HTMLCanvasElement) {
  return new Promise<Blob>((resolve, reject) =>
    c.toBlob((b) => (b ? resolve(b) : reject(Error('取帧失败，请重选。'))), 'image/jpeg', 0.93),
  )
}
export function signature(canvas: HTMLCanvasElement, area?: VideoPoint['box']) {
  const tiny = document.createElement('canvas')
  tiny.width = 40
  tiny.height = 24
  const ctx = tiny.getContext('2d')!
  if (area) {
    const { width, height } = canvas
    ctx.drawImage(
      canvas,
      area.x * width,
      area.y * height,
      area.w * width,
      area.h * height,
      0,
      0,
      40,
      24,
    )
  } else ctx.drawImage(canvas, 0, 0, 40, 24)
  const bytes = ctx.getImageData(0, 0, 40, 24).data
  const values = new Uint8Array(40 * 24)
  for (let i = 0; i < values.length; i++)
    values[i] = (bytes[4 * i] * 3 + bytes[4 * i + 1] * 6 + bytes[4 * i + 2]) / 10
  return values
}
type Stage = 'new' | 'asking' | 'preview' | 'recording' | 'closing' | 'paused' | 'finished'
export type RecordState = {
  stage: Stage
  course?: ClassVideo
  elapsed: number
  stream?: MediaStream
  free?: number
  error: string
  status: string
  last?: Blob
}
export const initialRecord: RecordState = { stage: 'new', elapsed: 0, error: '', status: '' }
const spaceNote = '可用空间不足，已停止。请检查保存到的片段，腾出空间后再继续。'
const closeTracks = (s?: MediaStream) =>
  s?.getTracks().forEach((t) => {
    t.onmute = t.onended = null
    t.stop()
  })

// One recording session may have many independent, playable parts. Stopping on
// pause avoids device-specific MediaRecorder pause timestamps and releases both
// the microphone and camera. Data chunks and their manifest commit atomically.
export class ClassRecorder {
  state: RecordState
  video?: HTMLVideoElement
  page = 0
  private audio = false
  private recorder?: MediaRecorder
  private part?: VideoPart
  private changed: (x: RecordState) => void
  private started = 0
  private release?: () => void
  private serial = Promise.resolve()
  private timer?: number
  private sampleAt = 0
  private autoAt = 0
  private queued = 0
  private compare?: Uint8Array
  private error = false
  private stopReason = ''
  private complete = false
  private generation = 0
  constructor(changed: (x: RecordState) => void, course?: ClassVideo) {
    this.changed = changed
    this.state = { ...initialRecord, course, elapsed: course ? videoDuration(course) : 0 }
  }
  private update(fields: Partial<RecordState>) {
    this.state = { ...this.state, ...fields }
    this.changed(this.state)
  }
  private close() {
    clearInterval(this.timer)
    closeTracks(this.state.stream)
    this.release?.()
    this.release = undefined
  }
  interrupt(reason: string) {
    if (this.state.stage === 'recording') this.stop(false, reason)
    else if (this.state.stage === 'preview' || this.state.stage === 'asking') {
      this.generation++
      this.close()
      this.update({
        stage: this.state.course ? 'paused' : 'new',
        stream: undefined,
        status: reason,
      })
    }
  }
  async preview(audio: boolean) {
    const prior = this.state.stage
    if (prior !== 'new' && prior !== 'paused') return
    const generation = ++this.generation
    this.update({ stage: 'asking', error: '', status: '' })
    let input: MediaStream | undefined
    let reason = '无法连接相机，请检查设备或站点权限。没有申请麦克风。'
    try {
      if (!recordMime(audio)) throw Error('浏览器不支持此录像格式，请改为拍板书或记文字。')
      const { course } = this.state
      if (course && (course.parts.length >= 500 || videoDuration(course) >= VIDEO_LIMIT))
        throw Error('本节已到录制上限。请另开一节。')
      const free = await freeSpace()
      this.update({ free })
      if (free !== undefined && free < VIDEO_RESERVE)
        throw Error('剩余空间不足 24 MiB，请先释放空间或只记文字。')
      const release = await lockRecorder()
      if (generation !== this.generation) {
        release()
        return
      }
      this.release = release
      if (course) {
        const stored = await readClassVideo(course.id).catch(() => undefined)
        if (generation !== this.generation) return
        if (!stored || stored.rev !== course.rev || stored.done)
          throw Error('录像已在其他窗口更新或移除。请返回课堂，重新打开后再继续。')
      }
      // Camera first: a denial must never pop up a microphone prompt.
      input = await navigator.mediaDevices.getUserMedia({
        video: {
          facingMode: { ideal: 'environment' },
          width: { ideal: 1280 },
          height: { ideal: 720 },
          frameRate: { ideal: 20, max: 30 },
        },
        audio: false,
      })
      if (generation !== this.generation) {
        closeTracks(input)
        return
      }
      if (audio) {
        this.update({ stream: input })
        reason = '麦克风不可用。相机已关闭。可取消「同时录音」，再预览无声录像。'
        const mic = await navigator.mediaDevices.getUserMedia({ audio: true, video: false })
        if (generation !== this.generation) {
          closeTracks(mic)
          closeTracks(input)
          return
        }
        mic.getAudioTracks().forEach((t) => input!.addTrack(t))
      }
      if (document.hidden) throw Error('已离开课堂，回到前台后再试。')
      for (const t of input.getTracks()) {
        if (t.readyState !== 'live') throw Error('摄像头或麦克风已断开，请检查设备。')
        t.onended = t.onmute = () => this.interrupt(t.kind === 'audio' ? '声音中断' : '相机中断')
      }
      this.audio = audio
      this.update({ stream: input, stage: 'preview' })
    } catch (err) {
      closeTracks(input)
      if (generation !== this.generation) return
      this.close()
      this.update({
        stage: prior,
        stream: undefined,
        error: err instanceof Error && /[\u4e00-\u9fff]/.test(err.message) ? err.message : reason,
      })
    }
  }
  private elapsed() {
    return Math.max(0, Math.round(performance.now() - this.started))
  }
  private enqueue(change: (current: ClassVideo) => Promise<ClassVideo>) {
    this.serial = this.serial
      .then(async () => {
        if (this.error) return
        const course = await change(this.state.course!)
        this.update({ course })
      })
      .catch(() => {
        this.error = true
        this.update({
          error: '写入中断。已停止录制，只保留本机已成功写入的片段和标记。请检查可用空间。',
        })
        this.stop(false, '写入中断')
      })
  }
  start(title: string) {
    const { stream, stage } = this.state
    const mime = recordMime(this.audio)
    if (stage !== 'preview' || !stream || !mime) return
    if (!this.video || this.video.readyState < 2) {
      this.update({ error: '请等到画面稳定后再开始。' })
      return
    }
    const current = this.state.course ?? freshVideo(title)
    const part: VideoPart = {
      id: crypto.randomUUID(),
      mime,
      audio: this.audio,
      offset: videoDuration(current),
      duration: 0,
      chunks: 0,
      bytes: 0,
      reason: '',
    }
    try {
      const r = new MediaRecorder(stream, {
        mimeType: mime,
        videoBitsPerSecond: VIDEO_RATE,
        ...(this.audio ? { audioBitsPerSecond: AUDIO_RATE } : {}),
      })
      this.recorder = r
      this.part = part
      this.error = false
      this.complete = false
      this.stopReason = ''
      this.compare = undefined
      this.sampleAt = 0
      this.autoAt = -12000
      r.ondataavailable = (ev) => {
        if (!ev.data.size) return
        const until =
          this.state.stage === 'recording' ? this.elapsed() : this.state.elapsed - part.offset
        this.enqueue(async (course) => {
          const current = course.parts.at(-1)!
          const updated = {
            ...current,
            duration: Math.max(current.duration, until),
            chunks: current.chunks + 1,
            bytes: current.bytes + ev.data.size,
          }
          return saveVideo(
            { ...course, parts: [...course.parts.slice(0, -1), updated] },
            { chunk: { part: part.id, index: current.chunks, bytes: ev.data } },
          )
        })
      }
      r.onerror = () => this.stop(false, '设备中断')
      r.onstop = () => {
        if (this.state.stage === 'recording') this.beginClose(false, '录制意外停止')
        void this.finalize()
      }
      r.start(1000)
      this.started = performance.now()
      this.update({ stage: 'recording', course: current, status: '', error: '' })
      this.enqueue((course) =>
        saveVideo({ ...course, done: false, parts: [...course.parts, part] }),
      )
      this.timer = window.setInterval(() => {
        const at = this.elapsed(),
          elapsed = part.offset + at
        this.update({ elapsed })
        if (elapsed >= VIDEO_LIMIT) {
          this.stop(true, '本次达到两小时')
          return
        }
        if (at - this.sampleAt >= 3000 || !this.sampleAt) {
          this.sampleAt = at
          void freeSpace().then((free) => {
            if (this.part !== part || this.state.stage !== 'recording') return
            this.update({ free })
            if (free !== undefined && free < VIDEO_RESERVE) this.stop(false, spaceNote)
          })
          try {
            const next = signature(frameCanvas(this.video!, 80))
            if (this.compare && sceneChanged(this.compare, next) && at - this.autoAt >= 12000) {
              this.autoAt = at
              if (this.state.course!.marks.length < 150) this.mark('画面变化', '')
            }
            this.compare = next
          } catch {
            /* A camera can briefly change resolution during rotation. */
          }
        }
      }, 250)
    } catch {
      this.interrupt('录制没有启动，相机已关闭。可以改用文字标记。')
    }
  }
  mark(topic: Topic, note: string) {
    const { course, stage } = this.state
    if (!course || stage !== 'recording' || !this.part) return false
    if (course.marks.length + this.queued >= 500) {
      this.update({ error: '标记已达上限，请先结束本节。' })
      return false
    }
    const at = this.elapsed()
    const point = newPoint(this.part.id, at, topic, this.page, note)
    let sample: HTMLCanvasElement | undefined
    try {
      sample = frameCanvas(this.video!)
    } catch {
      /* Keep the time even if no frame is available. */
    }
    this.queued++
    this.enqueue(async (current) => {
      const bytes = sample && (await jpeg(sample).catch(() => undefined))
      const last = current.parts.at(-1)!
      const updated = await saveVideo(
        {
          ...current,
          parts: [
            ...current.parts.slice(0, -1),
            { ...last, duration: Math.max(last.duration, at) },
          ],
          marks: [...current.marks, point],
        },
        bytes ? { frame: { point: point.id, bytes } } : {},
      )
      this.queued--
      this.update({
        last: bytes,
        status: bytes ? '已保留画面和时间点' : '已记时间，课后请重选画面。',
      })
      return updated
    })
    return true
  }
  private beginClose(done: boolean, reason: string) {
    clearInterval(this.timer)
    this.complete = done
    this.stopReason = reason
    this.update({
      stage: 'closing',
      elapsed: this.part!.offset + this.elapsed(),
      status: '正在保存…',
    })
  }
  stop(done: boolean, reason = done ? '结束' : '主动暂停') {
    if (this.state.stage === 'paused' && done) {
      this.update({ stage: 'closing' })
      this.complete = true
      this.stopReason = reason
      void this.finalize()
      return
    }
    if (this.state.stage !== 'recording' || !this.recorder) return
    this.beginClose(done, reason)
    if (this.recorder.state !== 'inactive') this.recorder.stop()
    closeTracks(this.state.stream)
  }
  private async finalize() {
    const { elapsed } = this.state
    this.enqueue(async (current) => {
      if (!this.part) return editVideo(current, {}, this.complete)
      const part = current.parts.at(-1)!
      const last = {
        ...part,
        duration: Math.max(part.duration, elapsed - part.offset),
        reason: this.stopReason,
      }
      return saveVideo({
        ...current,
        done: this.complete,
        parts: [...current.parts.slice(0, -1), last],
      })
    })
    await this.serial
    this.close()
    this.part = undefined
    this.recorder = undefined
    this.queued = 0
    const course = this.error
      ? await readClassVideo(this.state.course!.id).catch(() => undefined)
      : this.state.course
    this.update({
      stage: !course ? 'new' : course.done ? 'finished' : 'paused',
      stream: undefined,
      course,
      status: this.stopReason,
      elapsed: course ? videoDuration(course) : 0,
    })
  }
}
