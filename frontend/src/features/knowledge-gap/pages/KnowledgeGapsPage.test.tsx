import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { KnowledgeGapDetail, KnowledgeGapPage } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { formatDate, formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { DEPARTMENT_IDS, GAP_IDS, seedKnowledgeGaps } from '../mocks/data';
import { knowledgeGapStore, setKnowledgeGaps } from '../mocks/state';

const EMPTY_PAGE: KnowledgeGapPage = {
  content: [],
  page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
};

const UNKNOWN_DEPARTMENT_ID = '00000000-0000-4000-8000-0000000000ff';

function findSeededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

function formatIsoDay(isoDate: string | null): string {
  return isoDate ? formatDate(`${isoDate}T00:00:00+07:00`) : '';
}

function makeOpenGap(index: number): KnowledgeGapDetail {
  const base = seedKnowledgeGaps()[3];
  if (!base) throw new Error('Missing base Knowledge gap fixture');
  const suffix = String(index).padStart(4, '0');
  return {
    ...base,
    id: `00000000-0000-4000-8000-00000010${suffix}`,
    title: `Knowledge gap topic ${String(index).padStart(2, '0')}`,
    signalCount: 40 - index,
    signalCountLast30Days: 30 - index,
  };
}

/** Records the list requests (GET /knowledge-gaps) of the test. */
function recordListRequests(): URL[] {
  const listRequests: URL[] = [];
  const onRequest = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    if (url.pathname.endsWith('/knowledge-gaps')) listRequests.push(url);
  };
  server.events.on('request:start', onRequest);
  onTestFinished(() => {
    server.events.removeListener('request:start', onRequest);
  });
  return listRequests;
}

async function findTable() {
  return screen.findByRole('table', { name: 'Knowledge gaps' }, { timeout: 5000 });
}

describe('KnowledgeGapsPage', () => {
  beforeAll(async () => {
    await import('./KnowledgeGapsPage');
  });

  it('AC-010.2 lists open Knowledge gaps in server order with all columns, Reopened mark, No Department and Overdue due date, scopes list and Department options by role, and denies Admin and Employee with MSG08', async () => {
    const user = userEvent.setup();
    const kmView = renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });

    const table = await findTable();
    expect(screen.getByRole('heading', { level: 1, name: 'Knowledge gaps' })).toBeInTheDocument();

    for (const label of [
      'Title',
      'Department',
      'Status',
      'Signals (30 days)',
      'Last signal',
      'Assignee',
      'Due date',
    ]) {
      expect(within(table).getByRole('columnheader', { name: label })).toBeInTheDocument();
    }

    const statusGroup = screen.getByRole('group', { name: 'Status' });
    expect(within(statusGroup).getByRole('radio', { name: 'Open' })).toBeChecked();

    const rows = within(table).getAllByRole('row').slice(1);
    expect(rows).toHaveLength(5);

    const itOverdue = findSeededGap(GAP_IDS.itOverdue);
    const hrReopened = findSeededGap(GAP_IDS.hrReopened);
    const noDepartment = findSeededGap(GAP_IDS.noDepartment);

    const [firstRow, secondRow, thirdRow, fourthRow, fifthRow] = rows;
    if (!firstRow || !secondRow || !thirdRow || !fourthRow || !fifthRow) {
      throw new Error('Expected 5 open Knowledge gap rows');
    }

    expect(
      within(firstRow).getByRole('link', { name: 'How to reset a shared mailbox' }),
    ).toHaveAttribute('href', paths.knowledgeGapDetail(GAP_IDS.itOverdue));
    expect(firstRow).toHaveTextContent('IT');
    expect(within(firstRow).getByText('Open')).toBeInTheDocument();
    expect(within(firstRow).queryByText('Reopened')).not.toBeInTheDocument();
    expect(firstRow).toHaveTextContent('9 (14 total)');
    expect(firstRow).toHaveTextContent(formatDateTime(itOverdue.lastSignalAt));
    expect(firstRow).toHaveTextContent('Phạm Quốc Bảo');
    expect(firstRow).toHaveTextContent(formatIsoDay(itOverdue.dueDate));
    expect(within(firstRow).getByText('Overdue')).toBeInTheDocument();

    expect(within(secondRow).getByRole('link', { name: 'Onboarding checklist' })).toHaveAttribute(
      'href',
      paths.knowledgeGapDetail(GAP_IDS.hrReopened),
    );
    expect(secondRow).toHaveTextContent('HR');
    expect(within(secondRow).getByText('Open')).toBeInTheDocument();
    expect(within(secondRow).getByText('Reopened')).toBeInTheDocument();
    expect(secondRow).toHaveTextContent('7 (11 total)');
    expect(secondRow).toHaveTextContent(formatDateTime(hrReopened.lastSignalAt));
    expect(secondRow).toHaveTextContent('Đỗ Minh Quân');
    expect(within(secondRow).queryByText('Overdue')).not.toBeInTheDocument();

    expect(
      within(thirdRow).getByRole('link', { name: 'Where to request visitor parking badges' }),
    ).toHaveAttribute('href', paths.knowledgeGapDetail(GAP_IDS.noDepartment));
    expect(thirdRow).toHaveTextContent('No Department');
    expect(thirdRow).toHaveTextContent('6');
    expect(thirdRow).toHaveTextContent(formatDateTime(noDepartment.lastSignalAt));
    expect(thirdRow).toHaveTextContent('Lê Thu Hương');
    expect(thirdRow).toHaveTextContent(formatIsoDay(noDepartment.dueDate));
    expect(within(thirdRow).queryByText('Overdue')).not.toBeInTheDocument();

    expect(fourthRow).toHaveTextContent('Configure SSO on Linux workstations');
    expect(fifthRow).toHaveTextContent('Submit international travel expense receipts');
    expect(
      screen.queryByRole('link', { name: 'VPN drops every hour on home network' }),
    ).not.toBeInTheDocument();
    expect(screen.getByText('Total 5 items')).toBeInTheDocument();
    kmView.unmount();

    // A Project Manager sees the topics of the managed Department and its Departments, no No Department.
    const pmView = renderApp('/knowledge-gaps', { role: 'PROJECT_MANAGER' });
    const pmTable = await findTable();
    expect(within(pmTable).getAllByRole('row').slice(1)).toHaveLength(3);
    expect(
      within(pmTable).getByRole('link', { name: 'How to reset a shared mailbox' }),
    ).toBeInTheDocument();
    expect(within(pmTable).getByRole('link', { name: 'Onboarding checklist' })).toBeInTheDocument();
    expect(
      within(pmTable).getByRole('link', { name: 'Configure SSO on Linux workstations' }),
    ).toBeInTheDocument();
    expect(
      within(pmTable).queryByRole('link', { name: 'Where to request visitor parking badges' }),
    ).not.toBeInTheDocument();

    const pmDepartment = screen.getByRole('combobox', { name: 'Department' });
    await waitFor(() => expect(pmDepartment).toBeEnabled());
    await user.click(pmDepartment);
    expect(await screen.findByRole('option', { name: 'IT' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'HR' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'No Department' })).not.toBeInTheDocument();
    pmView.unmount();

    // A Ticket Resolver sees the topics assigned to them.
    const trView = renderApp('/knowledge-gaps', { role: 'TICKET_RESOLVER' });
    const trTable = await findTable();
    expect(within(trTable).getAllByRole('row').slice(1)).toHaveLength(1);
    expect(
      within(trTable).getByRole('link', { name: 'How to reset a shared mailbox' }),
    ).toBeInTheDocument();

    const trDepartment = screen.getByRole('combobox', { name: 'Department' });
    await waitFor(() => expect(trDepartment).toBeEnabled());
    await user.click(trDepartment);
    expect(await screen.findByRole('option', { name: 'IT' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'No Department' })).not.toBeInTheDocument();
    trView.unmount();

    for (const role of ['ADMIN', 'EMPLOYEE'] as const) {
      const denied = renderApp('/knowledge-gaps', { role });
      expect(
        await screen.findByText(msg('MSG08'), {}, { timeout: 5000 }),
        role,
      ).toBeInTheDocument();
      expect(screen.queryByRole('table', { name: 'Knowledge gaps' })).not.toBeInTheDocument();
      denied.unmount();
    }
  });

  it('AC-010.3 switches status, Assigned to me and Department (including No Department and All Departments), reloads from page 0, keeps the filters in the URL and restores them from it', async () => {
    const user = userEvent.setup();
    const listRequests = recordListRequests();

    const { router, unmount } = renderApp('/knowledge-gaps?page=2', {
      role: 'KNOWLEDGE_MANAGER',
    });
    await findTable();

    const statusGroup = screen.getByRole('group', { name: 'Status' });
    await user.click(within(statusGroup).getByText('Closed'));
    const closedLink = await screen.findByRole('link', {
      name: 'VPN drops every hour on home network',
    });
    const closedRow = closedLink.closest('tr');
    if (!closedRow) throw new Error('Expected closed topic row');
    expect(within(closedRow).getByText('Closed')).toBeInTheDocument();
    expect(within(closedRow).queryByText('Overdue')).not.toBeInTheDocument();
    expect(router.state.location.search).toBe('?status=CLOSED');
    expect(listRequests.at(-1)?.searchParams.get('status')).toBe('CLOSED');
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    await user.click(within(statusGroup).getByText('All'));
    expect(await screen.findByText('Total 6 items')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?status=ALL');
    expect(listRequests.at(-1)?.searchParams.get('status')).toBe('ALL');
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    await user.click(within(statusGroup).getByText('Open'));
    expect(await screen.findByText('Total 5 items')).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    expect(listRequests.at(-1)?.searchParams.get('status')).toBe('OPEN');
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    const assignedCheckbox = screen.getByRole('checkbox', { name: 'Assigned to me' });
    await user.click(assignedCheckbox);
    expect(
      await screen.findByRole('link', { name: 'Where to request visitor parking badges' }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Total 1 item')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?assignedToMe=true');
    expect(listRequests.at(-1)?.searchParams.get('assignedToMe')).toBe('true');
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    await user.click(assignedCheckbox);
    expect(await screen.findByText('Total 5 items')).toBeInTheDocument();

    const departmentSelect = screen.getByRole('combobox', { name: 'Department' });
    await waitFor(() => expect(departmentSelect).toBeEnabled());
    await user.click(departmentSelect);
    await user.click(await screen.findByRole('option', { name: 'No Department' }));
    expect(await screen.findByText('Total 1 item')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Where to request visitor parking badges' }),
    ).toBeInTheDocument();
    expect(router.state.location.search).toBe('?departmentId=none');
    expect(listRequests.at(-1)?.searchParams.get('departmentId')).toBe('none');
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    await user.click(departmentSelect);
    await user.click(await screen.findByRole('option', { name: 'IT' }));
    expect(await screen.findByText('Total 2 items')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'How to reset a shared mailbox' })).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Configure SSO on Linux workstations' }),
    ).toBeInTheDocument();
    expect(router.state.location.search).toBe(`?departmentId=${DEPARTMENT_IDS.it}`);

    await user.click(departmentSelect);
    await user.click(await screen.findByRole('option', { name: 'All Departments' }));
    expect(await screen.findByText('Total 5 items')).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    unmount();

    // Reloading a shared URL restores all three filters together.
    renderApp('/knowledge-gaps?status=ALL&assignedToMe=true&departmentId=none', {
      role: 'KNOWLEDGE_MANAGER',
    });
    expect(
      await screen.findByRole(
        'link',
        { name: 'Where to request visitor parking badges' },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(
      within(screen.getByRole('group', { name: 'Status' })).getByRole('radio', { name: 'All' }),
    ).toBeChecked();
    expect(screen.getByRole('checkbox', { name: 'Assigned to me' })).toBeChecked();
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();
  });

  it('AC-010.3 paginates 20 rows per page, keeps page in the URL, resets to page 0 when a filter changes, and ignores an invalid departmentId in the URL without sending it to the API', async () => {
    setKnowledgeGaps(Array.from({ length: 25 }, (_, index) => makeOpenGap(index + 1)));
    const user = userEvent.setup();
    const listRequests = recordListRequests();
    const { router } = renderApp('/knowledge-gaps?departmentId=not-a-uuid', {
      role: 'KNOWLEDGE_MANAGER',
    });
    const pageOf = () => new URLSearchParams(router.state.location.search).get('page');
    // The pager ignores clicks (pointer-events: none) while the list is loading: wait until it takes them.
    const clickPage = async (title: string) => {
      await waitFor(() =>
        expect(getComputedStyle(screen.getByTitle(title)).pointerEvents).not.toBe('none'),
      );
      await user.click(screen.getByTitle(title));
    };

    const table = await findTable();
    expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20);
    expect(screen.getByText('Total 25 items')).toBeInTheDocument();
    expect(listRequests.length).toBeGreaterThan(0);
    expect(listRequests.some((url) => url.searchParams.has('departmentId'))).toBe(false);

    await clickPage('2');
    await waitFor(() => expect(within(table).getAllByRole('row').slice(1)).toHaveLength(5));
    expect(pageOf()).toBe('2');

    await clickPage('1');
    await waitFor(() => expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20));
    expect(pageOf()).toBeNull();

    await clickPage('2');
    await waitFor(() => expect(pageOf()).toBe('2'));
    await user.click(within(screen.getByRole('group', { name: 'Status' })).getByText('All'));
    await waitFor(() => expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20));
    expect(pageOf()).toBeNull();
    expect(new URLSearchParams(router.state.location.search).get('status')).toBe('ALL');
  });

  it('drops an unknown departmentId from the URL and the request, and keeps a known one (BUG-447)', async () => {
    const listRequests = recordListRequests();
    let releaseDepartments: (() => void) | undefined;
    const departmentsPending = new Promise<void>((resolve) => {
      releaseDepartments = resolve;
    });
    onTestFinished(() => releaseDepartments?.());
    server.use(
      http.get('*/api/v1/knowledge-gaps/departments', async () => {
        await departmentsPending;
        return undefined;
      }),
    );

    const unknownUrl = `/knowledge-gaps?departmentId=${UNKNOWN_DEPARTMENT_ID}&page=2`;
    const { router, queryClient, unmount } = renderApp(unknownUrl, {
      role: 'KNOWLEDGE_MANAGER',
    });
    const search = () => new URLSearchParams(router.state.location.search);

    // While Departments are still loading, keep the URL param and do not drop it yet.
    await waitFor(() => expect(listRequests.length).toBeGreaterThan(0), { timeout: 5000 });
    expect(search().get('departmentId')).toBe(UNKNOWN_DEPARTMENT_ID);
    expect(listRequests[0]?.searchParams.get('departmentId')).toBe(UNKNOWN_DEPARTMENT_ID);

    releaseDepartments?.();

    await waitFor(() => expect(search().has('departmentId')).toBe(false));
    expect(search().has('page')).toBe(false);
    expect(await screen.findByText('Total 5 items')).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(listRequests.at(-1)?.searchParams.has('departmentId')).toBe(false);
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    // Replacing the stale URL adds no history entry, so Back returns to the previous entry.
    await act(() => router.navigate('/knowledge-gaps?status=CLOSED'));
    await act(() => router.navigate(unknownUrl));
    await waitFor(() => expect(search().has('departmentId')).toBe(false));
    await act(() => router.navigate(-1));
    expect(router.state.location.search).toBe('?status=CLOSED');
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    unmount();

    // A known Department stays in the URL and the request.
    listRequests.length = 0;
    const itUrl = `/knowledge-gaps?departmentId=${DEPARTMENT_IDS.it}`;
    const known = renderApp(itUrl, { role: 'KNOWLEDGE_MANAGER' });

    await findTable();
    const departmentSelect = screen.getByRole('combobox', { name: 'Department' });
    await waitFor(() => expect(departmentSelect).toBeEnabled());
    await waitFor(() => expect(known.queryClient.isFetching()).toBe(0));

    expect(known.router.state.location.search).toBe(`?departmentId=${DEPARTMENT_IDS.it}`);
    expect(screen.getByText('Total 2 items')).toBeInTheDocument();
    expect(listRequests.length).toBeGreaterThan(0);
    expect(
      listRequests.every((url) => url.searchParams.get('departmentId') === DEPARTMENT_IDS.it),
    ).toBe(true);
  });

  it('AC-010.8 shows one error box when both requests fail, and Try again reloads both (BUG-803)', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/knowledge-gaps/departments', () =>
        fails ? problem(500, 'MSG06') : undefined,
      ),
      http.get('*/api/v1/knowledge-gaps', () => (fails ? problem(500, 'MSG06') : undefined)),
    );
    const { queryClient } = renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });

    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);

    fails = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(/^Total \d+ items?$/)).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-010.8 surfaces a Departments lookup failure with MSG06 and retry, and drops the Department filter from the URL (BUG-447)', async () => {
    const user = userEvent.setup();
    const listRequests = recordListRequests();
    let fails = true;
    server.use(
      http.get('*/api/v1/knowledge-gaps/departments', () =>
        fails ? problem(500, 'MSG06') : undefined,
      ),
    );

    const itUrl = `/knowledge-gaps?departmentId=${DEPARTMENT_IDS.it}&page=2`;
    const { router, queryClient } = renderApp(itUrl, { role: 'KNOWLEDGE_MANAGER' });
    const search = () => new URLSearchParams(router.state.location.search);

    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG06'));
    expect(within(alert).getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Department' })).toBeDisabled();

    await waitFor(() => expect(search().has('departmentId')).toBe(false));
    expect(search().has('page')).toBe(false);
    expect(await screen.findByText('Total 5 items')).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(listRequests.at(-1)?.searchParams.has('departmentId')).toBe(false);
    expect(listRequests.at(-1)?.searchParams.get('page')).toBe('0');

    fails = false;
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
  });

  it('AC-010.8 shows loading then MSG_NEW_KG_4 when the list is empty, and MSG06 with Try again when it fails, retrying with the same filters (Edge 35)', async () => {
    const user = userEvent.setup();
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    const requestUrls: string[] = [];
    let mode: 'empty' | 'fails' | 'ok' = 'empty';
    server.use(
      http.get('*/api/v1/knowledge-gaps', async ({ request }) => {
        requestUrls.push(request.url);
        if (mode === 'empty') {
          await pending;
          return HttpResponse.json(EMPTY_PAGE);
        }
        return mode === 'fails' ? problem(500, 'MSG06') : undefined;
      }),
    );

    const emptyView = renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });
    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    finish?.();
    expect(await screen.findByText(msg('MSG_NEW_KG_4'))).toBeInTheDocument();
    emptyView.unmount();

    mode = 'fails';
    requestUrls.length = 0;
    renderApp('/knowledge-gaps?status=CLOSED', { role: 'KNOWLEDGE_MANAGER' });
    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG06'));

    mode = 'ok';
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(
      await screen.findByRole('link', { name: 'VPN drops every hour on home network' }),
    ).toBeInTheDocument();
    expect(requestUrls).toHaveLength(2);
    expect(requestUrls[0]).toBe(requestUrls[1]);
  });

  it('AC-010.9 AC-010.2 renders topic titles strictly as text, never as HTML, and shows a due date with a time and a missing last signal', async () => {
    const htmlTitle = '<script>alert(1)</script><img src=x onerror=alert(1)>';
    const base = seedKnowledgeGaps()[0];
    if (!base) throw new Error('Missing seeded Knowledge gap');
    setKnowledgeGaps([
      { ...base, title: htmlTitle },
      {
        ...makeOpenGap(1),
        dueDate: '2026-12-20T10:00:00Z',
        overdue: false,
        lastSignalAt: '',
        signalCountLast30Days: 0,
      },
    ]);

    renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });
    const link = await screen.findByRole('link', { name: htmlTitle }, { timeout: 5000 });
    expect(link.childNodes).toHaveLength(1);
    expect(link.firstChild?.nodeType).toBe(Node.TEXT_NODE);
    expect(link.firstChild?.textContent).toBe(htmlTitle);
    expect(document.querySelector('script, img[src="x"]')).toBeNull();

    const plainRow = screen.getByRole('link', { name: 'Knowledge gap topic 01' }).closest('tr');
    if (!plainRow) throw new Error('Expected the plain topic row');
    expect(plainRow).toHaveTextContent(formatDate('2026-12-20T10:00:00Z'));
    expect(plainRow).toHaveTextContent('—');
  });

  it('writes a late due date in the normal text colour, the Overdue tag says it is late (BUG-695)', async () => {
    renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });
    const table = await findTable();
    const dueDate = formatIsoDay(findSeededGap(GAP_IDS.itOverdue).dueDate);
    expect(within(table).getByText(dueDate)).not.toHaveClass('ant-typography-danger');
  });

  it('shows the status Open as a tag, as the detail page does (BUG-696)', async () => {
    renderApp('/knowledge-gaps', { role: 'KNOWLEDGE_MANAGER' });
    const table = await findTable();
    const [open] = within(table).getAllByText('Open');
    expect(open).toHaveClass('ant-tag');
  });
});
