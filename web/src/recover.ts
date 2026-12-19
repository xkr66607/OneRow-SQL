// Keep independently edited records side by side. Unknown versions of a
// deleted parent cannot be reintroduced under a new ID by the importer.
export function recover<T extends { id: string; recovered?: string }>(
  local: T[],
  removed: string[],
  incoming: T[],
) {
  const existing = new Map(local.map((x) => [x.id, x]))
  const blocked = new Set(removed),
    out = [...local]
  const canon = (a: T) =>
    JSON.stringify({ ...a, id: '', recovered: '' }, (_, v) =>
      v && typeof v === 'object' && !Array.isArray(v)
        ? Object.fromEntries(Object.entries(v).sort(([a], [b]) => a.localeCompare(b)))
        : v,
    )
  const same = (a: T, b: T) => canon(a) === canon(b)
  for (const row of incoming) {
    if (blocked.has(row.id) || (row.recovered && blocked.has(row.recovered))) continue
    const old = existing.get(row.id)
    const parent = row.recovered ?? row.id
    if (old && same(old, row)) continue
    if ((old || row.recovered) && out.some((x) => (x.recovered ?? x.id) === parent && same(x, row)))
      continue
    out.push(old ? { ...row, id: crypto.randomUUID(), recovered: parent } : row)
  }
  return out
}
