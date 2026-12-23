import { screen, waitFor, within } from '@testing-library/react';
import { beforeEach } from 'vitest';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { NotificationType, type Notification } from '@/shared/api';
import { renderApp, renderWithProviders } from '@/test/render';
import { makeNotification } from '../mocks/data';
import { setNotifications } from '../mocks/state';
import { NotificationItem } from './NotificationItem';

// These tests drive the badge through REST; a silent stream keeps the stream's own count out of them.
beforeEach(() => {
  server.use(
    http.get(
      '*/api/v1/notifications/stream',
      () =>
        new HttpResponse(new ReadableStream(), {
          headers: { 'Content-Type': 'text/event-stream' },
        }),
    ),
  );
});

/** Answers the unread count with `count` and tells when the app has asked for it. */
function countIs(count: number) {
  let asked = false;
  server.use(
    http.get('*/api/v1/notifications/unread-count', () => {
      asked = true;
      return HttpResponse.json({ count });
    }),
  );
  return () => asked;
}

const bell = () => screen.findByRole('button', { name: /^Notifications/ });

describe('notification bell', () => {
  it('AC-002.2 renders hidden zero and capped badges in the shell', async () => {
    const asked = countIs(0);
    const { unmount } = renderApp('/profile', { role: 'EMPLOYEE' });
    const button = await bell();
    await waitFor(() => expect(asked()).toBe(true));
    expect(within(button).queryByText(/^\d+\+?$/)).not.toBeInTheDocument();
    unmount();

    countIs(7);
    const second = renderApp('/profile', { role: 'EMPLOYEE' });
    expect(await within(await bell()).findByText('7')).toBeInTheDocument();
    second.unmount();

    countIs(99);
    const third = renderApp('/profile', { role: 'EMPLOYEE' });
    expect(await within(await bell()).findByText('99')).toBeInTheDocument();
    third.unmount();

    countIs(100);
    renderApp('/profile', { role: 'EMPLOYEE' });
    expect(await within(await bell()).findByText('99+')).toBeInTheDocument();
  });

  it('AC-002.2 keeps no badge when the count request fails at first load', async () => {
    let failed = false;
    server.use(
      http.get('*/api/v1/notifications/unread-count', () => {
        failed = true;
        return new HttpResponse(null, { status: 500 });
      }),
    );
    renderApp('/profile', { role: 'EMPLOYEE' });
    const button = await bell();
    await waitFor(() => expect(failed).toBe(true));
    expect(within(button).queryByText(/^\d+\+?$/)).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-002.4 shows newest five including read rows with See all and the empty state', async () => {
    const user = userEvent.setup();
    const now = Date.now();
    setNotifications(
      [0, 1, 2, 3, 4, 5].map((n) =>
        makeNotification({
          targetTitle: `Item ${n}`,
          createdAt: new Date(now - n * 60_000).toISOString(),
          readAt: n === 1 ? new Date(now).toISOString() : null,
        }),
      ),
    );
    const view = renderApp('/profile', { role: 'EMPLOYEE' });
    await user.click(await bell());
    const popup = await screen.findByRole('dialog');
    expect(await within(popup).findByText(/Item 0/)).toBeInTheDocument();
    for (const n of [1, 2, 3, 4])
      expect(within(popup).getByText(new RegExp(`Item ${n}`))).toBeInTheDocument();
    expect(within(popup).queryByText(/Item 5/)).not.toBeInTheDocument();
    expect(within(popup).getAllByRole('img', { name: 'Unread' })).toHaveLength(4);
    expect(within(popup).getByRole('link', { name: 'See all' })).toHaveAttribute(
      'href',
      '/notifications',
    );
    view.unmount();

    setNotifications([]);
    renderApp('/profile', { role: 'EMPLOYEE' });
    await user.click(await bell());
    const empty = await screen.findByRole('dialog');
    expect(await within(empty).findByText('No results found.')).toBeInTheDocument();
  });
});

const SENTENCES: [Notification['type'], string][] = [
  [NotificationType.ISSUE_HANDED_OVER, 'Issue handed to you'],
  [NotificationType.ISSUE_ACTION_FAILED, 'Action failed in Jira'],
  [NotificationType.SOLUTION_WAITING_REVIEW, 'Solution waiting for your review'],
  [NotificationType.REVIEW_DEADLINE_NEAR, 'Review deadline is near'],
  [NotificationType.SOLUTION_CHANGES_REQUESTED, 'Changes requested'],
  [NotificationType.SOLUTION_REJECTED, 'Solution rejected'],
  [NotificationType.SOLUTION_APPROVED, 'Solution approved'],
  [NotificationType.SOLUTION_NEEDS_UPDATE, 'Solution needs update'],
  [NotificationType.SOLUTION_UPDATE_ASSIGNED, 'Solution update assigned to you'],
  [NotificationType.KNOWLEDGE_GAP_ASSIGNED, 'Knowledge gap assigned to you'],
  [NotificationType.KNOWLEDGE_GAP_REOPENED, 'Knowledge gap reopened'],
  [NotificationType.PROJECT_HANDED_OVER, 'Project handed over'],
  [NotificationType.DEFAULT_RESOLVER_CLEARED, 'Default Resolver cleared'],
];

describe('notification item', () => {
  it.each(SENTENCES)(
    'AC-003.4 renders the %s sentence with title sender text and age as plain text',
    (type, sentence) => {
      const now = Date.parse('2026-12-08T10:00:00Z');
      renderWithProviders(
        <NotificationItem
          now={now}
          notification={makeNotification({
            type,
            targetTitle: '<b>Title</b>',
            text: '<i>Because</i>',
            createdAt: new Date(now - 3 * 3_600_000).toISOString(),
          })}
        />,
      );
      expect(screen.getByText(`${sentence}: <b>Title</b>`)).toBeInTheDocument();
      expect(screen.getByText('<i>Because</i>')).toBeInTheDocument();
      expect(screen.getByText('3 hours ago')).toBeInTheDocument();
      expect(document.querySelector('b, i')).toBeNull();
    },
  );

  it('AC-003.4 shows the age in minutes, days and just now', () => {
    const now = Date.parse('2026-12-08T10:00:00Z');
    const at = (ms: number) => makeNotification({ createdAt: new Date(now - ms).toISOString() });
    renderWithProviders(
      <>
        <NotificationItem now={now} notification={at(10_000)} />
        <NotificationItem now={now} notification={at(61_000)} />
        <NotificationItem now={now} notification={at(2 * 86_400_000)} />
      </>,
    );
    expect(screen.getByText('Just now')).toBeInTheDocument();
    expect(screen.getByText('1 minute ago')).toBeInTheDocument();
    expect(screen.getByText('2 days ago')).toBeInTheDocument();
  });

  it('AC-002.4 loads the newest notifications again each time the bell opens (BUG-577)', async () => {
    const user = userEvent.setup();
    setNotifications([makeNotification({ targetTitle: 'Old item' })]);
    renderApp('/profile', { role: 'EMPLOYEE' });
    await user.click(await bell());
    expect(await screen.findByText(/Old item/)).toBeInTheDocument();
    await user.click(await bell());
    expect(await bell()).toHaveAttribute('aria-expanded', 'false');

    // The stream is silent, so only opening the bell can bring the new one.
    setNotifications([makeNotification({ targetTitle: 'New item' })]);
    await user.click(await bell());

    expect(await screen.findByText(/New item/)).toBeInTheDocument();
    expect(screen.queryByText(/Old item/)).not.toBeInTheDocument();
  });
});
