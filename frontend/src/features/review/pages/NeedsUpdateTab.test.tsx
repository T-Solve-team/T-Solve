import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createMemoryRouter } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { server } from '@/mocks/server';
import { getListNeedsUpdateTicketsQueryKey } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { NEEDS_UPDATE_TICKET_IDS } from '../mocks/data';
import { reviewStore } from '../mocks/state';
import { NeedsUpdateTab } from './NeedsUpdateTab';

// A smaller limit makes the over-limit selection reachable with the three Needs update fixtures.
vi.mock('../review-limits', () => ({ MAX_REVIEW_SELECTION: 2 }));

function renderNeedsUpdateTab(initialPath = '/') {
  const router = createMemoryRouter(
    [
      { path: '/', element: <NeedsUpdateTab /> },
      { path: '/tickets/:ticketId', element: <div>Ticket Detail</div> },
    ],
    { initialEntries: [initialPath] },
  );
  const view = renderWithProviders(<RouterProvider router={router} />, {
    role: 'PROJECT_MANAGER',
  });
  return { ...view, router };
}

/** A closed popup stays mounted while it leaves (jsdom never ends the animation), with the leave class. */
const expectClosed = (dialog: HTMLElement) =>
  waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));

const check = (ticket: string) => screen.getByRole('checkbox', { name: `Select ${ticket}` });
/** The toolbar button; a popup that is still leaving can show a button with the same name later in the page. */
const button = (name: string) => {
  const [toolbar] = screen.getAllByRole('button', { name });
  if (!toolbar) throw new Error(`Missing ${name} button`);
  return toolbar;
};

describe('NeedsUpdateTab', () => {
  it('AC-018.8 labels the author column Author (BUG-657)', async () => {
    renderNeedsUpdateTab();
    expect(await screen.findByRole('columnheader', { name: 'Author' })).toBeInTheDocument();
  });

  it('AC-018.8 lists Needs update tickets with AC-018.1 fields and Ticket Detail links, filters by Department, and disables actions for an over-limit selection', async () => {
    const view = renderNeedsUpdateTab();

    const link = await screen.findByRole('link', {
      name: 'Outlook keeps asking for password after M365 migration',
    });
    expect(link).toHaveAttribute('href', `/tickets/${NEEDS_UPDATE_TICKET_IDS.first}`);
    const firstRow = screen.getByRole('row', { name: /ITSUP-2001/ });
    expect(within(firstRow).getByText('ITSUP-2001 v1')).toBeInTheDocument();
    expect(within(firstRow).getByText('IT Support')).toBeInTheDocument();
    expect(within(firstRow).getByText('Nguyễn Thị Thu Hà')).toBeInTheDocument();
    expect(within(firstRow).getByText('2 reports · 33% helpful (6) · 2 wrong')).toBeInTheDocument();
    expect(screen.getByText('ITNET-2002 v2')).toBeInTheDocument();
    expect(
      within(screen.getByRole('row', { name: /ITNET-2002/ })).getByText(/Draft$/),
    ).toBeInTheDocument();
    expect(screen.queryByText('HRHELP-2004 v1')).not.toBeInTheDocument();

    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Department' }));
    fireEvent.click(await screen.findByText('IT'));
    await waitFor(() =>
      expect(view.router.state.location.search).toContain(
        'departmentId=00000000-0000-4000-8000-0000000000d1',
      ),
    );
    await screen.findByText('ITSUP-2001 v1');
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Department' }));
    fireEvent.click(await screen.findByTitle('All Departments'));
    await waitFor(() => expect(view.router.state.location.search).not.toContain('departmentId'));
    await screen.findByText('ITSUP-2001 v1');

    for (const ticket of ['ITSUP-2001', 'ITNET-2002', 'ITSUP-2003']) fireEvent.click(check(ticket));
    expect(screen.getByText('3 selected / 2 maximum')).toBeInTheDocument();
    for (const name of ['Assign update', 'Still right', 'Withdraw']) {
      expect(button(name)).toBeDisabled();
    }
  });

  it('AC-018.8 clears the selection when changing pages, sort or view, and shows a dash for a missing entry time', async () => {
    const row = (n: 1 | 2) => ({
      ticketId: n === 1 ? NEEDS_UPDATE_TICKET_IDS.first : NEEDS_UPDATE_TICKET_IDS.second,
      sourceTicketId: n === 1 ? 'ITSUP-2001' : 'ITNET-2002',
      version: n,
      title: n === 1 ? 'Outlook keeps asking for password' : 'Meeting room 7A display',
      project: { projectId: '00000000-0000-4000-8000-000000000101', name: 'IT Support' },
      department: { departmentId: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
      writerName: null,
      enteredNeedsUpdateAt: n === 1 ? '2026-10-10T08:00:00Z' : '',
      reportCount: 1,
      helpfulRate: null,
      ratingCount: 0,
      wrongMarkCount: 3,
      assigneeId: null,
      assigneeName: null,
      openVersionStatus: null,
    });
    server.use(
      http.get('*/api/v1/needs-update-tickets', ({ request }) => {
        const page = Number(new URL(request.url).searchParams.get('page') ?? '0');
        return HttpResponse.json({
          content: [row(page === 0 ? 1 : 2)],
          page: { size: 20, number: page, totalElements: 21, totalPages: 2 },
        });
      }),
    );

    const view = renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');
    fireEvent.click(check('ITSUP-2001'));
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    expect(button('Withdraw')).toBeEnabled();

    fireEvent.click(screen.getByTitle('2'));
    await waitFor(() => expect(view.router.state.location.search).toContain('page=2'));
    expect(await screen.findByText('ITNET-2002 v2')).toBeInTheDocument();
    // author, entry time and new version are all missing
    expect(within(screen.getByRole('row', { name: /ITNET-2002/ })).getAllByText('—')).toHaveLength(
      3,
    );
    expect(screen.getByText('0 selected')).toBeInTheDocument();
    expect(check('ITNET-2002')).not.toBeChecked();
    expect(screen.queryByRole('button', { name: 'Withdraw' })).not.toBeInTheDocument();

    fireEvent.click(check('ITNET-2002'));
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('columnheader', { name: /Title/ }));
    await waitFor(() => expect(view.router.state.location.search).toContain('sort=title'));
    expect(await screen.findByText('ITSUP-2001 v1')).toBeInTheDocument();
    expect(screen.getByText('0 selected')).toBeInTheDocument();

    fireEvent.click(check('ITSUP-2001'));
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    await act(async () => {
      await view.router.navigate(-1);
    });
    expect(await screen.findByText('ITNET-2002 v2')).toBeInTheDocument();
    expect(screen.getByText('0 selected')).toBeInTheDocument();
  });

  it('AC-018.8 shows MSG04 when empty and recovers from query errors with retry', async () => {
    server.use(
      http.get('*/api/v1/needs-update-tickets', () =>
        HttpResponse.json({
          content: [],
          page: { size: 20, number: 0, totalElements: 0, totalPages: 0 },
        }),
      ),
    );
    const view = renderNeedsUpdateTab();
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();

    server.use(http.get('*/api/v1/needs-update-tickets', () => problem(500)));
    await act(async () => {
      await view.queryClient.invalidateQueries({
        queryKey: getListNeedsUpdateTicketsQueryKey(),
      });
    });
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));

    server.resetHandlers();
    fireEvent.click(button('Try again'));
    expect(await screen.findByText('ITSUP-2001 v1')).toBeInTheDocument();
  });

  it('AC-018.9 assigns an update for one row only, cancels the popup, shows MSG_NEW_REVIEW_3 and refreshes', async () => {
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    for (const name of ['Assign update', 'Still right', 'Withdraw']) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
    }

    fireEvent.click(check('ITSUP-2001'));
    const assignBtn = button('Assign update');
    const stillRightBtn = button('Still right');
    const withdrawBtn = button('Withdraw');
    expect(assignBtn).toBeEnabled();
    expect(stillRightBtn).toBeEnabled();
    expect(withdrawBtn).toBeEnabled();

    fireEvent.click(check('ITNET-2002'));
    expect(assignBtn).toBeDisabled();
    expect(stillRightBtn).toBeEnabled();
    expect(withdrawBtn).toBeEnabled();

    fireEvent.click(check('ITNET-2002'));
    expect(assignBtn).toBeEnabled();

    fireEvent.click(assignBtn);
    let dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Assign Update')).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);
    expect(screen.getByText('1 selected')).toBeInTheDocument();

    fireEvent.click(assignBtn);
    dialog = await screen.findByRole('dialog');
    const assigneeSelect = within(dialog).getByRole('combobox', { name: 'Assignee' });
    await waitFor(() =>
      expect(within(dialog).getByRole('button', { name: 'Assign' })).toBeEnabled(),
    );
    fireEvent.mouseDown(assigneeSelect);
    fireEvent.click(await screen.findByText('Ngô Thị Mai (mai.ngo@company.example)'));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Assign' }));

    expect(
      await screen.findByText(msg('MSG_NEW_REVIEW_3', { name: 'Ngô Thị Mai' })),
    ).toBeInTheDocument();
    await waitFor(() => expect(screen.getByText('0 selected')).toBeInTheDocument());
    expect(
      await within(screen.getByRole('row', { name: /ITSUP-2001/ })).findByText('Ngô Thị Mai'),
    ).toBeInTheDocument();
  });

  it('AC-018.9 AC-018.10 refuses Still right for a ticket with an open new version, then confirms with a required reason, renders an HTML reason as text (E19), shows MSG_NEW_REVIEW_4 and refreshes', async () => {
    const view = renderNeedsUpdateTab();
    await screen.findByText('ITNET-2002 v2');

    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');
    fireEvent.click(check('ITNET-2002'));
    fireEvent.click(button('Still right'));
    let dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Still Right')).toBeInTheDocument();
    fireEvent.change(within(dialog).getByLabelText('Reason'), {
      target: { value: 'Looks accurate' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListNeedsUpdateTicketsQueryKey() });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);

    fireEvent.click(check('ITNET-2002'));
    fireEvent.click(check('ITSUP-2001'));
    fireEvent.click(button('Still right'));
    dialog = await screen.findByRole('dialog');
    // the cancelled popup is still leaving in jsdom, so its form keeps the earlier reason
    fireEvent.change(within(dialog).getByLabelText('Reason'), { target: { value: '' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Reason' })),
    ).toBeInTheDocument();

    const htmlReason = '<script>alert("xss")</script> Confirmed accurate after check';
    const input = within(dialog).getByLabelText('Reason');
    fireEvent.change(input, { target: { value: htmlReason } });
    expect(input).toHaveValue(htmlReason);
    expect(document.querySelector('script')).toBeNull();

    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm' }));

    expect(await screen.findByText(msg('MSG_NEW_REVIEW_4', { count: 1 }))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('ITSUP-2001 v1')).not.toBeInTheDocument());
    expect(reviewStore.history).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          ticketId: NEEDS_UPDATE_TICKET_IDS.first,
          action: 'STILL_RIGHT',
          reason: htmlReason,
        }),
      ]),
    );
  });

  it('AC-018.9 withdraws after MSG21 confirmation, cancels it, sends a double click once, shows MSG22 and refreshes', async () => {
    let calls = 0;
    const onRequest = ({ request }: { request: Request }) => {
      if (new URL(request.url).pathname === '/api/v1/reviews/unpublish') calls += 1;
    };
    server.events.on('request:start', onRequest);
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    fireEvent.click(check('ITSUP-2001'));
    const withdrawBtn = button('Withdraw');
    fireEvent.click(withdrawBtn);
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(msg('MSG21'))).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    await expectClosed(dialog);
    expect(screen.getByText('ITSUP-2001 v1')).toBeInTheDocument();

    fireEvent.click(withdrawBtn);
    const confirmBtn = within(await screen.findByRole('dialog')).getByRole('button', {
      name: 'Withdraw',
    });
    fireEvent.click(confirmBtn);
    fireEvent.click(confirmBtn);

    expect(await screen.findByText(msg('MSG22'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('ITSUP-2001 v1')).not.toBeInTheDocument());
    server.events.removeListener('request:start', onRequest);
    expect(calls).toBe(1);
    expect(reviewStore.history).toEqual(
      expect.arrayContaining([
        expect.objectContaining({ ticketId: NEEDS_UPDATE_TICKET_IDS.first, action: 'UNPUBLISH' }),
      ]),
    );
  });

  it('AC-018.10 shows the Problem message (or MSG06 when none), refreshes when Withdraw is refused (E21) and drops a stale selected id keeping the remaining rows selected', async () => {
    const view = renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');
    await screen.findByText('ITSUP-2003 v1');

    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');
    const withdraw = async () => {
      fireEvent.click(button('Withdraw'));
      const dialog = await screen.findByRole('dialog');
      fireEvent.click(within(dialog).getByRole('button', { name: 'Withdraw' }));
      return dialog;
    };
    fireEvent.click(check('ITSUP-2003'));

    server.use(http.post('*/api/v1/reviews/unpublish', () => problem(409)));
    const refused = await withdraw();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListNeedsUpdateTicketsQueryKey() });
    await expectClosed(refused);

    invalidateSpy.mockClear();
    server.use(http.post('*/api/v1/reviews/unpublish', () => problem(403, 'MSG08')));
    await expectClosed(await withdraw());
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListNeedsUpdateTicketsQueryKey() });

    server.resetHandlers();
    fireEvent.click(check('ITSUP-2001'));
    expect(screen.getByText('2 selected')).toBeInTheDocument();
    expect(button('Assign update')).toBeDisabled();
    const stale = reviewStore.tickets.find(
      (ticket) => ticket.ticketId === NEEDS_UPDATE_TICKET_IDS.first,
    );
    if (!stale) throw new Error('Missing Needs update fixture');
    stale.status = 'UNPUBLISHED';
    await withdraw();
    expect((await screen.findAllByText(msg('MSG06'))).length).toBeGreaterThan(0);
    await waitFor(() => expect(screen.queryByText('ITSUP-2001 v1')).not.toBeInTheDocument());
    await waitFor(() => expect(screen.getByText('1 selected')).toBeInTheDocument());
    expect(check('ITSUP-2003')).toBeChecked();
    expect(button('Assign update')).toBeEnabled();
  });
});
