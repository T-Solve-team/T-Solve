import { act, cleanup, fireEvent, screen, waitFor } from '@testing-library/react';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

class FakeEventSource {
  static instances: FakeEventSource[] = [];
  readonly url: string;
  closed = false;

  constructor(url: string) {
    this.url = url;
    FakeEventSource.instances.push(this);
  }

  addEventListener(): void {}
  removeEventListener(): void {}
  close(): void {
    this.closed = true;
  }
}

const clients = new Set<ReturnType<typeof renderApp>['queryClient']>();

type TestRole = 'PROJECT_MANAGER' | 'TICKET_RESOLVER' | 'ADMIN' | 'EMPLOYEE';

function openReview(path: string, role: TestRole = 'PROJECT_MANAGER') {
  const view = renderApp(path, { role });
  clients.add(view.queryClient);
  return view;
}

describe('ReviewPage', () => {
  beforeAll(async () => {
    await import('./ReviewPage');
  });

  afterEach(async () => {
    FakeEventSource.instances = [];
    vi.unstubAllGlobals();
    cleanup();
    await Promise.all([...clients].map((client) => client.cancelQueries()));
    for (const client of clients) client.clear();
    clients.clear();
  });

  it('AC-019.1 opens Waiting for review by default and switches across Expired, Needs update and History tabs', async () => {
    const { router } = openReview('/review');

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Review' }, { timeout: 5000 }),
    ).toBeInTheDocument();

    const queueTab = screen.getByRole('tab', { name: 'Waiting for review' });
    const expiredTab = screen.getByRole('tab', { name: 'Expired' });
    const needsUpdateTab = screen.getByRole('tab', { name: 'Needs update' });
    const historyTab = screen.getByRole('tab', { name: 'History' });

    expect(queueTab).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByRole('link', { name: 'ITSUP-1031' })).toBeInTheDocument();

    const menu = screen.getByRole('menu', { name: 'Main menu' });
    expect(menu.querySelector('.ant-menu-item-selected')?.textContent).toBe('Review');

    fireEvent.click(expiredTab);
    await waitFor(() => expect(router.state.location.search).toBe('?tab=expired'));
    expect(expiredTab).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByRole('link', { name: 'EXP-323' })).toBeInTheDocument();

    fireEvent.click(needsUpdateTab);
    await waitFor(() => expect(router.state.location.search).toBe('?tab=needs-update'));
    expect(needsUpdateTab).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByText('ITSUP-2001 v1')).toBeInTheDocument();

    fireEvent.click(historyTab);
    await waitFor(() => expect(router.state.location.search).toBe('?tab=history'));
    expect(historyTab).toHaveAttribute('aria-selected', 'true');
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-019.2 clears the previous tab filters and sort when switching tab', async () => {
    const { router } = openReview(
      '/review?tab=expired&departmentId=00000000-0000-4000-8000-0000000000d1&sort=expiredAt%2Casc&page=2',
    );
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Review' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(new URLSearchParams(router.state.location.search).get('sort')).toBe('expiredAt,asc');

    fireEvent.click(screen.getByRole('tab', { name: 'History' }));
    await waitFor(() => expect(router.state.location.search).toBe('?tab=history'));
  });

  it.each<TestRole>(['TICKET_RESOLVER', 'ADMIN', 'EMPLOYEE'])(
    'AC-019.1 denies /review to a %s without loading queue data',
    async (role) => {
      let queueReads = 0;
      server.use(
        http.get('*/api/v1/review-queue', () => {
          queueReads += 1;
          return problem(403, 'MSG08');
        }),
      );

      const { router } = openReview('/review', role);
      expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/review');
      expect(queueReads).toBe(0);
    },
  );

  it.each([
    [
      '/review-queue?departmentId=00000000-0000-4000-8000-0000000000d1&page=2',
      'queue',
      'Waiting for review',
      [
        ['departmentId', '00000000-0000-4000-8000-0000000000d1'],
        ['page', '2'],
      ],
    ],
    [
      '/expired-tickets?departmentId=00000000-0000-4000-8000-0000000000d1&sort=expiredAt%2Casc',
      'expired',
      'Expired',
      [
        ['departmentId', '00000000-0000-4000-8000-0000000000d1'],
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
  ] as const)(
    'AC-019.2 redirects old route %s to /review?tab=%s keeping its query parameters (E22)',
    async (legacyPath, expectedTab, tabLabel, expectedParams) => {
      const { router } = openReview(legacyPath);

      expect(
        await screen.findByRole('heading', { level: 1, name: 'Review' }, { timeout: 5000 }),
      ).toBeInTheDocument();
      await waitFor(() => expect(router.state.location.pathname).toBe('/review'));

      const params = new URLSearchParams(router.state.location.search);
      expect(params.get('tab')).toBe(expectedTab);
      for (const [key, value] of expectedParams) expect(params.get(key)).toBe(value);
      expect(screen.getByRole('tab', { name: tabLabel })).toHaveAttribute('aria-selected', 'true');
    },
  );

  it('AC-019.3 opens Waiting for review when the URL names an unknown tab (E22)', async () => {
    openReview('/review?tab=foo');

    expect(
      await screen.findByRole('link', { name: 'ITSUP-1031' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Waiting for review' })).toHaveAttribute(
      'aria-selected',
      'true',
    );
  });

  it('AC-019.2 moves between tabs on Back and Forward and keeps the queue SSE open only on the queue tab (E23)', async () => {
    vi.stubGlobal('EventSource', FakeEventSource);

    const { router } = openReview('/review');
    expect(
      await screen.findByRole('link', { name: 'ITSUP-1031' }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(FakeEventSource.instances).toHaveLength(1);
    expect(FakeEventSource.instances[0]?.url).toBe('/api/v1/review-queue/events');
    expect(FakeEventSource.instances[0]?.closed).toBe(false);

    fireEvent.click(screen.getByRole('tab', { name: 'Expired' }));
    expect(await screen.findByRole('link', { name: 'EXP-323' })).toBeInTheDocument();
    expect(FakeEventSource.instances[0]?.closed).toBe(true);
    expect(FakeEventSource.instances).toHaveLength(1);

    fireEvent.click(screen.getByRole('tab', { name: 'Needs update' }));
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
});
