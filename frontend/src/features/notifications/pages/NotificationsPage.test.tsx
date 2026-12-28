import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { makeNotification } from '../mocks/data';
import { setNotifications } from '../mocks/state';
import styles from './NotificationsPage.module.css';
import css from './NotificationsPage.module.css?raw';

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
const unreadDots = () => screen.queryAllByRole('img', { name: 'Unread' });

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
  it('holds the toolbar and the rows in one outlined frame (BUG-771)', async () => {
    expect(css).toMatch(
      /\.frame \{[^}]*border: var\(--ant-line-width\) solid var\(--ant-color-text\)/,
    );
    seed();
    open();
    const row = await screen.findByText(headline('First'));
    const frame = row.closest(`.${styles.frame}`);
    expect(frame).not.toBeNull();
    expect(frame).toContainElement(screen.getByRole('radio', { name: 'All' }));
  });

  it('AC-003.3 AC-003.4 preserves filter and history with All default, and renders sender text and age safely', async () => {
    const hostile = makeNotification({
      targetTitle: '<img src=x onerror=alert(1)>',
      text: '<script>alert(1)</script>',
      createdAt: new Date(Date.now() - 2 * 3_600_000).toISOString(),
      readAt: new Date().toISOString(),
    });
    setNotifications([...seed(), hostile]);
    const user = userEvent.setup();
    const { router, unmount } = open();
    expect(await screen.findByText(headline('First'))).toBeInTheDocument();
    expect(screen.getByText(headline('Second'))).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'All' })).toBeChecked();
    expect(unreadDots()).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'Mark all as read' })).toBeInTheDocument();
    expect(screen.getByText('<script>alert(1)</script>')).toBeInTheDocument();
    expect(screen.getByText(/<img src=x onerror=alert\(1\)>$/)).toBeInTheDocument();
    expect(screen.getByText('2 hours ago')).toBeInTheDocument();
    expect(document.querySelector('script, img[src="x"]')).toBeNull();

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

  it('AC-003.5 AC-003.6 AC-003.9 shows the error of a failed mark and keeps the row unread, then posts the selected UUID and mark-all and refreshes', async () => {
    const [first, , third] = seed();
    server.use(
      http.post('*/api/v1/notifications/:id/read', () => new HttpResponse(null, { status: 500 }), {
        once: true,
      }),
    );
    const posts = recordPosts();
    const user = userEvent.setup();
    open();
    await screen.findByText(headline('Third'));
    const mark = screen.getByRole('button', { name: 'Mark as read: Third' });
    await user.click(mark);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(unreadDots()).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'Mark as read: Third' })).toBeInTheDocument();

    await waitFor(() => expect(mark).not.toHaveClass('ant-btn-loading'));
    await user.click(mark);
    await waitFor(() => expect(unreadDots()).toHaveLength(1));
    const path = `/api/v1/notifications/${third?.id}/read`;
    expect(posts).toEqual([path, path]);
    expect(posts).not.toContain(`/api/v1/notifications/${first?.id}/read`);
    expect(screen.queryByRole('button', { name: 'Mark as read: Second' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Mark all as read' }));
    await waitFor(() => expect(unreadDots()).toHaveLength(0));
    expect(posts).toEqual([path, path, '/api/v1/notifications/read-all']);
  });

  it('AC-003.9 shows loading, then an error state with retry, and the empty state MSG04', async () => {
    seed();
    let release: () => void = () => undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      // A silent stream: its first count would reload the list and replace the error shown here.
      http.get(
        '*/api/v1/notifications/stream',
        () =>
          new HttpResponse(new ReadableStream(), {
            headers: { 'Content-Type': 'text/event-stream' },
          }),
      ),
      http.get(
        '*/api/v1/notifications',
        async () => {
          await pending;
          return new HttpResponse(null, { status: 500 });
        },
        { once: true },
      ),
    );
    const user = userEvent.setup();
    open();
    expect(await screen.findByText('Loading ...')).toBeInTheDocument();
    release();
    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText(msg('MSG06'))).toBeVisible();
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(headline('First'))).toBeInTheDocument();

    setNotifications([]);
    await user.click(screen.getByText('Unread'));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });
});
