import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { delay, http, HttpResponse } from 'msw';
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

describe('NeedsUpdateTab', () => {
  it('AC-018.8 lists Needs update tickets with AC-018.1 fields, Ticket Detail links, and Department filter', async () => {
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
    expect(screen.getByText('Draft')).toBeInTheDocument();
    expect(screen.queryByText('HRHELP-2004 v1')).not.toBeInTheDocument();

    const deptSelect = screen.getByRole('combobox', { name: 'Department' });
    fireEvent.mouseDown(deptSelect);
    fireEvent.click(await screen.findByText('IT'));
    await waitFor(() =>
      expect(view.router.state.location.search).toContain(
        'departmentId=00000000-0000-4000-8000-0000000000d1',
      ),
    );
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
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByText('ITSUP-2001 v1')).toBeInTheDocument();
  });

  it('AC-018.9 assigns an update for one row, disables Assign update for multiple rows, shows MSG_NEW_REVIEW_3 and refreshes', async () => {
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    const assignBtn = screen.getByRole('button', { name: 'Assign update' });
    const stillRightBtn = screen.getByRole('button', { name: 'Still right' });
    const withdrawBtn = screen.getByRole('button', { name: 'Withdraw' });
    expect(assignBtn).toBeDisabled();
    expect(stillRightBtn).toBeDisabled();
    expect(withdrawBtn).toBeDisabled();

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    expect(assignBtn).toBeEnabled();
    expect(stillRightBtn).toBeEnabled();
    expect(withdrawBtn).toBeEnabled();

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITNET-2002' }));
    expect(assignBtn).toBeDisabled();
    expect(stillRightBtn).toBeEnabled();
    expect(withdrawBtn).toBeEnabled();

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITNET-2002' }));
    expect(assignBtn).toBeEnabled();

    fireEvent.click(assignBtn);
    const dialog = await screen.findByRole('dialog');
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
    expect(await screen.findByText('Ngô Thị Mai')).toBeInTheDocument();
  });

  it('AC-018.9 confirms Still right with a required reason, renders HTML reason as text (E19), shows MSG_NEW_REVIEW_4 and refreshes', async () => {
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(screen.getByRole('button', { name: 'Still right' }));

    const dialog = await screen.findByRole('dialog');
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

  it('AC-018.9 withdraws selected tickets after MSG21 confirmation, shows MSG22, and refreshes', async () => {
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    const withdrawBtn = screen.getByRole('button', { name: 'Withdraw' });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(withdrawBtn);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(msg('MSG21'))).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(screen.getByText('ITSUP-2001 v1')).toBeInTheDocument();

    fireEvent.click(withdrawBtn);
    const confirmDialog = await screen.findByRole('dialog');
    fireEvent.click(within(confirmDialog).getByRole('button', { name: 'Withdraw' }));

    expect(await screen.findByText(msg('MSG22'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('ITSUP-2001 v1')).not.toBeInTheDocument());
    expect(reviewStore.history).toEqual(
      expect.arrayContaining([
        expect.objectContaining({
          ticketId: NEEDS_UPDATE_TICKET_IDS.first,
          action: 'UNPUBLISH',
        }),
      ]),
    );
  });

  it('AC-018.10 shows the Problem message (or MSG06 when none) and refreshes when Withdraw is refused (E21)', async () => {
    const view = renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');
    server.use(http.post('*/api/v1/reviews/unpublish', () => problem(409)));

    const withdrawBtn = screen.getByRole('button', { name: 'Withdraw' });
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(withdrawBtn);
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Withdraw' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getListNeedsUpdateTicketsQueryKey(),
    });

    invalidateSpy.mockClear();
    server.use(http.post('*/api/v1/reviews/unpublish', () => problem(403, 'MSG08')));

    fireEvent.click(withdrawBtn);
    const dialog2 = await screen.findByRole('dialog');
    fireEvent.click(within(dialog2).getByRole('button', { name: 'Withdraw' }));

    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getListNeedsUpdateTicketsQueryKey(),
    });
  });

  it('AC-018.10 shows the error message and refreshes when Still right is refused for a ticket with an open new version', async () => {
    const view = renderNeedsUpdateTab();
    await screen.findByText('ITNET-2002 v2');

    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITNET-2002' }));
    fireEvent.click(screen.getByRole('button', { name: 'Still right' }));

    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Reason'), {
      target: { value: 'Looks accurate' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getListNeedsUpdateTicketsQueryKey(),
    });
  });

  it('AC-018.9 prevents duplicate Withdraw requests while submission is pending (double-submit guard)', async () => {
    let calls = 0;
    server.use(
      http.post('*/api/v1/reviews/unpublish', async () => {
        calls += 1;
        await delay(120);
        return HttpResponse.json({ count: 1 });
      }),
    );

    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(screen.getByRole('button', { name: 'Withdraw' }));
    const dialog = await screen.findByRole('dialog');
    const confirmBtn = within(dialog).getByRole('button', { name: 'Withdraw' });

    fireEvent.click(confirmBtn);
    fireEvent.click(confirmBtn);

    expect(await screen.findByText(msg('MSG22'))).toBeInTheDocument();
    expect(calls).toBe(1);
  });

  it('AC-018.8 clears selection when changing pages', async () => {
    server.use(
      http.get('*/api/v1/needs-update-tickets', ({ request }) => {
        const page = Number(new URL(request.url).searchParams.get('page') ?? '0');
        const content =
          page === 0
            ? [
                {
                  ticketId: NEEDS_UPDATE_TICKET_IDS.first,
                  sourceTicketId: 'ITSUP-2001',
                  version: 1,
                  title: 'Outlook keeps asking for password after M365 migration',
                  project: {
                    projectId: '00000000-0000-4000-8000-000000000101',
                    name: 'IT Support',
                  },
                  department: {
                    departmentId: '00000000-0000-4000-8000-0000000000d1',
                    name: 'IT',
                  },
                  writerName: 'Nguyễn Thị Thu Hà',
                  enteredNeedsUpdateAt: '2026-10-10T08:00:00Z',
                  reportCount: 2,
                  helpfulRate: 0.33,
                  ratingCount: 6,
                  wrongMarkCount: 2,
                  assigneeId: null,
                  assigneeName: null,
                  openVersionStatus: null,
                },
              ]
            : [
                {
                  ticketId: NEEDS_UPDATE_TICKET_IDS.second,
                  sourceTicketId: 'ITNET-2002',
                  version: 2,
                  title: 'Meeting room 7A display does not detect laptops',
                  project: {
                    projectId: '00000000-0000-4000-8000-000000000102',
                    name: 'IT Network',
                  },
                  department: {
                    departmentId: '00000000-0000-4000-8000-0000000000d1',
                    name: 'IT',
                  },
                  writerName: 'Phạm Quốc Bảo',
                  enteredNeedsUpdateAt: '2026-10-11T09:30:00Z',
                  reportCount: 0,
                  helpfulRate: null,
                  ratingCount: 0,
                  wrongMarkCount: 3,
                  assigneeId: null,
                  assigneeName: null,
                  openVersionStatus: 'DRAFT',
                },
              ];
        return HttpResponse.json({
          content,
          page: { size: 20, number: page, totalElements: 21, totalPages: 2 },
        });
      }),
    );

    const view = renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    expect(screen.getByText('1 selected')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Withdraw' })).toBeEnabled();

    fireEvent.click(screen.getByTitle('2'));

    await waitFor(() => expect(view.router.state.location.search).toContain('page=2'));
    expect(await screen.findByText('ITNET-2002 v2')).toBeInTheDocument();
    expect(screen.getByText('0 selected')).toBeInTheDocument();
    expect(screen.getByRole('checkbox', { name: 'Select ITNET-2002' })).not.toBeChecked();
    expect(screen.getByRole('button', { name: 'Withdraw' })).toBeDisabled();
  });

  it('AC-018.10 drops a stale selected id after a refused action and keeps remaining rows selected', async () => {
    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');
    await screen.findByText('ITSUP-2003 v1');

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2003' }));
    expect(screen.getByText('2 selected')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Assign update' })).toBeDisabled();

    const staleTicket = reviewStore.tickets.find(
      (ticket) => ticket.ticketId === NEEDS_UPDATE_TICKET_IDS.first,
    );
    if (!staleTicket) throw new Error('Missing Needs update fixture');
    staleTicket.status = 'UNPUBLISHED';

    fireEvent.click(screen.getByRole('button', { name: 'Withdraw' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Withdraw' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByText('ITSUP-2001 v1')).not.toBeInTheDocument());
    await waitFor(() => expect(screen.getByText('1 selected')).toBeInTheDocument());
    expect(screen.getByRole('checkbox', { name: 'Select ITSUP-2003' })).toBeChecked();
    expect(screen.getByRole('button', { name: 'Assign update' })).toBeEnabled();
  });

  it('AC-018.9 shows MSG02 and sends nothing when Still right reason exceeds 1,000 characters', async () => {
    let calls = 0;
    server.use(
      http.post('*/api/v1/reviews/still-right', () => {
        calls += 1;
        return HttpResponse.json({ count: 1 });
      }),
    );

    renderNeedsUpdateTab();
    await screen.findByText('ITSUP-2001 v1');

    fireEvent.click(screen.getByRole('checkbox', { name: 'Select ITSUP-2001' }));
    fireEvent.click(screen.getByRole('button', { name: 'Still right' }));

    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Reason'), {
      target: { value: 'a'.repeat(1001) },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Confirm' }));

    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Reason', max_length: 1000 })),
    ).toBeInTheDocument();
    expect(calls).toBe(0);
  });
});
