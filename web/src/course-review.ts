import type { Answer, Rating, Sheet } from './workbook.ts'

// Match the published snapshot, never just the lesson number or a reused item key.
export function courseAdvisory(s: Sheet, r: Answer) {
  if (
    s.course === 'calculus' &&
    s.version === '2026.12.21.1' &&
    r.lesson === '12.3' &&
    r.key === 't:12.3' &&
    r.question === '交卷前，为 Σₙ₌₁^∞ xⁿ/n 选择包含全部收敛点的区间。'
  ) {
    const exempt =
      r.status === 'no' && r.pick === 2 && r.chosen === '[−1,1]' && r.right === '[−1,1)'
    return {
      title: exempt ? '旧题有歧义 · 暂不计分' : '旧题措辞已修订',
      detail:
        '原题问“包含”，[−1,1) 与 [−1,1] 都符合。−1 处交错收敛，1 处发散，所以只有 [−1,1) 恰好是收敛域。' +
        (exempt ? '本题不扣分，不自动列为错题或弱项。手动安排仍保留。' : ''),
      exempt,
      edition: '2026.12.23.1',
    }
  }
  if (
    s.course === 'structures' &&
    s.version === '2026.12.1' &&
    r.lesson === '10.1' &&
    r.key === 'v:10.1' &&
    r.question === '升序 n 项且始终用首项作枢轴，两侧会如何分裂？说明一次稳妥的改进及其局限。'
  ) {
    return {
      title: '原解析缺少前提',
      detail:
        '有重复值，三路划分可一次取走多个等值项。即使初始严格递增，也要保证以后每轮的首项仍是最小值，才能连续推出两侧为 0 和 n−1。如果你指出条件不足，可以据此调整自评。',
      exempt: false,
      edition: '2026.12.23.1',
    }
  }
}

export type ReviewTarget = { sheet: Sheet; r: Answer; rating?: Rating }
export function needsPractice(r: Answer, m?: Rating) {
  return r.status === 'no' || m?.rating === 'again' || m?.rating === 'partial'
}

// A later attempt on an unrelated item from the same lesson can't resolve this one.
export function matchesRetry(target: ReviewTarget, edition: string, question: string) {
  const { sheet, r } = target
  return r.question === question || courseAdvisory(sheet, r)?.edition === edition
}
