import {
  getSolutionFilterOptions,
  getTickets,
  searchTickets,
  SolutionScope,
  TicketSource,
  TicketStatus,
  type GetTicketsParams,
  type SearchTicketsParams,
  type TicketSearchResultPage,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;
/** The fixture users' Departments and Projects (src/mocks/session.ts). */
const IT_ID = '00000000-0000-4000-8000-0000000000d1';
const HR_ID = '00000000-0000-4000-8000-0000000000d2';
const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const ITNET_ID = '00000000-0000-4000-8000-000000000102';
const HRHELP_ID = '00000000-0000-4000-8000-000000000201';

async function listIds(params: GetTicketsParams): Promise<string[]> {
  const page = await getTickets({ size: 100, ...params });
  return page.content.map((t) => t.sourceTicketId);
}

async function searchTitles(params: SearchTicketsParams): Promise<string[]> {
  const page = await searchTickets({ size: 100, ...params });
  return page.content.map((t) => t.title);
}

describe('search mock handlers', () => {
  it('AC-004.1 AC-004.2 AC-004.3 serves typed mock tickets, filter options, list filters/sorts/paging and search results', async () => {
    const [allList, options] = await Promise.all([
      getTickets({ size: 100 }),
      getSolutionFilterOptions(),
    ]);
    const tickets = allList.content;
    expect(allList.page.totalElements).toBeGreaterThanOrEqual(25);
    expect(new Set(tickets.map((t) => t.status))).toEqual(new Set(Object.values(TicketStatus)));
    expect(new Set(tickets.map((t) => t.source))).toEqual(new Set(Object.values(TicketSource)));
    expect(new Set(tickets.map((t) => t.solutionScope))).toEqual(
      new Set(Object.values(SolutionScope)),
    );
    expect(new Set(tickets.map((t) => t.department.departmentId))).toEqual(new Set([IT_ID, HR_ID]));
    for (const t of tickets) {
      expect(t.ticketId).toMatch(UUID);
      expect(t).not.toHaveProperty('solution');
      expect(t).not.toHaveProperty('excerpt');
      expect(t).not.toHaveProperty('writer');
      expect(t).not.toHaveProperty('resolvedAt');
      const isInReview = t.status === 'PENDING_REVIEW' || t.status === 'CHANGES_REQUESTED';
      expect(t.reviewDueDate !== null).toBe(isInReview);
    }
    expect(new Set(tickets.map((t) => t.ticketId)).size).toBe(tickets.length);

    expect(options.projects).toEqual([
      { projectId: HRHELP_ID, name: 'HRHELP' },
      { projectId: ITNET_ID, name: 'ITNET' },
      { projectId: ITSUP_ID, name: 'ITSUP' },
    ]);
    expect(options.departments).toEqual([
      { departmentId: HR_ID, name: 'HR' },
      { departmentId: IT_ID, name: 'IT' },
    ]);
    expect(new Set(options.projects.map((p) => p.projectId))).toEqual(
      new Set(tickets.map((t) => t.project.projectId)),
    );
    expect(new Set(options.departments.map((d) => d.departmentId))).toEqual(
      new Set(tickets.map((t) => t.department.departmentId)),
    );

    expect(await listIds({ keyword: 'itsup-1031' })).toEqual(['ITSUP-1031']);
    expect(await listIds({ keyword: 'PAYSLIP' })).toEqual(['HRHELP-0318']);
    expect(await listIds({ keyword: 'split tunnelling' })).toEqual(['ITSUP-1102']);
    expect(
      await listIds({ departmentId: HR_ID, source: 'SOLUTION_FORM', status: 'PUBLISHED' }),
    ).toEqual(['HRHELP-0232']);
    expect(await listIds({ projectId: ITNET_ID, status: 'DRAFT', source: 'UPDATE' })).toEqual([
      'ITNET-0275',
      'ITNET-0245',
    ]);
    expect(await listIds({ projectId: ITSUP_ID, scope: 'COMPANY', status: 'PUBLISHED' })).toContain(
      'ITSUP-1024',
    );
    const projectOnly = await getTickets({ size: 100, scope: 'PROJECT' });
    expect(projectOnly.content.length).toBeGreaterThan(0);
    expect(projectOnly.content.every((t) => t.solutionScope === 'PROJECT')).toBe(true);

    setDevUser('pm');
    const pmMine = await listIds({ mine: true });
    expect(pmMine.length).toBeGreaterThan(0);
    expect(pmMine.length).toBeLessThan(30);
    setDevUser('tr');
    const trMine = await listIds({ mine: true });
    expect(trMine.length).toBeGreaterThan(0);
    expect(trMine.some((id) => pmMine.includes(id))).toBe(false);
    // Mock-internal fallback, not API contract (kept for branch coverage).
    setDevUser(null);
    expect(await listIds({ mine: true })).toEqual([]);
    setDevUser('pm');

    const updated = tickets.map((t) => t.updatedAt);
    expect(updated).toEqual([...updated].sort().reverse());
    expect((await getTickets({ size: 100, sort: ['title,asc'] })).content[0]?.title).toBe(
      'Bank account change not saved',
    );
    expect((await getTickets({ size: 100, sort: ['project,asc'] })).content[0]?.project.name).toBe(
      'HRHELP',
    );
    expect(
      (await getTickets({ size: 100, sort: ['reviewDueDate,asc'] })).content[0]?.reviewDueDate,
    ).toBeNull();
    expect(
      (await getTickets({ size: 100, sort: ['reviewDueDate,desc'] })).content[0]?.reviewDueDate,
    ).toBe('2026-10-05T18:03:00Z');
    expect((await listIds({ sort: ['sourceTicketId,asc'] }))[0]).toBe('HRHELP-0228');
    expect((await listIds({ sort: ['sourceTicketId,desc'] }))[0]).toBe('ITSUP-1102');
    // Mock-internal fallback, not API contract (kept for branch coverage).
    const byUnknown = await getTickets({ size: 100, sort: ['unknown,asc'] });
    expect(byUnknown.content.map((t) => t.updatedAt)).toEqual([...updated].reverse());

    // Negative page or size falls back to the first page of 20 (BUG-062).
    const secondPage = await getTickets({ page: 1, size: 20 });
    expect(secondPage.content).toHaveLength(10);
    expect(secondPage.page).toEqual({ size: 20, number: 1, totalElements: 30, totalPages: 2 });
    const clampedList = await getTickets({ page: -1, size: -5 });
    expect(clampedList.content).toHaveLength(20);
    expect(clampedList.page).toEqual({ size: 20, number: 0, totalElements: 30, totalPages: 2 });

    expect(await searchTitles({ q: 'VPN' })).toEqual([
      'VPN disconnects every 10 minutes on home Wi-Fi',
      'VPN cannot connect after the Windows update',
      'Remote desktop over VPN is very slow',
    ]);
    expect(await searchTitles({ q: 'automapping' })).toEqual([
      'Shared mailbox not visible in Outlook',
    ]);
    expect(await searchTitles({ q: 'FRAGMENTATION' })).toEqual([
      'Remote desktop over VPN is very slow',
    ]);
    expect(await searchTitles({ q: 'payslip' })).toEqual([]);
    expect(await searchTitles({ q: 'zzz' })).toEqual([]);

    const allSearch = await searchTickets({ q: 'e', size: 100 });
    expect(allSearch.page.totalElements).toBe(15);
    for (const t of allSearch.content) {
      expect(t.ticketId).toMatch(UUID);
      expect(['PUBLISHED', 'NEEDS_UPDATE']).toContain(t.status);
      expect(Object.values(SolutionScope)).toContain(t.solutionScope);
      expect(t).not.toHaveProperty('solution');
      expect(t).not.toHaveProperty('source');
      expect(t).not.toHaveProperty('writer');
      expect(t).not.toHaveProperty('sourceTicketId');
      expect(t).not.toHaveProperty('reviewDueDate');
      expect(t).not.toHaveProperty('updatedAt');
    }
    const rates = allSearch.content.map((t) => t.helpfulRate);
    expect(rates.filter((r) => r === null).length).toBeGreaterThanOrEqual(1);
    expect(rates).toContain(0);
    expect(allSearch.content.some((t) => t.status === 'NEEDS_UPDATE')).toBe(true);
    expect(allSearch.content.some((t) => t.status === 'PUBLISHED')).toBe(true);

    expect(await searchTitles({ q: 'e', departmentId: HR_ID, source: 'MANUAL' })).toEqual([
      'Cannot download tax statement',
    ]);
    expect(await searchTitles({ q: 'vpn', departmentId: IT_ID, source: 'JIRA_IMPORT' })).toEqual([
      'VPN cannot connect after the Windows update',
      'Remote desktop over VPN is very slow',
    ]);
    expect(await searchTitles({ q: 'vpn', projectId: ITNET_ID })).toEqual([
      'Remote desktop over VPN is very slow',
    ]);
    expect(await searchTitles({ q: 'vpn', scope: 'COMPANY' })).toEqual([
      'VPN disconnects every 10 minutes on home Wi-Fi',
    ]);
    const needsUpdate = await searchTickets({ q: 'e', status: 'NEEDS_UPDATE', size: 100 });
    expect(needsUpdate.content.length).toBeGreaterThanOrEqual(1);
    expect(needsUpdate.content.every((t) => t.status === 'NEEDS_UPDATE')).toBe(true);

    setDevUser('tr');
    const trSearchMine = await searchTitles({ q: 'e', mine: true });
    expect(trSearchMine.length).toBeGreaterThan(0);
    expect(trSearchMine.length).toBeLessThan(allSearch.page.totalElements);
    setDevUser('pm');
    const pmSearchMine = await searchTitles({ q: 'e', mine: true });
    expect(pmSearchMine.length).toBeGreaterThan(0);
    expect(pmSearchMine.some((title) => trSearchMine.includes(title))).toBe(false);

    expect(
      await searchTitles({ q: 'vpn', resolvedFrom: '2026-09-15', resolvedTo: '2026-09-29' }),
    ).toEqual([
      'VPN cannot connect after the Windows update',
      'Remote desktop over VPN is very slow',
    ]);
    expect(await searchTitles({ q: 'vpn', resolvedFrom: '2026-10-02' })).toEqual([
      'VPN disconnects every 10 minutes on home Wi-Fi',
    ]);
    expect(await searchTitles({ q: 'vpn', resolvedTo: '2026-09-15' })).toEqual([
      'Remote desktop over VPN is very slow',
    ]);

    // Mock-internal fallback, not API contract (kept for branch coverage).
    const noQueryResponse = await fetch('/api/v1/search/tickets');
    const noQuery = (await noQueryResponse.json()) as TicketSearchResultPage;
    expect(noQuery.page.totalElements).toBe(15);

    const secondSearch = await searchTickets({ q: 'e', page: 1, size: 10 });
    expect(secondSearch.content).toHaveLength(5);
    expect(secondSearch.page).toEqual({ size: 10, number: 1, totalElements: 15, totalPages: 2 });
    const clampedSearch = await searchTickets({ q: 'e', page: -1, size: -5 });
    expect(clampedSearch.content).toHaveLength(15);
    expect(clampedSearch.page).toEqual({ size: 20, number: 0, totalElements: 15, totalPages: 1 });
  });
});
