// Coordinates are local to the exercise: x to the right, y towards the front, z upwards.
// A height h denotes h stacked unit cubes with no floating voxels.
export type ViewName = '主视' | '左视' | '俯视'
export const views: ViewName[] = ['主视', '左视', '俯视']
export type Grid = number[][]
export type Drawing = {
  name: string
  code: string
  matrix: Grid
  view: ViewName
  projection: Record<ViewName, string>
}
export const sideOrder = (v: ViewName) =>
  v === '主视' ? '左 → 右' : v === '左视' ? '后 → 前' : '后 ↓ 前'

export function projections(h: Grid): Record<ViewName, string> {
  return {
    主视: h[0].map((_, x) => Math.max(...h.map((row) => row[x]))).join(''),
    左视: h.map((row) => Math.max(...row)).join(''),
    俯视: h.map((row) => row.map((v) => (v > 0 ? '1' : '0')).join('')).join('/'),
  }
}

export function parseDrawing(q: string): Drawing | undefined {
  const parts =
    /^([^。]{1,30})。无悬空的单位方块，柱高从后到前为 ([0-3]{4}\/[0-3]{4}\/[0-3]{4})，每排四列从左向右。(主视|左视|俯视)图/u.exec(
      q,
    )
  if (!parts) return
  const [, name, code, v] = parts
  const matrix = code.split('/').map((r) => [...r].map(Number))
  const view = v as ViewName
  return { name, code, view, matrix, projection: projections(matrix) }
}

export function validDrawing(d: Drawing, answers?: string[], expected?: number) {
  if (!answers || answers.length !== 4 || new Set(answers).size !== 4) return false
  const mask =
    d.view === '主视'
      ? /^[0-3]{4}$/
      : d.view === '左视'
        ? /^[0-3]{3}$/
        : /^[01]{4}\/[01]{4}\/[01]{4}$/
  if (!answers.every((row) => mask.test(row))) return false
  const geometric = projections(d.matrix)[d.view]
  return expected !== undefined && answers[expected] === geometric
}

export function viewCells(v: ViewName, answer: string): Grid {
  if (v === '俯视') return answer.split('/').map((s) => [...s].map(Number))
  return [3, 2, 1].map((z) => [...answer].map((n) => Number(Number(n) >= z)))
}

export function traceRay(d: Drawing, k: number) {
  const top = d.view === '俯视'
  const range = top ? 12 : d.view === '主视' ? 4 : 3
  const index = ((k % range) + range) % range
  const x = top ? index % 4 : index,
    y = top ? Math.floor(index / 4) : index
  const cells = top
    ? [d.matrix[y][x]]
    : d.view === '主视'
      ? d.matrix.map((row) => row[x])
      : d.matrix[y]
  const label = top
    ? '第 ' + (y + 1) + ' 排第 ' + (x + 1) + ' 列'
    : d.view === '主视'
      ? '第 ' + (x + 1) + ' 列'
      : '第 ' + (y + 1) + ' 排'
  const value = top ? Number(cells[0] > 0) : Math.max(...cells)
  const hint = top
    ? '柱高 ' + cells[0] + '，俯视' + (value ? '有方块' : '留空')
    : '沿线柱高 ' + cells.join('、') + '，投影高度 ' + value
  return {
    index,
    range,
    label,
    hint,
    value,
    match: (u: number, w: number) =>
      top ? u === x && w === y : d.view === '主视' ? u === x : w === y,
  }
}

type XY = [number, number]
type Face = { poly: XY[]; tone: 'top' | 'front' | 'side' | 'floor'; selected: boolean }
export type Scene = { ground: Face[]; faces: Face[]; anchors: { position: XY; label: string }[] }
export function renderStacks(d: Drawing, step: number, high: boolean, focus = -1): Scene {
  const angle = ((35 + 45 * step) * Math.PI) / 180
  const tilt = ((high ? 59 : 29) * Math.PI) / 180
  const sin = Math.sin(angle),
    cos = Math.cos(angle),
    up = Math.sin(tilt),
    depth = Math.cos(tilt)
  const selected = focus < 0 ? () => false : traceRay(d, focus).match
  function at(x: number, y: number, z: number): XY {
    const dx = x - 2,
      dy = y - 1.5
    return [
      160 + 36 * (dx * cos + dy * sin),
      116 + 36 * ((-dx * sin + dy * cos) * up - (z - 1.5) * depth),
    ]
  }
  const cubes: { x: number; y: number; z: number; order: number }[] = []
  const dx = -sin > 0 ? 1 : -1,
    dy = cos > 0 ? 1 : -1
  const ground: Face[] = [],
    faces: Face[] = []
  for (let y = 0; y < 3; y++)
    for (let x = 0; x < 4; x++) {
      ground.push({
        tone: 'floor',
        selected: selected(x, y),
        poly: [at(x, y, 0), at(x + 1, y, 0), at(x + 1, y + 1, 0), at(x, y + 1, 0)],
      })
      for (let z = 0; z < d.matrix[y][x]; z++)
        cubes.push({ x, y, z, order: (-sin * x + cos * y) * depth + z * up })
    }
  cubes.sort((a, b) => a.order - b.order)
  for (const { x, y, z } of cubes) {
    const u = x + (dx > 0 ? 1 : 0),
      v = y + (dy > 0 ? 1 : 0)
    const add = (tone: Face['tone'], poly: XY[]) =>
      faces.push({ tone, poly, selected: selected(x, y) })
    if ((d.matrix[y][x + dx] ?? 0) <= z)
      add('side', [at(u, y, z), at(u, y + 1, z), at(u, y + 1, z + 1), at(u, y, z + 1)])
    if ((d.matrix[y + dy]?.[x] ?? 0) <= z)
      add('front', [at(x, v, z), at(x + 1, v, z), at(x + 1, v, z + 1), at(x, v, z + 1)])
    if (d.matrix[y][x] === z + 1)
      add('top', [
        at(x, y, z + 1),
        at(x + 1, y, z + 1),
        at(x + 1, y + 1, z + 1),
        at(x, y + 1, z + 1),
      ])
  }
  const anchors = [
    { position: at(dx < 0 ? -0.52 : 4.52, 1.5, 0), label: dx < 0 ? '左' : '右' },
    { position: at(2, dy > 0 ? 3.53 : -0.53, 0), label: dy > 0 ? '前' : '后' },
  ]
  return { ground, faces, anchors }
}
