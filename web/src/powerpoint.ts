import type { Proof } from './evidence.ts'
import vendor from '../../app/src/main/assets/research/pptx.vendor.js?url&no-inline'
import program from '../../app/src/main/assets/research/powerpoint.js?url&no-inline'

export const mime = 'application/vnd.openxmlformats-officedocument.presentationml.presentation'

// Keep the packaged library isolated from the app. It receives only the approved export.
export async function powerpoint(v: Proof, signal: AbortSignal): Promise<Blob> {
  const paper = {
    title: v.title,
    author: v.author,
    audience: v.audience,
    notes: v.alerts,
    citations: v.notes,
    parts: v.sheets.map((s) => ({
      number: s.number,
      title: s.title,
      lines: [
        s.text,
        ...s.refs,
        ...s.data,
        ...(s.reason ? ['差异与局限　' + s.reason] : []),
        ...s.alerts.map((x) => '核对　' + x),
      ],
      speech: s.speak,
      references: s.refs.map((x) => Number(/^\[(\d+)\]/.exec(x)?.[1])),
    })),
  }
  const limit = '演示较长，请分段导出。每份至多 120 页、6 MB。'
  if (JSON.stringify(paper).length > 96000) throw Error(limit)
  if (signal.aborted) throw Error('已取消导出')
  const worker = new Worker(program)
  let timer = 0
  let cancel: () => void = () => {}
  try {
    return await new Promise<Blob>((resolve, reject) => {
      cancel = () => reject(Error('已取消导出'))
      signal.addEventListener('abort', cancel, { once: true })
      timer = window.setTimeout(() => reject(Error('生成超时，请分段导出。')), 30000)
      const failed = () => reject(Error('未能生成 PowerPoint，请检查离线资源或使用报告。'))
      worker.onerror = failed
      worker.onmessageerror = failed
      worker.onmessage = ({ data }) => {
        if (data === 'limit') return reject(Error(limit))
        if (data === 'breaks') return reject(Error('请减少标题中的换行，再导出。'))
        if (!(data instanceof ArrayBuffer) || !data.byteLength || data.byteLength > 6 * 1024 * 1024)
          return failed()
        resolve(new Blob([data], { type: mime }))
      }
      worker.postMessage({ paper, vendor: new URL(vendor, document.baseURI).href })
    })
  } finally {
    signal.removeEventListener('abort', cancel)
    window.clearTimeout(timer)
    worker.terminate()
  }
}
