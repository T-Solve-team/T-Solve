import type { KnowledgeGapDetail } from '@/shared/api';
import { seedKnowledgeGaps } from './data';

/** Session-only fixture state of Knowledge gap topics; reset after every test (src/test/setup.ts). */
export const knowledgeGapStore = {
  gaps: seedKnowledgeGaps(),
};

/** Replaces the fixture topics (tests may set their own list). */
export function setKnowledgeGaps(rows: KnowledgeGapDetail[]): void {
  knowledgeGapStore.gaps = rows;
}

export function resetKnowledgeGapState(): void {
  knowledgeGapStore.gaps = seedKnowledgeGaps();
}
