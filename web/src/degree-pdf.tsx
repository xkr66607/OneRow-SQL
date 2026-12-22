import { useEffect, useRef, useState } from 'react'
import { type DegreeProof, pdfVersion, sourcePage } from './degree.ts'
import { Input, Modal, Banner } from './ui.tsx'
import { renderPage } from './media.tsx'

type Props = {
  title: string
  sheet: DegreeProof['sheet']
  row: number
  line: string
  source: string
  reference?: DegreeProof
  change: (value?: DegreeProof) => Promise<void>
  close: () => void
}
type Preview = { url: string; pages: number; proof: DegreeProof }
export function DegreePdf({ title, line, source, sheet, row, reference, change, close }: Props) {
  const [text, set] = useState(String(reference?.page || sourcePage(source)))
  const [preview, show] = useState<Preview>()
  const [busy, wait] = useState(false)
  const [error, say] = useState('')
  const [zoom, enlarge] = useState(false)
  const active = useRef(0)
  const current = useRef('')
  function clear() {
    active.current++
    if (current.current) URL.revokeObjectURL(current.current)
    current.current = ''
  }
  useEffect(() => {
    function hide() {
      if (!document.hidden) return
      clear()
      show(undefined)
      wait(false)
    }
    document.addEventListener('visibilitychange', hide)
    return () => {
      document.removeEventListener('visibilitychange', hide)
      clear()
    }
  }, [])
  const page = Number(text)
  const valid = /^[1-9]\d{0,3}$/.test(text)
  async function read(file?: File) {
    if (!file || !valid || busy) return
    clear()
    show(undefined)
    enlarge(false)
    say('')
    wait(true)
    const request = active.current
    try {
      if (file.size > 24 * 1024 * 1024) {
        say('请选择 24 MiB 以内的 PDF 原件。')
        return
      }
      const bytes = await file.arrayBuffer()
      const version = await pdfVersion(bytes)
      if (request !== active.current) return
      if (reference && reference.version !== version) {
        say('原件版本不一致，未打开。请重选原文件，或先解除旧关联再核对新版。')
        return
      }
      const p = await renderPage(new Blob([bytes], { type: 'application/pdf' }), page)
      if (request !== active.current) {
        URL.revokeObjectURL(p.url)
        return
      }
      current.current = p.url
      show({ url: p.url, pages: p.pages, proof: { sheet, row, version, page } })
    } catch {
      if (request === active.current)
        say('无法核对，请检查文件授权、PDF 格式及页码范围。未替换原关联。')
    } finally {
      if (request === active.current) wait(false)
    }
  }
  return (
    <Modal title={title + ' · 对照原件'} wide onClose={close}>
      <div className="stack degree-pdf">
        <p>{line}</p>
        <small>
          请选有权使用的本地 PDF 原件，最多 24
          MiB。按文件实际页序计数，封面算第一页。仅在本次打开时读取，不保存文件或路径。标记核对后，页码和版本摘要会随加密方案同步。
        </small>
        {reference ? (
          <strong>已记住文件第 {reference.page} 页 · 需重新选择原件</strong>
        ) : (
          <Input
            label="原件文件页"
            value={text}
            max={4}
            set={(s) => {
              clear()
              show(undefined)
              wait(false)
              say('')
              set(s)
            }}
          />
        )}
        {!valid && <small>请填 1 到 9999 的整数页码。</small>}
        <label className="field">
          选择本机 PDF 核对
          <input
            type="file"
            aria-label="选择本机 PDF 核对"
            accept="application/pdf,.pdf"
            disabled={busy || !valid}
            onChange={(e) => {
              void read(e.currentTarget.files?.[0])
              e.currentTarget.value = ''
            }}
          />
        </label>
        {busy && <p role="status">正在核对文件版本与页码…</p>}
        {error && <Banner tone="warn">{error}</Banner>}
        {preview && (
          <>
            <strong>
              {reference ? '文件与上次核对的版本一致' : '首次打开，请本人逐项核对'} · 文件页{' '}
              {preview.proof.page} / {preview.pages}
            </strong>
            <button className="link" onClick={() => enlarge(!zoom)}>
              {zoom ? '适合宽度' : '放大原页'}
            </button>
            <div className="degree-proof-image">
              <img
                className={zoom ? 'magnified' : ''}
                src={preview.url}
                alt={'核对原件文件页 ' + preview.proof.page}
              />
            </div>
            {!reference && (
              <button className="primary" onClick={() => change(preview.proof)}>
                本人已核对，记住此版和页码
              </button>
            )}
          </>
        )}
        <small>
          匹配只说明文件字节一致，学籍与认定仍以校方为准。文件不再可用时，解除关联即可保留手填记录。
        </small>
        {reference && (
          <button
            className="link"
            onClick={() => {
              if (confirm('解除原件关联？仅移除本行的文件摘要和页码，导入文本保持不变。'))
                void change()
            }}
          >
            解除本行 PDF 关联
          </button>
        )}
      </div>
    </Modal>
  )
}
