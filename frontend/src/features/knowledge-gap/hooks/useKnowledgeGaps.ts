import { keepPreviousData } from '@tanstack/react-query';
import {
  useListKnowledgeGapDepartments,
  useListKnowledgeGaps,
  type ListKnowledgeGapsParams,
} from '@/shared/api';

/** One page of Knowledge gaps matching the active filters (AC-010.2, AC-010.3). */
export function useKnowledgeGaps(params: ListKnowledgeGapsParams) {
  return useListKnowledgeGaps(params, {
    query: {
      placeholderData: keepPreviousData, // keep rows visible while a filter or page reloads
    },
  });
}

/** Departments the signed-in user may filter Knowledge gaps by (AC-003.7, AC-010.3). */
export function useKnowledgeGapDepartments() {
  return useListKnowledgeGapDepartments();
}
