import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { server } from '@/mocks/server';
import { renderApp } from '@/test/render';
import { MOCK_TOKENS } from '../mocks/handlers';
import { TEXTS } from '../lib/texts';

const ANSWER = '*/api/v1/issue-answers/:token';

/** Counts the answer POSTs, to prove the page records the answer once per opening. */
function countAnswers() {
  let count = 0;
  server.events.on('request:start', ({ request }) => {
    if (/\/issue-answers\/[^/]+$/.test(new URL(request.url).pathname)) count += 1;
  });
  return () => count;
}

describe('AnswerPage', () => {
  it('AC-017.3 thanks a signed-out Reporter for Solved, once under StrictMode, with no reason box', async () => {
    const answers = countAnswers();
    const { router } = renderApp(`/answer/${MOCK_TOKENS.solved}`, { role: null, strict: true });
    expect(await screen.findByText(TEXTS.solved)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: /ITSUP-42/ })).toBeInTheDocument();
    expect(screen.getByText(TEXTS.reopen)).toBeInTheDocument();
    expect(screen.queryByRole('textbox')).toBeNull();
    expect(router.state.location.pathname).toBe(`/answer/${MOCK_TOKENS.solved}`);
    expect(answers()).toBe(1);
  });

  it("AC-017.3 takes a signed-in Reporter's one-line Not solved reason, checked, then sent once", async () => {
    const user = userEvent.setup();
    const { router } = renderApp(`/answer/${MOCK_TOKENS.notSolved}`);
    expect(await screen.findByText(TEXTS.notSolved)).toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send' });
    await user.click(send);
    expect(await screen.findByText(msg('MSG01', { field_name: 'Reason' }))).toBeInTheDocument();
    const box = screen.getByRole('textbox', { name: TEXTS.reasonLabel });
    await user.click(box);
    await user.paste('x'.repeat(501));
    await user.click(send);
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Reason', max_length: 500 })),
    ).toBeInTheDocument();
    await user.clear(box);
    await user.type(box, '  Still disconnects  ');
    await user.click(send);
    expect(await screen.findByText(TEXTS.reasonSent)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(`/answer/${MOCK_TOKENS.notSolved}`);
  });

  it('AC-017.3 shows a refused reason on the field or as MSG06', async () => {
    server.use(
      http.post(
        `${ANSWER}/reason`,
        () => problem(400, 'MSG02', { fieldErrors: [{ field: 'text', code: 'MSG02' }] }),
        { once: true },
      ),
      http.post(`${ANSWER}/reason`, () => problem(409, 'MSG06')),
    );
    const user = userEvent.setup();
    renderApp(`/answer/${MOCK_TOKENS.notSolved}`, { role: null });
    await user.type(await screen.findByRole('textbox', { name: TEXTS.reasonLabel }), 'Still down');
    await user.click(screen.getByRole('button', { name: 'Send' }));
    expect(await screen.findByText(/must not exceed/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Send' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
  });

  it.each([
    [MOCK_TOKENS.answered, TEXTS.already('SOLVED'), false],
    ['unknown-token', msg('MSG06'), false],
    [MOCK_TOKENS.jiraDown, TEXTS.tryLater, false],
  ])('AC-017.4 shows the earlier answer or MSG06 for %s', async (token, text) => {
    renderApp(`/answer/${token}`, { role: null });
    expect(await screen.findByText(text)).toBeInTheDocument();
  });

  it('AC-017.4 shows an earlier Not solved with its reason box, and MSG06 when the Issue closed with no answer', async () => {
    server.use(
      http.post(
        ANSWER,
        () =>
          HttpResponse.json({
            issueKey: 'ITSUP-7',
            summary: null,
            answer: 'NOT_SOLVED',
            recorded: false,
            reasonAllowed: true,
          }),
        { once: true },
      ),
      http.post(ANSWER, () =>
        HttpResponse.json({
          issueKey: 'ITSUP-8',
          summary: null,
          answer: null,
          recorded: false,
          reasonAllowed: false,
        }),
      ),
    );
    const first = renderApp(`/answer/${MOCK_TOKENS.answered}`, { role: null });
    expect(await screen.findByText(TEXTS.already('NOT_SOLVED'))).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'ITSUP-7' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: TEXTS.reasonLabel })).toBeInTheDocument();
    first.unmount();
    renderApp(`/answer/${MOCK_TOKENS.answered}`, { role: null });
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('textbox')).toBeNull());
  });
});
