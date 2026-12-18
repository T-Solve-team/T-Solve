import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { getResponse, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { sessionHandlers } from '@/mocks/session';
import { setDevUser } from '@/shared/auth';
import {
  getListUnavailableCitedDocumentsQueryKey,
  type ChatbotConversation,
  type ChatbotAnswer,
  type ChatbotAsk,
  type CurrentUser,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { MESSAGES } from '@/shared/messages/catalog';
import { renderApp, renderWithProviders } from '@/test/render';
import citationStyles from '../components/Citations.module.css';
import { handlers } from '../mocks/handlers';
import { KnowledgeChatbotPage } from './KnowledgeChatbotPage';

/** Wiki document ids of the mock answers (mocks/data.ts) and the signed-in Employee of `openChatbot`. */
const DOC_9001 = '00000000-0000-4000-8000-000000009001';
const DOC_9003 = '00000000-0000-4000-8000-000000009003';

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

/** Records the body of every question the page sends, still answered by the feature's mock. */
function recordQuestions(): ChatbotAsk[] {
  const sent: ChatbotAsk[] = [];
  server.events.on('request:start', async ({ request }) => {
    if (request.method === 'POST' && request.url.endsWith('/api/v1/chatbot/answers')) {
      sent.push((await request.clone().json()) as ChatbotAsk);
    }
  });
  return sent;
}

type AnswerOverride = Partial<ChatbotAnswer> | ((question: string) => Partial<ChatbotAnswer>);

function answerWith(answer: AnswerOverride, wait?: Promise<void>) {
  const id = '00000000-0000-4000-8000-00000000c001';
  const conversation: ChatbotConversation = {
    chatSessionId: id,
    title: '',
    startedAt: new Date().toISOString(),
    turns: [],
  };
  server.use(
    http.post('*/api/v1/chatbot/answers', async ({ request }) => {
      await wait;
      const { question } = (await request.json()) as ChatbotAsk;
      const override = typeof answer === 'function' ? answer(question) : answer;
      const result: ChatbotAnswer = {
        answerId: crypto.randomUUID(),
        outcome: 'ANSWERED',
        text: '',
        citations: [],
        ...override,
      };
      // As the server: the AI title of the first answer, else the question (AC-013.1).
      conversation.title ||= override.title ?? question;
      conversation.turns.push({ question, answer: result, rating: null });
      return HttpResponse.json({ ...result, chatSessionId: id });
    }),
    http.get(`*/api/v1/chatbot/conversations/${id}`, () => HttpResponse.json(conversation)),
    http.get('*/api/v1/chatbot/conversations', () =>
      HttpResponse.json({
        content: conversation.turns.length
          ? [{ chatSessionId: id, title: conversation.title, startedAt: conversation.startedAt }]
          : [],
        page: {
          size: 20,
          number: 0,
          totalElements: conversation.turns.length ? 1 : 0,
          totalPages: conversation.turns.length ? 1 : 0,
        },
      }),
    ),
  );
}

/** Records the Wiki document ids of every availability check the page makes. */
function recordAvailabilityChecks(): string[][] {
  const checked: string[][] = [];
  server.events.on('request:start', ({ request }) => {
    const url = new URL(request.url);
    if (url.pathname.endsWith('/api/v1/chatbot/unavailable-documents')) {
      checked.push(url.searchParams.getAll('wikiDocumentIds'));
    }
  });
  return checked;
}

/** Responds to the next question only when `release()` is called. */
function holdAskResponse(respond: () => Response) {
  let release = () => {};
  const released = new Promise<void>((resolve) => {
    release = resolve;
  });
  server.use(
    http.post('*/api/v1/chatbot/answers', async () => {
      await released;
      return respond();
    }),
  );
  return release;
}

/** Answers the next question by the feature's mock, only when `release()` is called. */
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

/** Answers the next question as the server would (with its conversation), only when `release()` is called. */
function holdAnswer(answer: AnswerOverride) {
  let release = () => {};
  const released = new Promise<void>((resolve) => {
    release = resolve;
  });
  answerWith(answer, released);
  return release;
}

function thread() {
  return screen.getByRole('region', { name: 'Conversation' });
}

/**
 * Fills the question box with one input event, then presses the keys from the first "{" on, e.g. '{Enter}'.
 * user.type() fires an input event per character, and antd's autoSize measures the box with getComputedStyle each
 * time (~100 ms in jsdom), so typing one question took 4-5 s (KAN-305). Use user.type where the typing itself is
 * what the test checks.
 */
async function enter(user: ReturnType<typeof userEvent.setup>, box: HTMLElement, text: string) {
  const keys = text.indexOf('{');
  await user.click(box);
  await user.paste(keys < 0 ? text : text.slice(0, keys));
  if (keys >= 0) await user.keyboard(text.slice(keys));
}

/** The question was sent, its answer shown and the box can send again. */
async function settled(box: HTMLElement) {
  await waitFor(() => expect(box).toHaveValue(''));
  await waitFor(() => expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled());
  await waitFor(() =>
    expect(within(thread()).queryByTestId('pending-answer')).not.toBeInTheDocument(),
  );
}

describe('KnowledgeChatbotPage', () => {
  beforeAll(async () => {
    await import('./KnowledgeChatbotPage');
  });

  beforeEach(() => sessionStorage.clear());

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-001.1 shows the thread, the question box and Send to an Employee and to a Project Manager who is also a Knowledge Manager', async () => {
    for (const options of [{ role: 'EMPLOYEE' }, { user: 'pm-km' }] as const) {
      const view = await openChatbot(options);
      expect(thread()).toBeInTheDocument();
      expect(screen.getByRole('button', { name: 'Send' })).toBeInTheDocument();
      view.unmount();
    }

    // Nobody is signed in: the page shows nothing.
    renderWithProviders(<KnowledgeChatbotPage />, { role: null });
    await expect(
      screen.findByRole('region', { name: 'Conversation' }, { timeout: 500 }),
    ).rejects.toThrow();
  });

  it('AC-001.2 AC-001.3 AC-001.5 AC-001.6 sends the question on Enter, adds a line with Shift+Enter, sends on Send with the conversation of the first answer, sends exactly 1,000 characters, and sends one question when Enter is pressed twice at once', async () => {
    const sent = recordQuestions();
    const { user, box } = await openChatbot();

    await user.type(box, 'VPN{Shift>}{Enter}{/Shift}from home');
    expect(box).toHaveValue('VPN\nfrom home');
    expect(sent).toHaveLength(0);
    await user.keyboard('{Enter}');
    await waitFor(() => expect(sent).toHaveLength(1));
    expect(sent[0]).toEqual({ question: 'VPN\nfrom home' });
    await settled(box);

    await enter(user, box, VPN_QUESTION);
    await user.click(screen.getByRole('button', { name: 'Send' }));
    await waitFor(() => expect(sent).toHaveLength(2));
    expect(sent[1]?.question).toBe(VPN_QUESTION);
    expect(sent[1]?.chatSessionId).toMatch(/^[0-9a-f-]{36}$/);
    await settled(box);

    await user.click(box);
    await user.paste('a'.repeat(1000));
    await user.keyboard('{Enter}');
    await waitFor(() => expect(sent).toHaveLength(3));
    expect(sent[2]?.question).toHaveLength(1000);
    await settled(box);

    // Two Enter presses in the same tick send one question.
    await user.click(box);
    await user.paste(VPN_QUESTION);
    act(() => {
      fireEvent.keyDown(box, { key: 'Enter' });
      fireEvent.keyDown(box, { key: 'Enter' });
    });
    await waitFor(() => expect(sent).toHaveLength(4));
    await settled(box);
    expect(sent).toHaveLength(4);
  });

  it('AC-001.4 AC-001.5 counts up to 1,000 characters, shows no message when the user leaves the empty box (BUG-007), and shows MSG01 or MSG02 sending nothing', async () => {
    const sent = recordQuestions();
    const { user, box } = await openChatbot();
    expect(screen.getByText('0 / 1000')).toBeInTheDocument();

    await user.click(box);
    await user.tab();
    expect(box).not.toHaveFocus();
    // antd shows a field message only after its check has run: wait for it, expecting it never comes.
    await expect(
      screen.findByText(msg('MSG01', { field_name: 'Question' }), {}, { timeout: 500 }),
    ).rejects.toThrow();

    await user.type(box, '   ');
    await user.click(screen.getByRole('button', { name: 'Send' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Question' }))).toBeInTheDocument();

    await user.clear(box);
    await user.paste('a'.repeat(1001));
    await user.click(screen.getByRole('button', { name: 'Send' }));
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Question', max_length: 1000 })),
    ).toBeInTheDocument();
    expect(sent).toHaveLength(0);
  });

  it('AC-001.6 AC-001.7 AC-001.16 shows the question with a loading answer and disables Send until it arrives, empties the box and keeps its focus on Enter and on Send (BUG-362), ignores Enter while sending, keeps text typed meanwhile, and shows the centered heading and hint until the first question is sent', async () => {
    const sent = recordQuestions();
    let release = holdMockAnswer();
    const { user, box } = await openChatbot();
    const heading = 'Ask the Knowledge Chatbot';
    const hint =
      'Ask in your own words. Answers come from the Solutions and Wiki documents you can view.';
    expect(within(thread()).getByRole('heading', { name: heading })).toBeInTheDocument();
    expect(within(thread()).getByText(hint)).toBeInTheDocument();
    expect(thread()).toContainElement(box);

    try {
      await enter(user, box, `${VPN_QUESTION}{Enter}`);
      expect(
        await within(await screen.findByRole('region', { name: 'Conversation' })).findByText(
          VPN_QUESTION,
        ),
      ).toBeInTheDocument();
      expect(within(thread()).getByTestId('pending-answer')).toHaveAttribute('aria-busy', 'true');
      expect(screen.getByRole('button', { name: 'Send' })).toBeDisabled();
      expect(box).toHaveValue('');
      expect(box).toHaveFocus();
      expect(within(thread()).queryByRole('heading', { name: heading })).not.toBeInTheDocument();

      // A question typed while waiting stays, and Enter does not send it yet.
      await enter(user, box, 'typed while pending{Enter}');
      expect(box).toHaveValue('typed while pending');
      expect(sent).toHaveLength(1);
    } finally {
      release();
    }
    expect(await within(thread()).findByText(/Install GlobalProtect/)).toBeInTheDocument();
    expect(within(thread()).queryByTestId('pending-answer')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled();
    expect(within(thread()).queryByText(hint)).not.toBeInTheDocument();
    expect(within(thread()).getByRole('textbox', { name: 'Question' })).toBe(box);
    expect(box).toHaveValue('typed while pending');
    expect(box).toHaveFocus();

    release = holdMockAnswer();
    try {
      await user.click(screen.getByRole('button', { name: 'Send' }));
      await within(thread()).findByTestId('pending-answer');
      expect(box).toHaveValue('');
      expect(box).toHaveFocus();
    } finally {
      release();
    }
    await settled(box);
  });

  it('AC-001.7 AC-001.9 AC-001.10 AC-001.11 AC-001.12 AC-001.17 shows the answer with its numbered markers, the citations in number order, a Wiki link, a ticket Solution open under its citation, MSG109 without citations, and scrolls to and highlights the clicked citation of its own answer (BUG-424)', async () => {
    const previous = Object.getOwnPropertyDescriptor(Element.prototype, 'scrollIntoView');
    const scrollIntoView = vi.fn();
    Object.defineProperty(Element.prototype, 'scrollIntoView', {
      configurable: true,
      writable: true,
      value: scrollIntoView,
    });
    try {
      const { user, box, router } = await openChatbot();
      await enter(user, box, `${VPN_QUESTION}{Enter}`);

      const answer = await within(
        await screen.findByRole('region', { name: 'Conversation' }),
      ).findByText(/Install GlobalProtect/);
      expect(scrollIntoView).toHaveBeenCalled();
      expect(answer).toHaveTextContent('with your company account[1].');
      expect(answer).toHaveTextContent('Power Options[2].');
      const citations = within(thread()).getByRole('list', { name: 'Citations' });
      const items = within(citations).getAllByRole('listitem');
      expect(items.map((item) => item.textContent?.slice(0, 3))).toEqual(['[1]', '[2]']);
      const link = within(thread()).getByRole('link', {
        name: 'VPN setup on Windows 11 · Wiki document',
      });
      expect(link).toHaveAttribute('href', `/wiki/documents/${DOC_9001}`);
      expect(link).not.toHaveAttribute('target');
      const [, ticket] = items;
      expect(ticket).toHaveTextContent(/^\[2\]\s*Solution from a ticket\s*Symptoms/);
      expect(ticket?.querySelector('a')).toBeNull();
      for (const section of [
        'Symptoms',
        'Root cause',
        'Resolution steps',
        'Scope of applicability',
      ]) {
        expect(within(thread()).getByText(section)).toBeInTheDocument();
      }
      expect(
        within(thread()).getByText('USB selective suspend turns off the network adapter.'),
      ).toBeInTheDocument();
      expect(within(thread()).queryByText('Workaround')).not.toBeInTheDocument();
      expect(
        within(thread()).queryByRole('button', { name: /^(Show|Hide)$/ }),
      ).not.toBeInTheDocument();
      await settled(box);

      await enter(user, box, 'Leave policy for public holidays{Enter}');
      expect(await within(thread()).findByText('Workaround')).toBeInTheDocument();
      expect(
        within(thread()).getByText('HR adds the day back to the balance by hand.'),
      ).toBeInTheDocument();
      await settled(box);

      await enter(user, box, 'Who won the football match yesterday?{Enter}');
      expect(await within(thread()).findByText(msg('MSG109'))).toHaveTextContent(
        'create an issue in Jira',
      );
      await settled(box);
      const [first, second, third] = within(thread()).getAllByRole('article');
      if (first === undefined || second === undefined || third === undefined) {
        throw new Error('Expected three turns');
      }
      expect(within(third).queryByRole('list', { name: 'Citations' })).not.toBeInTheDocument();

      const notes = (turn: HTMLElement) =>
        within(within(turn).getByRole('list', { name: 'Citations' })).getAllByRole('listitem');
      const [firstNote] = notes(first);
      const [secondNote, secondSolution] = notes(second);
      const highlighted = citationStyles.highlighted;
      if (highlighted === undefined) throw new Error('Expected a citation highlight style');
      scrollIntoView.mockClear();

      await user.click(within(second).getByRole('button', { name: '[1]' }));
      expect(scrollIntoView.mock.contexts).toContain(secondNote);
      expect(secondNote).toHaveClass(highlighted);
      expect(firstNote).not.toHaveClass(highlighted);

      await user.click(within(second).getByRole('button', { name: '[2]' }));
      expect(scrollIntoView.mock.contexts).toContain(secondSolution);
      expect(secondSolution).toHaveClass(highlighted);
      expect(secondNote).not.toHaveClass(highlighted);

      await user.click(within(first).getByRole('button', { name: '[1]' }));
      expect(firstNote).toHaveClass(highlighted);
      expect(secondSolution).not.toHaveClass(highlighted);

      await user.click(
        within(first).getByRole('link', { name: 'VPN setup on Windows 11 · Wiki document' }),
      );
      await waitFor(() =>
        expect(router.state.location.pathname).toBe(`/wiki/documents/${DOC_9001}`),
      );
    } finally {
      if (previous) Object.defineProperty(Element.prototype, 'scrollIntoView', previous);
      else Reflect.deleteProperty(Element.prototype, 'scrollIntoView');
    }
  });

  it('AC-001.6 AC-001.7 AC-001.8 shows HTML in an answer and in its citations as plain text, lists the citations in number order even when they arrive out of order, and shows no initials for a blank name', async () => {
    server.use(
      http.get('*/api/v1/me', async ({ request }) => {
        const original = (await (
          await getResponse(sessionHandlers, request)
        )?.json()) as CurrentUser;
        return HttpResponse.json({ ...original, user: { ...original.user, fullName: ' ' } });
      }),
    );
    answerWith({
      text: '<b>Bold</b> <script>window.hacked = true</script> [1] and [2] and [3]',
      citations: [
        {
          number: 2,
          type: 'TICKET_SOLUTION',
          solution: {
            symptoms: '<script>window.hacked = true</script>',
            rootCause: 'Cause',
            resolutionSteps: 'Steps',
            workaround: null,
            scopeOfApplicability: 'Scope',
            status: 'PUBLISHED',
          },
        },
        { number: 1, type: 'WIKI_DOCUMENT', wikiDocumentId: DOC_9001, title: '<b>VPN</b> guide' },
      ],
    });
    const { user, box } = await openChatbot();

    await enter(user, box, `${VPN_QUESTION}{Enter}`);

    const answer = await within(thread()).findByText(/<b>Bold<\/b>/);
    expect(answer).toHaveTextContent('<b>Bold</b> <script>window.hacked = true</script>[1]');
    const items = within(within(thread()).getByRole('list', { name: 'Citations' })).getAllByRole(
      'listitem',
    );
    expect(items.map((item) => item.textContent?.slice(0, 3))).toEqual(['[1]', '[2]']);
    expect(within(thread()).getByRole('link', { name: /<b>VPN<\/b> guide/ })).toBeInTheDocument();
    expect(within(thread()).getByText('<script>window.hacked = true</script>')).toBeInTheDocument();
    expect(thread().querySelector('b, script')).toBeNull();
    // A marker without a citation cannot be clicked.
    expect(within(thread()).getByRole('button', { name: '[3]' })).toBeDisabled();
    expect(within(thread()).getByRole('heading', { name: VPN_QUESTION })).toBeInTheDocument();
    expect(thread().querySelector('.ant-avatar')).toHaveTextContent('');
  });

  it('AC-001.8 leaves [100] and [0] as plain text and joins only [1]-[99] markers (BUG-448)', async () => {
    answerWith({ text: 'see list [100], [0] and [05]. Sources [1] and [99].' });
    const { user, box } = await openChatbot();

    await enter(user, box, `${VPN_QUESTION}{Enter}`);

    const answer = await within(thread()).findByText(/see list/);
    expect(answer.textContent).toBe('see list [100], [0] and [05]. Sources[1] and[99].');
    expect(
      within(answer)
        .getAllByRole('button')
        .map((button) => button.textContent),
    ).toEqual(['[1]', '[99]']);
  });

  it('AC-002.9 shows MSG110 in place of the link of a Wiki document that is no longer available, checks the Wiki documents of every turn, and keeps MSG110 while it checks again', async () => {
    const checked = recordAvailabilityChecks();
    const { user, box } = await openChatbot();

    await enter(user, box, 'How do I file an expense claim?{Enter}');

    expect(
      await within(await screen.findByRole('region', { name: 'Conversation' })).findByText(
        msg('MSG110'),
      ),
    ).toBeInTheDocument();
    expect(
      within(thread()).queryByRole('link', { name: /Expense claim guide/ }),
    ).not.toBeInTheDocument();
    expect(checked).toEqual([[DOC_9003]]);
    await settled(box);

    // The check for the follow-up waits until released.
    let release = () => {};
    const released = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get('*/api/v1/chatbot/unavailable-documents', async () => {
        await released;
        return HttpResponse.json({ wikiDocumentIds: [DOC_9003] });
      }),
    );
    await enter(user, box, `${VPN_QUESTION}{Enter}`);
    await within(await screen.findByRole('region', { name: 'Conversation' })).findByRole('link', {
      name: 'VPN setup on Windows 11 · Wiki document',
    });

    await waitFor(() => expect(checked).toEqual([[DOC_9003], [DOC_9001, DOC_9003]]));
    expect(within(thread()).getByText(msg('MSG110'))).toBeInTheDocument();
    expect(
      within(thread()).queryByRole('link', { name: /Expense claim guide/ }),
    ).not.toBeInTheDocument();
    release();
  });

  it('AC-002.10 keeps the Wiki links and shows no message when the availability check fails', async () => {
    server.use(http.get('*/api/v1/chatbot/unavailable-documents', () => problem(500)));
    const { user, box, queryClient } = await openChatbot();

    await enter(user, box, 'How do I file an expense claim?{Enter}');

    // Assert only once the check has really failed, not while it is still running.
    const checkKey = getListUnavailableCitedDocumentsQueryKey({ wikiDocumentIds: [DOC_9003] });
    await waitFor(() => expect(queryClient.getQueryState(checkKey)?.status).toBe('error'));
    expect(
      within(thread()).getByRole('link', { name: 'Expense claim guide · Wiki document' }),
    ).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG110'))).not.toBeInTheDocument();
    // antd shows a toast a moment after the error: wait for it, expecting it never comes.
    await expect(screen.findByText(msg('MSG06'), {}, { timeout: 500 })).rejects.toThrow();
  });

  it('AC-001.15 AC-003.1 shows the catalog message for GREETING, OFF_TOPIC and INJECTION without citations or rating buttons, and keeps a follow-up typed while a classified answer is pending', async () => {
    const outcomes: Record<string, ChatbotAnswer['outcome']> = {
      'Hello 1': 'GREETING',
      'Hello 2': 'OFF_TOPIC',
      'Hello 3': 'INJECTION',
    };
    const cases = [
      ['Hello 1', 'MSG_NEW_5', "Hi! Ask me about your team's Solutions or Wiki."],
      ['Hello 2', 'MSG_NEW_6', "I can only answer questions about your team's knowledge."],
      [
        'Hello 3',
        'MSG_NEW_7',
        "I can't change how I work. Ask a question about your team's knowledge.",
      ],
    ] as const;
    for (const [, code, text] of cases) {
      expect(MESSAGES).toHaveProperty(code, { type: 'inline', text });
    }
    const release = holdAnswer((question) => ({
      outcome: outcomes[question] ?? 'GREETING',
      text: 'This answer text must not be displayed.',
      citations: [
        { number: 1, type: 'WIKI_DOCUMENT', wikiDocumentId: DOC_9001, title: 'VPN guide' },
      ],
    }));
    const { user, box } = await openChatbot();

    for (const [index, [question, code]] of cases.entries()) {
      await enter(user, box, `${question}{Enter}`);
      if (index === 0) {
        await within(thread()).findByTestId('pending-answer');
        await enter(user, box, VPN_QUESTION);
        release();
      }
      expect(await within(thread()).findByText(msg(code))).toBeInTheDocument();
      if (index === 0) expect(box).toHaveValue(VPN_QUESTION);
      await waitFor(() =>
        expect(within(thread()).queryByTestId('pending-answer')).not.toBeInTheDocument(),
      );
      const turn = within(thread()).getAllByRole('article')[index];
      if (!turn) throw new Error('Expected the turn');
      expect(within(turn).queryByText('This answer text must not be displayed.')).toBeNull();
      expect(within(turn).queryByRole('list', { name: 'Citations' })).not.toBeInTheDocument();
      expect(within(turn).queryByRole('button', { name: 'Helpful' })).not.toBeInTheDocument();
      expect(within(turn).queryByRole('button', { name: 'Not helpful' })).not.toBeInTheDocument();
      await user.clear(box);
    }
  });

  it('AC-001.13 AC-001.14 puts the question back in the box and shows the field message under it, or MSG06 after a 503, a network failure or a field error on another field (BUG-006), keeping text typed while the request was pending, and shows no turn for an answer without a conversation', async () => {
    const { user, box } = await openChatbot();
    const noPending = () =>
      expect(within(thread()).queryByTestId('pending-answer')).not.toBeInTheDocument();

    let release = holdAskResponse(() =>
      problem(400, 'MSG02', {
        fieldErrors: [
          {
            field: 'question',
            code: 'MSG02',
            params: { field_name: 'Question', max_length: 1000 },
          },
        ],
      }),
    );
    try {
      await enter(user, box, `${VPN_QUESTION}{Enter}`);
      await within(thread()).findByTestId('pending-answer');
      expect(box).toHaveValue('');
    } finally {
      release();
    }
    const fieldMessage = msg('MSG02', { field_name: 'Question', max_length: 1000 });
    expect(await screen.findByText(fieldMessage)).toBeInTheDocument();
    expect(box).toHaveAccessibleDescription(fieldMessage);
    expect(box).toHaveValue(VPN_QUESTION);
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();

    // A 503 while the user types something else: the typed text stays.
    release = holdAskResponse(() => problem(503, 'MSG06'));
    await user.keyboard('{Enter}');
    await within(thread()).findByTestId('pending-answer');
    await enter(user, box, 'And on a Mac?');
    release();
    await waitFor(() => expect(screen.getAllByText(msg('MSG06'))).toHaveLength(1));
    expect(box).toHaveValue('And on a Mac?');

    // The network fails and the box is empty again: the question comes back.
    release = holdAskResponse(() => HttpResponse.error());
    await user.keyboard('{Enter}');
    await within(thread()).findByTestId('pending-answer');
    expect(box).toHaveValue('');
    release();
    await waitFor(() => expect(screen.getAllByText(msg('MSG06'))).toHaveLength(2));
    expect(box).toHaveValue('And on a Mac?');
    expect(within(thread()).queryByRole('heading', { name: 'And on a Mac?' })).toBeNull();
    noPending();

    // BUG-006: a field error on another field than the question.
    server.use(
      http.post('*/api/v1/chatbot/answers', () =>
        problem(400, 'MSG02', {
          fieldErrors: [
            {
              field: 'chatSessionId',
              code: 'MSG02',
              params: { field_name: 'Chat', max_length: 10 },
            },
          ],
        }),
      ),
    );
    await user.keyboard('{Enter}');
    await waitFor(() => expect(screen.getAllByText(msg('MSG06'))).toHaveLength(3));
    expect(box).toHaveValue('And on a Mac?');

    // An answer without a conversation opens none and adds no turn.
    server.use(
      http.post('*/api/v1/chatbot/answers', () =>
        HttpResponse.json({
          answerId: crypto.randomUUID(),
          outcome: 'ANSWERED',
          text: 'Orphan answer',
          citations: [],
        }),
      ),
    );
    await user.keyboard('{Enter}');
    await waitFor(() => expect(box).toHaveValue(''));
    await waitFor(noPending);
    expect(within(thread()).queryByText('Orphan answer')).not.toBeInTheDocument();
    expect(within(thread()).queryByRole('article')).not.toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG06'))).toHaveLength(3);
  });

  it('AC-001.13 leaves a 401 to the sign-out (MSG07) and shows no MSG06', async () => {
    const { user, box } = await openChatbot();
    // The session expires on the server: every request now answers 401.
    setDevUser(null);
    server.use(http.post('*/api/v1/chatbot/answers', () => problem(401)));

    await enter(user, box, `${VPN_QUESTION}{Enter}`);

    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG07'));
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    expect(box).toHaveValue('');
  });

  it('AC-002.2 AC-002.17 titles the conversation with the title of the first answer and shows it on one line with the whole title in a tooltip', async () => {
    const title = 'Cannot connect to the company VPN from home with error 809 on Windows';
    answerWith({ text: 'Restart the VPN client.', title });
    const { user, box } = await openChatbot();

    await enter(user, box, `${VPN_QUESTION}{Enter}`);
    await within(thread()).findByText('Restart the VPN client.');

    const conversations = screen.getByRole('list', { name: 'Conversations' });
    const entry = await within(conversations).findByRole('button', { name: title });
    expect(entry).toHaveAttribute('aria-current', 'true');
    expect(entry.querySelector('[data-title-line]')).not.toBeNull();
    expect(
      within(conversations).queryByRole('button', { name: VPN_QUESTION }),
    ).not.toBeInTheDocument();

    await user.hover(entry);
    expect(await screen.findByRole('tooltip')).toHaveTextContent(title);
  });
});
