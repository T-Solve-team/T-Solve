import { delay, type HttpHandler } from 'msw';
import type {
  SolutionFilterOptions,
  TicketDepartment,
  TicketProject,
  TicketSearchResult,
  TicketSearchResultStatus,
  TicketSummary,
} from '@/shared/api';
import { getSearchTicketsMockHandler } from '@/shared/api/generated/search/search.msw';
import {
  getGetSolutionFilterOptionsMockHandler,
  getGetTicketsMockHandler,
} from '@/shared/api/generated/tickets/tickets.msw';
import { MOCK_DELAY_MS } from '@/shared/api/mocks';
import { getDevUser } from '@/shared/auth';
import { parseSort } from '@/shared/lib';
import { MOCK_SOLUTIONS, type MockSolution } from './search-data';

const byUpdatedAt = (t: MockSolution) => t.updatedAt;

/** Sort keys of the Solutions table (spec AC-001.8); missing values sort first. */
const SORT_VALUE: Record<string, (t: MockSolution) => string> = {
  sourceTicketId: (t) => t.sourceTicketId,
  title: (t) => t.title,
  project: (t) => t.project.name,
  reviewDueDate: (t) => t.reviewDueDate ?? '',
  updatedAt: byUpdatedAt,
};

function isSearchableStatus(status: MockSolution['status']): status is TicketSearchResultStatus {
  return status === 'PUBLISHED' || status === 'NEEDS_UPDATE';
}

function matchesCommonFilters(t: MockSolution, params: URLSearchParams): boolean {
  const departmentId = params.get('departmentId');
  const projectId = params.get('projectId');
  const source = params.get('source');
  const status = params.get('status');
  const scope = params.get('scope');
  const mine = params.get('mine') === 'true';
  const currentUser = mine ? getDevUser() : null;
  return (
    (!departmentId || t.department.departmentId === departmentId) &&
    (!projectId || t.project.projectId === projectId) &&
    (!source || t.source === source) &&
    (!status || t.status === status) &&
    (!scope || t.solutionScope === scope) &&
    (!mine || (currentUser !== null && t.writer === currentUser))
  );
}

/** Filters of GET /api/v1/tickets (spec AC-004.2). */
function filteredList(url: URL): MockSolution[] {
  const params = url.searchParams;
  const keyword = params.get('keyword')?.trim().toLowerCase();
  return MOCK_SOLUTIONS.filter(
    (t) =>
      (!keyword ||
        [t.sourceTicketId, t.title, t.excerpt, t.solution].some((text) =>
          text.toLowerCase().includes(keyword),
        )) &&
      matchesCommonFilters(t, params),
  );
}

function sortedList(tickets: MockSolution[], url: URL): MockSolution[] {
  const sort = parseSort(url.searchParams.get('sort')) ?? { field: 'updatedAt', order: 'desc' };
  const value = SORT_VALUE[sort.field] ?? byUpdatedAt;
  const direction = sort.order === 'asc' ? 1 : -1;
  return [...tickets].sort(
    (a, b) => value(a).localeCompare(value(b)) * direction || a.ticketId.localeCompare(b.ticketId),
  );
}

/** Query (title or Solution text, any case), filters of AC-004.2 and Resolved days (spec AC-004.3). */
function matchingSearch(url: URL): MockSolution[] {
  const params = url.searchParams;
  const q = params.get('q')?.trim().toLowerCase() ?? '';
  const from = params.get('resolvedFrom');
  const to = params.get('resolvedTo');
  return MOCK_SOLUTIONS.filter((t) => {
    if (!isSearchableStatus(t.status)) return false;
    const day = t.resolvedAt?.slice(0, 10); // same day in Vietnam time (search-data.ts)
    return (
      [t.title, t.excerpt, t.solution].some((text) => text.toLowerCase().includes(q)) &&
      matchesCommonFilters(t, params) &&
      (!from || (day !== undefined && day >= from)) &&
      (!to || (day !== undefined && day <= to))
    );
  });
}

function paging(url: URL): { page: number; size: number } {
  // Like the real API: a negative page or size is the first page of 20 (BUG-062).
  const size = Math.max(0, Number(url.searchParams.get('size'))) || 20;
  const page = Math.max(0, Number(url.searchParams.get('page'))) || 0;
  return { page, size };
}

function toSummary({
  excerpt: _excerpt,
  solution: _solution,
  resolvedAt: _resolvedAt,
  writer: _writer,
  ...summary
}: MockSolution): TicketSummary {
  return summary;
}

function toSearchResult(t: MockSolution): TicketSearchResult {
  const status: TicketSearchResultStatus =
    t.status === 'NEEDS_UPDATE' ? 'NEEDS_UPDATE' : 'PUBLISHED';
  return {
    ticketId: t.ticketId,
    title: t.title,
    project: t.project,
    department: t.department,
    status,
    solutionScope: t.solutionScope,
    excerpt: t.excerpt,
    helpfulRate: t.helpfulRate,
    ratingCount: t.ratingCount,
    resolvedAt: t.resolvedAt,
  };
}

function buildFilterOptions(): SolutionFilterOptions {
  const projectMap = new Map<string, TicketProject>();
  const departmentMap = new Map<string, TicketDepartment>();
  for (const t of MOCK_SOLUTIONS) {
    projectMap.set(t.project.projectId, t.project);
    departmentMap.set(t.department.departmentId, t.department);
  }
  return {
    projects: [...projectMap.values()].sort((a, b) => a.name.localeCompare(b.name)),
    departments: [...departmentMap.values()].sort((a, b) => a.name.localeCompare(b.name)),
  };
}

/**
 * MSW mock handlers of the "search" feature (guideline 10 §5). Hand-written handlers with realistic data go here;
 * endpoints without one fall back to orval's generated fake-data handlers (src/mocks/handlers.ts).
 */
export const handlers: HttpHandler[] = [
  getGetTicketsMockHandler(async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const url = new URL(request.url);
    const { page, size } = paging(url);
    const all = sortedList(filteredList(url), url);
    return {
      content: all.slice(page * size, page * size + size).map(toSummary),
      page: {
        size,
        number: page,
        totalElements: all.length,
        totalPages: Math.ceil(all.length / size),
      },
    };
  }),
  getGetSolutionFilterOptionsMockHandler(async () => {
    await delay(MOCK_DELAY_MS);
    return buildFilterOptions();
  }),
  getSearchTicketsMockHandler(async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const url = new URL(request.url);
    const { page, size } = paging(url);
    const all = matchingSearch(url);
    return {
      content: all.slice(page * size, page * size + size).map(toSearchResult),
      page: {
        size,
        number: page,
        totalElements: all.length,
        totalPages: Math.ceil(all.length / size),
      },
    };
  }),
];

/** Restores this feature's mock data to its starting state — called after every test (src/test/setup.ts). */
export function resetMockData(): void {
  // The mock Solutions never change: list, filter options and search only read them.
}
