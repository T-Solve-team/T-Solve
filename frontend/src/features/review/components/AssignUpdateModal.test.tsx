import { cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetMeQueryKey,
  getListNeedsUpdateAssigneesQueryKey,
  getListNeedsUpdateTicketsQueryKey,
  getMe,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { NEEDS_UPDATE_TICKET_IDS } from '../mocks/data';
import { AssignUpdateModal } from './AssignUpdateModal';

const assigneesEndpoint = '*/api/v1/needs-update-tickets/:ticketId/assignees';
const assignEndpoint = '*/api/v1/reviews/assign-update';

async function pick(label: string) {
  fireEvent.mouseDown(await screen.findByRole('combobox', { name: 'Assignee' }));
  fireEvent.click(await screen.findByText(label));
}

describe('AssignUpdateModal', () => {
  it('AC-018.9 AC-018.10 requires an assignee (MSG01), keeps the modal open on a refusal (MSG06), assigns once on a double submit, shows MSG_NEW_REVIEW_3 and cancels', async () => {
    const requests: unknown[] = [];
    server.use(
      http.post(assignEndpoint, async ({ request }) => {
        requests.push(await request.json());
        await delay(120);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const onAssigned = vi.fn();
    const onClose = vi.fn();

    // a submit that bypasses the disabled Assign button (e.g. Enter) sends nothing
    const disabled = renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isDisabled
        isOpen
        onClose={onClose}
        onAssigned={onAssigned}
      />,
    );
    await pick('Phạm Quốc Bảo (bao.pham@company.example)');
    const blockedForm = screen.getByRole('dialog').querySelector('form');
    if (!blockedForm) throw new Error('Missing form');
    fireEvent.submit(blockedForm);
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(requests).toEqual([]);
    expect(onAssigned).not.toHaveBeenCalled();
    disabled.unmount();
    await disabled.queryClient.cancelQueries();

    const view = renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={onClose}
        onAssigned={onAssigned}
      />,
    );
    const invalidateSpy = vi.spyOn(view.queryClient, 'invalidateQueries');
    await screen.findByRole('combobox', { name: 'Assignee' });
    const assign = screen.getByRole('button', { name: 'Assign' });
    await waitFor(() => expect(assign).toBeEnabled());

    fireEvent.click(assign);
    expect(await screen.findByText(msg('MSG01', { field_name: 'Assignee' }))).toBeInTheDocument();
    expect(onAssigned).not.toHaveBeenCalled();

    const label = 'Phạm Quốc Bảo (bao.pham@company.example)';
    await pick(label);
    server.use(http.post(assignEndpoint, () => problem(409)));
    fireEvent.click(assign);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(onAssigned).not.toHaveBeenCalled();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListNeedsUpdateTicketsQueryKey() });
    expect(screen.getByRole('dialog')).toBeInTheDocument();

    server.resetHandlers();
    server.use(
      http.post(assignEndpoint, async ({ request }) => {
        requests.push(await request.json());
        await delay(120);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    await waitFor(() => expect(assign).toBeEnabled());
    const form = screen.getByRole('dialog').querySelector('form');
    if (!form) throw new Error('Missing form');
    fireEvent.submit(form);
    fireEvent.submit(form);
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

    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }));
    expect(onClose).toHaveBeenCalledTimes(1);
  });

  it('AC-018.10 shows an error state with retry when loading assignees fails, labels an account without a name by its email, names an assignee that left the list as empty and shows only MSG07 on 401 (BUG-124)', async () => {
    server.use(http.get(assigneesEndpoint, () => problem(500)));
    const onAssigned = vi.fn();
    const { queryClient } = renderWithProviders(
      <AssignUpdateModal
        ticketId={NEEDS_UPDATE_TICKET_IDS.first}
        isOpen
        onClose={vi.fn()}
        onAssigned={onAssigned}
      />,
    );
    try {
      await queryClient.fetchQuery({ queryKey: getGetMeQueryKey(), queryFn: () => getMe() });
      expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
      expect(screen.getByRole('button', { name: 'Assign' })).toBeDisabled();

      const nameless = {
        id: '00000000-0000-4000-8000-000000000008',
        fullName: null,
        email: 'nameless@company.example',
      };
      const other = {
        id: '00000000-0000-4000-8000-000000000009',
        fullName: 'Other Person',
        email: 'other@company.example',
      };
      server.resetHandlers();
      server.use(
        http.get(assigneesEndpoint, () => HttpResponse.json([nameless, other])),
        http.post(assignEndpoint, () => new HttpResponse(null, { status: 204 })),
      );
      fireEvent.click(screen.getByRole('button', { name: 'Try again' }));
      const assign = screen.getByRole('button', { name: 'Assign' });
      await waitFor(() => expect(assign).toBeEnabled());

      await pick('nameless@company.example');
      // the server refuses the account for its field: the error sits under the field, nothing is assigned
      server.use(
        http.post(assignEndpoint, () =>
          problem(400, 'MSG06', { fieldErrors: [{ field: 'assigneeId', code: 'MSG06' }] }),
        ),
      );
      fireEvent.click(assign);
      expect(await within(screen.getByRole('dialog')).findByText(msg('MSG06'))).toBeInTheDocument();
      expect(onAssigned).not.toHaveBeenCalled();
      server.resetHandlers();
      server.use(
        http.get(assigneesEndpoint, () => HttpResponse.json([nameless, other])),
        http.post(assignEndpoint, () => new HttpResponse(null, { status: 204 })),
      );
      await waitFor(() => expect(assign).toBeEnabled());
      fireEvent.click(assign);
      expect(
        await screen.findByText(msg('MSG_NEW_REVIEW_3', { name: 'nameless@company.example' })),
      ).toBeInTheDocument();

      // the chosen account disappears from a refreshed list before the next submit
      queryClient.setQueryData(getListNeedsUpdateAssigneesQueryKey(NEEDS_UPDATE_TICKET_IDS.first), [
        other,
      ]);
      await waitFor(() => expect(assign).toBeEnabled());
      fireEvent.click(assign);
      expect(await screen.findByText(msg('MSG_NEW_REVIEW_3', { name: '' }))).toBeInTheDocument();
      expect(onAssigned).toHaveBeenCalledTimes(2);

      server.use(http.post(assignEndpoint, () => problem(401)));
      fireEvent.click(assign);
      await screen.findAllByText(msg('MSG07'));
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
      expect(onAssigned).toHaveBeenCalledTimes(2);
    } finally {
      const expired = screen
        .queryAllByRole('dialog')
        .find((el) => el.textContent?.includes(msg('MSG07')));
      if (expired) fireEvent.click(within(expired).getByRole('button', { name: 'OK' }));
      cleanup();
      await queryClient.cancelQueries();
      queryClient.clear();
    }
  });
});
