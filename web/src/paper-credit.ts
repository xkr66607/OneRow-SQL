import type { Library } from './model.ts'
import type { Link, Work } from './trail.ts'
import type { Project } from './studio.ts'
import { paperReview } from './evidence.ts'

export type PaperLink = Link & {
  number: number
  edition: number
  references: number
  origins: number
  measured: boolean
}

export function researchLinks(p: Project, entries: Library['entries']): PaperLink[] {
  if (p.kind !== 'research' || p.archived || p.needsCheck || !p.dossier) return []
  const d = p.dossier
  const v = d.versions.at(-1)
  if (!v) return []
  // Compare against the last published version, not unsaved notes. Independent
  // paragraphs retain their original reference when a different one is revised.
  const review = paperReview(p, entries, d, v.draft)
  if (review.errors.length) return []
  return review.byPart.flatMap((x) => {
    if (x.issues.length || (!x.linked.length && !x.run)) return []
    const part = x.part
    let first = d.versions.length - 1
    while (first > 0) {
      const prior = d.versions[first - 1].draft.paragraphs.find((a) => a.id === part.id)
      if (JSON.stringify(part) !== JSON.stringify(prior)) break
      first--
    }
    const edition = first + 1
    const number = d.versions[first].draft.paragraphs.findIndex((a) => a.id === part.id) + 1
    const references = x.linked.length
    return [
      {
        ref: {
          id: part.id,
          kind: '研究段' as const,
          version: [p.id, edition, d.versions[first].at].join('/'),
        },
        label: '研究写作 · 第 ' + edition + ' 版第 ' + number + ' 段',
        route: 'manuscript/' + p.id + '/6',
        info: references + ' 项引用 · ' + x.evidence + ' 个已标出处' + (x.run ? ' · 一组实测' : ''),
        number,
        edition,
        references,
        origins: x.evidence,
        measured: !!x.run,
      },
    ]
  })
}

export const rolesFor = (item: PaperLink) => [
  ...(item.references ? ['梳理引用关系', '核对上游出处'] : []),
  ...(item.measured ? ['整理实测数据'] : []),
  '撰写研究段落',
  '复核段落局限',
]

// Only a fixed role and numeric indicators enter a new record. No author,
// manuscript, interview, title, research question, data row or speaker note.
export function paperCredit(
  item: PaperLink,
  role: string,
  help: Work['help'],
  term: string,
  at = Date.now(),
): Work {
  if (!rolesFor(item).includes(role) || help === '仅观摩') throw Error('请核对本人贡献。')
  return {
    id: crypto.randomUUID(),
    term,
    title: item.label,
    skill: '研究写作',
    role,
    review: item.info + '。仅记录本人参与，不证明结论成立。',
    help,
    by: '本人',
    at,
    updated: at,
    ref: item.ref,
    revoked: false,
    retained: false,
    imported: false,
  }
}
