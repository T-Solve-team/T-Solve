import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { InfiniteData } from '@tanstack/react-query';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getListMyTicketFiltersQueryKey,
  getListMyTicketsQueryKey,
  type MyTicketsResponse,
} from '@/shared/api';
import { getListMyTicketsMockHandler } from '@/shared/api/generated/my-tickets/my-tickets.msw';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { PROJECT_IDS } from '../mocks/data';
import { myTicketsStore } from '../mocks/state';

const LIST = '*/api/v1/my-tickets';
const TRANSITIONS = '*/api/v1/my-tickets/:issueKey/transitions';
const EMPTY: MyTicketsResponse = { linked: true, nextPageToken: null, issues: [] };
const FILTERS = '*/api/v1/my-tickets/filters';

function seedMany(count: number) {
  const first = myTicketsStore.issues[0];
  if (!first) throw new Error('Missing seeded issue');
  myTicketsStore.issues = Array.from({ length: count }, (_, index) => ({
    ...first,
    key: `ITSUP-${1001 + index}`,
    url: `https://company.atlassian.net/browse/ITSUP-${1001 + index}`,
    summary: `Support request ${1001 + index}`,
  }));
}

function recordRequests() {
  const lists: URL[] = [];
  const listBackground: (string | null)[] = [];
  const transitions: string[] = [];
  const posts: Request[] = [];
  const record = ({ request }: { request: Request }) => {
    const url = new URL(request.url);
    if (request.method === 'GET' && url.pathname === '/api/v1/my-tickets') {
      lists.push(url);
      listBackground.push(request.headers.get('X-TSolve-Background'));
    }
    if (url.pathname.endsWith('/transitions')) {
      if (request.method === 'GET') transitions.push(url.pathname);
      if (request.method === 'POST') posts.push(request.clone());
    }
  };
  server.events.on('request:start', record);
  onTestFinished(() => {
    server.events.removeListener('request:start', record);
  });
  return { lists, listBackground, transitions, posts };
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

  it('AC-024.20 sends Project and status ids to Jira, resets paging, and restores URL filters', async () => {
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
    expect(await screen.findByText('Total 1 item')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'ITNET-2002' })).toBeInTheDocument();
    expect(requests.lists.at(-1)?.searchParams.get('projectId')).toBe(PROJECT_IDS.itnet);
    expect(requests.lists.at(-1)?.searchParams.getAll('statusId')).toEqual(['103']);
    expect(requests.lists.at(-1)?.searchParams.has('pageToken')).toBe(false);
    const url = `/my-tickets${router.state.location.search}`;
    unmount();
    renderApp(url, { role: 'PROJECT_MANAGER' });
    expect(
      await screen.findByRole('link', { name: 'ITNET-2002' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();
  });

  it('AC-024.20 removes unknown URL filters with replace and reads without them', async () => {
    const requests = recordRequests();
    const { router } = renderApp('/my-tickets?project=unknown&status=Waiting', {
      role: 'TICKET_RESOLVER',
    });
    await findTable();
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(router.state.historyAction).toBe('REPLACE');
    expect(requests.lists).toHaveLength(1);
    expect(requests.lists[0]?.searchParams.has('projectId')).toBe(false);
    expect(requests.lists[0]?.searchParams.has('statusId')).toBe(false);
  });

  it('AC-024.13 says "Loading ...", not that nothing was found, while the first tickets load (BUG-801)', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get(LIST, async () => {
        await pending;
        return HttpResponse.json(EMPTY);
      }),
    );
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    const table = await screen.findByRole('table', { name: 'My Tickets' }, { timeout: 5000 });
    expect(within(table).getByText('Loading ...')).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG04'))).not.toBeInTheDocument();
    finish?.();
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-024.13 keeps a Project filter with no issues left, shows its last known name, and shows MSG04', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/my-tickets', { role: 'PROJECT_MANAGER' });
    await findTable();
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await user.click(await screen.findByRole('option', { name: 'IT Network' }));
    expect(await screen.findByRole('link', { name: 'ITNET-2001' })).toBeInTheDocument();
    myTicketsStore.issues = myTicketsStore.issues.filter(
      (issue) => issue.projectId !== PROJECT_IDS.itnet,
    );
    await user.click(screen.getByRole('button', { name: /Refresh/ }));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(router.state.location.search).toBe(`?project=${PROJECT_IDS.itnet}`);
    expect(
      screen.getByRole('combobox', { name: 'Project' }).closest('.ant-select-content'),
    ).toHaveTextContent('IT Network');
    expect(screen.queryByText(PROJECT_IDS.itnet)).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'ITSUP-1001' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    await user.click(await screen.findByRole('option', { name: 'All Projects' }));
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
    await user.click(screen.getByRole('button', { name: /Refresh/ }));
    expect(await screen.findByRole('link', { name: 'ITSUP-1001' })).toBeInTheDocument();
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(screen.getByText('Total 3 items')).toBeInTheDocument();
  });

  it('AC-024.17 links to Jira only on a Done issue with an open Draft', async () => {
    renderApp('/my-tickets?done=true&page=2', { role: 'TICKET_RESOLVER' });
    const link = await screen.findByRole(
      'link',
      { name: 'Write the Solution for ITSUP-1026' },
      { timeout: 5000 },
    );
    expect(link).toHaveTextContent('Write the Solution');
    expect(link).toHaveAttribute('href', 'https://company.atlassian.net/browse/ITSUP-1026');
    expect(link).toHaveAttribute('target', '_blank');
    expect(link).toHaveAttribute('rel', 'noreferrer');
    const withoutDraft = screen.getByRole('row', { name: /ITSUP-1027/ });
    expect(
      within(withoutDraft).getByRole('button', { name: 'Change status of ITSUP-1027: Done' }),
    ).toBeInTheDocument();
    expect(
      within(withoutDraft).queryByRole('link', { name: /Write the Solution/ }),
    ).not.toBeInTheDocument();
  });

  it.each([false, true])(
    'AC-024.16 AC-024.17 updates the link immediately with no list request when leaving Done is %s',
    async (leavingDone) => {
      const user = userEvent.setup();
      const requests = recordRequests();
      const issue = myTicketsStore.issues.find((item) => item.key === 'ITSUP-1001');
      if (!issue) throw new Error('Missing seeded issue ITSUP-1001');
      if (leavingDone) {
        issue.status = { name: 'Done', category: 'done' };
        issue.hasOpenDraft = true;
      }
      const { queryClient } = renderApp(leavingDone ? '/my-tickets?done=true' : '/my-tickets', {
        role: 'TICKET_RESOLVER',
      });
      await findTable();
      const row = screen.getByRole('row', { name: /ITSUP-1001/ });
      const initialLink = within(row).queryByRole('link', {
        name: 'Write the Solution for ITSUP-1001',
      });
      if (leavingDone) expect(initialLink).toBeInTheDocument();
      else expect(initialLink).not.toBeInTheDocument();

      const otherKey = getListMyTicketsQueryKey({ includeDone: !leavingDone });
      queryClient.setQueryData(
        otherKey,
        queryClient.getQueryData(getListMyTicketsQueryKey({ includeDone: leavingDone })),
      );
      const before = requests.lists.length;
      await user.click(
        within(row).getByRole('button', {
          name: `Change status of ITSUP-1001: ${leavingDone ? 'Done' : 'Open'}`,
        }),
      );
      await user.click(
        await screen.findByRole('menuitem', { name: leavingDone ? 'In Progress' : 'Done' }),
      );
      // Wait for the updated row, since jsdom never finishes antd's menu leave animation.
      expect(
        await within(row).findByRole('button', {
          name: `Change status of ITSUP-1001: ${leavingDone ? 'In Progress' : 'Done'}`,
        }),
      ).toBeInTheDocument();
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      const link = within(row).queryByRole('link', { name: 'Write the Solution for ITSUP-1001' });
      if (leavingDone) expect(link).not.toBeInTheDocument();
      else expect(link).toBeInTheDocument();
      expect(requests.lists).toHaveLength(before);
      expect(requests.posts).toHaveLength(1);
      expect(
        queryClient
          .getQueryData<InfiniteData<MyTicketsResponse>>(otherKey)
          ?.pages[0]?.issues.find((item) => item.key === 'ITSUP-1001'),
      ).toMatchObject({
        status: { category: leavingDone ? 'indeterminate' : 'done' },
        hasOpenDraft: !leavingDone,
      });
    },
  );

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
    const blocked = await screen.findByRole('menuitem', { name: /^Done/ });
    expect(blocked).toHaveTextContent(msg('MSG_NEW_MT_3'));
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
    expect(button).toHaveClass('ant-dropdown-open');
    await user.click(button);
    await waitFor(() => expect(button).not.toHaveClass('ant-dropdown-open'));
    await user.click(button);
    expect(await screen.findByRole('menuitem', { name: msg('MSG_NEW_MT_2') })).toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'In Progress' })).not.toBeInTheDocument();
    expect(calls).toBe(2);
  });

  it('AC-024.13 moves keyboard focus into the status menu when transitions load, returns it on Escape and selection, and never steals focus after closing', async () => {
    const user = userEvent.setup();
    // jsdom has no layout geometry, so @rc-component/menu's isVisible() skips menuitems on arrow keys unless they report a box.
    const zeroRect: DOMRect = {
      x: 0,
      y: 0,
      width: 0,
      height: 0,
      top: 0,
      right: 0,
      bottom: 0,
      left: 0,
      toJSON: () => ({}),
    };
    const itemRect: DOMRect = { ...zeroRect, width: 120, height: 32, right: 120, bottom: 32 };
    const rectSpy = vi
      .spyOn(HTMLElement.prototype, 'getBoundingClientRect')
      .mockImplementation(function (this: HTMLElement) {
        return this.getAttribute('role') === 'menuitem' ? itemRect : zeroRect;
      });
    let releaseFirst: (() => void) | undefined;
    const firstPending = new Promise<void>((resolve) => {
      releaseFirst = resolve;
    });
    let releaseClosed: (() => void) | undefined;
    const closedPending = new Promise<void>((resolve) => {
      releaseClosed = resolve;
    });
    onTestFinished(() => {
      rectSpy.mockRestore();
      releaseFirst?.();
      releaseClosed?.();
    });
    let itsup1Calls = 0;
    server.use(
      http.get('*/api/v1/my-tickets/ITSUP-1001/transitions', async () => {
        itsup1Calls += 1;
        if (itsup1Calls === 1) await firstPending;
        if (itsup1Calls === 2) await closedPending;
        return HttpResponse.json([
          {
            id: 'start',
            status: { name: 'In Progress', category: 'indeterminate' },
            blocked: false,
          },
          { id: 'done', status: { name: 'Done', category: 'done' }, blocked: false },
        ]);
      }),
    );
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();

    // 1. Delayed load: focus moves to first enabled item, arrows move, Escape returns focus.
    const button = screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' });
    act(() => button.focus());
    await user.keyboard('{Enter}');
    expect(await screen.findByRole('menuitem', { name: 'Loading ...' })).toBeInTheDocument();
    releaseFirst?.();
    const inProgress = await screen.findByRole('menuitem', { name: 'In Progress' });
    await waitFor(() => expect(inProgress).toHaveFocus());
    fireEvent.keyDown(inProgress, { key: 'ArrowDown', code: 'ArrowDown', keyCode: 40, which: 40 });
    const doneOption = screen.getByRole('menuitem', { name: 'Done' });
    await waitFor(() => expect(doneOption).toHaveFocus());
    fireEvent.keyDown(doneOption, { key: 'Escape', code: 'Escape', keyCode: 27, which: 27 });
    await waitFor(() => expect(button).not.toHaveClass('ant-dropdown-open'));
    expect(button).toHaveFocus();

    // 2. Closing while loading: arriving transitions must not steal focus.
    await user.keyboard('{Enter}');
    expect(await screen.findByRole('menuitem', { name: 'Loading ...' })).toBeInTheDocument();
    fireEvent.keyDown(button, { key: 'Escape', code: 'Escape', keyCode: 27, which: 27 });
    await waitFor(() => expect(button).not.toHaveClass('ant-dropdown-open'));
    const showDone = screen.getByRole('switch', { name: 'Show done' });
    act(() => showDone.focus());
    releaseClosed?.();
    await waitFor(() => expect(itsup1Calls).toBe(2));
    await act(async () => {
      await Promise.resolve();
    });
    expect(showDone).toHaveFocus();

    // 3. No enabled item: focus moves to the menu itself and Escape returns focus to the button.
    const emptyButton = screen.getByRole('button', { name: 'Change status of ITSUP-1002: Open' });
    act(() => emptyButton.focus());
    await user.keyboard('{Enter}');
    const emptyItem = await screen.findByRole('menuitem', { name: msg('MSG_NEW_MT_2') });
    const emptyMenu = emptyItem.closest<HTMLElement>('[role="menu"]');
    expect(emptyMenu).not.toBeNull();
    await waitFor(() => expect(emptyMenu).toHaveFocus());
    if (emptyMenu) {
      fireEvent.keyDown(emptyMenu, { key: 'Escape', code: 'Escape', keyCode: 27, which: 27 });
    }
    await waitFor(() => expect(emptyButton).not.toHaveClass('ant-dropdown-open'));
    expect(emptyButton).toHaveFocus();

    // 4. Selecting with Enter returns focus to the status button after the mutation settles.
    act(() => button.focus());
    await user.keyboard('{Enter}');
    const firstOption = await screen.findByRole('menuitem', { name: 'In Progress' });
    await waitFor(() => expect(firstOption).toHaveFocus());
    fireEvent.keyDown(firstOption, { key: 'Enter', code: 'Enter', keyCode: 13, which: 13 });
    const updatedButton = await screen.findByRole('button', {
      name: 'Change status of ITSUP-1001: In Progress',
    });
    await waitFor(() => expect(updatedButton).toBeEnabled());
    await waitFor(() => expect(updatedButton).toHaveFocus());
  });

  it('AC-024.7 AC-024.9 reloads the list once on 409 MSG_NEW_MT_5 and MSG_NEW_MT_4 when opening transitions and keeps the message visible', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    server.use(
      http.get('*/api/v1/my-tickets/ITSUP-1001/transitions', () =>
        problem(409, 'MSG_NEW_MT_5', { params: { issue_key: 'ITSUP-1001' } }),
      ),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();

    const beforeMt5 = requests.lists.length;
    await openStatus(user, 'ITSUP-1001');
    expect(
      await screen.findByRole('menuitem', {
        name: msg('MSG_NEW_MT_5', { issue_key: 'ITSUP-1001' }),
      }),
    ).toHaveAttribute('aria-disabled', 'true');
    await waitFor(() => expect(requests.lists).toHaveLength(beforeMt5 + 1));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(requests.lists).toHaveLength(beforeMt5 + 1);
    await user.keyboard('{Escape}');

    myTicketsStore.issues = myTicketsStore.issues.filter((issue) => issue.key !== 'ITSUP-1002');
    const beforeMt4 = requests.lists.length;
    await openStatus(user, 'ITSUP-1002');
    await waitFor(() => expect(requests.lists).toHaveLength(beforeMt4 + 1));
    await waitFor(() =>
      expect(screen.queryByRole('link', { name: 'ITSUP-1002' })).not.toBeInTheDocument(),
    );
    expect(
      await screen.findByText(msg('MSG_NEW_MT_4', { issue_key: 'ITSUP-1002' })),
    ).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(requests.lists).toHaveLength(beforeMt4 + 1);
  });

  it('AC-024.7 opens the statuses again with a new read after MSG_NEW_MT_4 when the issue stays in the list', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    let refused = true;
    server.use(
      http.get('*/api/v1/my-tickets/ITSUP-1001/transitions', () =>
        refused
          ? problem(409, 'MSG_NEW_MT_4', { params: { issue_key: 'ITSUP-1001' } })
          : HttpResponse.json([
              {
                id: 'start',
                status: { name: 'In Progress', category: 'indeterminate' },
                blocked: false,
              },
            ]),
      ),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const button = screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' });
    await user.click(button);
    await screen.findByText(msg('MSG_NEW_MT_4', { issue_key: 'ITSUP-1001' }));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    refused = false;
    await user.click(screen.getByRole('button', { name: /Refresh/ }));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(requests.transitions).toHaveLength(1);
    expect(button).not.toHaveClass('ant-dropdown-open');
    await user.click(button);
    expect(await screen.findByRole('menuitem', { name: 'In Progress' })).toBeInTheDocument();
    expect(requests.transitions).toHaveLength(2);
  });

  it('AC-024.13 leaves the focus where the user is when a status change finishes', async () => {
    const user = userEvent.setup();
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
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await openStatus(user);
    await user.click(await screen.findByRole('menuitem', { name: 'In Progress' }));
    const filter = screen.getByRole('combobox', { name: 'Project' });
    await user.click(filter);
    expect(filter).toHaveFocus();
    release?.();
    await screen.findByRole('button', { name: 'Change status of ITSUP-1001: In Review' });
    expect(filter).toHaveFocus();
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
        return HttpResponse.json({
          status: { name: 'In Review', category: 'indeterminate' },
          hasOpenDraft: false,
        });
      }),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const key = getListMyTicketsQueryKey({ includeDone: true });
    const current = queryClient.getQueryData<InfiniteData<MyTicketsResponse>>(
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
    expect(
      queryClient.getQueryData<InfiniteData<MyTicketsResponse>>(key)?.pages[0]?.issues[0]?.status,
    ).toEqual({
      name: 'In Review',
      category: 'indeterminate',
    });
  });

  it('AC-024.13 reloads the other list when its first load is cancelled by a status change without refetching cached lists', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    let releasePost: (() => void) | undefined;
    const postPending = new Promise<void>((resolve) => {
      releasePost = resolve;
    });
    let releaseFirstDone: (() => void) | undefined;
    const firstDonePending = new Promise<void>((resolve) => {
      releaseFirstDone = resolve;
    });
    onTestFinished(() => {
      releasePost?.();
      releaseFirstDone?.();
    });
    let doneLoads = 0;
    server.use(
      http.get(LIST, async ({ request }) => {
        if (new URL(request.url).searchParams.get('includeDone') === 'true') {
          doneLoads += 1;
          if (doneLoads === 1) await firstDonePending;
        }
        return undefined;
      }),
      http.post(TRANSITIONS, async () => {
        await postPending;
        return HttpResponse.json({ status: { name: 'In Progress', category: 'indeterminate' } });
      }),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    const initialOpenLoads = requests.lists.filter(
      (url) => url.searchParams.get('includeDone') === 'false',
    ).length;

    await openStatus(user);
    await user.click(await screen.findByRole('menuitem', { name: 'In Progress' }));
    await waitFor(() => expect(requests.posts).toHaveLength(1));

    await user.click(screen.getByRole('switch', { name: 'Show done' }));
    await waitFor(() => expect(doneLoads).toBe(1));

    releasePost?.();
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(await screen.findByText('Total 28 items')).toBeInTheDocument();
    releaseFirstDone?.();
    await waitFor(() => expect(queryClient.isFetching() + queryClient.isMutating()).toBe(0));

    expect(doneLoads).toBe(2);
    expect(
      requests.lists.filter((url) => url.searchParams.get('includeDone') === 'false'),
    ).toHaveLength(initialOpenLoads);
    expect(
      queryClient.getQueryData<InfiniteData<MyTicketsResponse>>(
        getListMyTicketsQueryKey({ includeDone: false }),
      )?.pages[0]?.issues[0]?.status,
    ).toEqual({ name: 'In Progress', category: 'indeterminate' });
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
    await user.click(screen.getByRole('button', { name: /Refresh/ }));
    await waitFor(() => expect(requests.lists).toHaveLength(before + 1));
    expect(screen.getByRole('button', { name: /Refresh/ })).toHaveClass('ant-btn-loading');
    release?.();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
  });

  it('AC-024.19 AC-024.20 waits for URL filter choices, groups all ids of a name, and offers each name once sorted', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    server.use(
      http.get(FILTERS, async () => {
        await pending;
        return HttpResponse.json({
          projects: myTicketsStore.filters.projects.filter(
            (project) =>
              project.projectId === PROJECT_IDS.itsup || project.projectId === PROJECT_IDS.itnet,
          ),
        });
      }),
    );
    renderApp('/my-tickets?status=Open', { role: 'PROJECT_MANAGER' });
    await screen.findByRole('combobox', { name: 'Status' });
    expect(requests.lists).toHaveLength(0);
    release?.();
    await findTable();
    expect(requests.lists).toHaveLength(1);
    expect(requests.lists[0]?.searchParams.getAll('statusId')).toEqual(['1', '101']);
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    expect((await screen.findAllByRole('option')).map((option) => option.textContent)).toEqual([
      'All statuses',
      'Done',
      'In Progress',
      'Open',
    ]);
  });

  it('AC-024.19 AC-024.20 offers own Projects with no issues by key and drops a status absent from the new Project', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    const network = myTicketsStore.filters.projects.find(
      (project) => project.projectId === PROJECT_IDS.itnet,
    );
    if (!network) throw new Error('Missing network Project');
    network.statuses.push({ id: '111', name: 'Waiting' });
    myTicketsStore.issues = myTicketsStore.issues.filter(
      (issue) => issue.projectId !== PROJECT_IDS.itnet,
    );
    const { router } = renderApp('/my-tickets?status=Waiting', { role: 'PROJECT_MANAGER' });
    await screen.findByText(msg('MSG04'));
    await user.click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'ITNET' })).toBeInTheDocument();
    await user.click(screen.getByRole('option', { name: 'ITSUP' }));
    await findTable();
    expect(router.state.location.search).toBe(`?project=${PROJECT_IDS.itsup}`);
    expect(requests.lists.at(-1)?.searchParams.has('statusId')).toBe(false);
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    expect(await screen.findByRole('option', { name: 'Open' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'Waiting' })).not.toBeInTheDocument();
  });

  it('AC-024.19 shows one error box when the filters and the list both fail, and Try again reloads both (BUG-803)', async () => {
    const user = userEvent.setup();
    let failing = true;
    server.use(
      http.get(FILTERS, () => (failing ? problem(503, 'MSG06') : undefined)),
      http.get(LIST, () => (failing ? problem(503, 'MSG06') : undefined)),
    );
    const { queryClient } = renderApp(`/my-tickets?project=${PROJECT_IDS.itnet}&status=Open`, {
      role: 'PROJECT_MANAGER',
    });

    await screen.findByRole('alert', {}, { timeout: 5000 });
    await waitFor(() => expect(queryClient.isFetching()).toBe(0), { timeout: 5000 });
    expect(screen.getAllByRole('alert')).toHaveLength(1);

    failing = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('link', { name: 'ITNET-2001' })).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Project' })).toBeEnabled());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-024.19 reads without filters and disables both choices on failure, with a retry above the table', async () => {
    const user = userEvent.setup();
    const requests = recordRequests();
    let failing = true;
    server.use(http.get(FILTERS, () => (failing ? problem(503, 'MSG06') : undefined)));
    renderApp(`/my-tickets?project=${PROJECT_IDS.itnet}&status=Open`, { role: 'PROJECT_MANAGER' });
    await findTable();
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('combobox', { name: 'Project' })).toBeDisabled();
    expect(screen.getByRole('combobox', { name: 'Status' })).toBeDisabled();
    expect(requests.lists[0]?.searchParams.has('projectId')).toBe(false);
    expect(requests.lists[0]?.searchParams.has('statusId')).toBe(false);
    failing = false;
    await user.click(screen.getByRole('button', { name: /Try again/ }));
    expect(await screen.findByRole('link', { name: 'ITNET-2001' })).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Project' })).toBeEnabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-024.22 adds the next 100 only on Load more and keeps page 1', async () => {
    seedMany(220);
    const user = userEvent.setup();
    const requests = recordRequests();
    const { router, queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(screen.getByText('Total 100 items')).toBeInTheDocument();
    expect(requests.lists).toHaveLength(1);
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    expect(await screen.findByText('Total 200 items')).toBeInTheDocument();
    expect(requests.lists).toHaveLength(2);
    expect(requests.lists[1]?.searchParams.get('pageToken')).toBe('offset-100');
    expect(router.state.location.search).toBe('');
    await user.click(screen.getByTitle('Next 5 Pages'));
    await user.click(screen.getByTitle('6'));
    expect(await screen.findByRole('link', { name: 'ITSUP-1101' })).toBeInTheDocument();
  });

  it('AC-024.22 lists a repeated issue once and keeps its first occurrence (E146)', async () => {
    seedMany(199);
    const first = myTicketsStore.issues[0];
    if (!first) throw new Error('Missing first issue');
    server.use(
      http.get(LIST, ({ request }) =>
        HttpResponse.json({
          linked: true,
          nextPageToken: new URL(request.url).searchParams.has('pageToken') ? null : 'next',
          issues: new URL(request.url).searchParams.has('pageToken')
            ? [
                { ...first, status: { name: 'Changed', category: 'new' } },
                ...myTicketsStore.issues.slice(100),
              ]
            : myTicketsStore.issues.slice(0, 100),
        }),
      ),
    );
    const user = userEvent.setup();
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    expect(await screen.findByText('Total 199 items')).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: 'ITSUP-1001' })).toHaveLength(1);
    expect(
      screen.getByRole('button', { name: 'Change status of ITSUP-1001: Open' }),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Load more/ })).not.toBeInTheDocument();
  });

  it('AC-024.22 keeps rows and shows MSG06 once after Load more fails, then permits retry (E148)', async () => {
    seedMany(200);
    const user = userEvent.setup();
    let failing = true;
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    server.use(
      http.get(LIST, async ({ request }) => {
        if (new URL(request.url).searchParams.has('pageToken') && failing) {
          await pending;
          return problem(503, 'MSG06');
        }
        return undefined;
      }),
    );
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    expect(screen.getByRole('button', { name: /Load more/ })).toHaveClass('ant-btn-loading');
    release?.();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG06'))).toHaveLength(1);
    expect(screen.getByRole('link', { name: 'ITSUP-1001' })).toBeInTheDocument();
    expect(screen.getByText('Total 100 items')).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Load more/ })).not.toHaveClass('ant-btn-loading'),
    );
    failing = false;
    await user.click(screen.getByRole('button', { name: /Load more/ }));
    expect(await screen.findByText('Total 200 items')).toBeInTheDocument();
  });

  it('AC-024.20 restarts at the first part and page 1 after a filter or Show done change (E149)', async () => {
    seedMany(220);
    const user = userEvent.setup();
    const requests = recordRequests();
    const { router } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    await screen.findByText('Total 200 items');
    await user.click(screen.getByTitle('Next 5 Pages'));
    await user.click(screen.getByTitle('6'));
    await user.click(screen.getByRole('combobox', { name: 'Status' }));
    await user.click(await screen.findByRole('option', { name: 'Open' }));
    expect(await screen.findByText('Total 100 items')).toBeInTheDocument();
    expect(router.state.location.search).toBe('?status=Open');
    expect(requests.lists.at(-1)?.searchParams.has('pageToken')).toBe(false);
    await user.click(screen.getByRole('button', { name: /Load more/ }));
    await screen.findByText('Total 200 items');
    await user.click(screen.getByRole('switch', { name: 'Show done' }));
    expect(await screen.findByText('Total 100 items')).toBeInTheDocument();
    expect(requests.lists.at(-1)?.searchParams.has('pageToken')).toBe(false);
    expect(requests.lists.at(-1)?.searchParams.get('includeDone')).toBe('true');
  });

  it('AC-024.23 stops after five parts and shows MSG_NEW_MT_6 with the held count (E150)', async () => {
    seedMany(550);
    const user = userEvent.setup();
    const requests = recordRequests();
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    for (let part = 2; part <= 5; part += 1) {
      await user.click(await screen.findByRole('button', { name: /Load more/ }));
      await screen.findByText(`Total ${part * 100} items`);
    }
    expect(await screen.findByText(msg('MSG_NEW_MT_6', { count: 500 }))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Load more/ })).not.toBeInTheDocument();
    expect(requests.lists).toHaveLength(5);
  });

  it('AC-024.13 Refresh reads every loaded part in order using fresh tokens', async () => {
    seedMany(250);
    const user = userEvent.setup();
    const requests = recordRequests();
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    await screen.findByText('Total 200 items');
    await user.click(screen.getByRole('button', { name: /Load more/ }));
    await screen.findByText('Total 250 items');
    expect(requests.listBackground).toEqual([null, null, null]);
    server.use(
      http.get(LIST, ({ request }) => {
        const token = new URL(request.url).searchParams.get('pageToken');
        const offset = token === 'fresh-100' ? 100 : token === 'fresh-200' ? 200 : 0;
        return HttpResponse.json({
          linked: true,
          nextPageToken: offset === 200 ? null : `fresh-${offset + 100}`,
          issues: myTicketsStore.issues.slice(offset, offset + 100),
        });
      }),
    );
    const before = requests.lists.length;
    await user.click(screen.getByRole('button', { name: /Refresh/ }));
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(requests.lists.slice(before).map((url) => url.searchParams.get('pageToken'))).toEqual([
      null,
      'fresh-100',
      'fresh-200',
    ]);
    expect(requests.listBackground.slice(before)).toEqual(['1', '1', '1']);
    expect(screen.getByText('Total 250 items')).toBeInTheDocument();
  });

  it('AC-024.6 AC-024.17 writes a changed issue in the second part of every cached list and keeps the filter choices', async () => {
    seedMany(200);
    myTicketsStore.transitions['ITSUP-1101'] = myTicketsStore.transitions['ITSUP-1001'] ?? [];
    const user = userEvent.setup();
    const requests = recordRequests();
    const { queryClient } = renderApp('/my-tickets?status=Open', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    await screen.findByText('Total 200 items');
    const key = getListMyTicketsQueryKey({ includeDone: false, statusId: ['1'] });
    const otherKey = getListMyTicketsQueryKey({ includeDone: true });
    queryClient.setQueryData(otherKey, queryClient.getQueryData(key));
    const filters = queryClient.getQueryData(getListMyTicketFiltersQueryKey());
    await user.click(screen.getByTitle('Next 5 Pages'));
    await user.click(screen.getByTitle('6'));
    await openStatus(user, 'ITSUP-1101');
    const before = requests.lists.length;
    await user.click(await screen.findByRole('menuitem', { name: 'Done' }));
    expect(
      await screen.findByRole('link', { name: 'Write the Solution for ITSUP-1101' }),
    ).toBeInTheDocument();
    await waitFor(() => expect(queryClient.isMutating()).toBe(0));
    expect(requests.lists).toHaveLength(before);
    for (const cacheKey of [key, otherKey]) {
      expect(
        queryClient.getQueryData<InfiniteData<MyTicketsResponse>>(cacheKey)?.pages[1]?.issues[0],
      ).toMatchObject({ key: 'ITSUP-1101', status: { category: 'done' }, hasOpenDraft: true });
    }
    expect(queryClient.getQueryData(getListMyTicketFiltersQueryKey())).toEqual(filters);
    expect(screen.getByText('Total 200 items')).toBeInTheDocument();
  });

  it('AC-024.22 lets Load more run again after a status change cancels it', async () => {
    seedMany(220);
    const user = userEvent.setup();
    let release: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    onTestFinished(() => release?.());
    let partCalls = 0;
    server.use(
      http.get(LIST, async ({ request }) => {
        if (new URL(request.url).searchParams.has('pageToken')) {
          partCalls += 1;
          if (partCalls === 1) await pending;
        }
        return undefined;
      }),
    );
    const { queryClient } = renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    await waitFor(() => expect(partCalls).toBe(1));
    await openStatus(user);
    await user.click(await screen.findByRole('menuitem', { name: 'In Progress' }));
    await screen.findByText(msg('MSG05'));
    await waitFor(() => expect(queryClient.isFetching() + queryClient.isMutating()).toBe(0));
    expect(screen.getByRole('button', { name: /Load more/ })).not.toHaveClass('ant-btn-loading');
    expect(screen.getByRole('button', { name: /Load more/ })).toBeEnabled();
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    release?.();
    await user.click(screen.getByRole('button', { name: /Load more/ }));
    expect(await screen.findByText('Total 200 items')).toBeInTheDocument();
    expect(partCalls).toBe(2);
  });

  it('AC-024.22 leaves 401 from Load more to the session handler without a MSG06 toast', async () => {
    seedMany(200);
    const user = userEvent.setup();
    server.use(
      http.get(LIST, ({ request }) =>
        new URL(request.url).searchParams.has('pageToken') ? problem(401, 'MSG07') : undefined,
      ),
    );
    renderApp('/my-tickets', { role: 'TICKET_RESOLVER' });
    await findTable();
    await user.click(await screen.findByRole('button', { name: /Load more/ }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG07'));
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'OK' }));
  });
});
