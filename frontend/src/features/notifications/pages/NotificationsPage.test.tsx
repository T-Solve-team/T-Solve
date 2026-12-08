import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { renderApp } from '@/test/render';
import { makeNotification } from '../mocks/data';
import { setNotifications } from '../mocks/state';

afterEach(() => server.events.removeAllListeners());

/** The paths of the POST requests the app sent, as MSW received them. */
function recordPosts(): string[] {
  const posts: string[] = [];
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST') posts.push(new URL(request.url).pathname);
  });
  return posts;
}

const open = (url = '/notifications') => renderApp(url, { role: 'EMPLOYEE' });
const headline = (title: string) => new RegExp(`: ${title}$`);

function seed() {
  const now = Date.now();
  const rows = [
    makeNotification({ targetTitle: 'First', createdAt: new Date(now - 60_000).toISOString() }),
    makeNotification({
      targetTitle: 'Second',
      createdAt: new Date(now - 120_000).toISOString(),
      readAt: new Date(now).toISOString(),
    }),
    makeNotification({ targetTitle: 'Third', createdAt: new Date(now - 180_000).toISOString() }),
  ];
  setNotifications(rows);
  return rows;
}

describe('NotificationsPage', () => {
  it('AC-003.3 preserves filter and history with All default', async () => {
    seed();
    const user = userEvent.setup();
    const { router, unmount } = open();
    expect(await screen.findByText(headline('First'))).toBeInTheDocument();
    expect(screen.getByText(headline('Second'))).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'All' })).toBeChecked();
    expect(screen.getAllByRole('img', { name: 'Unread' })).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'Mark all as read' })).toBeInTheDocument();

    await user.click(screen.getByText('Unread'));
    await waitFor(() => expect(screen.queryByText(headline('Second'))).not.toBeInTheDocument());
    expect(router.state.location.search).toBe('?filter=unread');
    expect(screen.getByText(headline('First'))).toBeInTheDocument();

    await user.click(screen.getByText('All'));
    expect(await screen.findByText(headline('Second'))).toBeInTheDocument();
    expect(router.state.location.search).toBe('');
    unmount();

    // A reload with the filter in the URL shows the same list.
    open('/notifications?filter=unread');
    expect(await screen.findByText(headline('First'))).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Unread' })).toBeChecked();
    expect(screen.queryByText(headline('Second'))).not.toBeInTheDocument();
  });

  it('AC-003.3 keeps the page in the URL', async () => {
    setNotifications(
      Array.from({ length: 25 }, (_, n) =>
        makeNotification({
          targetTitle: `Row ${String(n).padStart(2, '0')}`,
          createdAt: new Date(Date.now() - n * 60_000).toISOString(),
        }),
      ),
    );
    const user = userEvent.setup();
    const { router } = open();
    expect(await screen.findByText(headline('Row 00'))).toBeInTheDocument();
    expect(screen.queryByText(headline('Row 20'))).not.toBeInTheDocument();
    await user.click(screen.getByTitle('2'));
    expect(await screen.findByText(headline('Row 20'))).toBeInTheDocument();
    expect(router.state.location.search).toBe('?page=2');
  });

  it('AC-003.4 renders sender text and age safely', async () => {
    const now = Date.now();
    setNotifications([
      makeNotification({
        targetTitle: '<img src=x onerror=alert(1)>',
        text: '<script>alert(1)</script>',
        createdAt: new Date(now - 2 * 3_600_000).toISOString(),
      }),
    ]);
    open();
    expect(await screen.findByText('<script>alert(1)</script>')).toBeInTheDocument();
    expect(screen.getByText(/<img src=x onerror=alert\(1\)>$/)).toBeInTheDocument();
    expect(screen.getByText('2 hours ago')).toBeInTheDocument();
    expect(document.querySelector('script, img[src="x"]')).toBeNull();
  });

  it('AC-003.5 posts the selected UUID', async () => {
    const [first, , third] = seed();
    const posts = recordPosts();
    const user = userEvent.setup();
    open();
    await screen.findByText(headline('Third'));
    await user.click(screen.getByRole('button', { name: 'Mark as read: Third' }));
    await waitFor(() => expect(screen.getAllByRole('img', { name: 'Unread' })).toHaveLength(1));
    expect(posts).toEqual([`/api/v1/notifications/${third?.id}/read`]);
    expect(posts).not.toContain(`/api/v1/notifications/${first?.id}/read`);
    expect(screen.queryByRole('button', { name: 'Mark as read: Second' })).not.toBeInTheDocument();
  });

  it('AC-003.6 posts mark-all and refreshes', async () => {
    seed();
    const posts = recordPosts();
    const user = userEvent.setup();
    open();
    await screen.findByText(headline('First'));
    await user.click(screen.getByRole('button', { name: 'Mark all as read' }));
    await waitFor(() => expect(screen.queryAllByRole('img', { name: 'Unread' })).toHaveLength(0));
    expect(posts).toEqual(['/api/v1/notifications/read-all']);
  });

  it('AC-003.9 shows loading, then the empty state MSG04', async () => {
    setNotifications([]);
    server.use(
      http.get('*/api/v1/notifications', async () => {
        await delay(50);
        return HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        });
      }),
    );
    open();
    expect(await screen.findByText('Loading ...')).toBeInTheDocument();
    expect(await screen.findByText('No results found.')).toBeInTheDocument();
  });

  it('AC-003.9 shows an error state with retry', async () => {
    seed();
    let calls = 0;
    server.use(
      // A silent stream: its first count would reload the list and replace the error shown here.
      http.get(
        '*/api/v1/notifications/stream',
        () =>
          new HttpResponse(new ReadableStream(), {
            headers: { 'Content-Type': 'text/event-stream' },
          }),
      ),
      http.get('*/api/v1/notifications', () => {
        calls += 1;
        return calls === 1 ? new HttpResponse(null, { status: 500 }) : undefined;
      }),
    );
    const user = userEvent.setup();
    open();
    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('Something went wrong. Please try again later.')).toBeVisible();
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(headline('First'))).toBeInTheDocument();
  });

  it('AC-003.9 shows the error message of a failed mark and keeps the row unread', async () => {
    seed();
    server.use(
      http.post('*/api/v1/notifications/:id/read', () => new HttpResponse(null, { status: 500 })),
    );
    const user = userEvent.setup();
    open();
    await screen.findByText(headline('Third'));
    await user.click(screen.getByRole('button', { name: 'Mark as read: Third' }));
    expect(
      await screen.findByText('Something went wrong. Please try again later.'),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('img', { name: 'Unread' })).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'Mark as read: Third' })).toBeInTheDocument();
  });
});
