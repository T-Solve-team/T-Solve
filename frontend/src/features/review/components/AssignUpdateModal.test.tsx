import { fireEvent, screen, waitFor } from '@testing-library/react';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getListNeedsUpdateTicketsQueryKey } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { NEEDS_UPDATE_TICKET_IDS } from '../mocks/data';
import { AssignUpdateModal } from './AssignUpdateModal';

describe('AssignUpdateModal', () => {
  it('AC-018.9 loads eligible assignees, assigns the selected account, and shows MSG_NEW_REVIEW_3', async () => {
    const requests: unknown[] = [];
    server.use(
      http.post('*/api/v1/reviews/assign-update', async ({ request }) => {
        requests.push(await request.json());
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const onAssigned = vi.fn();
    renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={onAssigned}
      />,
    );

    const select = await screen.findByRole('combobox', { name: 'Assignee' });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Assign' })).toBeEnabled());

    fireEvent.mouseDown(select);
    fireEvent.click(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'));
    fireEvent.click(screen.getByRole('button', { name: 'Assign' }));

    await waitFor(() => expect(onAssigned).toHaveBeenCalledTimes(1));
    expect(requests).toEqual([
      {
        ticketId: NEEDS_UPDATE_TICKET_IDS.first,
        assigneeId: '00000000-0000-4000-8000-000000000004',
      },
    ]);
    expect(
      await screen.findByText(msg('MSG_NEW_REVIEW_3', { name: 'Phạm Quốc Bảo' })),
    ).toBeInTheDocument();
  });

  it('AC-018.9 requires an assignee before submitting (MSG01)', async () => {
    const onAssigned = vi.fn();
    renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={onAssigned}
      />,
    );

    await waitFor(() => expect(screen.getByRole('button', { name: 'Assign' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Assign' }));

    expect(await screen.findByText(msg('MSG01', { field_name: 'Assignee' }))).toBeInTheDocument();
    expect(onAssigned).not.toHaveBeenCalled();
  });

  it('AC-018.10 shows MSG06 when refused without a code, keeps the modal open, and refreshes the tab query', async () => {
    server.use(http.post('*/api/v1/reviews/assign-update', () => problem(409)));
    const onAssigned = vi.fn();
    const view = renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={onAssigned}
      />,
    );
    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');

    const select = await screen.findByRole('combobox', { name: 'Assignee' });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Assign' })).toBeEnabled());

    fireEvent.mouseDown(select);
    fireEvent.click(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'));
    fireEvent.click(screen.getByRole('button', { name: 'Assign' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(onAssigned).not.toHaveBeenCalled();
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getListNeedsUpdateTicketsQueryKey(),
    });
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('AC-018.10 shows an error state with retry when loading assignees fails', async () => {
    server.use(http.get('*/api/v1/needs-update-tickets/:ticketId/assignees', () => problem(500)));
    renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={vi.fn()}
      />,
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('button', { name: 'Assign' })).toBeDisabled();

    server.resetHandlers();
    fireEvent.click(screen.getByRole('button', { name: 'Try again' }));

    await waitFor(() => expect(screen.getByRole('button', { name: 'Assign' })).toBeEnabled());
  });

  it('AC-018.9 prevents duplicate assign-update requests while submission is pending', async () => {
    let calls = 0;
    server.use(
      http.post('*/api/v1/reviews/assign-update', async () => {
        calls += 1;
        await delay(120);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const onAssigned = vi.fn();
    renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={onAssigned}
      />,
    );

    const select = await screen.findByRole('combobox', { name: 'Assignee' });
    await waitFor(() => expect(screen.getByRole('button', { name: 'Assign' })).toBeEnabled());

    fireEvent.mouseDown(select);
    fireEvent.click(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'));

    const assignButton = screen.getByRole('button', { name: 'Assign' });
    fireEvent.click(assignButton);
    fireEvent.click(assignButton);

    await waitFor(() => expect(onAssigned).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });
});
