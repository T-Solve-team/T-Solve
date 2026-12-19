import { keepPreviousData } from '@tanstack/react-query';
import {
  useGetSuggestionResult,
  useGetSuggestionResultProjects,
  useGetSuggestionResults,
  type GetSuggestionResultsParams,
} from '@/shared/api';

export function useSuggestionHistory(params: GetSuggestionResultsParams, enabled: boolean) {
  return useGetSuggestionResults(params, { query: { enabled, placeholderData: keepPreviousData } });
}

export function useHistoryProjects() {
  return useGetSuggestionResultProjects();
}

export function useSuggestionResult(issueKey: string) {
  return useGetSuggestionResult(issueKey, { query: { enabled: Boolean(issueKey), retry: false } });
}
