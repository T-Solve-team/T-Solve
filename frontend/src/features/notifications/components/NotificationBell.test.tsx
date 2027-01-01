import { act, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, vi } from 'vitest';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetUnreadNotificationCountQueryKey,
  NotificationType,
  type Notification,
} from '@/shared/api';
import { msg } from '@/shared/messages';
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

afterEach(() => vi.restoreAllMocks());

const bell = () => screen.findByRole('button', { name: /^Notifications/ });

describe('notification bell', () => {
  it('AC-002.2 renders no badge when the count fails at first load or is zero, and capped badges', async () => {
    let count: number | null = null;
    server.use(
      http.get('*/api/v1/notifications/unread-count', () =>
        count === null ? new HttpResponse(null, { status: 500 }) : HttpResponse.json({ count }),
      ),
    );
    const { queryClient } = renderApp('/profile', { role: 'EMPLOYEE' });
    const button = await bell();
    const queryKey = getGetUnreadNotificationCountQueryKey();
    const badge = () => within(button).queryByText(/^\d+\+?$/);
    async function countIs(next: number) {
      count = next;
      await act(() => queryClient.invalidateQueries({ queryKey }));
    }

    await waitFor(() => expect(queryClient.getQueryState(queryKey)?.status).toBe('error'));
    expect(badge()).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await countIs(7);
    expect(await within(button).findByText('7')).toBeInTheDocument();
    await countIs(0);
    await waitFor(() => expect(badge()).not.toBeInTheDocument());
    await countIs(99);
    expect(await within(button).findByText('99')).toBeInTheDocument();
    await countIs(100);
    expect(await within(button).findByText('99+')).toBeInTheDocument();
    expect(button).toHaveAccessibleName('Notifications, 99+ unread');
  });

  it('AC-002.4 shows newest five including read rows with See all, the empty state, and a retry after a failed list', async () => {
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
    server.use(
      http.get('*/api/v1/notifications', () => new HttpResponse(null, { status: 500 }), {
        once: true,
      }),
    );
    const { router, unmount } = renderApp('/profile', { role: 'EMPLOYEE' });
    const button = await bell();
    await user.click(button);
    const popup = await screen.findByRole('dialog', { name: 'Notifications' });
    await user.click(await within(popup).findByRole('button', { name: 'Try again' }));
    expect(await within(popup).findByText(/Item 0/)).toBeInTheDocument();
    for (const n of [1, 2, 3, 4])
      expect(within(popup).getByText(new RegExp(`Item ${n}`))).toBeInTheDocument();
    expect(within(popup).queryByText(/Item 5/)).not.toBeInTheDocument();
    expect(within(popup).getAllByRole('img', { name: 'Unread' })).toHaveLength(4);
    const seeAll = within(popup).getByRole('link', { name: 'See all' });
    expect(seeAll).toHaveAttribute('href', '/notifications');

    await user.click(seeAll);
    expect(button).toHaveAttribute('aria-expanded', 'false');
    await waitFor(() => expect(router.state.location.pathname).toBe('/notifications'));

    unmount();

    setNotifications([]);
    renderApp('/profile', { role: 'EMPLOYEE' });
    await user.click(await bell());
    const empty = await screen.findByRole('dialog', { name: 'Notifications' });
    expect(await within(empty).findByText(msg('MSG04'))).toBeInTheDocument();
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

  it('keeps the list on a phone screen when the bell is not at the right edge (BUG-773)', async () => {
    // jsdom has no layout: give antd's alignment the sizes measured in a 375 px window.
    vi.spyOn(document.documentElement, 'clientWidth', 'get').mockReturnValue(375);
    vi.spyOn(document.documentElement, 'clientHeight', 'get').mockReturnValue(812);
    vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockImplementation(function (
      this: HTMLElement,
    ) {
      // antd measures the popup at `left: 0` and again at `right: 0`.
      if (this.classList.contains('ant-popover'))
        return new DOMRect(this.style.right === '0px' ? 375 - 340 : 0, 0, 340, 400);
      if (this.getAttribute('aria-haspopup') === 'dialog') return new DOMRect(214, 14, 50, 44);
      return new DOMRect(0, 0, 375, 812);
    });
    const user = userEvent.setup();
    renderApp('/profile', { role: 'EMPLOYEE' });

    await user.click(await bell());

    const popup = (await screen.findByRole('dialog', { name: 'Notifications' })).closest(
      '.ant-popover',
    ) as HTMLElement;
    // Once aligned, antd places the popup by `left`, or by `right` when its right edges are aligned.
    await waitFor(() => expect(`${popup.style.left} ${popup.style.right}`).toMatch(/^(?!0px).*px/));
    const { left: byLeft, right: byRight } = popup.style;
    const left = byLeft === 'auto' ? 375 - 340 - parseFloat(byRight) : parseFloat(byLeft);
    expect(left).toBeGreaterThanOrEqual(0);
    expect(left + 340).toBeLessThanOrEqual(375);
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
  [NotificationType.JIRA_APP_REMOVED, 'Jira App removed'],
];

describe('notification item', () => {
  it('AC-003.4 renders the sentence of every type with title, sender text and age as plain text', () => {
    const now = Date.parse('2026-12-08T10:00:00Z');
    const at = (ms: number) => new Date(now - ms).toISOString();
    renderWithProviders(
      <>
        {SENTENCES.map(([type]) => (
          <NotificationItem
            key={type}
            now={now}
            notification={makeNotification({
              type,
              targetTitle: '<b>Title</b>',
              text: '<i>Because</i>',
              createdAt: at(3 * 3_600_000),
            })}
          />
        ))}
        {[10_000, 61_000, 2 * 86_400_000].map((age) => (
          <NotificationItem
            key={age}
            now={now}
            notification={makeNotification({ createdAt: at(age) })}
          />
        ))}
      </>,
    );
    for (const [, sentence] of SENTENCES)
      expect(screen.getByText(`${sentence}: <b>Title</b>`)).toBeInTheDocument();
    expect(screen.getAllByText('<i>Because</i>')).toHaveLength(SENTENCES.length);
    expect(screen.getAllByText('3 hours ago')).toHaveLength(SENTENCES.length);
    expect(document.querySelector('b, i')).toBeNull();
    expect(screen.getByText('Just now')).toBeInTheDocument();
    expect(screen.getByText('1 minute ago')).toBeInTheDocument();
    expect(screen.getByText('2 days ago')).toBeInTheDocument();
  });
});
