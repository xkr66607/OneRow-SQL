import type { Rect } from './model.ts'

export type BoardSampling = { scale?: number; invert: boolean; lines?: number }

// Estimate line height only when the background is mostly uniform and distinct
// horizontal ink bands are visible. Never rewrite the saved frame or its crop.
export function scanLines(
  gray: Uint8Array,
  width: number,
  height: number,
  ratio: number,
): BoardSampling {
  const fallback = { invert: false }
  if (width < 20 || height < 12 || ratio <= 0 || width * height !== gray.length) return fallback
  const hist = new Uint32Array(256)
  for (const v of gray) hist[v]++
  let median = 0,
    total = 0
  while (median < 255 && (total += hist[median]) < gray.length / 2) median++
  if (median >= 100 && median <= 155) return fallback
  const background = hist.slice(Math.max(0, median - 28), median + 29).reduce((n, x) => n + x, 0)
  if (background < gray.length * 0.65) return fallback
  const invert = median < 100
  const bands: number[] = []
  let start = -1,
    last = -1
  for (let y = 0; y < height + 2; y++) {
    let ink = 0
    if (y < height) {
      for (let x = 0; x < width; x++) {
        const delta = gray[y * width + x] - median
        if ((invert ? delta : -delta) > 64) ink++
      }
    }
    if (ink >= Math.max(2, width / 200) && ink < width * 0.85) {
      if (start < 0) start = y
      last = y
    } else if (start >= 0 && y - last >= 2) {
      if (last - start >= 3) bands.push(last - start + 1)
      start = -1
    }
  }
  if (!bands.length) return fallback
  bands.sort((a, b) => a - b)
  const span = bands[Math.floor((bands.length - 1) / 2)]
  // Dense photos and highly uneven text keep normal OCR sizing.
  if (span > height * 0.9 || bands.at(-1)! > span * 2) return { invert }
  return { invert, scale: Math.max(0.5, (36 * ratio) / span), lines: bands.length }
}

export function boardSampling(source: HTMLCanvasElement, box?: Rect): BoardSampling {
  const w = source.width * (box?.w ?? 1)
  const h = source.height * (box?.h ?? 1)
  const ratio = Math.min(1, 480 / Math.max(w, h))
  const small = document.createElement('canvas')
  small.width = Math.max(1, Math.round(w * ratio))
  small.height = Math.max(1, Math.round(h * ratio))
  const ctx = small.getContext('2d')!
  ctx.drawImage(
    source,
    source.width * (box?.x ?? 0),
    source.height * (box?.y ?? 0),
    w,
    h,
    0,
    0,
    small.width,
    small.height,
  )
  const rgba = ctx.getImageData(0, 0, small.width, small.height).data
  const gray = new Uint8Array(small.width * small.height)
  for (let i = 0; i < gray.length; i++)
    gray[i] = (rgba[i * 4] * 3 + rgba[i * 4 + 1] * 6 + rgba[i * 4 + 2]) / 10
  return scanLines(gray, small.width, small.height, ratio)
}
