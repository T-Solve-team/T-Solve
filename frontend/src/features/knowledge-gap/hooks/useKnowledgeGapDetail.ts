import { useGetKnowledgeGap } from '@/shared/api';

/** One Knowledge gap with its 5 newest examples and link history (AC-003.5, AC-010.4). */
export function useKnowledgeGapDetail(gapId: string) {
  return useGetKnowledgeGap(gapId, {
    query: { enabled: gapId !== '' },
  });
}
