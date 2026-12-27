import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { TicketSearchResult } from '@/shared/api';
import { getSearchTicketsMockHandler } from '@/shared/api/generated/search/search.msw';
import { getGetSolutionFilterOptionsMockHandler } from '@/shared/api/generated/tickets/tickets.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

type Options = Parameters<typeof renderApp>[1];

/** The fixture users' Departments and Projects (src/mocks/session.ts). */
const IT_ID = '00000000-0000-4000-8000-0000000000d1';
const HR_ID = '00000000-0000-4000-8000-0000000000d2';
const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const ITNET_ID = '00000000-0000-4000-8000-000000000102';

/** Opens the Solutions screen and waits for the first page of the table. */
async function openSolutions(path = '/solutions', options: Options = {}) {
  const user = userEvent.setup();
  const view = renderApp(path, options);
  await screen.findByText(/^Total \d+ items?$/, {}, { timeout: 5000 });
  return { user, ...view };
}

/** MSG04 once loading finishes (BUG-057). */
async function findLoadedEmptyTable() {
  await screen.findByText(msg('MSG04'), {}, { timeout: 5000 });
  await waitFor(() => expect(document.querySelector('.ant-spin-spinning')).toBeNull(), {
    timeout: 5000,
  });
  expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
}

function dataRows(): HTMLElement[] {
  return within(screen.getByRole('table')).getAllByRole('row').slice(1);
}

function rowOf(title: string): HTMLElement {
  const row = screen.getByRole('link', { name: title }).closest('tr');
  if (!row) throw new Error(`no row for ${title}`);
  return row;
}

/** Records query params of every GET /api/v1/tickets while letting the mock handler answer. */
function recordTicketRequests(): URLSearchParams[] {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('*/api/v1/tickets', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
    }),
  );
  return requests;
}

function recordSearchRequests(): URLSearchParams[] {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('*/api/v1/search/tickets', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
    }),
  );
  return requests;
}

function findOption(title: string): Promise<HTMLElement> {
  return waitFor(() => {
    const option = screen
      .getAllByTitle(title)
      .find((el) => el.classList.contains('ant-select-item-option'));
    if (!option) throw new Error(`no option ${title}`);
    return option;
  });
}

async function openMoreFilters(user: ReturnType<typeof userEvent.setup>) {
  await user.click(screen.getByRole('button', { name: /^More filters/ }));
}

async function pick(user: ReturnType<typeof userEvent.setup>, label: string, option: string) {
  await user.click(screen.getByRole('combobox', { name: label }));
  await user.click(await findOption(option));
}

function selected(label: string): string | null | undefined {
  return screen.getByRole('combobox', { name: label }).closest('.ant-select')?.textContent;
}

function resultsRegion(): HTMLElement {
  return screen.getByRole('region', { name: 'Results' });
}

function cardTitles(): string[] {
  return within(resultsRegion())
    .queryAllByRole('article')
    .map((card) => within(card).getByRole('link').textContent ?? '');
}

function cardOf(title: string): HTMLElement {
  const card = screen.getByRole('link', { name: title }).closest('article');
  if (!card) throw new Error(`no card for ${title}`);
  return card;
}

function oneSearchPage(content: TicketSearchResult[], totalElements = content.length) {
  return getSearchTicketsMockHandler({
    content,
    page: { size: 20, number: 0, totalElements, totalPages: Math.ceil(totalElements / 20) },
  });
}

const SAMPLE_RESULT: TicketSearchResult = {
  ticketId: '5ea70000-0000-4000-8000-000000000001',
  title: 'VPN disconnects every 10 minutes on home Wi-Fi',
  project: { projectId: ITSUP_ID, name: 'ITSUP' },
  department: { departmentId: IT_ID, name: 'IT' },
  status: 'PUBLISHED',
  solutionScope: 'COMPANY',
  excerpt: 'Renew the VPN client certificate.',
  helpfulRate: 92,
  ratingCount: 12,
  resolvedAt: '2026-10-02T04:24:00Z',
};

async function openSearchResults(path: string, options: Options = {}) {
  const user = userEvent.setup();
  const view = renderApp(path, options);
  await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 });
  await screen.findByText(/^Total \d+ items?$/, {}, { timeout: 5000 });
  return { user, ...view };
}

describe('SolutionsPage (table without a query)', () => {
  it('AC-001.1 AC-001.2 AC-001.3 AC-001.8 AC-001.9 AC-002.2 AC-002.4 shows the default table, row fields, 200-char Search box, sorting and pagination without calling search', async () => {
    const listRequests = recordTicketRequests();
    const searchRequests = recordSearchRequests();
    const { user, router, unmount } = await openSolutions();

    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
    const box = screen.getByRole('searchbox', { name: 'Search' });
    expect(box).toHaveAttribute('placeholder', 'For example: VPN drops every few minutes');
    for (const label of ['Department', 'Visible to', 'Source']) {
      expect(screen.queryByRole('combobox', { name: label })).not.toBeInTheDocument();
    }
    await openMoreFilters(user);
    for (const label of ['Project', 'Department', 'Status', 'Visible to', 'Source']) {
      expect(screen.getByRole('combobox', { name: label })).toBeInTheDocument();
    }
    expect(screen.getByRole('switch', { name: 'Mine' })).not.toBeChecked();
    expect(screen.queryByRole('region', { name: 'Results' })).not.toBeInTheDocument();
    expect(searchRequests).toHaveLength(0);

    const table = screen.getByRole('table');
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((h) => h.textContent),
    ).toEqual(['Title', 'Project', 'Visible to', 'Status', 'Helpful', 'Review due', 'Updated']);

    const first = listRequests[0];
    expect(first?.get('page')).toBe('0');
    expect(first?.get('size')).toBe('20');
    expect(first?.getAll('sort')).toEqual(['updatedAt,desc']);
    for (const name of [
      'keyword',
      'projectId',
      'departmentId',
      'source',
      'status',
      'scope',
      'mine',
    ]) {
      expect(first?.has(name)).toBe(false);
    }
    expect(dataRows()).toHaveLength(20);
    expect(dataRows()[0]).toHaveTextContent('Wi-Fi drops in meeting rooms on floor 3');

    expect(
      screen.getByRole('link', { name: 'VPN disconnects every 10 minutes on home Wi-Fi' }),
    ).toHaveAttribute('href', '/tickets/5ea70000-0000-4000-8000-000000000001');
    expect(
      within(rowOf('VPN disconnects every 10 minutes on home Wi-Fi'))
        .getAllByRole('cell')
        .map((c) => c.textContent),
    ).toEqual([
      'VPN disconnects every 10 minutes on home Wi-Fi',
      'ITSUP',
      'Whole company',
      'Published',
      '92% (12)',
      '—',
      '02/10/2026 18:24',
    ]);
    expect(
      within(rowOf('VPN keeps dropping during Teams calls'))
        .getAllByRole('cell')
        .map((c) => c.textContent),
    ).toEqual([
      'VPN keeps dropping during Teams calls',
      'ITSUP',
      'Department',
      'Pending review',
      '—',
      '05/10/2026',
      '02/10/2026 16:02',
    ]);
    const zeroHelpfulCells = within(rowOf('Remote desktop over VPN is very slow'))
      .getAllByRole('cell')
      .map((c) => c.textContent);
    expect(zeroHelpfulCells[2]).toBe('This Project only');
    expect(zeroHelpfulCells[4]).toBe('0% (4)');

    await user.click(box);
    await user.paste('x'.repeat(220));
    expect(box).toHaveValue('x'.repeat(200));

    const sortable = ['Title', 'Project', 'Review due', 'Updated'];
    for (const header of within(table).getAllByRole('columnheader')) {
      expect(header.classList.contains('ant-table-column-has-sorters')).toBe(
        sortable.includes(header.textContent ?? ''),
      );
    }
    await user.click(within(table).getByRole('columnheader', { name: 'Review due' }));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=reviewDueDate%2Casc'));
    await waitFor(() =>
      expect(dataRows()[0]).toHaveTextContent('VPN disconnects every 10 minutes on home Wi-Fi'),
    );
    expect(listRequests.at(-1)?.getAll('sort')).toEqual(['reviewDueDate,asc']);

    await user.click(within(table).getByRole('columnheader', { name: 'Title' }));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=title%2Casc'));
    await waitFor(() => expect(dataRows()[0]).toHaveTextContent('Bank account change not saved'));

    expect(screen.getByText('Total 30 items')).toBeInTheDocument();
    await user.click(screen.getByTitle('2'));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=title%2Casc&page=2'));
    await waitFor(() => expect(dataRows()).toHaveLength(10));
    expect(listRequests.at(-1)?.get('page')).toBe('1');
    expect(listRequests.at(-1)?.getAll('sort')).toEqual(['title,asc']);
    unmount();

    await openSolutions('/solutions?q=%20%20', { role: 'TICKET_RESOLVER' });
    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
    expect(screen.getByRole('table')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Results' })).not.toBeInTheDocument();
    expect(searchRequests).toHaveLength(0);
  });

  it('AC-001.6 AC-001.7 AC-001.15 AC-001.16 AC-001.17 AC-002.6 filters the table from page 1 across all six filters and resets to defaults without calling search', async () => {
    const listRequests = recordTicketRequests();
    const searchRequests = recordSearchRequests();
    const { user, router } = await openSolutions('/solutions?page=2');
    await openMoreFilters(user);

    const goToPage2 = async () => {
      await user.click(await screen.findByTitle('2'));
      await waitFor(() => expect(router.state.location.search).toBe('?page=2'));
    };

    await pick(user, 'Project', 'ITNET');
    await waitFor(() => expect(router.state.location.search).toBe(`?projectId=${ITNET_ID}`));
    await waitFor(() => expect(listRequests.at(-1)?.get('projectId')).toBe(ITNET_ID));
    expect(listRequests.at(-1)?.get('page')).toBe('0');
    await pick(user, 'Project', 'All Projects');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());

    await goToPage2();
    await pick(user, 'Department', 'HR');
    await waitFor(() => expect(router.state.location.search).toBe(`?departmentId=${HR_ID}`));
    await waitFor(() => expect(screen.getByText('Total 10 items')).toBeInTheDocument());
    expect(listRequests.at(-1)?.get('departmentId')).toBe(HR_ID);
    expect(listRequests.at(-1)?.get('page')).toBe('0');
    await pick(user, 'Department', 'All Departments');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());

    await goToPage2();
    await user.click(screen.getByRole('combobox', { name: 'Source' }));
    for (const label of ['All', 'Solution Form', 'Jira import', 'CSV', 'Manual', 'Update']) {
      expect(await findOption(label)).toBeInTheDocument();
    }
    await user.click(await findOption('CSV'));
    await waitFor(() => expect(router.state.location.search).toBe('?source=CSV'));
    await waitFor(() => expect(listRequests.at(-1)?.get('source')).toBe('CSV'));
    expect(listRequests.at(-1)?.get('page')).toBe('0');

    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    for (const label of [
      'All statuses',
      'Draft',
      'Pending review',
      'Changes requested',
      'Published',
      'Needs update',
      'Rejected',
      'Unpublished',
      'Expired',
    ]) {
      expect(await findOption(label)).toBeInTheDocument();
    }
    await user.click(await findOption('Rejected'));
    await waitFor(() => expect(router.state.location.search).toBe('?source=CSV&status=REJECTED'));
    await waitFor(() => expect(dataRows()).toHaveLength(1));
    expect(dataRows()[0]).toHaveTextContent('Reset MFA for users who changed phones');
    await pick(user, 'Source', 'All');
    await waitFor(() => expect(router.state.location.search).toBe('?status=REJECTED'));
    await pick(user, 'Status', 'All statuses');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());

    await goToPage2();
    await user.click(screen.getByRole('combobox', { name: 'Visible to' }));
    for (const label of ['All scopes', 'Department', 'Whole company', 'This Project only']) {
      expect(await findOption(label)).toBeInTheDocument();
    }
    await user.click(await findOption('Whole company'));
    await waitFor(() => expect(router.state.location.search).toBe('?scope=COMPANY'));
    await waitFor(() => expect(listRequests.at(-1)?.get('scope')).toBe('COMPANY'));
    expect(listRequests.at(-1)?.get('page')).toBe('0');
    await pick(user, 'Visible to', 'All scopes');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());

    await goToPage2();
    const mine = screen.getByRole('switch', { name: 'Mine' });
    await user.click(mine);
    await waitFor(() => expect(router.state.location.search).toBe('?mine=true'));
    await waitFor(() => expect(listRequests.at(-1)?.get('mine')).toBe('true'));
    expect(listRequests.at(-1)?.get('page')).toBe('0');
    expect(mine).toBeChecked();
    await user.click(mine);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());
    expect(mine).not.toBeChecked();
    expect(searchRequests).toHaveLength(0);
  });

  it('AC-001.8 AC-001.10 restores filters from a shared link and ignores malformed URL parameters and unsupported sorts', async () => {
    const requests = recordTicketRequests();
    const { unmount } = await openSolutions(
      `/solutions?projectId=${ITSUP_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=COMPANY&source=SOLUTION_FORM&mine=true`,
      { role: 'TICKET_RESOLVER' },
    );
    expect(dataRows()).toHaveLength(1);
    expect(dataRows()[0]).toHaveTextContent('VPN disconnects every 10 minutes on home Wi-Fi');
    await waitFor(() => expect(selected('Project')).toBe('ITSUP'));
    expect(selected('Department')).toBe('IT');
    expect(selected('Status')).toBe('Published');
    expect(selected('Visible to')).toBe('Whole company');
    expect(selected('Source')).toBe('Solution Form');
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeChecked();
    expect(requests[0]?.get('projectId')).toBe(ITSUP_ID);
    expect(requests[0]?.get('mine')).toBe('true');
    unmount();

    const invalidRequests = recordTicketRequests();
    await openSolutions(
      '/solutions?projectId=bad&departmentId=not-a-uuid&source=FAX&status=FOO&scope=BAR&mine=yes&sort=sourceTicketId%2Casc',
    );
    for (const name of ['projectId', 'departmentId', 'source', 'status', 'scope', 'mine']) {
      expect(invalidRequests[0]?.has(name)).toBe(false);
    }
    expect(invalidRequests[0]?.getAll('sort')).toEqual(['updatedAt,desc']);
  });

  it('AC-001.11 AC-001.12 AC-001.13 AC-001.14 shows table loading, error with Try again, plain-text HTML and MSG04 when empty', async () => {
    const html = '<img src=x onerror=alert(1)>Printer <b>down</b>';
    let release: (() => void) | undefined;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    let attempt = 0;
    server.use(
      http.get('*/api/v1/tickets', async () => {
        attempt += 1;
        if (attempt === 1) {
          await held;
          return problem(500);
        }
        if (attempt === 2) {
          return HttpResponse.json({
            content: [
              {
                ticketId: '7a1c0000-0000-4000-8000-000000000001',
                sourceTicketId: 'ITSUP-1024',
                title: html,
                project: { projectId: ITSUP_ID, name: 'ITSUP' },
                department: { departmentId: IT_ID, name: 'IT' },
                source: 'MANUAL',
                status: 'PUBLISHED',
                solutionScope: 'DEPARTMENT',
                helpfulRate: null,
                ratingCount: 0,
                reviewDueDate: null,
                updatedAt: '2026-10-02T11:24:00Z',
              },
            ],
            page: { size: 20, number: 0, totalElements: 1, totalPages: 1 },
          });
        }
        return HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        });
      }),
    );
    const user = userEvent.setup();
    renderApp('/solutions');
    try {
      await waitFor(() => expect(attempt).toBe(1));
      await waitFor(() => expect(document.querySelector('.ant-spin-spinning')).toBeInTheDocument());
    } finally {
      release?.();
    }
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));

    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(html)).toBeInTheDocument();
    expect(screen.getByRole('table').querySelector('img, b')).toBeNull();

    await user.click(screen.getByRole('switch', { name: 'Mine' }));
    await findLoadedEmptyTable();
  });

  it.each([
    [
      'keeps all nine known params and drops unknown ones from /tickets',
      `/tickets?q=vpn&keyword=vpn&projectId=${ITSUP_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=COMPANY&source=SOLUTION_FORM&mine=true&page=2&sort=title%2Casc&unknown=1`,
      `?q=vpn&projectId=${ITSUP_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=COMPANY&source=SOLUTION_FORM&mine=true&page=2&sort=title%2Casc`,
    ],
    [
      'redirects /search to plain /solutions when no known param is present',
      '/search?resolvedFrom=2026-09-01&resolvedTo=2026-09-30',
      '',
    ],
  ] as const)('AC-001.18 %s', async (_label, from, expectedSearch) => {
    const { router } = renderApp(from);
    await waitFor(() => expect(router.state.location.pathname).toBe('/solutions'), {
      timeout: 5000,
    });
    expect(router.state.location.search).toBe(expectedSearch);
    expect(router.state.historyAction).toBe('REPLACE');
  });

  it('AC-001.19 calls GET /api/v1/tickets/filter-options once and fills Project and Department options in returned order', async () => {
    let calls = 0;
    server.use(
      getGetSolutionFilterOptionsMockHandler(() => {
        calls += 1;
        return {
          projects: [
            { projectId: ITNET_ID, name: 'ZETA' },
            { projectId: ITSUP_ID, name: 'ALPHA' },
          ],
          departments: [
            { departmentId: HR_ID, name: 'Ops' },
            { departmentId: IT_ID, name: 'Eng' },
          ],
        };
      }),
    );
    const { user } = await openSolutions();
    await openMoreFilters(user);
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await findOption('ZETA');
    const projectLabels = [...document.querySelectorAll('.ant-select-item-option')].map(
      (el) => el.textContent,
    );
    expect(projectLabels).toEqual(['All Projects', 'ZETA', 'ALPHA']);

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await findOption('Ops');
    const deptDropdown = document.querySelectorAll('.ant-select-dropdown')[1];
    const deptLabels = [...(deptDropdown?.querySelectorAll('.ant-select-item-option') ?? [])].map(
      (el) => el.textContent,
    );
    expect(deptLabels).toEqual(['All Departments', 'Ops', 'Eng']);
    expect(calls).toBe(1);
  });

  it('AC-001.20 offers only default Project and Department options and still loads the list when filter-options fails', async () => {
    server.use(http.get('*/api/v1/tickets/filter-options', () => problem(500)));
    const { user } = await openSolutions();
    expect(screen.getByText('Total 30 items')).toBeInTheDocument();
    await openMoreFilters(user);

    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await findOption('All Projects')).toBeInTheDocument();
    expect(document.querySelectorAll('.ant-select-item-option')).toHaveLength(1);

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    expect(await findOption('All Departments')).toBeInTheDocument();
    const deptDropdown = document.querySelectorAll('.ant-select-dropdown')[1];
    expect(deptDropdown?.querySelectorAll('.ant-select-item-option')).toHaveLength(1);
  });
});

describe('SolutionsPage (search mode)', () => {
  it('AC-002.1 AC-002.7 AC-002.8 AC-002.17 shows search layout, cards in API order, helpful rates, null rate hidden and Needs update warning only on NEEDS_UPDATE cards', async () => {
    const { user } = await openSearchResults('/solutions?q=vpn', { role: 'TICKET_RESOLVER' });
    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
    const box = screen.getByRole('searchbox', { name: 'Search' });
    expect(box).toHaveValue('vpn');
    for (const label of ['Department', 'Visible to', 'Source']) {
      expect(screen.queryByRole('combobox', { name: label })).not.toBeInTheDocument();
    }
    await openMoreFilters(user);
    for (const label of ['Project', 'Department', 'Status', 'Visible to', 'Source']) {
      expect(screen.getByRole('combobox', { name: label })).toBeInTheDocument();
    }
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeInTheDocument();
    expect(resultsRegion()).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();

    expect(cardTitles()).toEqual([
      'VPN disconnects every 10 minutes on home Wi-Fi',
      'VPN cannot connect after the Windows update',
      'Remote desktop over VPN is very slow',
    ]);
    const first = cardOf('VPN disconnects every 10 minutes on home Wi-Fi');
    expect(within(first).getByRole('link')).toHaveAttribute(
      'href',
      '/tickets/5ea70000-0000-4000-8000-000000000001',
    );
    expect(first).toHaveTextContent('ITSUP · IT · Whole company · Resolved 02/10/2026 11:24');
    expect(within(first).getByText('92% helpful (12)')).toBeInTheDocument();
    expect(first.querySelector('.anticon-like')).toBeInTheDocument();
    expect(first).toHaveTextContent(
      'The VPN client drops the tunnel every 10 minutes on home Wi-Fi. Renew the VPN client certificate',
    );
    expect(within(first).queryByText('Needs update')).not.toBeInTheDocument();
    expect(
      within(first).queryByText('This Solution may be outdated or wrong'),
    ).not.toBeInTheDocument();

    const zero = cardOf('Remote desktop over VPN is very slow');
    expect(zero).toHaveTextContent('ITNET · IT · This Project only · Resolved 15/09/2026 09:00');
    expect(within(zero).getByText('0% helpful (4)')).toBeInTheDocument();

    const unrated = cardOf('VPN cannot connect after the Windows update');
    expect(unrated).not.toHaveTextContent('helpful');
    expect(unrated.querySelector('.anticon-like')).toBeNull();

    await user.clear(box);
    await user.type(box, 'e{Enter}');
    await waitFor(() =>
      expect(cardTitles()).toContain('Docking station shows no external monitor'),
    );
    const needsUpdateCard = cardOf('Docking station shows no external monitor');
    expect(within(needsUpdateCard).getByText('Needs update')).toBeInTheDocument();
    expect(
      within(needsUpdateCard).getByText('This Solution may be outdated or wrong'),
    ).toBeInTheDocument();
  });

  it('AC-002.3 AC-002.16 searches trimmed text on Enter with focus kept, ignores typing or blank Enter, and returns to the table on clear or back', async () => {
    const listRequests = recordTicketRequests();
    const searchRequests = recordSearchRequests();
    const { user, router } = await openSolutions('/solutions?source=CSV');
    const box = screen.getByRole('searchbox', { name: 'Search' });

    await user.type(box, '  onedrive ');
    expect(router.state.location.search).toBe('?source=CSV');
    expect(searchRequests).toHaveLength(0);

    await user.keyboard('{Enter}');
    await waitFor(() =>
      expect(cardTitles()).toEqual(['OneDrive sync stuck at processing changes']),
    );
    expect(searchRequests.map((r) => r.toString())).toEqual([
      'q=onedrive&source=CSV&page=0&size=20',
    ]);
    expect(box).toHaveFocus();

    await user.clear(box);
    await user.type(box, '   {Enter}');
    expect(new URLSearchParams(router.state.location.search).get('q')).toBe('onedrive');
    expect(searchRequests).toHaveLength(1);

    const clear = box.closest('.ant-input-affix-wrapper')?.querySelector('.ant-input-clear-icon');
    if (!clear) throw new Error('no clear icon');
    await user.click(clear);
    await waitFor(() => expect(router.state.location.search).toBe('?source=CSV'));
    expect(await screen.findByRole('table')).toBeInTheDocument();
    expect(listRequests.at(-1)?.get('source')).toBe('CSV');
    expect(listRequests.at(-1)?.get('page')).toBe('0');
    expect(box).toHaveValue('');

    await user.type(box, 'onedrive{Enter}');
    await waitFor(() =>
      expect(cardTitles()).toEqual(['OneDrive sync stuck at processing changes']),
    );
    await act(() => router.navigate(-1));
    expect(await screen.findByRole('table')).toBeInTheDocument();
    expect(box).toHaveValue('');
    expect(selected('Source')).toBe('CSV');
  });

  it('AC-002.5 sends all search filters, restricts Status to Published/Needs update, drops invalid status and keeps valid search status when searching', async () => {
    const requests = recordSearchRequests();
    const user = userEvent.setup();
    const { router } = renderApp(
      `/solutions?projectId=${ITSUP_ID}&departmentId=${IT_ID}&status=PENDING_REVIEW&scope=COMPANY&source=SOLUTION_FORM&mine=true`,
      { role: 'TICKET_RESOLVER' },
    );
    const box = await screen.findByRole('searchbox', { name: 'Search' }, { timeout: 5000 });
    await user.type(box, 'vpn{Enter}');
    await waitFor(() => expect(cardTitles()).toHaveLength(1));

    const urlParams = new URLSearchParams(router.state.location.search);
    expect(urlParams.get('q')).toBe('vpn');
    expect(urlParams.has('status')).toBe(false);
    const req = requests[0];
    expect(req?.get('projectId')).toBe(ITSUP_ID);
    expect(req?.get('departmentId')).toBe(IT_ID);
    expect(req?.get('scope')).toBe('COMPANY');
    expect(req?.get('source')).toBe('SOLUTION_FORM');
    expect(req?.get('mine')).toBe('true');
    expect(req?.has('status')).toBe(false);

    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await findOption('Published');
    const statusLabels = [...document.querySelectorAll('.ant-select-item-option')].map(
      (el) => el.textContent,
    );
    expect(statusLabels).toEqual(['All statuses', 'Published', 'Needs update']);
    await user.click(await findOption('Needs update'));
    await waitFor(() => expect(requests.at(-1)?.get('status')).toBe('NEEDS_UPDATE'));

    await user.clear(box);
    await user.type(box, 'e{Enter}');
    await waitFor(() =>
      expect(new URLSearchParams(router.state.location.search).get('q')).toBe('e'),
    );
    expect(new URLSearchParams(router.state.location.search).get('status')).toBe('NEEDS_UPDATE');
    await waitFor(() => expect(requests.at(-1)?.get('q')).toBe('e'));
    expect(requests.at(-1)?.get('status')).toBe('NEEDS_UPDATE');
  });

  it('AC-002.6 AC-002.9 shows Total N items, loads another page with the same query and filters, and resets to page 1 when a filter changes', async () => {
    server.use(oneSearchPage([SAMPLE_RESULT], 25));
    const requests = recordSearchRequests();
    const { user, router } = await openSearchResults(`/solutions?q=vpn&departmentId=${IT_ID}`);
    expect(screen.getByText('Total 25 items')).toBeInTheDocument();
    await user.click(screen.getByTitle('2'));
    await waitFor(() =>
      expect(router.state.location.search).toBe(`?q=vpn&departmentId=${IT_ID}&page=2`),
    );
    await waitFor(() => expect(requests.at(-1)?.get('page')).toBe('1'));
    expect(requests.at(-1)?.get('q')).toBe('vpn');
    expect(requests.at(-1)?.get('departmentId')).toBe(IT_ID);
    expect(requests.at(-1)?.get('size')).toBe('20');

    await pick(user, 'Source', 'CSV');
    await waitFor(() =>
      expect(router.state.location.search).toBe(`?q=vpn&departmentId=${IT_ID}&source=CSV`),
    );
    await waitFor(() => expect(requests.at(-1)?.get('source')).toBe('CSV'));
    expect(requests.at(-1)?.get('page')).toBe('0');
  });

  it('AC-002.10 AC-002.12 runs the search of a shared link, reflects filter values, caps q at 200, ignores invalid filters and names the query when nothing matches', async () => {
    const requests = recordSearchRequests();
    const { unmount } = await openSearchResults(
      `/solutions?q=vpn&projectId=${ITNET_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=PROJECT&source=JIRA_IMPORT&mine=true`,
    );
    expect(cardTitles()).toEqual(['Remote desktop over VPN is very slow']);
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('vpn');
    await waitFor(() => expect(selected('Project')).toBe('ITNET'));
    expect(selected('Department')).toBe('IT');
    expect(selected('Status')).toBe('Published');
    expect(selected('Visible to')).toBe('This Project only');
    expect(selected('Source')).toBe('Jira import');
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeChecked();
    unmount();

    const long = 'vpn'.padEnd(250, 'x');
    renderApp(`/solutions?q=${long}&source=FAX&status=DRAFT`);
    expect(
      await within(
        await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 }),
      ).findByText(msg('MSG_NEW_SEARCH_1', { query: long.slice(0, 200) })),
    ).toBeInTheDocument();
    expect(requests.at(-1)?.toString()).toBe(`q=${long.slice(0, 200)}&page=0&size=20`);
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue(long.slice(0, 200));
  });

  it('AC-001.12 AC-001.21 AC-002.12 AC-002.18 offers Clear filters and Ask the Chatbot when nothing matches, and counts the filters behind More filters', async () => {
    const user = userEvent.setup();
    const { router, unmount } = renderApp(`/solutions?q=zzzz&source=CSV&mine=true&page=2`);
    expect(
      await screen.findByText(msg('MSG_NEW_SEARCH_1', { query: 'zzzz' }), {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    const more = screen.getByRole('button', { name: 'More filters (1)' });
    expect(more).toHaveAttribute('aria-expanded', 'true');
    await user.click(more);
    expect(screen.queryByRole('combobox', { name: 'Source' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(router.state.location.search).toBe('?q=zzzz'));
    expect(screen.getByRole('button', { name: 'More filters' })).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'Ask the Chatbot' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/chatbot'));
    unmount();

    server.use(
      http.get('*/api/v1/tickets', ({ request }) =>
        new URL(request.url).searchParams.has('status')
          ? HttpResponse.json({
              content: [],
              page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
            })
          : undefined,
      ),
    );
    const table = renderApp('/solutions?status=EXPIRED&sort=title%2Casc');
    await findLoadedEmptyTable(); // antd lets no click through a table that still loads
    await user.click(screen.getByRole('button', { name: 'Clear filters' }));
    await waitFor(() => expect(table.router.state.location.search).toBe('?sort=title%2Casc'));
    expect(await screen.findByText('Total 30 items')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Clear filters' })).not.toBeInTheDocument();
  });

  it('AC-002.11 AC-002.13 AC-002.14 AC-002.15 shows search loading, error with Try again, plain-text HTML and "Resolved —" for null resolvedAt (BUG-392)', async () => {
    const title = '<img src=x onerror=alert(1)>Printer <b>down</b>';
    const excerpt = '<script>alert(1)</script>Restart the <i>spooler</i>.';
    let release: (() => void) | undefined;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    const requests: URLSearchParams[] = [];
    server.use(
      http.get('*/api/v1/search/tickets', async ({ request }) => {
        requests.push(new URL(request.url).searchParams);
        if (requests.length === 1) {
          await held;
          return problem(500);
        }
        return HttpResponse.json({
          content: [{ ...SAMPLE_RESULT, title, excerpt, resolvedAt: null }],
          page: { size: 20, number: 1, totalElements: 21, totalPages: 2 },
        });
      }),
    );
    const user = userEvent.setup();
    renderApp('/solutions?q=vpn&source=JIRA_IMPORT&page=2');
    const region = await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 });
    try {
      expect(await within(region).findByText('Loading ...')).toBeInTheDocument();
    } finally {
      release?.();
    }
    expect(await within(region).findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
      msg('MSG06'),
    );

    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(title)).toBeInTheDocument();
    expect(screen.getByText(excerpt)).toBeInTheDocument();
    expect(resultsRegion().querySelector('img, b, i, script')).toBeNull();
    expect(cardOf(title)).toHaveTextContent('ITSUP · IT · Whole company · Resolved —');
    expect(requests.map((r) => r.toString())).toEqual([
      'q=vpn&source=JIRA_IMPORT&page=1&size=20',
      'q=vpn&source=JIRA_IMPORT&page=1&size=20',
    ]);
  });
});

describe('Solutions restyle (KAN-682)', () => {
  const outlined = (label: string) =>
    screen.getByRole('combobox', { name: label }).closest('.ant-select');

  it('draws every filter as a standard outlined select, not a pill (BUG-699)', async () => {
    const { user } = await openSolutions();
    await openMoreFilters(user);
    for (const label of ['Project', 'Status', 'Department', 'Visible to', 'Source']) {
      expect(outlined(label)).toHaveClass('ant-select-outlined');
    }
  });

  it('leaves the Status filter its own focus ring at full control height (BUG-700)', async () => {
    await openSolutions('/solutions?status=CHANGES_REQUESTED');
    expect(outlined('Status')).toHaveClass('ant-select-outlined');
    expect(outlined('Status')).not.toHaveClass('ant-select-sm');
    expect(selected('Status')).toBe('Changes requested');
  });

  it('labels every value of a row for the phone layout (BUG-701)', async () => {
    await openSolutions();
    const cells = within(dataRows()[0] as HTMLElement).getAllByRole('cell');
    expect(cells.map((cell) => cell.getAttribute('data-label'))).toEqual([
      null,
      'Project',
      'Visible to',
      'Status',
      'Helpful',
      'Review due',
      'Updated',
    ]);
  });
});
