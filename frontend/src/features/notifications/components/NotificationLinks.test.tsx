import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { NotificationTargetType, NotificationType } from '@/shared/api';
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
    name: 'Issue',
    title: 'Issue target',
    type: NotificationType.ISSUE_HANDED_OVER,
    targetType: NotificationTargetType.ISSUE,
    targetId: 'ITSUP-142',
    path: '/issue-assist/ITSUP-142',
  },
  {
    name: 'Solution',
    title: 'Solution target',
    type: NotificationType.SOLUTION_REJECTED,
    targetType: NotificationTargetType.SOLUTION,
    targetId: TICKET,
    path: `/tickets/${TICKET}`,
  },
  {
    name: 'Project handed over',
    title: 'Handed target',
    type: NotificationType.PROJECT_HANDED_OVER,
    targetType: NotificationTargetType.PROJECT,
    targetId: PROJECT,
    path: '/review?tab=queue',
  },
  {
    name: 'Project default Resolver cleared',
    title: 'Cleared target',
    type: NotificationType.DEFAULT_RESOLVER_CLEARED,
    targetType: NotificationTargetType.PROJECT,
    targetId: PROJECT,
    path: `/jira-integration/projects/${PROJECT}`,
  },
] as const;

function seed(titleOf: (target: (typeof TARGETS)[number]) => string = (t) => t.title) {
  const rows = TARGETS.map((target, n) =>
    makeNotification({
      type: target.type,
      targetType: target.targetType,
      targetId: target.targetId,
      targetTitle: titleOf(target),
      createdAt: new Date(Date.now() - n * 60_000).toISOString(),
    }),
  );
  setNotifications(rows);
  return rows;
}

/** The button that opens a notification, not the row's "Mark as read: <title>". */
const opener = (title: string) => new RegExp(`^(?!Mark).*: ${title}$`);

const asPm = (url: string) => renderApp(url, { role: 'PROJECT_MANAGER' });

describe('opening a notification', () => {
  it.each(TARGETS)(
    'AC-004.1 marks as read and opens the $name path from the list',
    async (target) => {
      const rows = seed();
      const row = rows[TARGETS.indexOf(target)];
      const posts = recordPosts();
      const user = userEvent.setup();
      const { router } = asPm('/notifications');
      await user.click(await screen.findByRole('button', { name: opener(target.title) }));
      await waitFor(() =>
        expect(router.state.location.pathname + router.state.location.search).toBe(target.path),
      );
      await waitFor(() => expect(posts).toEqual([`/api/v1/notifications/${row?.id}/read`]));
    },
  );

  it.each(TARGETS)(
    'AC-004.1 marks as read and opens the $name path from the bell',
    async (target) => {
      const rows = seed();
      const row = rows[TARGETS.indexOf(target)];
      const posts = recordPosts();
      const user = userEvent.setup();
      const { router } = asPm('/profile');
      await user.click(await screen.findByRole('button', { name: /^Notifications/ }));
      const popup = await screen.findByRole('dialog');
      await user.click(await within(popup).findByRole('button', { name: opener(target.title) }));
      await waitFor(() =>
        expect(router.state.location.pathname + router.state.location.search).toBe(target.path),
      );
      await waitFor(() => expect(posts).toEqual([`/api/v1/notifications/${row?.id}/read`]));
    },
  );

  it('AC-004.2 navigates on read failure', async () => {
    seed();
    server.use(
      http.post('*/api/v1/notifications/:id/read', () => new HttpResponse(null, { status: 500 })),
    );
    const user = userEvent.setup();
    const { router } = asPm('/notifications');
    await user.click(await screen.findByRole('button', { name: opener('Solution target') }));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${TICKET}`));
    expect(
      await screen.findByText('Something went wrong. Please try again later.'),
    ).toBeInTheDocument();
  });

  it('AC-004.3 reaches the destination access check', async () => {
    seed();
    const user = userEvent.setup();
    const { router } = renderApp('/notifications', { role: 'EMPLOYEE' });
    await user.click(await screen.findByRole('button', { name: opener('Cleared target') }));
    await waitFor(() =>
      expect(router.state.location.pathname).toBe(`/jira-integration/projects/${PROJECT}`),
    );
    expect(
      await screen.findByText('You do not have permission to access this page.'),
    ).toBeInTheDocument();
  });

  it('AC-004.1 opens a Knowledge gap notification at /knowledge-gaps/<uuid> and marks it read (BUG-468)', async () => {
    const row = makeNotification({
      type: NotificationType.KNOWLEDGE_GAP_ASSIGNED,
      targetType: NotificationTargetType.KNOWLEDGE_GAP,
      targetId: GAP,
      targetTitle: 'Gap target',
    });
    setNotifications([row]);
    const posts = recordPosts();
    const user = userEvent.setup();
    const { router } = asPm('/notifications');
    await user.click(await screen.findByRole('button', { name: opener('Gap target') }));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/knowledge-gaps/${GAP}`));
    await waitFor(() => expect(posts).toEqual([`/api/v1/notifications/${row.id}/read`]));
  });

  it('AC-004.4 shows a notification whose link is null without a link and does not mark it read', async () => {
    setNotifications([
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
    const { router } = asPm('/notifications');
    const text = await screen.findByText('Issue handed to you: Keyless issue');
    expect(screen.queryByRole('button', { name: opener('Keyless issue') })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: opener('Keyless issue') })).not.toBeInTheDocument();
    await user.click(text);
    expect(router.state.location.pathname).toBe('/notifications');
    expect(posts).toEqual([]);
  });
});
