import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http } from 'msw';
import { server } from '@/mocks/server';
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
  await screen.findByText(/^Total \d+ items$/, {}, { timeout: 5000 });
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
    await waitFor(() => expect(screen.getByText('Total 28 items')).toBeInTheDocument());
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
    expect(screen.getByText('Total 28 items')).toBeInTheDocument();
    await user.click(screen.getByTitle('2'));
    await waitFor(() => expect(router.state.location.search).toBe('?sort=title%2Casc&page=2'));
    await waitFor(() => expect(dataRows()).toHaveLength(8));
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
    await waitFor(() => expect(screen.getByText('Total 28 items')).toBeInTheDocument());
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
    expect(screen.getByText('Total 28 items')).toBeInTheDocument();

    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await findOption('All Projects')).toBeInTheDocument();
    expect(document.querySelectorAll('.ant-select-item-option')).toHaveLength(1);

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    expect(await findOption('All Departments')).toBeInTheDocument();
    const deptDropdown = document.querySelectorAll('.ant-select-dropdown')[1];
    expect(deptDropdown?.querySelectorAll('.ant-select-item-option')).toHaveLength(1);
  });
});
