export function matchingBases(text: string, context?: string): boolean
export function contrastCase(
  text: string,
  context?: string,
  round?: number,
): { next: string; reference: string; focus: string } | null
