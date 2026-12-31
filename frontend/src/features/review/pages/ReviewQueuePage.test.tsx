import { act, cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { MemoryRouter } from 'react-router';
import { server } from '@/mocks/server';
import { getGetReviewQueueMockHandler } from '@/shared/api/generated/review/review.msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp, renderWithProviders } from '@/test/render';
import { reviewStore } from '../mocks/state';
import { getGetReviewQueueQueryKey, getGetReviewQueueTicketIdsQueryOptions } from '@/shared/api';
import { trimReviewStore } from '../test-utils';
import { ExpiredTicketsPage } from './ExpiredTicketsPage';
import { ReviewHistoryPage } from './ReviewHistoryPage';
import { ReviewQueuePage } from './ReviewQueuePage';
import { offPageText } from '../lib/offPageText';

const clients = new Set<ReturnType<typeof renderApp>['queryClient']>();

/** The Review Queue with the mock Project Manager; resolves once the first page is shown. */
async function openQueue(path = '/review') {
  const user = userEvent.setup();
  const view = renderApp(path, { role: 'PROJECT_MANAGER' });
  clients.add(view.queryClient);
  // The first render also loads the lazy page module, which can take longer than findBy's default 1 s.
  await screen.findByRole('link', { name: 'ITSUP-1031' }, { timeout: 5000 });
  return { user, ...view };
}

/** BUG-084: the 5 s poll can disable a button between userEvent's hover and click steps. */
async function clickDecision(name: string) {
  // the toolbar button comes first; a popup that is still leaving can hold a button with the same name
  const [button] = screen.getAllByRole('button', { name });
  if (!button) throw new Error(`Missing ${name} button`);
  await waitFor(() => {
    expect(button).toBeEnabled();
    // Check and activate in one turn; no action is sent while eligibility is refreshing.
    fireEvent.click(button);
  });
}

/** Activate a real control only while enabled and not Ant Design's click-suppressing loading state. */
async function clickControl(control: HTMLElement) {
  await waitFor(() => {
    expect(control).toBeEnabled();
    expect(control).not.toHaveClass('ant-btn-loading');
    fireEvent.click(control);
  });
}

async function settleDecision(client: ReturnType<typeof renderApp>['queryClient']) {
  const cache = client.getMutationCache();
  const mutations = cache.getAll();
  if (!mutations.length) throw new Error('Expected a real review decision mutation');
  await act(async () => {
    await Promise.all(
      mutations.map(
        (mutation) =>
          new Promise<void>((resolve) => {
            let unsubscribe = () => {};
            const finish = () => {
              if (mutation.state.status !== 'pending') {
                unsubscribe();
                resolve();
              }
            };
            unsubscribe = cache.subscribe(finish);
            finish();
          }),
      ),
    );
  });
}

/** A closed popup stays mounted while it leaves (jsdom never ends the animation), with the leave class. */
const expectClosed = (dialog: HTMLElement) =>
  waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));

function commentDialog(field: HTMLElement) {
  const dialog = field.closest<HTMLElement>('[role="dialog"]');
  if (!dialog) throw new Error('The field is not in a dialog');
  return dialog;
}

const okButton = async () =>
  within(await screen.findByRole('dialog')).getByRole('button', {
    name: /^(?:loading\s+)?Approve (?:ticket|\d+ tickets)$/,
  });

describe('ReviewQueuePage', () => {
  afterEach(async () => {
    for (const client of clients) await waitFor(() => expect(client.isMutating()).toBe(0));
    cleanup();
    await Promise.all([...clients].map((client) => client.cancelQueries()));
    for (const client of clients) client.clear();
    clients.clear();
  });
  // BUG-004: load the lazy page module once before the tests, so the first test's 5 s wait covers only the
  // render, not the module load as well (guideline 10 §6 forbids longer timeouts).
  beforeAll(async () => {
    await import('./ReviewPage');
  });

  it('AC-001.7 AC-001.8 shows the five columns a decision needs, and the decision buttons only while a ticket is selected', async () => {
    trimReviewStore();
    await openQueue();
    const table = screen.getByRole('table');
    expect(
      within(table)
        .getAllByRole('columnheader')
        .map((header) => header.textContent)
        .filter(Boolean),
    ).toEqual(['Ticket ID', 'Title', 'Review due', 'Project', 'Author']);

    const names = ['Request changes', 'Reject', 'Approve'];
    for (const name of names) expect(screen.queryByRole('button', { name })).toBeNull();
    const row = screen.getByRole('checkbox', { name: 'Select ITSUP-1031' });
    fireEvent.click(row);
    for (const name of names) {
      await waitFor(() => expect(screen.getByRole('button', { name })).toBeEnabled());
    }
    fireEvent.click(row);
    for (const name of names) expect(screen.queryByRole('button', { name })).toBeNull();
  });

  it('AC-001.1 AC-001.3 BUG-004 BUG-017 lists the pending tickets of my Projects, earliest review due date first, 20 per page, ignores a departmentId that is not a UUID and selects the page shown, then every ticket of the queue as a separate step, and clears it', async () => {
    const queueUrls: URL[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/review-queue')) queueUrls.push(url);
    };
    server.events.on('request:start', onRequest);
    try {
      const { queryClient } = await openQueue('/review?departmentId=abc');
      const table = screen.getByRole('table');
      const rows = within(table).getAllByRole('row').slice(1); // without the header row
      expect(rows).toHaveLength(20);
      expect(rows[0]).toHaveTextContent('ITSUP-1031');
      expect(rows[0]).toHaveTextContent('04/10/2026'); // review due date in Vietnam time
      expect(rows[0]).not.toHaveTextContent('18:35'); // AC-001.10: no time
      expect(screen.getByText('Total 58 items')).toBeInTheDocument();
      expect(queueUrls.length).toBeGreaterThan(0);
      expect(queueUrls.some((url) => url.searchParams.has('departmentId'))).toBe(false);

      await clickControl(screen.getByRole('checkbox', { name: 'Select this page' }));
      expect(await screen.findByText('20 selected')).toBeInTheDocument();
      await clickControl(await screen.findByRole('button', { name: 'Select all 58' }));
      await act(async () => {
        await queryClient.ensureQueryData(getGetReviewQueueTicketIdsQueryOptions());
      });
      expect(await screen.findByText('58 selected')).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Select all 58' })).toBeNull();
      await clickControl(screen.getByRole('button', { name: 'Approve' }));
      expect(await screen.findByText(offPageText(38))).toBeInTheDocument();
      await clickControl(screen.getByRole('button', { name: 'Cancel' }));
      await clickControl(screen.getByRole('button', { name: 'Reject' }));
      expect(await screen.findByRole('button', { name: 'Clear' })).toBeDisabled();
      await waitFor(() => expect(screen.getAllByText(offPageText(38)).length).toBeGreaterThan(0));
      const cancels = screen.getAllByRole('button', { name: 'Cancel' });
      await clickControl(cancels[cancels.length - 1] as HTMLElement);
      await waitFor(() => expect(screen.getByRole('button', { name: 'Clear' })).toBeEnabled());
      await clickControl(screen.getByRole('button', { name: 'Clear' }));
      expect(await screen.findByText('0 selected')).toBeInTheDocument();
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-001.2 filters by Department, keeps the filter in the URL and goes back to All Departments', async () => {
    trimReviewStore();
    const { user, router } = await openQueue();
    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    // The mock Project Manager has exactly one Department, IT (GBR-16).
    await user.click(await screen.findByTitle('IT'));
    await waitFor(() =>
      expect(router.state.location.search).toBe(
        '?departmentId=00000000-0000-4000-8000-0000000000d1',
      ),
    );
    expect(await screen.findByRole('link', { name: 'ITSUP-1031' })).toBeInTheDocument();

    await user.click(screen.getByRole('combobox', { name: 'Department' }));
    await user.click(await screen.findByTitle('All Departments'));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(await screen.findByRole('link', { name: 'ITSUP-1031' })).toBeInTheDocument();
  });

  it('AC-001.4 AC-009.10 AC-009.12 shows MSG13 when no tickets are waiting, the error in place with Try again, and the ticket after a retry even without an entry time', async () => {
    trimReviewStore();
    const { queryClient } = await openQueue();
    const refresh = () =>
      act(async () => {
        await queryClient.invalidateQueries({ queryKey: getGetReviewQueueQueryKey() });
      });

    server.use(
      getGetReviewQueueMockHandler({
        content: [],
        page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
      }),
    );
    await refresh();
    expect(await screen.findByText(msg('MSG13'))).toBeInTheDocument();

    server.use(http.get('*/api/v1/review-queue', () => problem(500)));
    await refresh();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));

    const fixture = reviewStore.tickets.find((ticket) => ticket.sourceTicketId === 'ITSUP-1031');
    if (!fixture) throw new Error('Expected the queue ticket fixture');
    server.use(
      getGetReviewQueueMockHandler({
        content: [{ ...fixture, enteredQueueAt: null, reviewDueDate: fixture.reviewDueDate ?? '' }],
        page: { number: 0, size: 20, totalElements: 1, totalPages: 1 },
      }),
    );
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('row', { name: /ITSUP-1031/ })).toBeInTheDocument();
  });

  it('AC-002.1 AC-002.2 AC-002.3 AC-002.5 BUG-100 asks MSG19, cancels without writes, approves one ticket and then two with MSG14', async () => {
    trimReviewStore({ pending: 4 });
    const { queryClient } = await openQueue();
    await clickControl(screen.getByRole('checkbox', { name: 'Select ITSUP-1031' }));
    await clickDecision('Approve');
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG19', { count: 1 }));
    await clickControl(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    expect(reviewStore.history).toEqual([]);

    await clickDecision('Approve');
    await clickControl(await okButton());
    await settleDecision(queryClient);
    expect(await screen.findByText(msg('MSG14', { count: 1 }))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('link', { name: 'ITSUP-1031' })).not.toBeInTheDocument(),
    );
    expect(screen.getByText('0 selected')).toBeInTheDocument();
    expect(await screen.findByText('Total 3 items')).toBeInTheDocument();

    await clickControl(screen.getByRole('checkbox', { name: 'Select ITSUP-1102' }));
    await clickControl(screen.getByRole('checkbox', { name: 'Select ITNET-0415' }));
    expect(screen.getByText('2 selected')).toBeInTheDocument();
    await clickDecision('Approve');
    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG19', { count: 2 }));
    await clickControl(await okButton());
    await settleDecision(queryClient);
    expect(await screen.findByText(msg('MSG14', { count: 2 }))).toBeInTheDocument();
    expect(await screen.findByText('Total 1 item')).toBeInTheDocument();
  });

  it('AC-003.1 AC-003.2 AC-003.3 AC-004.1 AC-004.3 BUG-084 cancels, requires one reason for Reject and sends one comment for every ticket with Request Changes', async () => {
    trimReviewStore({ pending: 4 });
    const { queryClient } = await openQueue();
    await clickControl(screen.getByRole('checkbox', { name: 'Select ITSUP-1031' }));
    await clickDecision('Reject');
    let dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Reject Ticket')).toBeInTheDocument();
    expect(dialog).toHaveTextContent(msg('MSG15', { count: 1 }));
    await clickControl(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);
    expect(screen.getByText('1 selected')).toBeInTheDocument();

    await clickDecision('Reject');
    dialog = await screen.findByRole('dialog');
    await clickControl(within(dialog).getByRole('button', { name: 'Reject' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Reason' })),
    ).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText('Reason'), {
      target: { value: 'Does not fix the certificate error.' },
    });
    await clickControl(within(dialog).getByRole('button', { name: 'Reject' }));
    await settleDecision(queryClient);
    expect(await screen.findByText(msg('MSG16', { count: 1 }))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('link', { name: 'ITSUP-1031' })).not.toBeInTheDocument(),
    );

    await clickControl(screen.getByRole('checkbox', { name: 'Select ITSUP-1102' }));
    await clickControl(screen.getByRole('checkbox', { name: 'Select ITNET-0415' }));
    await clickDecision('Request changes');
    // the Reject popup of the earlier decision is still leaving, so find this popup by its field
    dialog = commentDialog(await screen.findByLabelText('Comment'));
    await clickControl(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);
    expect(screen.getByText('2 selected')).toBeInTheDocument();

    await clickDecision('Request changes');
    dialog = commentDialog(await screen.findByLabelText('Comment'));
    fireEvent.change(within(dialog).getByLabelText('Comment'), {
      target: { value: 'Please add the exact error message.' },
    });
    await clickControl(within(dialog).getByRole('button', { name: 'Send' }));
    await settleDecision(queryClient);
    expect(await screen.findByText(msg('MSG17'))).toBeInTheDocument();
    expect(await screen.findByText('Total 1 item')).toBeInTheDocument();
  });

  it('AC-001.2 AC-007.2 AC-008.2 shows an empty Department filter on each Review screen before the session is loaded', () => {
    for (const Page of [ReviewQueuePage, ExpiredTicketsPage, ReviewHistoryPage]) {
      const view = renderWithProviders(
        <MemoryRouter>
          <Page />
        </MemoryRouter>,
        { role: 'PROJECT_MANAGER' },
      );
      expect(screen.getByRole('combobox', { name: 'Department' })).toBeInTheDocument();
      view.unmount();
    }
  });
});
