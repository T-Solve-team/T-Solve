import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { TicketFeedbackRequest } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { GiveFeedbackModal } from '../index';

/** The first Published ticket of the mocks (features/search/mocks/search-data.ts). */
const TICKET_ID = '5ea70000-0000-4000-8000-000000000001';
const FEEDBACK_URL = '*/api/v1/tickets/:ticketId/feedback';

/** Records every Feedback request, then lets the feature's own mock answer it. */
function spyOnFeedback() {
  const requests: { ticketId: string; body: TicketFeedbackRequest }[] = [];
  server.events.on('request:start', async ({ request }) => {
    const match = /\/api\/v1\/tickets\/([^/]+)\/feedback$/.exec(new URL(request.url).pathname);
    if (match?.[1] && request.method === 'PUT') {
      requests.push({
        ticketId: match[1],
        body: (await request.clone().json()) as TicketFeedbackRequest,
      });
    }
  });
  return requests;
}

/** Stands in for 5.5 Ticket Detail: a button opens the popup, which closes itself through onClose. */
function Host({ ticketId }: { ticketId: string }) {
  const [isOpen, setIsOpen] = useState(true);
  return (
    <>
      <button type="button" onClick={() => setIsOpen(true)}>
        Open
      </button>
      <GiveFeedbackModal ticketId={ticketId} isOpen={isOpen} onClose={() => setIsOpen(false)} />
    </>
  );
}

function renderPopup(ticketId = TICKET_ID) {
  const user = userEvent.setup();
  renderWithProviders(<Host ticketId={ticketId} />, { role: 'TICKET_RESOLVER' });
  return user;
}

async function findDialog() {
  return screen.findByRole('dialog', { name: 'Give Feedback' });
}

const helpful = (dialog: HTMLElement) => within(dialog).getByRole('button', { name: /^Helpful$/ });
const notHelpful = (dialog: HTMLElement) =>
  within(dialog).getByRole('button', { name: /^Not helpful$/ });
const comment = (dialog: HTMLElement) => within(dialog).getByRole('textbox', { name: 'Comment' });
const send = (dialog: HTMLElement) => within(dialog).getByRole('button', { name: /Send/ });

/**
 * The popup is closed: its leave animation ran and it is hidden. jsdom never ends a CSS animation, so the test
 * fires the end event as the browser would; jsdom has no AnimationEvent, so antd listens to the webkit name.
 */
async function expectClosed() {
  const dialog = screen.getByRole('dialog', { name: 'Give Feedback' });
  await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave-active'));
  fireEvent(dialog, new Event('webkitAnimationEnd'));
  await waitFor(() =>
    expect(screen.queryByRole('dialog', { name: 'Give Feedback' })).not.toBeInTheDocument(),
  );
}

afterEach(() => {
  server.events.removeAllListeners();
});

describe('8.1 Give Feedback popup', () => {
  it('AC-003.1 AC-003.2 AC-003.3 AC-003.10 opens empty, requires an answer, shows the chosen one, and closes on Cancel or the close icon without sending', async () => {
    const requests = spyOnFeedback();
    const user = renderPopup();
    let dialog = await findDialog();
    const required = msg('MSG01', { field_name: 'Helpful?' });
    expect(within(dialog).getByText('Helpful?')).toBeInTheDocument();
    expect(within(dialog).getByRole('group', { name: 'Helpful?' })).toBeInTheDocument();
    expect(helpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    expect(notHelpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    expect(comment(dialog)).toHaveValue('');
    expect(within(dialog).getByRole('button', { name: /Cancel/ })).toBeInTheDocument();
    expect(send(dialog)).toBeInTheDocument();

    await user.click(send(dialog));
    expect(await within(dialog).findByText(required)).toBeInTheDocument();
    expect(within(dialog).getByRole('group', { name: 'Helpful?' })).toHaveAccessibleDescription(
      required,
    );
    expect(requests).toHaveLength(0);

    // Choosing an answer clears the error at once.
    await user.click(helpful(dialog));
    await waitFor(() => expect(within(dialog).queryByText(required)).not.toBeInTheDocument());
    expect(helpful(dialog)).toHaveAttribute('aria-pressed', 'true');
    expect(notHelpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    await user.click(notHelpful(dialog));
    expect(helpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    expect(notHelpful(dialog)).toHaveAttribute('aria-pressed', 'true');

    await user.type(comment(dialog), 'Draft');
    await user.click(within(dialog).getByRole('button', { name: /Cancel/ }));
    await expectClosed();

    await user.click(screen.getByRole('button', { name: 'Open' }));
    dialog = await findDialog();
    expect(helpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    expect(notHelpful(dialog)).toHaveAttribute('aria-pressed', 'false');
    expect(comment(dialog)).toHaveValue('');
    await user.click(notHelpful(dialog));
    await user.click(within(dialog).getByRole('button', { name: 'Close' }));
    await expectClosed();
    expect(requests).toHaveLength(0);
  });

  it('AC-003.5 AC-003.6 AC-003.11 sends the answer for the given ticketId with the trimmed Comment or null, closes and shows MSG26', async () => {
    const ticketId = '5ea70000-0000-4000-8000-000000000014';
    const requests = spyOnFeedback();
    const user = renderPopup(ticketId);
    let dialog = await findDialog();
    await user.click(helpful(dialog));
    await user.type(comment(dialog), '  Worked on my laptop  ');
    await user.click(send(dialog));
    expect(await screen.findByText(msg('MSG26'))).toBeInTheDocument();
    expect(requests).toEqual([
      { ticketId, body: { isHelpful: true, comment: 'Worked on my laptop' } },
    ]);
    await expectClosed();

    for (const [n, text] of ['', '   '].entries()) {
      await user.click(screen.getByRole('button', { name: 'Open' }));
      dialog = await findDialog();
      await user.click(notHelpful(dialog));
      await user.click(comment(dialog));
      await user.paste(text);
      expect(comment(dialog)).toHaveValue(text);
      await user.click(send(dialog));
      await waitFor(() => expect(requests).toHaveLength(n + 2));
      expect(requests[n + 1]?.body).toEqual({ isHelpful: false, comment: null });
      await expectClosed();
    }
  });

  it('AC-003.7 shows Send as loading and sends the form only once on a double click (BUG-068)', async () => {
    const requests = spyOnFeedback();
    let release: () => void = () => undefined;
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.put(FEEDBACK_URL, async () => {
        await pending;
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = renderPopup();
    const dialog = await findDialog();
    await user.click(helpful(dialog));
    await user.dblClick(send(dialog));
    await waitFor(() => expect(requests.length).toBeGreaterThan(0));
    expect(requests).toHaveLength(1);
    await waitFor(() => expect(send(dialog)).toHaveClass('ant-btn-loading'));
    expect(send(dialog)).toBeDisabled();
    release();
    expect(await screen.findByText(msg('MSG26'))).toBeInTheDocument();
    expect(requests).toHaveLength(1);
    expect(screen.getAllByText(msg('MSG26'))).toHaveLength(1);
  });

  it('AC-003.4 AC-003.8 AC-003.9 keeps the popup and its input, showing field errors under their field and other errors as a message', async () => {
    const requests = spyOnFeedback();
    const user = renderPopup('00000000-0000-4000-8000-000000000999'); // not a Published ticket of the mocks
    const dialog = await findDialog();
    const tooLong = msg('MSG02', { field_name: 'Comment', max_length: 500 });
    const required = msg('MSG01', { field_name: 'Helpful?' });
    /** Send again once the previous request is over (the button shows it); resolves when the new one is out. */
    async function resend() {
      const sent = requests.length;
      await waitFor(() => expect(send(dialog)).not.toHaveClass('ant-btn-loading'));
      await user.click(send(dialog));
      await waitFor(() => expect(requests).toHaveLength(sent + 1));
    }

    await user.click(helpful(dialog));
    await user.click(comment(dialog));
    await user.paste('x'.repeat(501));
    await user.click(send(dialog));
    expect(await within(dialog).findByText(tooLong)).toBeInTheDocument();
    expect(requests).toHaveLength(0);

    await user.clear(comment(dialog));
    await user.paste('Too long for the server');
    await user.tab(); // the form checks a field when the user leaves it
    await waitFor(() => expect(within(dialog).queryByText(tooLong)).not.toBeInTheDocument());
    server.use(
      http.put(
        FEEDBACK_URL,
        () =>
          problem(400, 'MSG02', {
            fieldErrors: [
              {
                field: 'comment',
                code: 'MSG02',
                params: { field_name: 'Comment', max_length: 500 },
              },
            ],
          }),
        { once: true },
      ),
    );
    await resend();
    expect(await within(dialog).findByText(tooLong)).toBeInTheDocument();
    expect(helpful(dialog)).toHaveAttribute('aria-pressed', 'true');
    expect(comment(dialog)).toHaveValue('Too long for the server');

    server.use(
      http.put(
        FEEDBACK_URL,
        () =>
          problem(400, 'MSG01', {
            fieldErrors: [
              { field: 'isHelpful', code: 'MSG01', params: { field_name: 'Helpful?' } },
            ],
          }),
        { once: true },
      ),
    );
    await resend();
    expect(await within(dialog).findByText(required)).toBeInTheDocument();

    server.use(http.put(FEEDBACK_URL, () => problem(403, 'MSG08'), { once: true }));
    await resend();
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: 'Give Feedback' })).toBeInTheDocument();

    // The feature's own mock: 404, an error without a code.
    await user.click(notHelpful(dialog));
    await user.clear(comment(dialog));
    await user.paste('Still broken');
    await resend();
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: 'Give Feedback' })).toBeInTheDocument();
    expect(notHelpful(dialog)).toHaveAttribute('aria-pressed', 'true');
    expect(comment(dialog)).toHaveValue('Still broken');

    // Only an open popup can send again: jsdom keeps a closing one in the document.
    await resend();
    expect(requests).toHaveLength(5);
  });
});
