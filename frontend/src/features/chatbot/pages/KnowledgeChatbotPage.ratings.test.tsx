import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { getResponse, http } from 'msw';
import { server } from '@/mocks/server';
import { getChatbotConversation, listChatbotConversations, rateChatbotAnswer } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { handlers } from '../mocks/handlers';

const VPN_QUESTION = 'How do I connect to the VPN from home?';
type RenderOptions = NonNullable<Parameters<typeof renderApp>[1]>;

/** 12.1 Knowledge Chatbot; resolves once the question box is shown. */
async function openChatbot(options: RenderOptions = { role: 'EMPLOYEE' }) {
  const user = userEvent.setup();
  const view = renderApp('/chatbot', options);
  // The first findBy also loads the lazy page module: give it more time (guideline 10 §6).
  const box = await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });
  return { user, box, ...view };
}

function thread() {
  return screen.getByRole('region', { name: 'Conversation' });
}

async function enter(user: ReturnType<typeof userEvent.setup>, box: HTMLElement, text: string) {
  const keys = text.indexOf('{');
  await user.click(box);
  await user.paste(keys < 0 ? text : text.slice(0, keys));
  if (keys >= 0) await user.keyboard(text.slice(keys));
}

const LEAVE_QUESTION = 'How is annual leave counted?';
/** The New conversation button; the empty entry in the list is the open one, so it is always `current`. */
function newConversationButton() {
  return screen.getByRole('button', { name: 'New conversation', current: false });
}

async function ask(user: ReturnType<typeof userEvent.setup>, box: HTMLElement, question: string) {
  await enter(user, box, `${question}{Enter}`);
  await waitFor(() => expect(box).toHaveValue(''));
  await waitFor(() => expect(screen.getByRole('button', { name: /Send/ })).toBeEnabled());
}

/** Answers the next question, by the feature's mock, only when `release()` is called. */
function holdMockAnswer() {
  let release = () => {};
  const released = new Promise<void>((resolve) => {
    release = resolve;
  });
  server.use(
    http.post('*/api/v1/chatbot/answers', async ({ request }) => {
      await released;
      return getResponse(handlers, request);
    }),
  );
  return release;
}

const RATING_PATH = '*/api/v1/chatbot/answers/:answerId/rating';

type RatingRequest = { method: string; answerId: string; body: unknown };

/** Records every rating request the page sends, still answered by the feature's mock. */
function recordRatings(): RatingRequest[] {
  const sent: RatingRequest[] = [];
  server.events.on('request:start', async ({ request }) => {
    const match = /\/chatbot\/answers\/([^/]+)\/rating$/.exec(new URL(request.url).pathname);
    if (match) {
      const text = await request.clone().text();
      sent.push({
        method: request.method,
        answerId: match[1] ?? '',
        body: text === '' ? null : (JSON.parse(text) as unknown),
      });
    }
  });
  return sent;
}

/** Answers the next rating request (PUT or DELETE) only when `release()` is called. */
function holdRating() {
  let release = () => {};
  const released = new Promise<void>((resolve) => {
    release = resolve;
  });
  const hold = async ({ request }: { request: Request }) => {
    await released;
    return getResponse(handlers, request);
  };
  server.use(http.put(RATING_PATH, hold), http.delete(RATING_PATH, hold));
  return release;
}

const helpful = (pressed?: boolean) =>
  within(thread()).getByRole('button', { name: 'Helpful', pressed });
const notHelpful = (pressed?: boolean) =>
  within(thread()).getByRole('button', { name: 'Not helpful', pressed });

describe('KnowledgeChatbotPage ratings', () => {
  beforeAll(async () => {
    await import('./KnowledgeChatbotPage');
  });

  beforeEach(() => sessionStorage.clear());

  afterEach(() => {
    server.events.removeAllListeners();
    vi.restoreAllMocks();
  });

  it('AC-003.1 AC-003.2 shows no rating buttons while the answer is pending or after a failed ask, both buttons under every answer, and rates only its own turn (edge 24)', async () => {
    const release = holdMockAnswer();
    const { user, box } = await openChatbot();

    await enter(user, box, `${VPN_QUESTION}{Enter}`);
    await within(await screen.findByRole('region', { name: 'Conversation' })).findByTestId(
      'pending-answer',
    );
    expect(screen.queryByRole('button', { name: 'Helpful' })).not.toBeInTheDocument();

    release();
    await within(thread()).findByText(/Install GlobalProtect/);
    await waitFor(() => expect(screen.getByRole('button', { name: /Send/ })).toBeEnabled());
    expect(helpful(false)).toBeEnabled();
    expect(notHelpful(false)).toBeEnabled();

    // The MSG109 answer is rated too.
    await ask(user, box, 'Who won the football match yesterday?');
    expect(within(thread()).getAllByRole('button', { name: 'Helpful' })).toHaveLength(2);
    expect(within(thread()).getAllByRole('button', { name: 'Not helpful' })).toHaveLength(2);

    // A failed ask adds no turn and no buttons.
    server.use(http.post('*/api/v1/chatbot/answers', () => problem(503, 'MSG06')));
    await enter(user, box, `${VPN_QUESTION}{Enter}`);
    await screen.findByText(msg('MSG06'));
    expect(within(thread()).getAllByRole('button', { name: 'Helpful' })).toHaveLength(2);

    // A rating goes to its own turn only.
    const [firstTurn, secondTurn] = within(thread()).getAllByRole('article');
    if (!firstTurn || !secondTurn) throw new Error('Expected two turns');
    await user.click(within(firstTurn).getByRole('button', { name: 'Helpful' }));
    await waitFor(() =>
      expect(
        within(firstTurn).getByRole('button', { name: 'Helpful', pressed: true }),
      ).toBeEnabled(),
    );
    expect(
      within(secondTurn).getByRole('button', { name: 'Helpful', pressed: false }),
    ).toBeEnabled();
  });

  it('AC-003.2 AC-003.3 AC-003.6 sends one PUT per click even when clicked twice at once, disables both buttons until the response, highlights only the rated one, and sends DELETE when it is clicked again (edge 22)', async () => {
    const sent = recordRatings();
    let release = holdRating();
    const { user, box } = await openChatbot();
    await ask(user, box, VPN_QUESTION);

    const button = helpful();
    act(() => {
      fireEvent.click(button);
      fireEvent.click(button);
    });

    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toMatchObject({ method: 'PUT', body: { rating: 'HELPFUL' } });
    expect(helpful()).toBeDisabled();
    expect(notHelpful()).toBeDisabled();
    expect(helpful()).toHaveAttribute('aria-pressed', 'false');
    release();
    await waitFor(() => expect(helpful(true)).toBeEnabled());
    expect(notHelpful(false)).toBeEnabled();

    await user.click(notHelpful());
    await waitFor(() => expect(notHelpful(true)).toBeEnabled());
    expect(helpful(false)).toBeInTheDocument();

    release = holdRating();
    await user.click(notHelpful());
    await waitFor(() => expect(sent).toHaveLength(3));
    expect(sent[2]).toMatchObject({ method: 'DELETE', body: null });
    expect(notHelpful()).toHaveAttribute('aria-pressed', 'true');
    release();
    await waitFor(() => expect(notHelpful(false)).toBeEnabled());
    expect(helpful(false)).toBeInTheDocument();
    expect(sent.map((r) => [r.method, r.body])).toEqual([
      ['PUT', { rating: 'HELPFUL' }],
      ['PUT', { rating: 'NOT_HELPFUL' }],
      ['DELETE', null],
    ]);
  });

  it('AC-003.4 highlights the saved rating again when its conversation is opened again, and reads the current server rating', async () => {
    const { user, box } = await openChatbot();
    await ask(user, box, VPN_QUESTION);
    await user.click(helpful());
    await waitFor(() => expect(helpful(true)).toBeEnabled());

    await user.click(newConversationButton());
    await user.click(await screen.findByRole('button', { name: VPN_QUESTION }));
    expect(
      await within(await screen.findByRole('region', { name: 'Conversation' })).findByRole(
        'button',
        { name: 'Helpful', pressed: true },
      ),
    ).toBeInTheDocument();
    expect(notHelpful(false)).toBeInTheDocument();

    // Another tab changed the rating.
    const id = (await listChatbotConversations()).content[0]?.chatSessionId ?? '';
    const answerId = (await getChatbotConversation(id)).turns[0]?.answer.answerId ?? '';
    await rateChatbotAnswer(answerId, { rating: 'NOT_HELPFUL' });
    await user.click(newConversationButton());
    await user.click(await screen.findByRole('button', { name: VPN_QUESTION }));
    expect(
      await within(await screen.findByRole('region', { name: 'Conversation' })).findByRole(
        'button',
        { name: 'Not helpful', pressed: true },
      ),
    ).toBeInTheDocument();
  });

  it('AC-003.4 keeps a rating whose save finishes after the user left the page, also after a reload (BUG-008)', async () => {
    const release = holdRating();
    const first = await openChatbot();
    await ask(first.user, first.box, VPN_QUESTION);
    await first.user.click(helpful());
    first.unmount();

    release();
    await waitFor(async () => {
      const conversations = await listChatbotConversations();
      const conversation = await getChatbotConversation(
        conversations.content[0]?.chatSessionId ?? '',
      );
      expect(conversation.turns[0]?.rating).toBe('HELPFUL');
    });
    const { user } = await openChatbot();
    await user.click(await screen.findByRole('button', { name: VPN_QUESTION }));

    expect(
      await within(await screen.findByRole('region', { name: 'Conversation' })).findByRole(
        'button',
        { name: 'Helpful', pressed: true },
      ),
    ).toBeInTheDocument();
  });

  it('AC-003.5 shows MSG06 and keeps the previous highlight when saving or removing a rating fails (edge 27)', async () => {
    const { user, box } = await openChatbot();
    await ask(user, box, VPN_QUESTION);
    await user.click(helpful());
    await waitFor(() => expect(helpful(true)).toBeEnabled());

    server.use(http.put(RATING_PATH, () => problem(500)));
    await user.click(notHelpful());
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(notHelpful()).toBeEnabled());
    expect(helpful(true)).toBeInTheDocument();
    expect(notHelpful(false)).toBeInTheDocument();

    server.use(http.delete(RATING_PATH, () => problem(500)));
    await user.click(helpful());
    await waitFor(() => expect(screen.getAllByText(msg('MSG06'))).toHaveLength(2));
    await waitFor(() => expect(helpful()).toBeEnabled());
    expect(helpful(true)).toBeInTheDocument();
  });

  it('AC-003.2 puts the rating on its own turn when another conversation is opened or the conversation is deleted while it saves (edge 23)', async () => {
    let release = holdRating();
    const { user, box } = await openChatbot();
    await ask(user, box, VPN_QUESTION);
    await user.click(helpful());

    await user.click(newConversationButton());
    await ask(user, box, LEAVE_QUESTION);
    expect(helpful(false)).toBeInTheDocument();
    release();
    await user.click(await screen.findByRole('button', { name: VPN_QUESTION }));

    await waitFor(() => expect(helpful(true)).toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: LEAVE_QUESTION }));
    expect(helpful(false)).toBeInTheDocument();

    // The conversation is deleted before the rating is saved.
    release = holdRating();
    await user.click(helpful());
    const row = screen.getByRole('button', { name: LEAVE_QUESTION }).closest('li');
    if (!row) throw new Error('Missing conversation row');
    await user.click(within(row).getByRole('button', { name: 'Delete' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: LEAVE_QUESTION })).not.toBeInTheDocument(),
    );
    release();
    await expect(screen.findByText(msg('MSG06'), {}, { timeout: 500 })).rejects.toThrow();
  });
});
