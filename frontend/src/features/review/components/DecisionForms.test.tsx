import { cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import type { ReactElement } from 'react';
import { server } from '@/mocks/server';
import { getGetMeQueryKey, getMe } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { NEEDS_UPDATE_TICKET_IDS, ticketUuid } from '../mocks/data';
import { reviewStore } from '../mocks/state';
import { RejectTicketModal } from './RejectTicketModal';
import { RequestChangesModal } from './RequestChangesModal';
import { StillRightModal } from './StillRightModal';

type Decision = {
  name: string;
  field: 'Reason' | 'Comment';
  submit: string;
  endpoint: string;
  ids: string[];
  entryField: 'reason' | 'comment';
  render: (
    ids: string[],
    onClose: () => void,
    onDone: () => void,
    isDisabled?: boolean,
  ) => ReactElement;
};

const DECISIONS: Decision[] = [
  {
    name: 'reject (AC-003.1 AC-003.2)',
    field: 'Reason',
    submit: 'Reject',
    endpoint: '*/api/v1/reviews/reject',
    ids: [ticketUuid(1), ticketUuid(2)],
    entryField: 'reason',
    render: (ids, onClose, onDone, isDisabled) => (
      <RejectTicketModal
        isOpen
        isDisabled={isDisabled}
        ticketIds={ids}
        onClose={onClose}
        onRejected={onDone}
      />
    ),
  },
  {
    name: 'request changes (AC-004.1 AC-004.2)',
    field: 'Comment',
    submit: 'Send',
    endpoint: '*/api/v1/reviews/request-changes',
    ids: [ticketUuid(1), ticketUuid(2)],
    entryField: 'comment',
    render: (ids, onClose, onDone, isDisabled) => (
      <RequestChangesModal
        isOpen
        isDisabled={isDisabled}
        ticketIds={ids}
        onClose={onClose}
        onSent={onDone}
      />
    ),
  },
  {
    name: 'still right (AC-018.9)',
    field: 'Reason',
    submit: 'Confirm',
    endpoint: '*/api/v1/reviews/still-right',
    ids: [NEEDS_UPDATE_TICKET_IDS.first, NEEDS_UPDATE_TICKET_IDS.third],
    entryField: 'reason',
    render: (ids, onClose, onDone, isDisabled) => (
      <StillRightModal
        isOpen
        isDisabled={isDisabled}
        ticketIds={ids}
        onClose={onClose}
        onConfirmed={onDone}
      />
    ),
  },
];

describe.each(DECISIONS)('$name form', (decision) => {
  it('AC-003.1 AC-003.2 AC-004.1 AC-004.2 AC-018.9 cancels without changes, validates whitespace and raw 1001-character input, accepts 1000 once, then shows only the MSG07 dialog on 401 (BUG-124)', async () => {
    const complete = vi.fn();
    const cancel = vi.fn();
    const user = userEvent.setup();
    const before = structuredClone(reviewStore);

    // a submit that bypasses the disabled button (e.g. Enter) sends nothing
    const disabled = renderWithProviders(decision.render(decision.ids, cancel, complete, true), {
      role: 'PROJECT_MANAGER',
    });
    const blocked = await screen.findByLabelText(decision.field);
    fireEvent.change(blocked, { target: { value: 'Valid text' } });
    const blockedForm = screen.getByRole('dialog').querySelector('form');
    if (!blockedForm) throw new Error('Missing form');
    fireEvent.submit(blockedForm);
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(complete).not.toHaveBeenCalled();
    expect(reviewStore).toEqual(before);
    disabled.unmount();
    await disabled.queryClient.cancelQueries();

    const { queryClient } = renderWithProviders(decision.render(decision.ids, cancel, complete), {
      role: 'PROJECT_MANAGER',
    });
    try {
      await queryClient.fetchQuery({ queryKey: getGetMeQueryKey(), queryFn: () => getMe() });
      const dialog = await screen.findByRole('dialog');
      await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
      expect(cancel).toHaveBeenCalledTimes(1);
      expect(reviewStore).toEqual(before);

      const input = within(dialog).getByLabelText(decision.field);
      const submit = within(dialog).getByRole('button', { name: decision.submit });

      // the server refuses the text for its field: the error sits under the field, the input stays
      server.use(
        http.post(decision.endpoint, () =>
          problem(400, 'MSG06', {
            fieldErrors: [{ field: decision.entryField, code: 'MSG06' }],
          }),
        ),
      );
      fireEvent.change(input, { target: { value: 'Valid text' } });
      await user.click(submit);
      expect(await within(dialog).findByText(msg('MSG06'))).toBeInTheDocument();
      expect(screen.getAllByText(msg('MSG06'))).toHaveLength(1);
      expect(complete).not.toHaveBeenCalled();
      // any other refusal is shown as a message and the dialog stays open
      server.use(http.post(decision.endpoint, () => problem(409, 'MSG06')));
      await user.click(submit);
      await waitFor(() => expect(screen.getAllByText(msg('MSG06'))).toHaveLength(2));
      expect(complete).not.toHaveBeenCalled();
      expect(reviewStore.history).toEqual([]);
      server.resetHandlers();

      for (const [text, code] of [
        ['   ', 'MSG01'],
        ['x'.repeat(1001), 'MSG02'],
      ] as const) {
        fireEvent.change(input, { target: { value: text } });
        await user.click(submit);
        expect(
          await within(dialog).findByText(
            msg(code, { field_name: decision.field, max_length: 1000 }),
          ),
        ).toBeInTheDocument();
        expect(complete).not.toHaveBeenCalled();
        expect(reviewStore.history).toEqual([]);
        expect(input).toHaveValue(text);
      }
      const text = ` ${'x'.repeat(998)} `;
      fireEvent.change(input, { target: { value: text } });
      // two submits in the same tick (e.g. Enter and a click) send one request
      const form = dialog.querySelector('form');
      if (!form) throw new Error('Missing form');
      fireEvent.submit(form);
      fireEvent.submit(form);
      await waitFor(() => expect(complete).toHaveBeenCalledTimes(1));
      expect(reviewStore.history).toHaveLength(2);
      for (const entry of reviewStore.history) expect(entry[decision.entryField]).toBe(text);

      server.use(http.post(decision.endpoint, () => problem(401)));
      await user.click(within(dialog).getByRole('button', { name: decision.submit }));
      await screen.findAllByText(msg('MSG07'));
      await waitFor(() => expect(queryClient.isMutating()).toBe(0));
      expect(
        screen.getAllByRole('dialog').filter((el) => el.textContent?.includes(msg('MSG07'))),
      ).toHaveLength(1);
      expect(
        screen.getAllByText(msg('MSG07')).filter((el) => !el.closest('[role="dialog"]')),
      ).toHaveLength(0);
    } finally {
      const expired = screen
        .queryAllByRole('dialog')
        .find((el) => el.textContent?.includes(msg('MSG07')));
      if (expired) await user.click(within(expired).getByRole('button', { name: 'OK' }));
      cleanup();
      await queryClient.cancelQueries();
      queryClient.clear();
    }
  });
});
