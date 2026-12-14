import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http } from 'msw';
import { server } from '@/mocks/server';
import type { TicketSearchResult } from '@/shared/api';
import { getSearchTicketsMockHandler } from '@/shared/api/generated/search/search.msw';
import {
  getGetSolutionFilterOptionsMockHandler,
  getGetTicketsMockHandler,
} from '@/shared/api/generated/tickets/tickets.msw';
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

function findOption(title: string): Promise<HTMLElement> {
  return waitFor(() => {
    const option = screen
      .getAllByTitle(title)
      .find((el) => el.classList.contains('ant-select-item-option'));
    if (!option) throw new Error(`no option ${title}`);
    return option;
  });
}

async function pick(user: ReturnType<typeof userEvent.setup>, label: string, option: string) {
  await user.click(screen.getByRole('combobox', { name: label }));
  await user.click(await findOption(option));
}

function selected(label: string): string | null | undefined {
  return screen.getByRole('combobox', { name: label }).closest('.ant-select')?.textContent;
}

describe('SolutionsPage (table without a query)', () => {
  it('AC-001.1 shows the Search box, six filters and ten columns to a Project Manager and Ticket Resolver', async () => {
    const { unmount } = await openSolutions();
    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveAttribute(
      'placeholder',
      'For example: VPN drops every few minutes',
    );
    for (const label of ['Project', 'Department', 'Status', 'Solution scope', 'Source']) {
      expect(screen.getByRole('combobox', { name: label })).toBeInTheDocument();
    }
    expect(screen.getByRole('switch', { name: 'Mine' })).not.toBeChecked();
    const headers = within(screen.getByRole('table'))
      .getAllByRole('columnheader')
      .map((h) => h.textContent);
    expect(headers).toEqual([
      'No.',
      'Title',
      'Project',
      'Department',
      'Scope',
      'Source',
      'Status',
      'Helpful',
      'Review due date',
      'Updated',
    ]);
    unmount();

    await openSolutions('/solutions', { role: 'TICKET_RESOLVER' });
    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
  });

  it('AC-001.2 loads page 0, size 20, newest Updated first, with no filter', async () => {
    const requests = recordTicketRequests();
    await openSolutions();
    const first = requests[0];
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
  });

  it('AC-001.3 shows all row fields, helpful rate with count, "—" for empty values, and page 2 numbering', async () => {
    const { unmount } = await openSolutions();
    expect(
      screen.getByRole('link', { name: 'VPN disconnects every 10 minutes on home Wi-Fi' }),
    ).toHaveAttribute('href', '/tickets/5ea70000-0000-4000-8000-000000000001');
    const publishedCells = within(rowOf('VPN disconnects every 10 minutes on home Wi-Fi'))
      .getAllByRole('cell')
      .map((c) => c.textContent);
    expect(publishedCells).toEqual([
      '2',
      'VPN disconnects every 10 minutes on home Wi-Fi',
      'ITSUP',
      'IT',
      'Whole company',
      'Solution Form',
      'Published',
      '92% helpful (12)',
      '—',
      '02/10/2026 18:24',
    ]);

    const pendingCells = within(rowOf('VPN keeps dropping during Teams calls'))
      .getAllByRole('cell')
      .map((c) => c.textContent);
    expect(pendingCells).toEqual([
      '3',
      'VPN keeps dropping during Teams calls',
      'ITSUP',
      'IT',
      'Department',
      'Solution Form',
      'Pending review',
      '—',
      '05/10/2026 16:02',
      '02/10/2026 16:02',
    ]);

    const zeroHelpfulCells = within(rowOf('Remote desktop over VPN is very slow'))
      .getAllByRole('cell')
      .map((c) => c.textContent);
    expect(zeroHelpfulCells[4]).toBe('This Project only');
    expect(zeroHelpfulCells[7]).toBe('0% helpful (4)');
    unmount();

    await openSolutions('/solutions?page=2');
    expect(dataRows().map((row) => within(row).getAllByRole('cell')[0]?.textContent)).toEqual([
      '21',
      '22',
      '23',
      '24',
      '25',
      '26',
      '27',
      '28',
      '29',
      '30',
    ]);
  });

  it('AC-001.6 filters by Department from page 1, and All Departments removes it', async () => {
    const requests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?page=2');
    await pick(user, 'Department', 'HR');
    await waitFor(() => expect(router.state.location.search).toBe(`?departmentId=${HR_ID}`));
    await waitFor(() => expect(screen.getByText('Total 10 items')).toBeInTheDocument());
    expect(requests.at(-1)?.get('departmentId')).toBe(HR_ID);
    expect(requests.at(-1)?.get('page')).toBe('0');

    await pick(user, 'Department', 'All Departments');
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());
  });

  it('AC-001.7 offers all five sources and eight statuses, filters from page 1, and defaults remove them', async () => {
    const { user, router } = await openSolutions('/solutions?page=2');
    await user.click(screen.getByRole('combobox', { name: 'Source' }));
    for (const label of ['All', 'Solution Form', 'Jira import', 'CSV', 'Manual', 'Update']) {
      expect(await findOption(label)).toBeInTheDocument();
    }
    await user.click(await findOption('CSV'));
    await waitFor(() => expect(router.state.location.search).toBe('?source=CSV'));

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
  });

  it('AC-001.8 makes Title, Project, Review due date and Updated sortable, keeps No. unsortable and ignores unsupported sorts', async () => {
    const requests = recordTicketRequests();
    const { user, router, unmount } = await openSolutions();
    const table = screen.getByRole('table');
    const sortable = ['Title', 'Project', 'Review due date', 'Updated'];
    for (const header of within(table).getAllByRole('columnheader')) {
      expect(header.classList.contains('ant-table-column-has-sorters')).toBe(
        sortable.includes(header.textContent ?? ''),
      );
    }
    await user.click(within(table).getByRole('columnheader', { name: 'No.' }));
    expect(router.state.location.search).toBe('');
    await user.click(within(table).getByRole('columnheader', { name: 'Title' }));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=title%2Casc'));
    await waitFor(() => expect(dataRows()[0]).toHaveTextContent('Bank account change not saved'));
    unmount();

    await openSolutions('/solutions?sort=sourceTicketId%2Casc');
    expect(requests.at(-1)?.getAll('sort')).toEqual(['updatedAt,desc']);
  });

  it('AC-001.9 shows the total and loads another page with the same filters and sort', async () => {
    const requests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?sort=title%2Casc');
    expect(screen.getByText('Total 30 items')).toBeInTheDocument();
    await user.click(screen.getByTitle('2'));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=title%2Casc&page=2'));
    await waitFor(() => expect(dataRows()).toHaveLength(10));
    expect(requests.at(-1)?.get('page')).toBe('1');
    expect(requests.at(-1)?.getAll('sort')).toEqual(['title,asc']);
  });

  it('AC-001.10 restores filters from a shared link and ignores malformed URL parameters', async () => {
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
    expect(selected('Solution scope')).toBe('Whole company');
    expect(selected('Source')).toBe('Solution Form');
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeChecked();
    expect(requests[0]?.get('projectId')).toBe(ITSUP_ID);
    expect(requests[0]?.get('mine')).toBe('true');
    unmount();

    const invalidRequests = recordTicketRequests();
    await openSolutions(
      '/solutions?projectId=bad&departmentId=not-a-uuid&source=FAX&status=FOO&scope=BAR&mine=yes',
    );
    for (const name of ['projectId', 'departmentId', 'source', 'status', 'scope', 'mine']) {
      expect(invalidRequests[0]?.has(name)).toBe(false);
    }
  });

  it('AC-001.11 shows the loading state while the list loads', async () => {
    server.use(
      http.get('*/api/v1/tickets', async () => {
        await delay('infinite');
      }),
    );
    renderApp('/solutions');
    await waitFor(() => expect(document.querySelector('.ant-spin-spinning')).toBeInTheDocument(), {
      timeout: 5000,
    });
  });

  it('AC-001.12 shows MSG04 when the API returns no ticket', async () => {
    server.use(
      getGetTicketsMockHandler({
        content: [],
        page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
      }),
    );
    renderApp('/solutions');
    await findLoadedEmptyTable();
  });

  it('AC-001.13 shows the error state with Try again, which reloads the list', async () => {
    let failures = 1;
    server.use(
      http.get('*/api/v1/tickets', () => {
        if (failures-- > 0) return problem(500);
      }),
    );
    const user = userEvent.setup();
    renderApp('/solutions');
    expect(await screen.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(
      await screen.findByRole('link', { name: 'VPN disconnects every 10 minutes on home Wi-Fi' }),
    ).toBeInTheDocument();
  });

  it('AC-001.14 shows a title with HTML as plain text', async () => {
    const html = '<img src=x onerror=alert(1)>Printer <b>down</b>';
    server.use(
      getGetTicketsMockHandler({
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
      }),
    );
    await openSolutions();
    expect(screen.getByText(html)).toBeInTheDocument();
    expect(screen.getByRole('table').querySelector('img, b')).toBeNull();
  });

  it('AC-001.15 filters by Project from page 1, and All Projects removes it', async () => {
    const requests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?page=2');
    await pick(user, 'Project', 'ITNET');
    await waitFor(() => expect(router.state.location.search).toBe(`?projectId=${ITNET_ID}`));
    await waitFor(() => expect(requests.at(-1)?.get('projectId')).toBe(ITNET_ID));
    expect(requests.at(-1)?.get('page')).toBe('0');

    await pick(user, 'Project', 'All Projects');
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('AC-001.16 filters by Solution scope from page 1, and All scopes removes it', async () => {
    const requests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?page=2');
    await user.click(screen.getByRole('combobox', { name: 'Solution scope' }));
    for (const label of ['All scopes', 'Department', 'Whole company', 'This Project only']) {
      expect(await findOption(label)).toBeInTheDocument();
    }
    await user.click(await findOption('Whole company'));
    await waitFor(() => expect(router.state.location.search).toBe('?scope=COMPANY'));
    await waitFor(() => expect(requests.at(-1)?.get('scope')).toBe('COMPANY'));
    expect(requests.at(-1)?.get('page')).toBe('0');

    await pick(user, 'Solution scope', 'All scopes');
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('AC-001.17 toggles the Mine switch from page 1 and removes mine when turned off', async () => {
    const requests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?page=2');
    const mine = screen.getByRole('switch', { name: 'Mine' });
    await user.click(mine);
    await waitFor(() => expect(router.state.location.search).toBe('?mine=true'));
    await waitFor(() => expect(requests.at(-1)?.get('mine')).toBe('true'));
    expect(requests.at(-1)?.get('page')).toBe('0');
    expect(mine).toBeChecked();

    await user.click(mine);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(screen.getByText('Total 30 items')).toBeInTheDocument());
    expect(mine).not.toBeChecked();
  });

  it('AC-001.18 redirects /tickets and /search to /solutions with replace, keeping only the nine known parameters', async () => {
    const { router: fromTickets, unmount } = renderApp(
      `/tickets?keyword=vpn&projectId=${ITSUP_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=COMPANY&source=SOLUTION_FORM&mine=true&page=2&sort=title%2Casc&unknown=1`,
    );
    await waitFor(() => expect(fromTickets.state.location.pathname).toBe('/solutions'), {
      timeout: 5000,
    });
    const keptTickets = new URLSearchParams(fromTickets.state.location.search);
    expect(keptTickets.has('keyword')).toBe(false);
    expect(keptTickets.has('unknown')).toBe(false);
    expect(keptTickets.get('projectId')).toBe(ITSUP_ID);
    expect(keptTickets.get('departmentId')).toBe(IT_ID);
    expect(keptTickets.get('status')).toBe('PUBLISHED');
    expect(keptTickets.get('scope')).toBe('COMPANY');
    expect(keptTickets.get('source')).toBe('SOLUTION_FORM');
    expect(keptTickets.get('mine')).toBe('true');
    expect(keptTickets.get('page')).toBe('2');
    expect(keptTickets.get('sort')).toBe('title,asc');
    expect(fromTickets.state.historyAction).toBe('REPLACE');
    unmount();

    const { router: fromSearch } = renderApp(
      `/search?q=vpn&resolvedFrom=2026-09-01&resolvedTo=2026-09-30&departmentId=${IT_ID}`,
    );
    await waitFor(() => expect(fromSearch.state.location.pathname).toBe('/solutions'), {
      timeout: 5000,
    });
    expect(fromSearch.state.location.search).toBe(`?q=vpn&departmentId=${IT_ID}`);
    expect(fromSearch.state.historyAction).toBe('REPLACE');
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

    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await findOption('All Projects')).toBeInTheDocument();
    expect(document.querySelectorAll('.ant-select-item-option')).toHaveLength(1);

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    expect(await findOption('All Departments')).toBeInTheDocument();
    const deptDropdown = document.querySelectorAll('.ant-select-dropdown')[1];
    expect(deptDropdown?.querySelectorAll('.ant-select-item-option')).toHaveLength(1);
  });
});

function recordSearchRequests(): URLSearchParams[] {
  const requests: URLSearchParams[] = [];
  server.use(
    http.get('*/api/v1/search/tickets', ({ request }) => {
      requests.push(new URL(request.url).searchParams);
    }),
  );
  return requests;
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

describe('SolutionsPage (search mode)', () => {
  it('AC-002.1 shows the Search box, filters and Results area in place of the table when a query is set', async () => {
    await openSearchResults('/solutions?q=vpn', { role: 'TICKET_RESOLVER' });
    expect(screen.getByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('vpn');
    for (const label of ['Project', 'Department', 'Status', 'Solution scope', 'Source']) {
      expect(screen.getByRole('combobox', { name: label })).toBeInTheDocument();
    }
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeInTheDocument();
    expect(resultsRegion()).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });

  it('AC-002.2 sends no search request and shows the table when there is no query or only white space', async () => {
    const requests = recordSearchRequests();
    const { unmount } = await openSolutions('/solutions');
    expect(screen.queryByRole('region', { name: 'Results' })).not.toBeInTheDocument();
    expect(requests).toHaveLength(0);
    unmount();

    await openSolutions('/solutions?q=%20%20');
    expect(screen.queryByRole('region', { name: 'Results' })).not.toBeInTheDocument();
    expect(screen.getByRole('table')).toBeInTheDocument();
    expect(requests).toHaveLength(0);
  });

  it('AC-002.3 searches trimmed text on Enter with page 0 and size 20, and ignores blank Enter or typing alone', async () => {
    const requests = recordSearchRequests();
    const { user, router } = await openSolutions('/solutions');
    const box = screen.getByRole('searchbox', { name: 'Search' });
    await user.type(box, '  vpn ');
    expect(router.state.location.search).toBe('');
    expect(requests).toHaveLength(0);

    await user.keyboard('{Enter}');
    await waitFor(() => expect(router.state.location.search).toBe('?q=vpn'));
    await waitFor(() => expect(cardTitles()).toHaveLength(3));
    expect(requests.map((r) => r.toString())).toEqual(['q=vpn&page=0&size=20']);

    await user.clear(box);
    await user.type(box, '   {Enter}');
    expect(router.state.location.search).toBe('?q=vpn');
    expect(requests).toHaveLength(1);
  });

  it('AC-002.4 caps the Search box at 200 characters and shows the placeholder', async () => {
    const { user } = await openSolutions('/solutions');
    const box = screen.getByRole('searchbox', { name: 'Search' });
    expect(box).toHaveAttribute('placeholder', 'For example: VPN drops every few minutes');
    await user.click(box);
    await user.paste('x'.repeat(220));
    expect(box).toHaveValue('x'.repeat(200));
  });

  it('AC-002.5 sends all search filters, restricts Status to Published/Needs update and drops another status when adding a query', async () => {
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
  });

  it('AC-002.6 searches again from page 1 when a filter changes with a query, and reloads the table without a query', async () => {
    server.use(oneSearchPage([SAMPLE_RESULT], 25));
    const searchRequests = recordSearchRequests();
    const { user, router, unmount } = await openSearchResults('/solutions?q=vpn&page=2');
    await pick(user, 'Source', 'CSV');
    await waitFor(() => expect(router.state.location.search).toBe('?q=vpn&source=CSV'));
    await waitFor(() => expect(searchRequests.at(-1)?.get('page')).toBe('0'));
    expect(searchRequests.at(-1)?.get('source')).toBe('CSV');
    unmount();

    const listRequests = recordTicketRequests();
    const { user: user2 } = await openSolutions('/solutions');
    const beforeSearch = searchRequests.length;
    await pick(user2, 'Source', 'CSV');
    await waitFor(() => expect(listRequests.at(-1)?.get('source')).toBe('CSV'));
    expect(searchRequests).toHaveLength(beforeSearch);
  });

  it('AC-002.7 shows result cards in API order with scope, resolved date, helpful rate with count and excerpt', async () => {
    await openSearchResults('/solutions?q=vpn');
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
    const zero = cardOf('Remote desktop over VPN is very slow');
    expect(zero).toHaveTextContent('ITNET · IT · This Project only · Resolved 15/09/2026 09:00');
    expect(within(zero).getByText('0% helpful (4)')).toBeInTheDocument();
  });

  it('AC-002.8 hides the helpful rate and icon when helpfulRate is null', async () => {
    await openSearchResults('/solutions?q=vpn');
    const card = cardOf('VPN cannot connect after the Windows update');
    expect(card).not.toHaveTextContent('helpful');
    expect(card.querySelector('.anticon-like')).toBeNull();
  });

  it('AC-002.9 shows Total N items and loads another page with the same query and filters', async () => {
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
  });

  it('AC-002.10 runs the search of a shared link, reflects filter values, caps q at 200 and ignores invalid filters', async () => {
    const requests = recordSearchRequests();
    const { unmount } = await openSearchResults(
      `/solutions?q=vpn&projectId=${ITNET_ID}&departmentId=${IT_ID}&status=PUBLISHED&scope=PROJECT&source=JIRA_IMPORT&mine=true`,
    );
    expect(cardTitles()).toEqual(['Remote desktop over VPN is very slow']);
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue('vpn');
    await waitFor(() => expect(selected('Project')).toBe('ITNET'));
    expect(selected('Department')).toBe('IT');
    expect(selected('Status')).toBe('Published');
    expect(selected('Solution scope')).toBe('This Project only');
    expect(selected('Source')).toBe('Jira import');
    expect(screen.getByRole('switch', { name: 'Mine' })).toBeChecked();
    unmount();

    const long = 'vpn'.padEnd(250, 'x');
    renderApp(`/solutions?q=${long}&source=FAX&status=DRAFT`);
    expect(
      await within(
        await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 }),
      ).findByText(msg('MSG04')),
    ).toBeInTheDocument();
    expect(requests.at(-1)?.toString()).toBe(`q=${long.slice(0, 200)}&page=0&size=20`);
    expect(screen.getByRole('searchbox', { name: 'Search' })).toHaveValue(long.slice(0, 200));
  });

  it('AC-002.11 shows the loading state in Results while a search loads', async () => {
    server.use(
      http.get('*/api/v1/search/tickets', async () => {
        await delay('infinite');
      }),
    );
    renderApp('/solutions?q=vpn');
    const region = await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 });
    expect(await within(region).findByText('Loading ...')).toBeInTheDocument();
  });

  it('AC-002.12 shows MSG04 in Results when no search result matches', async () => {
    const { user } = await openSolutions('/solutions');
    await user.type(screen.getByRole('searchbox', { name: 'Search' }), 'zzz{Enter}');
    const region = await screen.findByRole('region', { name: 'Results' });
    expect(await within(region).findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-002.13 shows the error state with Try again, which runs the same search again', async () => {
    server.use(oneSearchPage([SAMPLE_RESULT], 25));
    let failures = 1;
    server.use(
      http.get('*/api/v1/search/tickets', () => {
        if (failures-- > 0) return problem(500);
      }),
    );
    const requests = recordSearchRequests();
    const user = userEvent.setup();
    renderApp('/solutions?q=vpn&source=JIRA_IMPORT&page=2');
    const region = await screen.findByRole('region', { name: 'Results' }, { timeout: 5000 });
    expect(await within(region).findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
      msg('MSG06'),
    );
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(cardTitles()).toHaveLength(1));
    expect(requests.map((r) => r.toString())).toEqual([
      'q=vpn&source=JIRA_IMPORT&page=1&size=20',
      'q=vpn&source=JIRA_IMPORT&page=1&size=20',
    ]);
  });

  it('AC-002.14 shows a result title and excerpt with HTML as plain text', async () => {
    const title = '<img src=x onerror=alert(1)>Printer <b>down</b>';
    const excerpt = '<script>alert(1)</script>Restart the <i>spooler</i>.';
    server.use(oneSearchPage([{ ...SAMPLE_RESULT, title, excerpt }]));
    await openSearchResults('/solutions?q=printer');
    expect(screen.getByText(title)).toBeInTheDocument();
    expect(screen.getByText(excerpt)).toBeInTheDocument();
    expect(resultsRegion().querySelector('img, b, i, script')).toBeNull();
  });

  it('AC-002.15 shows "Resolved —" when resolvedAt is null (BUG-392)', async () => {
    server.use(oneSearchPage([{ ...SAMPLE_RESULT, resolvedAt: null }]));
    await openSearchResults('/solutions?q=vpn');
    expect(cardOf(SAMPLE_RESULT.title)).toHaveTextContent(
      'ITSUP · IT · Whole company · Resolved —',
    );
  });

  it('AC-002.16 keeps focus in the Search box on search and returns to the table from page 1 with the same filters on clear or back', async () => {
    const listRequests = recordTicketRequests();
    const { user, router } = await openSolutions('/solutions?source=CSV');
    const box = screen.getByRole('searchbox', { name: 'Search' });
    await user.type(box, 'onedrive{Enter}');
    await waitFor(() =>
      expect(cardTitles()).toEqual(['OneDrive sync stuck at processing changes']),
    );
    expect(box).toHaveFocus();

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

  it('AC-002.17 shows the Needs update tag and warning line only on NEEDS_UPDATE cards', async () => {
    await openSearchResults('/solutions?q=e');
    const needsUpdateCard = cardOf('Docking station shows no external monitor');
    expect(within(needsUpdateCard).getByText('Needs update')).toBeInTheDocument();
    expect(
      within(needsUpdateCard).getByText('This Solution may be outdated or wrong'),
    ).toBeInTheDocument();

    const publishedCard = cardOf('VPN disconnects every 10 minutes on home Wi-Fi');
    expect(within(publishedCard).queryByText('Needs update')).not.toBeInTheDocument();
    expect(
      within(publishedCard).queryByText('This Solution may be outdated or wrong'),
    ).not.toBeInTheDocument();
  });
});
