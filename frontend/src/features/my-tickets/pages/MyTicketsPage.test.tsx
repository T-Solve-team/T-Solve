import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getListMyTicketsQueryKey, type MyTicketsResponse } from '@/shared/api';
import { getListMyTicketsMockHandler } from '@/shared/api/generated/my-tickets/my-tickets.msw';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { PROJECT_IDS } from '../mocks/data';
import { myTicketsStore } from '../mocks/state';

const LIST = '*/api/v1/my-tickets';
const TRANSITIONS = '*/api/v1/my-tickets/:issueKey/transitions';
const EMPTY: MyTicketsResponse = { linked: true, truncated: false, issues: [] };

function recordRequests() {
  const lists: URL[] = [];
  const transitions: string[] = [];
  const posts: Request[] = [];
  const record = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    if (request.method === 'GET' && url.pathname === '/api/v1/my-tickets') lists.push(url);
    if (url.pathname.endsWith('/transitions')) {
      if (request.method === 'GET') transitions.push(url.pathname);
      if (request.method === 'POST') posts.push(request.clone());
    }
  };
  server.events.on('request:start', record);
  onTestFinished(() => {
    server.events.removeListener('request:start', record);
  });
  return { lists, transitions, posts };
}

async function findTable() {
  const table = await screen.findByRole('table', { name: 'My Tickets' }, { timeout: 5000 });
  await screen.findByRole('link', { name: 'ITSUP-1001' });
  return table;
}

async function openStatus(user: ReturnType<typeof userEvent.setup>, key = 'ITSUP-1001') {
  await user.click(screen.getByRole('button', { name: `Change status of ${key}: Open` }));
}

describe('MyTicketsPage', () => {
  beforeAll(async () => {
    await import('./MyTicketsPage');
  });

  it('AC-024.13 shows the columns and server order, pages 20 at a time and stores the page in the URL', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    const { router } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    const table = await findTable();
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((cell) => cell.textContent),
    ).toEqual(['Issue key', 'Summary', 'Project', 'Priority', 'Status', 'Updated']);
    expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20);
    expect(
      within(table)
        .getAllByRole('link')
        .map((link) => link.textContent),
    ).toEqual(Array.from({ length: 20 }, (_, index) => `ITSUP-${1001 + index}`));
    const first = screen.getByRole('link', { name: 'ITSUP-1001' });
    expect(first).toHaveAttribute('href', 'https://company.atlassian.net/browse/ITSUP-1001');
    expect(first).toHaveAttribute('target', '_blank');
    expect(first).toHaveAttribute('rel', 'noreferrer');
    const row = screen.getByRole('row', { name: /ITSUP-1001/ });
    expect(row).toHaveTextContent('IT Support');
    expect(row).toHaveTextContent('—');
    expect(row).toHaveTextContent(formatDateTime('2026-12-27T10:00:00Z'));
    expect(screen.getByRole('switch', { name: 'Show done' })).not.toBeChecked();
    expect(requests.lists[0]?.searchParams.get('includeDone')).toBe('false');
    expect(requests.transitions).toEqual([]);
    await user.click(screen.getByTitle('2'));
    expect(within(table).getAllByRole('row').slice(1)).toHaveLength(5);
    expect(within(table).getAllByRole('link')[0]).toHaveTextContent('ITSUP-1021');
    expect(router.state.location.search).toBe('?page=2');
    expect(requests.lists).toHaveLength(1);
  });

  it.each(['TICKET_RESOLVER', 'PROJECT_MANAGER'] as const)(
    'AC-024.13 grants %s access and puts My Tickets directly after Solutions in the menu',
    async (role) => {
      renderApp('/my-tickets', { role });
      await findTable();
      const menu = screen.getByRole('menu', { name: 'Main menu' });
      const items = within(menu)
        .getAllByRole('menuitem')
        .map((item) => item.textContent);
      expect(items.indexOf('My Tickets')).toBe(items.indexOf('Solutions') + 1);
      expect(items.indexOf('My Tickets')).toBeGreaterThan(0);
      expect(within(menu).getByRole('link', { name: 'My Tickets' })).toHaveAttribute(
        'href',
        '/my-tickets',
      );
    },
  );

  it.each(['EMPLOYEE', 'ADMIN'] as const)(
    'AC-024.13 denies %s with MSG08 and no menu item',
    async (role) => {
      const requests = recordRequests();
      renderApp('/my-tickets', { role });
      expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
      expect(screen.queryByRole('link', { name: 'My Tickets' })).not.toBeInTheDocument();
      expect(requests.lists).toEqual([]);
    },
  );

  it('AC-024.13 filters by Project id and status in the browser, resets paging, and restores URL filters', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    const { router, unmount } = renderApp('/my-tickets?page=2', { role: 'PROJECT_MANAGER' });
    await screen.findByRole('link', { name: 'ITSUP-1021' }, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await user.click(await screen.findByRole('option', { name: 'IT Network' }));
    expect(await screen.findByRole('link', { name: 'ITNET-2001' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'ITSUP-1001' })).not.toBeInTheDocument();
    expect(router.state.location.search).toBe(`?project=${PROJECT_IDS.itnet}`);
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await user.click(await screen.findByRole('option', { name: 'In Progress' }));
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'ITNET-2002' })).toBeInTheDocument();
    expect(requests.lists).toHaveLength(1);
    const url = `/my-tickets${router.state.location.search}`;
    unmount();
    renderApp(url, { role: 'PROJECT_MANAGER' });
    expect(
      await screen.findByRole('link', { name: 'ITNET-2002' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();
  });

  it('AC-024.13 ignores an unknown Project and keeps a selected status with no matches as an option', async () => {
    const user = userEvent.setup();
    const { queryClient } = renderApp('/my-tickets?project=unknown&status=Waiting', {
      role: 'TICKET_RESOLVER',
    });
    await waitFor(() =>
      expect(
        queryClient.getQueryState(getListMyTicketsQueryKey({ includeDone: false }))?.status,
      ).toBe('success'),
    );
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.getByText('All Projects')).toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    expect(await screen.findByRole('option', { name: 'Waiting' })).toBeInTheDocument();
    await user.click(screen.getByRole('option', { name: 'All statuses' }));
    expect(await screen.findByRole('link', { name: 'ITSUP-1001' })).toBeInTheDocument();
  });

  it('AC-024.13 sends includeDone=true for Show done and keeps done in the URL', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    const { router } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(screen.getByRole('switch', { name: 'Show done' }));
    expect(await screen.findByText('Total 28 items')).toBeInTheDocument();
    expect(requests.lists.at(-1)?.searchParams.get('includeDone')).toBe('true');
    expect(router.state.location.search).toBe('?done=true');
    await user.click(screen.getByTitle('2'));
    expect(
      await screen.findByRole('button', { name: 'Change status of ITSUP-1026: Done' }),
    ).toBeInTheDocument();
  });

  it('AC-024.13 clamps the URL page when Refresh shrinks the list', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/my-tickets?page=2', { role: 'TICKET_RESOLVER' });
    await screen.findByRole('link', { name: 'ITSUP-1021' }, { timeout: 5000 });
    myTicketsStore.issues = myTicketsStore.issues.slice(0, 3);
    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    expect(await screen.findByRole('link', { name: 'ITSUP-1001' })).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(screen.getByText('Total 3 items')).toBeInTheDocument();
  });

  it.each([
    [true, 'MSG04'],
    [false, 'MSG_NEW_MT_1'],
  ] as const)('AC-024.3 AC-024.13 shows %s linked empty state as %s', async (linked, code) => {
    server.use(getListMyTicketsMockHandler({ ...EMPTY, linked }));
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await waitFor(
      () =>
        expect(
          queryClient.getQueryState(getListMyTicketsQueryKey({ includeDone: false }))?.status,
        ).toBe('success'),
      { timeout: 5000 },
    );
    expect(screen.getByText(msg(code))).toBeInTheDocument();
  });

  it('AC-024.13 loads no transitions until opened and shows MSG_NEW_MT_2 for an issue with none', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    expect(requests.transitions).toEqual([]);
    await openStatus(user, 'ITSUP-1002');
    expect(await screen.findByRole('menuitem', { name: msg('MSG_NEW_MT_2') })).toHaveAttribute(
      'aria-disabled',
      'true',
    );
    expect(requests.transitions).toEqual(['/api/v1/my-tickets/ITSUP-1002/transitions']);
  });

  it('AC-024.8 disables a blocked transition with MSG_NEW_MT_3 and offers the enabled Jira link', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await openStatus(user, 'ITSUP-1003');
    const blocked = await screen.findByRole('menuitem', { name: `Done ${msg('MSG_NEW_MT_3')}` });
    expect(blocked).toHaveAttribute('aria-disabled', 'true');
    await user.click(blocked);
    expect(requests.posts).toEqual([]);
    const link = screen.getByRole('link', { name: 'Open in Jira' });
    expect(link).toHaveAttribute('href', 'https://company.atlassian.net/browse/ITSUP-1003');
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noreferrer');
    expect(screen.getByRole('menuitem', { name: 'Open in Jira' })).not.toHaveAttribute(
      'aria-disabled',
      'true',
    );
  });

  it('AC-024.5 AC-024.13 opens with the keyboard, shows Loading ..., and reads transitions fresh on every opening', async () => {
    const user = userEvent.setup();
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    let calls = 0;
    server.use(
      http.get(TRANSITIONS, async () => {
        calls += 1;
        if (calls === 1) await pending;
        return HttpResponse.json(
          calls === 1
            ? [
                {
                  id: 'start',
                  status: { name: 'In Progress', category: 'indeterminate' },
                  blocked: false,
                },
              ]
            : [],
        );
      }),
    );
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const button = screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' });
    act(() => button.focus());
    await user.keyboard('{Enter}');
    expect(await screen.findByRole('menuitem', { name: 'Loading ...' })).toHaveAttribute(
      'aria-disabled',
      'true',
    );
    release?.();
    await screen.findByRole('menuitem', { name: 'In Progress' });
    await user.click(button);
    await waitFor(() =>
      expect(screen.queryByRole('menuitem', { name: 'In Progress' })).not.toBeInTheDocument(),
    );
    await user.click(button);
    expect(await screen.findByRole('menuitem', { name: msg('MSG_NEW_MT_2') })).toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'In Progress' })).not.toBeInTheDocument();
    expect(calls).toBe(2);
  });

  it('AC-024.10 shows the transition lookup error in a disabled menu item', async () => {
    server.use(http.get(TRANSITIONS, () => problem(503, 'MSG06')));
    const user = userEvent.setup();
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await openStatus(user);
    expect(await screen.findByRole('menuitem', { name: msg('MSG06') })).toHaveAttribute(
      'aria-disabled',
      'true',
    );
  });

  it('AC-024.6 AC-024.10 writes the returned status to every cached list, shows MSG05, and sends only one POST with no list refetch', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    server.use(
      http.post(TRANSITIONS, async () => {
        await pending;
        return HttpResponse.json({ status: { name: 'In Review', category: 'indeterminate' } });
      }),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const key = getListMyTicketsQueryKey({ includeDone: true });
    const current = queryClient.getQueryData<MyTicketsResponse>(
      getListMyTicketsQueryKey({ includeDone: false }),
    );
    queryClient.setQueryData(key, current);
    const before = requests.lists.length;
    await openStatus(user);
    await user.dblClick(await screen.findByRole('menuitem', { name: 'In Progress' }));
    const button = screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' });
    expect(button).toBeDisabled();
    await waitFor(() => expect(requests.posts).toHaveLength(1));
    expect(await requests.posts[0]?.json()).toEqual({ transitionId: 'start' });
    release?.();
    await waitFor(() =>
      expect(
        screen.getByRole('button', { name: 'Change status of ITSUP-1001: In Review' }),
      ).toBeEnabled(),
    );
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    expect(requests.lists).toHaveLength(before);
    expect(queryClient.getQueryData<MyTicketsResponse>(key)?.issues[0]?.status).toEqual({
      name: 'In Review',
      category: 'indeterminate',
    });
  });

  it.each([
    [409, 'MSG_NEW_MT_4'],
    [409, 'MSG_NEW_MT_5'],
    [503, 'MSG06'],
  ] as const)(
    'AC-024.7 AC-024.9 AC-024.10 shows %s %s, reads the list again and never repeats the POST',
    async (status, code) => {
      const user = userEvent.setup();
      const requests = recordRequests();
      server.use(http.post(TRANSITIONS, () => problem(status, code)));
      const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
      await findTable();
      const before = requests.lists.length;
      await openStatus(user);
      await user.click(await screen.findByRole('menuitem', { name: 'In Progress' }));
      expect(await screen.findByText(msg(code, { issue_key: 'ITSUP-1001' }))).toBeInTheDocument();
      await waitFor(() => expect(requests.lists.length).toBe(before + 1));
      await waitFor(() => expect(queryClient.isFetching() + queryClient.isMutating()).toBe(0));
      expect(requests.posts).toHaveLength(1);
      expect(
        screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' }),
      ).toBeInTheDocument();
    },
  );

  it('AC-024.10 replaces stale rows by MSG06 after a failed background refetch', async () => {
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    server.use(http.get(LIST, () => problem(503, 'MSG06')));
    await act(() => queryClient.refetchQueries({ queryKey: getListMyTicketsQueryKey() }));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.queryByRole('table', { name: 'My Tickets' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Change status of/ })).not.toBeInTheDocument();
  });

  it('AC-024.13 refreshes on demand with a loading button and polls every 60 seconds while visible', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const query = queryClient
      .getQueryCache()
      .find({ queryKey: getListMyTicketsQueryKey(), exact: false });
    expect(query?.observers[0]?.options.refetchInterval).toBe(60_000);
    expect(query?.observers[0]?.options.refetchIntervalInBackground).not.toBe(true);
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    server.use(
      http.get(LIST, async () => {
        await pending;
        return undefined;
      }),
    );
    const before = requests.lists.length;
    await user.click(screen.getByRole('button', { name: 'Refresh' }));
    await waitFor(() => expect(requests.lists).toHaveLength(before + 1));
    expect(screen.getByRole('button', { name: /Refresh/ })).toHaveClass('ant-btn-loading');
    release?.();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });
});
