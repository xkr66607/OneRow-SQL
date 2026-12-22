import { courseNames, type Entry } from './model.ts'
import { compact, discover } from './recall.ts'

export const colors = [
  ['蓝色', '#4672cb'],
  ['绿色', '#34935b'],
  ['红色', '#da4f42'],
  ['橙色', '#dc7a33'],
  ['黄色', '#dec137'],
  ['青色', '#22a6af'],
  ['紫色', '#8e57bf'],
  ['粉色', '#e3689f'],
  ['黑色', '#31373d'],
  ['灰色', '#8a8c8b'],
  ['白色', '#fdfdfc'],
] as const
export const side = 32
export function shade(r: number, g: number, b: number) {
  const hi = Math.max(r, g, b),
    d = hi - Math.min(r, g, b)
  if (hi <= 38) return 8
  if (d < 18 || d * 6 < hi) return hi >= 220 ? 10 : hi < 85 ? 8 : 9
  const angle = 60 * (hi === r ? (g - b) / d : hi === g ? 2 + (b - r) / d : 4 + (r - g) / d)
  const h = angle < 0 ? angle + 360 : angle
  if (h < 16 || h >= 345) return 2
  if (h < 42) return 3
  if (h < 70) return 4
  if (h < 163) return 1
  if (h < 194) return 5
  if (h < 256) return 0
  return h < 298 ? 6 : 7
}
// Approximate background using both the outer strip and the centre. Do not mistake a thin frame for a solid slide.
export function measure(rgba: Uint8ClampedArray) {
  if (rgba.length !== side * side * 4) throw Error('取样尺寸异常')
  const counts = colors.map(() => 0),
    edges = colors.map(() => 0)
  const n = side * side,
    m = n - (side - 6) ** 2
  for (let i = 0; i < n; i++) {
    const j = i * 4,
      a = rgba[j + 3],
      rgb = (offset: number) => 255 - Math.round(((255 - rgba[j + offset]) * a) / 255)
    const hue = shade(rgb(0), rgb(1), rgb(2))
    counts[hue]++
    const x = i % side,
      y = Math.floor(i / side)
    if (x < 3 || y < 3 || x >= side - 3 || y >= side - 3) edges[hue]++
  }
  return counts.map((v, i) => {
    const area = Math.round((v * 100) / n),
      border = Math.round((edges[i] * 100) / m)
    const ground = area >= 34 && border >= 55 && (v - edges[i]) * 5 >= n - m
    return { area, border, ground, score: (ground ? 300 : 0) + area * 2 + border }
  })
}
export function acceptsPicture(e: Entry, course: string, from: number, until: number) {
  return (
    discover(e) &&
    e.media?.kind === 'image' &&
    e.created >= from &&
    e.created < until &&
    courseNames(e).some((n) => compact(n).includes(compact(course)))
  )
}
export function linkCourse(e: Entry, raw: string, remove = false) {
  const value = raw.trim(),
    key = compact(value)
  if (remove) {
    const kept = e.courseLinks?.filter((n) => compact(n) !== key)
    return { ...e, courseLinks: kept?.length ? kept : undefined }
  }
  if (
    !discover(e) ||
    !key ||
    value.length > 48 ||
    courseNames(e).some((n) => compact(n) === key) ||
    (e.courseLinks?.length ?? 0) >= 12
  )
    throw Error('请换一个未关联的课程名，最多关联 12 门。')
  return { ...e, courseLinks: [...(e.courseLinks ?? []), value] }
}
