import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { NotificationTargetType, NotificationType } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { makeNotification } from '../mocks/data';
import { setNotifications } from '../mocks/state';

afterEach(() => server.events.removeAllListeners());

function recordPosts(): string[] {
  const posts: string[] = [];
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST') posts.push(new URL(request.url).pathname);
  });
  return posts;
}

const PROJECT = '00000000-0000-4000-8000-000000000101';
const TICKET = '00000000-0000-4000-8000-0000000d0001';
const GAP = '00000000-0000-4000-8000-0000000e0001';

const TARGETS = [
  {
    title: 'Issue target',
    type: NotificationType.ISSUE_HANDED_OVER,
    targetType: NotificationTargetType.ISSUE,
    targetId: 'ITSUP-142',
    path: '/issue-assist/ITSUP-142',
  },
  {
    title: 'Solution target',
    type: NotificationType.SOLUTION_REJECTED,
    targetType: NotificationTargetType.SOLUTION,
    targetId: TICKET,
    path: `/tickets/${TICKET}`,
  },
  {
    title: 'Handed target',
    type: NotificationType.PROJECT_HANDED_OVER,
    targetType: NotificationTargetType.PROJECT,
    targetId: PROJECT,
    path: '/review?tab=queue',
  },
  {
    title: 'Cleared target',
    type: NotificationType.DEFAULT_RESOLVER_CLEARED,
    targetType: NotificationTargetType.PROJECT,
    targetId: PROJECT,
    path: `/jira-integration/projects/${PROJECT}`,
  },
  {
    title: 'Gap target',
    type: NotificationType.KNOWLEDGE_GAP_ASSIGNED,
    targetType: NotificationTargetType.KNOWLEDGE_GAP,
    targetId: GAP,
    path: `/knowledge-gaps/${GAP}`,
  },
  {
    title: 'company.atlassian.net',
    type: NotificationType.JIRA_APP_REMOVED,
    targetType: NotificationTargetType.WORKSPACE,
    targetId: PROJECT,
    path: '/workspace-settings?tracker=jira',
  },
];

/** One unread notification per target, newest first. */
function seed() {
  const rows = TARGETS.map((target, n) =>
    makeNotification({
      type: target.type,
      targetType: target.targetType,
      targetId: target.targetId,
      targetTitle: target.title,
      createdAt: new Date(Date.now() - n * 60_000).toISOString(),
    }),
  );
  setNotifications(rows);
  return rows;
}

const readPaths = (rows: ReturnType<typeof seed>) =>
  rows.map((row) => `/api/v1/notifications/${row.id}/read`);

/** The button that opens a notification, not the row's "Mark as read: <title>". */
const opener = (title: string) => new RegExp(`^(?!Mark).*: ${title}$`);

const at = ({ location }: ReturnType<typeof renderApp>['router']['state']) =>
  location.pathname + location.search;

describe('opening a notification', () => {
  it('AC-004.1 AC-004.4 BUG-468 marks each unread notification as read and opens its path from the list (a Knowledge gap at /knowledge-gaps/<uuid>), and shows a null link without a link', async () => {
    const rows = seed();
    setNotifications([
      ...rows,
      makeNotification({
        type: NotificationType.ISSUE_HANDED_OVER,
        targetType: NotificationTargetType.ISSUE,
        targetId: 'handover:s1:blank',
        targetTitle: 'Keyless issue',
        link: null,
      }),
    ]);
    const posts = recordPosts();
    const user = userEvent.setup();
    const { router, queryClient } = renderApp('/notifications', { role: 'PROJECT_MANAGER' });
    const mutations = () => queryClient.getMutationCache().getAll();

    const text = await screen.findByText('Issue handed to you: Keyless issue');
    expect(screen.queryByRole('button', { name: opener('Keyless issue') })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: opener('Keyless issue') })).not.toBeInTheDocument();
    await user.click(text);
    expect(router.state.location.pathname).toBe('/notifications');
    expect(mutations()).toHaveLength(0);
    expect(posts).toEqual([]);

    for (const [n, target] of TARGETS.entries()) {
      await act(() => router.navigate('/notifications'));
      await user.click(await screen.findByRole('button', { name: opener(target.title) }));
      await waitFor(() => expect(at(router.state)).toBe(target.path));
      await waitFor(() => expect(posts).toEqual(readPaths(rows.slice(0, n + 1))));
    }

    // A read notification still opens, without another mark.
    await act(() => router.navigate('/notifications'));
    const read = await screen.findByRole('button', { name: opener('Issue target') });
    await waitFor(() =>
      expect(
        screen.queryByRole('button', { name: 'Mark as read: Issue target' }),
      ).not.toBeInTheDocument(),
    );
    await user.click(read);
    await waitFor(() => expect(at(router.state)).toBe('/issue-assist/ITSUP-142'));
    expect(mutations()).toHaveLength(TARGETS.length);
  });

  it('AC-004.1 marks as read, closes the bell and opens each path from the bell', async () => {
    const rows = seed();
    const posts = recordPosts();
    const user = userEvent.setup();
    const { router } = renderApp('/profile', { role: 'PROJECT_MANAGER' });
    const bell = await screen.findByRole('button', { name: /^Notifications/ });
    // The bell lists only the newest five.
    for (const [n, target] of TARGETS.slice(0, 5).entries()) {
      await user.click(bell);
      const popup = await screen.findByRole('dialog', { name: 'Notifications' });
      await user.click(await within(popup).findByRole('button', { name: opener(target.title) }));
      expect(bell).toHaveAttribute('aria-expanded', 'false');
      await waitFor(() => expect(at(router.state)).toBe(target.path));
      await waitFor(() => expect(posts).toEqual(readPaths(rows.slice(0, n + 1))));
    }
  });

  it('AC-004.2 AC-004.3 navigates on a read failure and reaches the destination access check', async () => {
    seed();
    server.use(
      http.post('*/api/v1/notifications/:id/read', () => new HttpResponse(null, { status: 500 })),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/notifications', { role: 'EMPLOYEE' });
    await user.click(await screen.findByRole('button', { name: opener('Solution target') }));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${TICKET}`));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();

    await act(() => router.navigate('/notifications'));
    await user.click(await screen.findByRole('button', { name: opener('Cleared target') }));
    await waitFor(() =>
      expect(router.state.location.pathname).toBe(`/jira-integration/projects/${PROJECT}`),
    );
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
  });
});
