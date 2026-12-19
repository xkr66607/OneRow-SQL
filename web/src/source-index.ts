import { z } from 'zod'

const small = z.string().trim().min(1).max(100)
export const conditions = ['校内许可', '免费公开', '需订阅', '条件未知'] as const
export const warnings = ['暂时打不开', '需登录', '发现付费', '仅有摘要', '内容已换版'] as const
export function safeAddress(url: string) {
  if (
    url.length > 380 ||
    !/^https:\/\/[a-z0-9-]+(?:\.[a-z0-9-]+)*\.[a-z]{2,24}(?:\/[a-z0-9_.~/-]*)?$/i.test(url)
  )
    return false
  try {
    const host = new URL(url).hostname
    return (
      !host.endsWith('.local') &&
      !host.endsWith('.localhost') &&
      !host.startsWith('xn--') &&
      !host.includes('.xn--')
    )
  } catch {
    return false
  }
}
export const schoolLink = z.object({
  id: z.uuid(),
  title: small,
  scope: small,
  book: z.string().max(40),
  url: z.string().refine(safeAddress),
  stamp: z.string().max(10),
  price: z.enum(conditions),
  language: z.enum(['中文', '英文', '其他']),
})
export const resourceIndex = z
  .object({
    links: z.array(schoolLink).max(120),
    pins: z.array(z.string().max(80)).max(350),
    flags: z
      .array(
        z.object({ id: z.string().max(80), label: z.enum(warnings), stamp: z.string().max(10) }),
      )
      .max(180),
  })
  .refine(
    (x) =>
      new Set(x.links.map((l) => l.url)).size === x.links.length &&
      new Set(x.links.map((l) => l.id)).size === x.links.length,
  )
export type ResourceIndex = z.infer<typeof resourceIndex>
export type SchoolLink = z.infer<typeof schoolLink>
export const blankIndex = (): ResourceIndex => ({ links: [], pins: [], flags: [] })
export function saveLink(d: ResourceIndex, x: SchoolLink): ResourceIndex {
  const url = new URL(x.url).href
  if (!safeAddress(x.url) || d.links.some((y) => y.url === url))
    throw Error('请检查地址，可能已收录。')
  return resourceIndex.parse({ ...d, links: [{ ...x, url }, ...d.links] })
}
export function markLink(
  d: ResourceIndex,
  id: string,
  label?: (typeof warnings)[number],
  date = new Date(),
) {
  const rest = d.flags.filter((f) => f.id !== id)
  return {
    ...d,
    flags: label
      ? [
          {
            id,
            label,
            stamp: [
              date.getFullYear(),
              String(date.getMonth() + 1).padStart(2, '0'),
              String(date.getDate()).padStart(2, '0'),
            ].join('-'),
          },
          ...rest,
        ]
      : rest,
  }
}
export function unlistLink(d: ResourceIndex, id: string) {
  return {
    ...markLink(d, id),
    links: d.links.filter((x) => x.id !== id),
    pins: d.pins.filter((x) => x !== id),
  }
}
