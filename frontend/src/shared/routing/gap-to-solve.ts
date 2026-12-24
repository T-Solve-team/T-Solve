/**
 * The Knowledge gap a new Solution answers, handed from the gap's page to Manual entry in the history state: its texts
 * are the users' own words, so they stay out of the address (knowledge-gap AC-010.11).
 */
export type GapToSolve = { id: string; title: string; example: string };

export function parseGapToSolve(state: unknown): GapToSolve | null {
  if (typeof state !== 'object' || state === null || !('gapToSolve' in state)) return null;
  const gap = state.gapToSolve as Partial<GapToSolve> | null;
  return typeof gap?.id === 'string' &&
    typeof gap.title === 'string' &&
    typeof gap.example === 'string'
    ? { id: gap.id, title: gap.title, example: gap.example }
    : null;
}
