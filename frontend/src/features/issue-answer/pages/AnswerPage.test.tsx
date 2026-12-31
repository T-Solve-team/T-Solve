import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter, Route, Routes } from 'react-router';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { server } from '@/mocks/server';
import { renderApp, renderWithProviders } from '@/test/render';
import { MOCK_TOKENS } from '../mocks/handlers';
import { TEXTS } from '../lib/texts';
import AnswerPage from './AnswerPage';

const ANSWER = '*/api/v1/issue-answers/:token';

/** Counts the answer POSTs, to prove that only the Reporter's click records an answer. */
function countAnswers() {
  let count = 0;
  const onRequest = ({ request }: { request: Request }) => {
    if (request.method !== 'POST') return;
    if (/\/issue-answers\/[^/]+$/.test(new URL(request.url).pathname)) count += 1;
  };
  server.events.on('request:start', onRequest);
  return {
    count: () => count,
    stop: () => server.events.removeListener('request:start', onRequest),
  };
}

function openToken(token: string) {
  return renderWithProviders(
    <MemoryRouter initialEntries={[`/answer/${token}`]}>
      <Routes>
        <Route path="/answer/:token" element={<AnswerPage />} />
      </Routes>
    </MemoryRouter>,
    { role: null },
  );
}

describe('AnswerPage', () => {
  it('AC-017.3 records nothing until a signed-out Reporter confirms Solved, then thanks them with no reason box', async () => {
    const user = userEvent.setup();
    const answers = countAnswers();
    try {
      const { router } = renderApp(`/answer/${MOCK_TOKENS.solved}`, { role: null, strict: true });
      expect(await screen.findByText(TEXTS.confirmSolved)).toBeInTheDocument();
      expect(screen.getByRole('heading', { name: /ITSUP-42/ })).toBeInTheDocument();
      expect(answers.count()).toBe(0);
      await user.dblClick(screen.getByRole('button', { name: TEXTS.solvedButton }));
      expect(await screen.findByText(TEXTS.solved)).toBeInTheDocument();
      expect(screen.getByRole('heading', { name: /ITSUP-42/ })).toBeInTheDocument();
      expect(screen.getByText(TEXTS.reopen)).toBeInTheDocument();
      expect(screen.queryByRole('textbox')).toBeNull();
      expect(router.state.location.pathname).toBe(`/answer/${MOCK_TOKENS.solved}`);
      expect(answers.count()).toBe(1);
    } finally {
      answers.stop();
    }
  });

  it('AC-017.3 AC-017.6 does not say that the issue is closed when a person has to close it (BUG-832)', async () => {
    const user = userEvent.setup();
    openToken(MOCK_TOKENS.solvedNotClosed);
    await user.click(await screen.findByRole('button', { name: TEXTS.solvedButton }));
    expect(await screen.findByText(TEXTS.solvedNotClosed)).toBeInTheDocument();
    expect(screen.getByText(TEXTS.reopen)).toBeInTheDocument();
    expect(screen.queryByText(TEXTS.solved)).toBeNull();
  });

  it('AC-017.3 skips blank reasons and sends only a valid reason up to 500 characters (BUG-671)', async () => {
    const sent: unknown[] = [];
    server.use(
      http.post(`${ANSWER}/reason`, async ({ request }) => {
        sent.push(await request.json());
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const user = userEvent.setup();
    renderApp(`/answer/${MOCK_TOKENS.notSolved}`);
    await user.click(
      await screen.findByRole('button', { name: TEXTS.notSolvedButton }, { timeout: 5000 }),
    );
    const send = await screen.findByRole('button', { name: 'Send' }, { timeout: 5000 });
    await user.click(send);
    const box = screen.getByRole('textbox', { name: TEXTS.reasonLabel });
    await user.click(box);
    expect(screen.queryByText(msg('MSG01', { field_name: 'Reason' }))).toBeNull();
    await user.paste('   ');
    await user.click(send);
    expect(screen.queryByText(msg('MSG01', { field_name: 'Reason' }))).toBeNull();
    await user.clear(box);
    await user.paste('x'.repeat(501));
    await user.click(send);
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Reason', max_length: 500 })),
    ).toBeInTheDocument();

    await user.clear(box);
    await user.paste('  Still disconnects  ');
    await user.click(send);
    expect(await screen.findByText(TEXTS.reasonSent)).toBeInTheDocument();
    expect(sent).toEqual([{ text: 'Still disconnects' }]);
  });

  it("AC-017.3 shows refusals for and sends a signed-out Reporter's one-line Not solved reason", async () => {
    server.use(
      http.post(
        `${ANSWER}/reason`,
        () => problem(400, 'MSG02', { fieldErrors: [{ field: 'text', code: 'MSG02' }] }),
        { once: true },
      ),
      http.post(`${ANSWER}/reason`, () => problem(409, 'MSG06'), { once: true }),
    );
    const user = userEvent.setup();
    const { router } = renderApp(`/answer/${MOCK_TOKENS.notSolved}`, { role: null });
    expect(await screen.findByText(TEXTS.confirmNotSolved)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: TEXTS.notSolvedButton }));
    expect(await screen.findByText(TEXTS.notSolved)).toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send' });
    await user.click(screen.getByRole('textbox', { name: TEXTS.reasonLabel }));
    await user.paste('  Still disconnects  ');
    await user.click(send);
    expect(await screen.findByText(/must not exceed/)).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(TEXTS.reasonSent)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(`/answer/${MOCK_TOKENS.notSolved}`);
  });

  it('AC-017.4 shows earlier answers, an unknown link and a link that expired without an answer (BUG-679)', async () => {
    for (const [token, text] of [
      [MOCK_TOKENS.answered, TEXTS.already('SOLVED')],
      ['unknown-token', TEXTS.invalidLink],
    ] as const) {
      const view = openToken(token);
      expect(await screen.findByText(text)).toBeInTheDocument();
      view.unmount();
    }

    server.use(
      http.get(
        ANSWER,
        () =>
          HttpResponse.json({
            issueKey: 'ITSUP-7',
            summary: null,
            answer: 'NOT_SOLVED',
            confirmable: false,
            reasonAllowed: true,
          }),
        { once: true },
      ),
      http.get(ANSWER, () =>
        HttpResponse.json({
          issueKey: 'ITSUP-8',
          summary: null,
          answer: null,
          confirmable: false,
          reasonAllowed: false,
        }),
      ),
    );
    const first = openToken(MOCK_TOKENS.answered);
    expect(await screen.findByText(TEXTS.already('NOT_SOLVED'))).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'ITSUP-7' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: TEXTS.reasonLabel })).toBeInTheDocument();
    first.unmount();

    openToken(MOCK_TOKENS.answered);
    expect(await screen.findByText(TEXTS.expiredLink)).toBeInTheDocument();
    expect(screen.getByRole('heading', { name: 'ITSUP-8' })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).toBeNull();
    expect(screen.queryByText(msg('MSG06'))).toBeNull();
    expect(screen.queryByRole('textbox')).toBeNull();
  });

  it('shows the logo and the product name on the answer page (BUG-783)', () => {
    openToken(MOCK_TOKENS.solved);
    expect(screen.getByRole('img', { name: 'T-Solve' })).toBeInTheDocument();
    expect(screen.getByText('T-Solve', { selector: 'header span' })).toBeVisible();
  });

  it('has a level-1 heading while loading and on a link error (BUG_784)', async () => {
    openToken('unknown-token');
    expect(screen.getByRole('heading', { level: 1, name: 'T-Solve' })).toBeInTheDocument();
    expect(
      await screen.findByRole('heading', { level: 1, name: TEXTS.invalidLink }),
    ).toBeInTheDocument();
    expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
  });

  it('AC-017.4 offers Try again when the link cannot be loaded (BUG-807)', async () => {
    // Every load fails until the Reporter asks again: the query client retries on its own first.
    let fails = true;
    server.use(http.get(ANSWER, () => (fails ? problem(500, 'MSG06') : undefined)));
    const user = userEvent.setup();
    openToken(MOCK_TOKENS.solved);
    const retry = await screen.findByRole('button', { name: 'Try again' }, { timeout: 5000 });
    expect(screen.getByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('heading', { level: 1, name: 'T-Solve' })).toBeInTheDocument();
    fails = false;
    await user.click(retry);
    expect(await screen.findByText(TEXTS.confirmSolved)).toBeInTheDocument();
  });

  it('gives the answer card its own body padding (BUG-785)', () => {
    const { container } = openToken(MOCK_TOKENS.solved);
    expect(container.querySelector('.ant-card-body')?.className).toContain('cardBody');
  });

  it('AC-017.4 keeps the button when Jira is down or another link answered first', async () => {
    const user = userEvent.setup();
    const view = openToken(MOCK_TOKENS.jiraDown);
    await user.click(await screen.findByRole('button', { name: TEXTS.solvedButton }));
    expect(await screen.findByText(TEXTS.tryLater)).toBeInTheDocument();
    // The leaving loading icon can still be part of the button's name.
    expect(screen.getByRole('button', { name: new RegExp(TEXTS.solvedButton) })).toBeEnabled();
    view.unmount();

    server.use(
      http.post(ANSWER, () =>
        HttpResponse.json({
          issueKey: 'ITSUP-42',
          summary: null,
          answer: 'NOT_SOLVED',
          recorded: false,
          reasonAllowed: false,
        }),
      ),
    );
    openToken(MOCK_TOKENS.solved);
    await user.click(await screen.findByRole('button', { name: TEXTS.solvedButton }));
    expect(await screen.findByText(TEXTS.already('NOT_SOLVED'))).toBeInTheDocument();
  });
});
