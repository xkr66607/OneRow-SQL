import type { Edition } from './edition.ts'
const resource = (path: string) => new URL('./pack/' + path, document.baseURI).href

export async function bookFile(
  file: File,
  signal: AbortSignal,
  show: (p: number, total: number) => void,
): Promise<{ raw: string; kind: Edition['kind'] }> {
  if (file.size > 24 * 1024 * 1024)
    throw Error('单份文件最多 24 MiB。建议分卷或先从原软件导出文本。')
  const data = new Uint8Array(await file.arrayBuffer())
  signal.throwIfAborted()
  if (!data.subarray(0, 5).every((v, i) => v === [37, 80, 68, 70, 45][i]) || data.length < 5) {
    if (file.size > 3200000 || file.name.toLowerCase().endsWith('.pdf'))
      throw Error('文件可能损坏，或文本超过 80 万字。')
    let raw: string
    try {
      raw = new TextDecoder('utf8', { fatal: true }).decode(data).replace(/\r\n?/g, '\n')
    } catch {
      throw Error('请先另存为 UTF-8 文本。')
    }
    if (raw.length > 800000 || raw.includes('\0')) throw Error('只接受 80 万字内的 UTF-8 文本。')
    return { raw, kind: '文本' }
  }
  const pdf = await import('pdfjs-dist/legacy/build/pdf.mjs')
  const { default: worker } = await import('pdfjs-dist/legacy/build/pdf.worker.min.mjs?url')
  pdf.GlobalWorkerOptions.workerSrc = worker
  const task = pdf.getDocument({
    data,
    cMapUrl: resource('cmaps/'),
    cMapPacked: true,
    iccUrl: resource('iccs/'),
    standardFontDataUrl: resource('standard_fonts/'),
    wasmUrl: resource('wasm/'),
    enableXfa: false,
    stopAtErrors: true,
  })
  try {
    const doc = await task.promise
    if (doc.numPages > 3000) throw Error('请分卷，每份不超过 3000 页。')
    const pages: string[] = []
    let total = 0
    for (let i = 1; i <= doc.numPages; i++) {
      signal.throwIfAborted()
      show(i, doc.numPages)
      const page = await doc.getPage(i)
      const content = await page.getTextContent()
      const raw = content.items
        .map((x) => ('str' in x ? x.str + (x.hasEOL ? '\n' : '') : ''))
        .join('')
        .replaceAll('\f', ' ')
        .trim()
      total += raw.length + Number(i > 1)
      if (total > 800000) throw Error('文字层超过 80 万字，请分卷。')
      pages.push(raw)
      page.cleanup()
    }
    if (!pages.some(Boolean))
      throw Error('这份 PDF 没有文字层。可先从新建疑问中识别扫描页，再校正文字。')
    return { raw: pages.join('\f'), kind: 'PDF 文字层' }
  } finally {
    await task.destroy()
  }
}
