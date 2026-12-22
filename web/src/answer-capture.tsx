import { useEffect, useRef, useState } from 'react'
import { AskHere } from './ask-here.tsx'
import { Drawing } from './capture.tsx'
import { recognize, useSheet } from './media.tsx'
import { Input, Modal, Banner } from './ui.tsx'
import type { Draft, Entry } from './model.ts'
import { canAnswerByPicture } from './answer-evidence.ts'
import { AnswerPhoto } from './answer-record.tsx'

function prepareImage(canvas: HTMLCanvasElement) {
  return new Promise<Blob>((yes, no) =>
    canvas.toBlob((b) => (b ? yes(b) : no(Error())), 'image/jpeg', 0.94),
  )
}

export function AnswerCapture({
  entry: e,
  draft: d,
  disabled,
  update,
  attach,
  setPending,
}: {
  entry: Entry
  draft: Draft
  disabled: boolean
  update: (value: Draft) => void
  attach: (picture: Blob | null, response: string) => Promise<boolean>
  setPending: (v: boolean) => void
}) {
  const input = useRef<HTMLInputElement>(null)
  const [drawing, draw] = useState(false)
  const [image, picture] = useState<Blob | null>(null)
  const [asking, voice] = useState(false)
  const [transcript, change] = useState('')
  const [info, say] = useState('')
  const [work, status] = useState('')
  const { sheet, err } = useSheet(image)
  const left = 2000 - d.response.length - (d.response ? 1 : 0)
  const include = (tail: string) =>
    tail ? [d.response, tail].filter(Boolean).join('\n') : d.response
  const epoch = useRef(0)
  useEffect(() => setPending(drawing || !!image || asking), [setPending, drawing, image, asking])
  function open(file: Blob | null) {
    ++epoch.current
    draw(false)
    picture(null)
    change('')
    say('')
    status('')
    if (!file) return
    if (
      !file.size ||
      file.size > 24 * 1024 * 1024 ||
      !['image/jpeg', 'image/png', 'image/webp'].includes(file.type)
    ) {
      say('请选择 24 MB 以内的 JPG、PNG 或 WebP 图片。')
      return
    }
    picture(file)
  }
  async function read() {
    if (!sheet || work) return
    const current = epoch.current
    status('正在本机识别…')
    say('')
    try {
      const value = await recognize(sheet, undefined, (m) => {
        if (current === epoch.current) status(m)
      })
      if (current !== epoch.current) return
      if (!value || value.length > 2000) throw Error()
      change(value)
      say('这是候选文字。数字、分数和负号请逐个核对，也可清空后只交图。')
    } catch {
      if (current === epoch.current) say('没有可用的识别结果。可在下方手动誊写，也可只附图。')
    } finally {
      if (current === epoch.current) status('')
    }
  }
  async function accept() {
    if (!sheet || work || disabled) return
    const current = epoch.current
    status('正在保存…')
    try {
      const image = await prepareImage(sheet.canvas)
      if (current !== epoch.current) return
      if (await attach(image, include(transcript.trim()))) open(null)
      else say('附图未保存，请检查空间和资料版本后重试。')
    } catch {
      if (current === epoch.current) say('未保存这张图。请换一张，或直接输入文字。')
    } finally {
      if (current === epoch.current) status('')
    }
  }
  return (
    <div className="inkpad-stack">
      <fieldset disabled={disabled} style={{ minWidth: 0, border: 0, padding: 0, margin: 0 }}>
        <AskHere
          purpose="answer"
          remaining={Math.max(0, left)}
          onPending={voice}
          write={(value) => update({ ...d, response: include(value), dictated: true })}
        />
      </fieldset>
      {d.dictated && <small>本次采用过口述，仍可在答案框修改。</small>}
      {d.artwork ? (
        <>
          <AnswerPhoto id={d.artwork} />
          <button
            className="link"
            disabled={disabled || asking}
            onClick={() => void attach(null, d.response)}
          >
            移除附图
          </button>
        </>
      ) : (
        <div className="row wrap">
          <button
            className="link"
            disabled={disabled || asking}
            onClick={() => {
              say('')
              draw(true)
            }}
          >
            手写推导
          </button>
          <button
            className="link"
            disabled={disabled || asking}
            onClick={() => input.current?.click()}
          >
            附解答图片
          </button>
          <input
            hidden
            ref={input}
            type="file"
            aria-label="选择解答图片"
            accept="image/png,image/jpeg,image/webp"
            onChange={(v) => {
              const file = v.currentTarget.files?.[0]
              v.currentTarget.value = ''
              if (file) open(file)
            }}
          />
        </div>
      )}
      {!image && info && <small role="status">{info}</small>}
      {d.detached && !d.artwork && <small>答卷中没有原附图，请重新选择图片或输入文字。</small>}
      {d.artwork && (
        <small>
          {canAnswerByPicture(e, d)
            ? '可只交图，对照材料自行核对。'
            : '挖空题请把核对过的原词填入答案框。'}{' '}
          附图仅留本机，此条暂停同步，其他设备保留此前的文字。
        </small>
      )}
      {drawing && <Drawing close={() => draw(false)} done={open} />}
      {image && (
        <Modal
          title="核对手写解答"
          onClose={() => {
            if (!disabled) open(null)
          }}
        >
          {sheet ? (
            <img
              src={sheet.url}
              alt="准备提交的手写解答"
              style={{ width: '100%', maxHeight: '30dvh', objectFit: 'contain' }}
            />
          ) : (
            <small>{err || '正在读取图片…'}</small>
          )}
          <small>
            附图仅供本人回看，不用于自动判分。附图不进备份，此条暂停同步，其他设备保留此前的文字。
          </small>
          <button
            className="link"
            disabled={!sheet || !!work || !!transcript || disabled}
            onClick={read}
          >
            试读图中文字
          </button>
          {work && <small role="status">{work}</small>}
          {!!info && <Banner>{info}</Banner>}
          <Input
            label="核对图中答案"
            value={transcript}
            set={change}
            optional
            multi={2}
            max={2000}
            placeholder="核对符号后，文字会追加到我的答案。"
          />
          {transcript.trim().length > Math.max(0, left) && (
            <small role="alert">超出作答长度，请缩短文字或清空后只附图。</small>
          )}
          <div className="row wrap">
            <button
              className="primary"
              disabled={
                !sheet || !!work || disabled || transcript.trim().length > Math.max(0, left)
              }
              onClick={accept}
            >
              附到本次作答
            </button>
            <button className="outline" disabled={disabled} onClick={() => open(null)}>
              不用这张图
            </button>
          </div>
        </Modal>
      )}
    </div>
  )
}
