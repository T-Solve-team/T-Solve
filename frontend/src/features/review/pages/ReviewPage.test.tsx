import { act, cleanup, fireEvent, screen, waitFor } from '@testing-library/react';
import { http } from 'msw';
import { afterEach, vi } from 'vitest';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { FakeEventSource } from '../mocks/fake-event-source';
import { trimReviewStore } from '../test-utils';
import styles from './ReviewPage.module.css';

const clients = new Set<ReturnType<typeof renderApp>['queryClient']>();

type TestRole = 'PROJECT_MANAGER' | 'TICKET_RESOLVER' | 'ADMIN' | 'EMPLOYEE';

function openReview(path: string, role: TestRole = 'PROJECT_MANAGER') {
  const view = renderApp(path, { role });
  clients.add(view.queryClient);
  return view;
}

const departmentId = '00000000-0000-4000-8000-0000000000d1';

describe('ReviewPage', () => {
  beforeAll(async () => {
    await import('./ReviewPage');
  });

  afterEach(async () => {
    vi.unstubAllGlobals();
    cleanup();
    await Promise.all([...clients].map((client) => client.cancelQueries()));
    for (const client of clients) client.clear();
    clients.clear();
  });

  it('AC-019.1 AC-019.2 AC-019.3 opens Waiting for review for an unknown tab (E22), switches across the tabs, moves on Back and Forward and keeps the queue SSE open only on the queue tab (E23)', async () => {
    FakeEventSource.install();
    trimReviewStore();
    const { router } = openReview('/review?tab=foo');
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Review' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(await screen.findByRole('link', { name: 'ITSUP-1031' })).toBeInTheDocument();
    const menu = screen.getByRole('menu', { name: 'Main menu' });
    expect(menu.querySelector('.ant-menu-item-selected')?.textContent).toBe('Review');
    const tab = (name: string) => screen.getByRole('tab', { name: new RegExp(`^${name}`) });
    expect(tab('Waiting for review')).toHaveAttribute('aria-selected', 'true');
    expect(FakeEventSource.instances).toHaveLength(1);
    expect(FakeEventSource.instances[0]?.url).toBe('/api/v1/review-queue/events');
    expect(FakeEventSource.instances[0]?.closed).toBe(false);

    fireEvent.click(tab('Expired'));
    await waitFor(() => expect(router.state.location.search).toBe('?tab=expired'));
    expect(tab('Expired')).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByRole('link', { name: 'EXP-323' })).toBeInTheDocument();
    expect(FakeEventSource.instances[0]?.closed).toBe(true);
    expect(FakeEventSource.instances).toHaveLength(1);

    fireEvent.click(tab('Needs update'));
    await waitFor(() => expect(router.state.location.search).toBe('?tab=needs-update'));
    expect(tab('Needs update')).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByText('ITSUP-2001 v1')).toBeInTheDocument();
    expect(FakeEventSource.instances).toHaveLength(1);

    await act(async () => {
      await router.navigate(-1);
    });
    expect(await screen.findByRole('link', { name: 'EXP-323' })).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('tab')).toBe('expired');
    expect(FakeEventSource.instances).toHaveLength(1);

    await act(async () => {
      await router.navigate(-1);
    });
    expect(await screen.findByRole('link', { name: 'ITSUP-1031' })).toBeInTheDocument();
    expect(FakeEventSource.instances).toHaveLength(2);
    expect(FakeEventSource.instances[1]?.closed).toBe(false);

    await act(async () => {
      await router.navigate(1);
    });
    expect(await screen.findByRole('link', { name: 'EXP-323' })).toBeInTheDocument();
    expect(FakeEventSource.instances[1]?.closed).toBe(true);
  });

  it('lets the tab labels wrap on a phone, so that no tab hides behind "..." (BUG-691)', async () => {
    FakeEventSource.install();
    trimReviewStore();
    openReview('/review');
    const tab = await screen.findByRole('tab', { name: /^History/ }, { timeout: 5000 });
    // jsdom has no layout: pin the class that carries the phone rule; screenshots check the layout.
    expect(tab.parentElement).toHaveClass(styles.tab ?? 'missing');
  });

  it('AC-019.4 counts the waiting work on the tabs, leaves a zero or failed count out, and counts again after a decision', async () => {
    FakeEventSource.install();
    trimReviewStore({ pending: 2 });
    let needsUpdateReads = 0;
    server.use(
      http.get('*/api/v1/expired-tickets', () => problem(500)),
      http.get('*/api/v1/needs-update-tickets', () => {
        needsUpdateReads += 1;
      }),
    );
    openReview('/review?tab=history');
    expect(
      await screen.findByRole('tab', { name: 'Waiting for review 2' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(await screen.findByRole('tab', { name: /^Needs update \d+$/ })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Expired' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'History' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('tab', { name: 'Waiting for review 2' }));
    expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument();
    fireEvent.click(await screen.findByRole('checkbox', { name: 'Select ITSUP-1031' }));
    const approve = screen.getByRole('button', { name: 'Approve' });
    await waitFor(() => expect(approve).toBeEnabled());
    fireEvent.click(approve);
    const readsBefore = needsUpdateReads;
    fireEvent.click(await screen.findByRole('button', { name: 'Approve ticket' }));
    expect(await screen.findByRole('tab', { name: 'Waiting for review 1' })).toBeInTheDocument();
    // Approving a new version takes its older one out of Needs update.
    await waitFor(() => expect(needsUpdateReads).toBeGreaterThan(readsBefore));
  });

  it('AC-019.1 denies /review to a Ticket Resolver, an Admin and an Employee without loading queue data', async () => {
    let queueReads = 0;
    server.use(
      http.get('*/api/v1/review-queue', () => {
        queueReads += 1;
        return problem(403, 'MSG08');
      }),
    );
    for (const role of ['TICKET_RESOLVER', 'ADMIN', 'EMPLOYEE'] as const) {
      const { router } = openReview('/review', role);
      expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/review');
      cleanup();
    }
    expect(queueReads).toBe(0);
  });

  it('AC-019.2 redirects the old routes to /review?tab=… keeping their query parameters but not a tab of their own (E22), and clears the filters and sort of the previous tab on a tab switch', async () => {
    trimReviewStore();
    const { router } = openReview('/review');
    for (const [legacyPath, expectedTab, tabLabel, expectedParams] of [
      [
        `/review-queue?departmentId=${departmentId}&page=2`,
        'queue',
        'Waiting for review',
        [
          ['departmentId', departmentId],
          ['page', '2'],
        ],
      ],
      [
        `/expired-tickets?departmentId=${departmentId}&sort=expiredAt%2Casc`,
        'expired',
        'Expired',
        [
          ['departmentId', departmentId],
          ['sort', 'expiredAt,asc'],
        ],
      ],
      [
        '/review-history?decision=REJECT&dateFrom=2026-11-01&dateTo=2026-11-02',
        'history',
        'History',
        [
          ['decision', 'REJECT'],
          ['dateFrom', '2026-11-01'],
          ['dateTo', '2026-11-02'],
        ],
      ],
      ['/review-queue?tab=history&page=2', 'queue', 'Waiting for review', [['page', '2']]],
    ] as const) {
      await act(async () => {
        await router.navigate(legacyPath);
      });
      expect(
        await screen.findByRole('heading', { level: 1, name: 'Review' }, { timeout: 5000 }),
      ).toBeInTheDocument();
      await waitFor(() => expect(router.state.location.pathname).toBe('/review'));
      await waitFor(() =>
        expect(new URLSearchParams(router.state.location.search).get('tab')).toBe(expectedTab),
      );
      const params = new URLSearchParams(router.state.location.search);
      for (const [key, value] of expectedParams) expect(params.get(key)).toBe(value);
      expect(screen.getByRole('tab', { name: new RegExp(`^${tabLabel}`) })).toHaveAttribute(
        'aria-selected',
        'true',
      );
      if (expectedTab === 'expired') {
        fireEvent.click(screen.getByRole('tab', { name: 'History' }));
        await waitFor(() => expect(router.state.location.search).toBe('?tab=history'));
        expect(screen.getByRole('tab', { name: 'History' })).toHaveAttribute(
          'aria-selected',
          'true',
        );
        expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
      }
    }
  });
});
