import { screen, within, fireEvent, waitFor, act } from '@testing-library/react';
import type { QueryClient } from '@tanstack/react-query';
import { renderApp, renderWithProviders } from '@/test/render';
import { useSendBackSelectedTickets } from '../hooks/useExpiredTickets';
import { reviewStore } from '../mocks/state';
import { http, HttpResponse, delay } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { ticketUuid } from '../mocks/data';
import { trimReviewStore } from '../test-utils';
import {
  getGetTicketsQueryOptions,
  getGetTicketsQueryKey,
  getGetReviewTicketDetailQueryOptions,
  getGetReviewTicketDetailQueryKey,
  getGetExpiredTicketsQueryKey,
  getGetExpiredTicketsQueryOptions,
  getGetExpiredTicketIdsQueryKey,
  getGetReviewQueueQueryKey,
  getGetReviewQueueTicketIdsQueryKey,
} from '@/shared/api';

const departmentId = '00000000-0000-4000-8000-0000000000d2';

async function submitAndAwaitMutation(queryClient: QueryClient, button: HTMLElement) {
  let unsubscribe = () => {};
  const settled = new Promise<void>((resolve) => {
    unsubscribe = queryClient.getMutationCache().subscribe((event) => {
      if (
        event.type === 'updated' &&
        (event.mutation.state.status === 'success' || event.mutation.state.status === 'error')
      )
        resolve();
    });
  });
  try {
    await act(async () => {
      fireEvent.click(button);
      await settled;
    });
  } finally {
    unsubscribe();
  }
}

async function refreshExpiredSelection(queryClient: QueryClient) {
  // Accept the list's new version before waiting for its matching eligibility request.
  await act(async () => {
    await queryClient.refetchQueries({ queryKey: getGetExpiredTicketsQueryKey() });
  });
  await act(async () => {
    await queryClient.refetchQueries({ queryKey: getGetExpiredTicketIdsQueryKey() });
  });
}

/** Click a control only once it is enabled (Select all is disabled while the list loads). */
async function clickEnabled(control: HTMLElement) {
  await waitFor(() => {
    expect(control).toBeEnabled();
    fireEvent.click(control);
  });
}

function SendBackAction() {
  const mutation = useSendBackSelectedTickets();
  return (
    <button
      disabled={mutation.isPending}
      onClick={() => mutation.mutate({ data: { ticketIds: [ticketUuid(323)] } })}
    >
      Send back to queue
    </button>
  );
}

describe('Expired Tickets', () => {
  beforeAll(async () => {
    await import('./ReviewPage');
  });

  it('AC-013.9 AC-007.3 AC-007.4 loads expired pages and all ids with the generated production requests, selects all filtered tickets across pages and sends them back', async () => {
    const urls: URL[] = [];
    const onRequest = ({ request }: { request: Request }) => urls.push(new URL(request.url));
    server.events.on('request:start', onRequest);
    try {
      const view = renderApp('/expired-tickets');
      await screen.findByRole('link', { name: 'EXP-323' }, { timeout: 5000 });
      fireEvent.click(screen.getByRole('checkbox', { name: 'Select this page' }));
      expect(await screen.findByText('20 selected')).toBeInTheDocument();
      await clickEnabled(screen.getByRole('button', { name: 'Select all 24' }));
      expect(await screen.findByText('24 selected')).toBeInTheDocument();
      const button = screen.getByRole('button', { name: 'Send back to queue' });
      await waitFor(() => expect(button).toBeEnabled());
      const list = urls.filter(
        (url) =>
          // size 1 is the count on the tab (AC-019.4)
          url.pathname === '/api/v1/expired-tickets' && url.searchParams.get('size') !== '1',
      );
      const ids = urls.filter((url) => url.pathname === '/api/v1/expired-tickets/ticket-ids');
      expect(list[0]?.searchParams.get('page')).toBe('0');
      expect(list[0]?.searchParams.get('size')).toBe('20');
      expect(list[0]?.searchParams.getAll('sort')).toEqual(['expiredAt,desc']);
      expect(ids.length).toBeGreaterThan(0);
      expect(ids.every((url) => !url.searchParams.has('page'))).toBe(true);
      await submitAndAwaitMutation(view.queryClient, button);
      expect(urls.filter((url) => url.pathname === '/api/v1/reviews/send-back')).toHaveLength(1);
      expect(await screen.findByText(msg('MSG25', { count: 24 }))).toBeInTheDocument();
      const sent = reviewStore.history.filter((entry) => entry.action === 'SEND_BACK');
      expect(sent).toHaveLength(24);
      expect(new Set(sent.map((entry) => entry.ticketId)).size).toBe(24);
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-007.1 AC-007.2 BUG-095 lists expired tickets with detail links and expiry metadata, filters by Department and switches the default expiry sort to ascending', async () => {
    const view = renderApp('/expired-tickets');
    const table = await screen.findByRole('table', {}, { timeout: 5000 });
    await screen.findByRole('link', { name: 'EXP-323' }, { timeout: 5000 });
    expect(within(table).getAllByText('Expired on').length).toBeGreaterThan(0);
    expect(within(table).getAllByText('Previous status').length).toBeGreaterThan(0);
    expect(within(table).getAllByRole('link')).toHaveLength(20);
    expect(screen.getByText('Total 24 items')).toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Department' }));
    fireEvent.click(await screen.findByTitle('IT'));
    await waitFor(() =>
      expect(view.router.state.location.search).toContain(
        'departmentId=00000000-0000-4000-8000-0000000000d1',
      ),
    );
    await screen.findByRole('link', { name: 'EXP-323' });
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Department' }));
    fireEvent.click(await screen.findByTitle('All Departments'));
    await waitFor(() => expect(view.router.state.location.search).not.toContain('departmentId'));
    await screen.findByRole('link', { name: 'EXP-323' });

    const header = screen
      .getAllByRole('columnheader')
      .find((item) => item.textContent === 'Expired on');
    if (!header) throw new Error('Missing expiry header');
    fireEvent.click(header);
    await waitFor(() =>
      expect(view.router.state.location.search).toContain('sort=expiredAt%2Casc'),
    );
    await act(async () => {
      await view.queryClient.ensureQueryData(
        getGetExpiredTicketsQueryOptions({ page: 0, size: 20, sort: ['expiredAt,asc'] }),
      );
    });
    expect(await screen.findByRole('link', { name: 'EXP-300' })).toBeInTheDocument();
  });

  it('AC-007.2 AC-007.3 BUG-101 retains individual selections across pages, clears them on Department navigation keeping URL paging and resets on browser Back', async () => {
    const view = renderApp('/expired-tickets');
    await screen.findByRole('link', { name: 'EXP-323' }, { timeout: 5000 });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select EXP-323' }));
    // Load the real second page before exercising selection/navigation. Navigation itself
    // does not await React Query data, and refetching active queries can still target page 1.
    await act(async () => {
      await view.queryClient.ensureQueryData(
        getGetExpiredTicketsQueryOptions({ page: 1, size: 20, sort: ['expiredAt,desc'] }),
      );
    });
    await act(async () => {
      await view.router.navigate('/review?tab=expired&page=2');
    });
    expect(await screen.findByRole('link', { name: 'EXP-303' })).toBeInTheDocument();
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select EXP-303' }));
    expect(screen.getByText('2 selected')).toBeInTheDocument();
    await act(async () => {
      await view.router.navigate(`/review?tab=expired&departmentId=${departmentId}&page=2`);
    });
    expect(await screen.findByText('0 selected')).toBeInTheDocument();
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(view.router.state.location.search).toContain('page=2');
    await act(async () => {
      await view.router.navigate(-1);
    });
    expect(await screen.findByRole('link', { name: 'EXP-303' })).toBeInTheDocument();
    expect(screen.getByText('0 selected')).toBeInTheDocument();
  });

  it('AC-007.7 BUG-102 preserves selection on failure, prunes stale selection after conflict and sends a double click once, retaining success when the list refetch fails', async () => {
    trimReviewStore();
    const view = renderApp('/expired-tickets');
    await screen.findByRole('link', { name: 'EXP-323' }, { timeout: 5000 });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select EXP-323' }));
    const button = screen.getByRole('button', { name: 'Send back to queue' });
    await waitFor(() => expect(button).toBeEnabled());
    const invalidations = vi.spyOn(view.queryClient, 'invalidateQueries');
    server.use(http.post('*/api/v1/reviews/send-back', () => problem(500)));
    await submitAndAwaitMutation(view.queryClient, button);
    await screen.findByText(msg('MSG06'));
    for (const queryKey of [
      getGetExpiredTicketsQueryKey(),
      getGetExpiredTicketIdsQueryKey(),
      getGetReviewQueueQueryKey(),
      getGetReviewQueueTicketIdsQueryKey(),
    ])
      expect(invalidations).toHaveBeenCalledWith({ queryKey });
    await refreshExpiredSelection(view.queryClient);
    await waitFor(() => expect(button).toBeEnabled());
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    const ticket = reviewStore.tickets.find((t) => t.ticketId === ticketUuid(323));
    if (!ticket) throw new Error('Missing fixture');
    ticket.status = 'PENDING_REVIEW';
    server.use(http.post('*/api/v1/reviews/send-back', () => problem(409)));
    invalidations.mockClear();
    await submitAndAwaitMutation(view.queryClient, button);
    expect(invalidations).toHaveBeenCalledWith({ queryKey: getGetExpiredTicketsQueryKey() });
    expect(invalidations).toHaveBeenCalledWith({ queryKey: getGetExpiredTicketIdsQueryKey() });
    await refreshExpiredSelection(view.queryClient);
    await waitFor(() => expect(screen.getByText('0 selected')).toBeInTheDocument());
    expect(button).not.toBeInTheDocument();
    expect(view.queryClient.isMutating()).toBe(0);

    fireEvent.click(await screen.findByRole('checkbox', { name: 'Select EXP-322' }));
    const again = screen.getByRole('button', { name: 'Send back to queue' });
    await waitFor(() => expect(again).toBeEnabled());
    let sends = 0;
    server.use(
      http.post('*/api/v1/reviews/send-back', async () => {
        sends++;
        await delay(120);
        server.use(http.get('*/api/v1/expired-tickets', () => problem(500)));
        return HttpResponse.json({ count: 1 });
      }),
    );
    fireEvent.click(again);
    fireEvent.click(again);
    await waitFor(() => expect(again).toBeDisabled());
    expect(await screen.findByText(msg('MSG25', { count: 1 }))).toBeInTheDocument();
    await waitFor(() =>
      expect(view.queryClient.isMutating() + view.queryClient.isFetching()).toBe(0),
    );
    expect(sends).toBe(1);
    expect(screen.getByText('0 selected')).toBeInTheDocument();
    expect(
      screen.getAllByRole('alert').some((element) => element.textContent?.includes(msg('MSG06'))),
    ).toBe(true);
  });

  it('AC-007.6 shows empty results and recovers from catalog errors with retry', async () => {
    server.use(
      http.get('*/api/v1/expired-tickets', async () => {
        await delay(80);
        return HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        });
      }),
    );
    const view = renderApp('/expired-tickets');
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    await waitFor(() => expect(view.queryClient.isFetching()).toBe(0));
    server.use(http.get('*/api/v1/expired-tickets', () => problem(500)));
    await act(async () => {
      await view.queryClient.invalidateQueries({ queryKey: getGetExpiredTicketsQueryKey() });
    });
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument();
    server.use(
      http.get('*/api/v1/expired-tickets', () =>
        HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        }),
      ),
    );
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-007.3 AC-007.5 shows a failed ticket-id load with Try again, selects and unselects all, and disables an oversized selection instead of silently truncating', async () => {
    trimReviewStore();
    renderApp('/expired-tickets');
    await screen.findByRole('link', { name: 'EXP-323' }, { timeout: 5000 });
    server.use(http.get('*/api/v1/expired-tickets/ticket-ids', () => problem(500)));
    await clickEnabled(screen.getByRole('checkbox', { name: 'Select EXP-323' }));
    await clickEnabled(screen.getByRole('button', { name: 'Select all 3' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByText('1 selected')).toBeInTheDocument();

    server.resetHandlers();
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());
    await clickEnabled(screen.getByRole('button', { name: 'Select all 3' }));
    expect(await screen.findByText('3 selected')).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Select this page' })).toBeChecked();
    await clickEnabled(screen.getByRole('button', { name: 'Clear' }));
    expect(await screen.findByText('0 selected')).toBeInTheDocument();

    server.use(
      http.get('*/api/v1/expired-tickets/ticket-ids', () =>
        HttpResponse.json({
          ticketIds: Array.from({ length: 501 }, (_, i) => ticketUuid(i + 300)),
        }),
      ),
    );
    await clickEnabled(screen.getByRole('checkbox', { name: 'Select EXP-323' }));
    await clickEnabled(await screen.findByRole('button', { name: 'Select all 3' }));
    expect(await screen.findByText('501 selected / 500 maximum')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send back to queue' })).toBeDisabled();
  });

  it('AC-007.7 invalidates cached Ticket List and Ticket Detail after successful send-back (BUG-099)', async () => {
    const view = renderWithProviders(<SendBackAction />);
    const list = getGetTicketsQueryOptions({ page: 0, size: 20 });
    const detail = getGetReviewTicketDetailQueryOptions(ticketUuid(323));
    await act(async () => {
      await Promise.all([view.queryClient.fetchQuery(list), view.queryClient.fetchQuery(detail)]);
    });
    const keys = [
      getGetTicketsQueryKey({ page: 0, size: 20 }),
      getGetReviewTicketDetailQueryKey(ticketUuid(323)),
    ];
    for (const key of keys) expect(view.queryClient.getQueryState(key)?.isInvalidated).toBe(false);
    const button = screen.getByRole('button', { name: 'Send back to queue' });
    await waitFor(() => expect(button).toBeEnabled());
    await submitAndAwaitMutation(view.queryClient, button);
    expect(reviewStore.history).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ ticketId: ticketUuid(323), action: 'SEND_BACK' }),
      ]),
    );
    for (const key of keys) expect(view.queryClient.getQueryState(key)?.isInvalidated).toBe(true);
  });
});
