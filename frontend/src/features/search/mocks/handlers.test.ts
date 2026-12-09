import {
  getSolutionFilterOptions,
  getTickets,
  searchTickets,
  SolutionScope,
  TicketSource,
  TicketStatus,
  type GetTicketsParams,
  type SearchTicketsParams,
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
  it('AC-004.1 returns at least 25 tickets covering every status, source, Solution scope, Department and UUID id', async () => {
    const page = await getTickets({ size: 100 });
    const tickets = page.content;
    expect(page.page.totalElements).toBeGreaterThanOrEqual(25);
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
    }
    expect(new Set(tickets.map((t) => t.ticketId)).size).toBe(tickets.length);
  });

  it('AC-004.1 returns the distinct Projects and Departments of the mock tickets from filter-options, sorted by name', async () => {
    const [page, options] = await Promise.all([
      getTickets({ size: 100 }),
      getSolutionFilterOptions(),
    ]);
    const projectIds = new Set(page.content.map((t) => t.project.projectId));
    const departmentIds = new Set(page.content.map((t) => t.department.departmentId));
    expect(options.projects).toEqual([
      { projectId: HRHELP_ID, name: 'HRHELP' },
      { projectId: ITNET_ID, name: 'ITNET' },
      { projectId: ITSUP_ID, name: 'ITSUP' },
    ]);
    expect(options.departments).toEqual([
      { departmentId: HR_ID, name: 'HR' },
      { departmentId: IT_ID, name: 'IT' },
    ]);
    expect(new Set(options.projects.map((p) => p.projectId))).toEqual(projectIds);
    expect(new Set(options.departments.map((d) => d.departmentId))).toEqual(departmentIds);
  });

  it('AC-004.2 filters the list by keyword, Department, Project, source, status and Solution scope', async () => {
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
  });

  it('AC-004.2 filters the list by mine for the signed-in fixture user', async () => {
    setDevUser('pm');
    const pmMine = await listIds({ mine: true });
    expect(pmMine.length).toBeGreaterThan(0);
    expect(pmMine.length).toBeLessThan(30);

    setDevUser('tr');
    const trMine = await listIds({ mine: true });
    expect(trMine.length).toBeGreaterThan(0);
    expect(trMine).not.toEqual(pmMine);
    expect(trMine.some((id) => pmMine.includes(id))).toBe(false);
  });

  it('AC-004.2 sorts by updatedAt newest first by default and by every sort key', async () => {
    const byDefault = await getTickets({ size: 100 });
    const updated = byDefault.content.map((t) => t.updatedAt);
    expect(updated).toEqual([...updated].sort().reverse());
    expect((await listIds({ sort: ['sourceTicketId,asc'] }))[0]).toBe('HRHELP-0228');
    expect((await listIds({ sort: ['sourceTicketId,desc'] }))[0]).toBe('ITSUP-1102');
    const byTitle = await getTickets({ size: 100, sort: ['title,asc'] });
    expect(byTitle.content[0]?.title).toBe('Bank account change not saved');
    const byProject = await getTickets({ size: 100, sort: ['project,asc'] });
    expect(byProject.content[0]?.project.name).toBe('HRHELP');
  });

  it('AC-004.2 pages the list and reads a negative page or size as the first page of 20 (BUG-062)', async () => {
    const second = await getTickets({ page: 1, size: 20 });
    expect(second.content).toHaveLength(10);
    expect(second.page).toEqual({ size: 20, number: 1, totalElements: 30, totalPages: 2 });

    const first = await getTickets({ page: -1, size: -5 });
    expect(first.content).toHaveLength(20);
    expect(first.page).toEqual({ size: 20, number: 0, totalElements: 30, totalPages: 2 });
  });

  it('AC-004.2 returns a review due date only for Pending review and Changes requested tickets', async () => {
    const page = await getTickets({ size: 100 });
    for (const t of page.content) {
      const isInReview = t.status === 'PENDING_REVIEW' || t.status === 'CHANGES_REQUESTED';
      expect(t.reviewDueDate !== null).toBe(isInReview);
    }
  });

  it('AC-004.3 returns only Published and Needs update tickets whose title or Solution text contains q, in any case', async () => {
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
    // Pending review ticket in the list is never returned by search.
    expect(await searchTitles({ q: 'payslip' })).toEqual([]);
    expect(await searchTitles({ q: 'zzz' })).toEqual([]);
  });

  it('AC-004.3 returns typed results with UUID ids, null helpfulRate on at least one and at least one Needs update ticket', async () => {
    const page = await searchTickets({ q: 'e', size: 100 });
    expect(page.page.totalElements).toBe(14);
    for (const t of page.content) {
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
    const rates = page.content.map((t) => t.helpfulRate);
    expect(rates.filter((r) => r === null).length).toBeGreaterThanOrEqual(1);
    expect(rates).toContain(0);
    expect(page.content.some((t) => t.status === 'NEEDS_UPDATE')).toBe(true);
    expect(page.content.some((t) => t.status === 'PUBLISHED')).toBe(true);
  });

  it('AC-004.3 filters search results by Department, Project, source, status, scope, mine and Resolved date range', async () => {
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
    const trMine = await searchTitles({ q: 'e', mine: true });
    expect(trMine.length).toBeGreaterThan(0);
    expect(trMine.length).toBeLessThan(14);
    setDevUser('pm');
    const pmMine = await searchTitles({ q: 'e', mine: true });
    expect(pmMine.length).toBeGreaterThan(0);
    expect(pmMine.some((title) => trMine.includes(title))).toBe(false);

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
  });

  it('AC-004.3 pages search results and reads a negative page or size as the first page of 20 (BUG-062)', async () => {
    const second = await searchTickets({ q: 'e', page: 1, size: 10 });
    expect(second.content).toHaveLength(5);
    expect(second.page).toEqual({ size: 10, number: 1, totalElements: 15, totalPages: 2 });

    const first = await searchTickets({ q: 'e', page: -1, size: -5 });
    expect(first.content).toHaveLength(15);
    expect(first.page).toEqual({ size: 20, number: 0, totalElements: 15, totalPages: 1 });
  });
});
