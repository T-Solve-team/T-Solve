import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { getGetReviewTicketDetailQueryKey } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { DETAIL_TICKET_IDS, ticketUuid } from '../mocks/data';
import { reviewStore } from '../mocks/state';
import { trimReviewStore } from '../test-utils';

const firstId = ticketUuid(1);
const detailPath = (id = firstId) => `/tickets/${id}`;
const detailEndpoint = '*/api/v1/tickets/:ticketId';
const PM_ID = '00000000-0000-4000-8000-000000000003';

type App = ReturnType<typeof renderApp>;

async function go(view: App, path: string) {
  await act(async () => {
    await view.router.navigate(path);
  });
}

function record(id: string) {
  const found = reviewStore.tickets.find((ticket) => ticket.ticketId === id);
  if (!found) throw new Error('Missing fixture');
  return found;
}

function decisionButtons() {
  return ['Approve', 'Reject', 'Request Changes', 'AI check'].map((name) =>
    screen.queryByRole('button', { name }),
  );
}

describe('Ticket Detail review', () => {
  it('AC-006.1 AC-006.2 AC-014.5 shows loading, then confirmed read-only content, and the Solution use count of 0, 1 and 3 (BUG-440)', async () => {
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get(detailEndpoint, async () => {
        await pending;
        return HttpResponse.json(record(firstId));
      }),
    );
    const view = renderApp(detailPath());
    try {
      expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument();
    } finally {
      finish?.();
    }
    expect(await screen.findByText('ITSUP-1031')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back' })).toHaveAttribute('href', '/review?tab=queue');
    // AC-006.8: the Solution comes before the problem and the facts.
    const headings = screen.getAllByRole('heading', { level: 2 }).map((el) => el.textContent);
    expect(headings).toEqual([
      record(firstId).title,
      'Solution',
      'Description',
      'Evidence',
      'AI check',
      'Details',
    ]);
    expect(screen.getByText('The client configuration was out of date.')).toBeInTheDocument();
    expect(
      screen.getByText('Update the configuration, restart the client and verify access.'),
    ).toBeInTheDocument();
    expect(screen.getByText('Pending review')).toBeInTheDocument();
    expect(screen.getByText('Solution Form')).toBeInTheDocument();
    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();

    for (const [useCount, text] of [
      [0, 'Used 0 times'],
      [1, 'Used 1 time'],
      [3, 'Used 3 times'],
    ] as const) {
      server.use(
        http.get(detailEndpoint, () => HttpResponse.json({ ...record(firstId), useCount })),
      );
      await act(async () => {
        await view.queryClient.invalidateQueries({
          queryKey: getGetReviewTicketDetailQueryKey(firstId),
        });
      });
      expect(await screen.findByText(text)).toBeInTheDocument();
    }
  });

  it('AC-006.3 AC-009.2 AC-015.1 hides every decision and AI check when the backend forbids it (BUG-137), for nonpending tickets and for an unmanaged Project', async () => {
    server.use(
      http.get(detailEndpoint, () => HttpResponse.json({ ...record(firstId), canDecide: false })),
    );
    const view = renderApp(detailPath());
    await screen.findByText('ITSUP-1031', {}, { timeout: 5000 });
    expect(decisionButtons().every((button) => button === null)).toBe(true);
    server.resetHandlers();

    for (const id of [DETAIL_TICKET_IDS.published, DETAIL_TICKET_IDS.rejected]) {
      await go(view, detailPath(id));
      await screen.findByText(record(id).sourceTicketId);
      expect(decisionButtons().every((button) => button === null)).toBe(true);
    }

    // authored by the Project Manager, so Ticket Detail is readable without managing the Project
    record(DETAIL_TICKET_IDS.unmanaged).authorId = PM_ID;
    await go(view, detailPath(DETAIL_TICKET_IDS.unmanaged));
    expect(await screen.findByText('HRHELP-0318')).toBeInTheDocument();
    expect(screen.getByText('Pending review')).toBeInTheDocument();
    expect(decisionButtons().every((button) => button === null)).toBe(true);
  });

  it('AC-006.4 AC-004.4 AC-006.6 AC-015.1 AC-015.8 explains the imported Published restriction and conceals unpublished content, queue navigation, decisions and AI check from readers', async () => {
    const manager = renderApp(detailPath(DETAIL_TICKET_IDS.imported));
    expect(await screen.findByRole('note', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG18'));
    expect(screen.queryByRole('button', { name: 'Request Changes' })).not.toBeInTheDocument();
    manager.unmount();

    const reader = renderApp(detailPath(), { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(screen.queryByText('The client configuration was out of date.')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Review Queue/ })).not.toBeInTheDocument();

    await go(reader, detailPath(DETAIL_TICKET_IDS.authored));
    expect(await screen.findByText('Please clarify the validation steps.')).toBeInTheDocument();
    expect(decisionButtons().every((button) => button === null)).toBe(true);
    expect(screen.queryByRole('link', { name: /Review Queue/ })).not.toBeInTheDocument();
  });

  it('AC-006.2 shows MSG04 for an invalid or missing id, MSG08 for a forbidden one and a retry for a catalog error', async () => {
    let reads = 0;
    server.use(
      http.get(detailEndpoint, ({ params }) => {
        reads++;
        if (params.ticketId === ticketUuid(999)) return problem(404, 'MSG04');
        if (params.ticketId === ticketUuid(998)) return problem(403, 'MSG08');
        return problem(503, 'MSG06');
      }),
    );
    const user = userEvent.setup();
    const view = renderApp(detailPath('not-a-uuid'));
    expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(reads).toBe(0);

    await go(view, detailPath(ticketUuid(999)));
    await waitFor(() => expect(reads).toBe(1));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();

    await go(view, detailPath(ticketUuid(998)));
    await waitFor(() => expect(reads).toBe(2));
    expect((await screen.findAllByText(msg('MSG08'))).length).toBeGreaterThan(0);

    await go(view, detailPath());
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeInTheDocument();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('ITSUP-1031')).toBeInTheDocument();
  });

  it('AC-006.3 AC-005.5 keeps pending actions mounted and disabled during refetch (BUG-089)', async () => {
    const user = userEvent.setup();
    const { queryClient } = renderApp(detailPath());
    // BUG-092: this wait also loads the lazy page module, which under load takes more than the default 1 s
    // (guideline 10 §6: give the first findBy 5 s). Wait with a cheap text query, then look up the buttons once.
    await screen.findByText('Pending review', {}, { timeout: 5000 });
    const approve = screen.getByRole('button', { name: 'Approve' });
    const reject = screen.getByRole('button', { name: 'Reject' });
    const changes = screen.getByRole('button', { name: 'Request Changes' });
    approve.focus();
    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.get(detailEndpoint, async () => {
        await pending;
        return HttpResponse.json(record(firstId));
      }),
    );
    let refresh: Promise<void> | undefined;
    act(() => {
      refresh = queryClient.invalidateQueries({
        queryKey: getGetReviewTicketDetailQueryKey(firstId),
      });
    });
    try {
      await waitFor(() => expect(approve).toBeDisabled());
      expect(screen.getByRole('button', { name: 'Approve' })).toBe(approve);
      expect(screen.getByRole('button', { name: 'Reject' })).toBe(reject);
      expect(screen.getByRole('button', { name: 'Request Changes' })).toBe(changes);
      expect(reject).toBeDisabled();
      expect(changes).toBeDisabled();
      await user.click(approve);
      expect(reviewStore.history).toHaveLength(0);
    } finally {
      finish?.();
      await act(async () => {
        await refresh;
      });
    }
    await waitFor(() => expect(approve).toBeEnabled());
    expect(screen.getByRole('button', { name: 'Approve' })).toBe(approve);
    expect(approve).toHaveFocus();
  });

  it('AC-006.3 AC-002.3 AC-005.5 AC-005.7 cancels and survives a failed Approve, sends a double click once and preserves content when a managing PM approves their own ticket', async () => {
    const own = record(firstId);
    own.authorId = PM_ID;
    const before = structuredClone(own);
    const user = userEvent.setup();
    renderApp(detailPath());
    const approve = await screen.findByRole('button', { name: 'Approve' }, { timeout: 5000 });

    await user.click(approve);
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Cancel' }),
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(reviewStore.history).toHaveLength(0);

    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    let calls = 0;
    server.use(
      http.post('*/api/v1/reviews/approve', async () => {
        calls++;
        await pending;
        return problem(500);
      }),
    );
    await user.click(approve);
    const okButton = within(await screen.findByRole('dialog')).getByRole('button', {
      name: 'Approve ticket',
    });
    try {
      await user.dblClick(okButton);
      await waitFor(() => expect(calls).toBe(1));
      expect(okButton).toBeDisabled();
      expect(okButton).toHaveAttribute('aria-busy', 'true');
      expect(approve).toBeDisabled();
      expect(screen.getByRole('button', { name: 'Reject' })).toBeDisabled();
    } finally {
      finish?.();
    }
    expect((await screen.findAllByText(msg('MSG06'))).length).toBeGreaterThan(0);
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(approve).toBeEnabled());
    expect(calls).toBe(1);
    expect(reviewStore.history).toHaveLength(0);

    server.resetHandlers();
    await user.click(approve);
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Approve ticket' }),
    );
    expect(await screen.findByText(msg('MSG14', { count: 1 }))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument(),
    );
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(reviewStore.history).toHaveLength(1);
    expect(own.solution).toEqual(before.solution);
    expect(own.evidence).toEqual(before.evidence);
    expect(own.reviewDueDate).toBe(before.reviewDueDate);
    expect(own.jiraStatus).toBe(before.jiraStatus);
    expect(reviewStore.history[0]).toMatchObject({
      ticketId: firstId,
      actorId: PM_ID,
      action: 'APPROVE',
      beforeStatus: 'PENDING_REVIEW',
      afterStatus: 'PUBLISHED',
    });
    expect(Number.isNaN(Date.parse(reviewStore.history[0]?.timestamp ?? ''))).toBe(false);
  });

  it('AC-003.1 AC-003.2 AC-003.3 AC-005.4 AC-005.6 validates, cancels and submits the shared Reject popup, keeping the confirmed success when the detail refresh fails', async () => {
    const user = userEvent.setup();
    renderApp(detailPath());
    await user.click(await screen.findByRole('button', { name: 'Reject' }, { timeout: 5000 }));
    let dialog = within(await screen.findByRole('dialog'));
    expect(dialog.getByText(msg('MSG15', { count: 1 }))).toBeInTheDocument();
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    expect(await dialog.findByText(msg('MSG01', { field_name: 'Reason' }))).toBeInTheDocument();
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    expect(reviewStore.history).toHaveLength(0);
    await user.click(screen.getByRole('button', { name: 'Reject' }));
    dialog = within(await screen.findByRole('dialog'));
    await user.type(dialog.getByRole('textbox', { name: 'Reason' }), 'Needs verification');
    server.use(http.get(detailEndpoint, () => problem(503, 'MSG06')));
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    expect(await screen.findByText(msg('MSG16', { count: 1 }))).toBeInTheDocument();
    expect(await screen.findByRole('button', { name: 'Try again' })).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(reviewStore.history).toHaveLength(1);
    expect(reviewStore.history[0]?.reason).toBe('Needs verification');
  });

  it('AC-004.1 AC-004.2 AC-004.3 AC-005.4 AC-005.5 cancels, retains the comment through a failed decision and failed refresh, then sends successfully', async () => {
    const user = userEvent.setup();
    renderApp(detailPath());
    await user.click(
      await screen.findByRole('button', { name: 'Request Changes' }, { timeout: 5000 }),
    );
    let dialog = within(await screen.findByRole('dialog'));
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: 'Request Changes' }));
    dialog = within(await screen.findByRole('dialog'));
    await user.click(dialog.getByRole('button', { name: 'Send' }));
    expect(await dialog.findByText(msg('MSG01', { field_name: 'Comment' }))).toBeInTheDocument();
    await user.type(dialog.getByRole('textbox', { name: 'Comment' }), 'Clarify steps');
    server.use(
      http.post('*/api/v1/reviews/request-changes', () => problem(409, 'MSG06')),
      http.get(detailEndpoint, () => problem(503, 'MSG06')),
    );
    await user.click(dialog.getByRole('button', { name: 'Send' }));
    await screen.findByRole('button', { name: 'Try again' });
    expect(dialog.getByRole('textbox', { name: 'Comment' })).toHaveValue('Clarify steps');
    expect(dialog.getByRole('button', { name: 'Send' })).toBeDisabled();
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(dialog.getByRole('button', { name: 'Send' })).toBeEnabled());
    expect(dialog.getByRole('textbox', { name: 'Comment' })).toHaveValue('Clarify steps');
    await user.click(dialog.getByRole('button', { name: 'Send' }));
    expect(await screen.findByText(msg('MSG17'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(reviewStore.history[0]?.comment).toBe('Clarify steps');
  });

  it('AC-005.4 refreshes stale actions after a 404 and a 409 decision response and retains input', async () => {
    const user = userEvent.setup();
    const view = renderApp(detailPath());
    for (const [status, id] of [
      [404, ticketUuid(1)],
      [409, ticketUuid(2)],
    ] as const) {
      if (id !== firstId) await go(view, detailPath(id));
      await user.click(
        await screen.findByRole('button', { name: 'Request Changes' }, { timeout: 5000 }),
      );
      const dialog = within(await screen.findByRole('dialog'));
      await user.type(dialog.getByRole('textbox', { name: 'Comment' }), 'Preserve this');
      server.use(
        http.post('*/api/v1/reviews/request-changes', () => {
          record(id).status = 'PUBLISHED';
          return problem(status, status === 404 ? 'MSG04' : 'MSG06');
        }),
      );
      await user.click(dialog.getByRole('button', { name: 'Send' }));
      await waitFor(() => expect(dialog.getByRole('button', { name: 'Send' })).toBeDisabled());
      expect(dialog.getByRole('textbox', { name: 'Comment' })).toHaveValue('Preserve this');
      await waitFor(() =>
        expect(screen.queryByRole('button', { name: 'Approve' })).not.toBeInTheDocument(),
      );
      expect(reviewStore.history).toHaveLength(0);
      await user.click(dialog.getByRole('button', { name: 'Cancel' }));
      await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    }
  });

  it('AC-006.7 shows the place in the queue, walks it, and opens the next waiting ticket after a decision without growing the history', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/review?tab=queue');
    await user.click(await screen.findByRole('link', { name: 'ITSUP-1031' }, { timeout: 5000 }));
    const first = router.state.location.pathname;
    const nav = await screen.findByRole('navigation', { name: 'Review Queue' }, { timeout: 5000 });
    expect(nav).toHaveTextContent('1 of 58 waiting for review');
    expect(within(nav).queryByRole('link', { name: 'Previous' })).toBeNull();

    await user.click(within(nav).getByRole('link', { name: 'Next' }));
    expect(await screen.findByText('2 of 58 waiting for review')).toBeInTheDocument();
    const second = router.state.location.pathname;
    expect(second).not.toBe(first);
    await user.click(screen.getByRole('link', { name: 'Previous' }));
    expect(await screen.findByText('1 of 58 waiting for review')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Approve' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Approve ticket' }),
    );
    await waitFor(() => expect(router.state.location.pathname).toBe(second));
    expect(await screen.findByText('1 of 57 waiting for review')).toBeInTheDocument();
    expect(reviewStore.history).toHaveLength(1);

    await act(() => router.navigate(-1));
    await waitFor(() => expect(router.state.location.pathname).toBe('/review'));
  });

  it('AC-006.7 returns to the queue when the list of waiting tickets could not be loaded', async () => {
    trimReviewStore({ pending: 2 });
    server.use(http.get('*/api/v1/review-queue/ticket-ids', () => problem(500)));
    const user = userEvent.setup();
    const { router } = renderApp(detailPath());
    await user.click(await screen.findByRole('button', { name: 'Reject' }, { timeout: 5000 }));
    const dialog = within(await screen.findByRole('dialog'));
    await user.type(dialog.getByRole('textbox', { name: 'Reason' }), 'Not reusable');
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/review'));
  });

  it('AC-006.7 returns to the queue after the last waiting ticket', async () => {
    trimReviewStore({ pending: 1 });
    const user = userEvent.setup();
    const { router } = renderApp(detailPath());
    await user.click(await screen.findByRole('button', { name: 'Reject' }, { timeout: 5000 }));
    const dialog = within(await screen.findByRole('dialog'));
    await user.type(dialog.getByRole('textbox', { name: 'Reason' }), 'Not reusable');
    await user.click(dialog.getByRole('button', { name: 'Reject' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/review'));
  });
});
