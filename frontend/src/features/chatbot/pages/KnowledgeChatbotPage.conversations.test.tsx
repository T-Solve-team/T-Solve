import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { getResponse, http } from 'msw';
import { server } from '@/mocks/server';
import {
  askChatbot,
  deleteChatbotConversation,
  listChatbotConversations,
  type ChatbotAsk,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { setDevUser } from '@/shared/auth';
import { renderApp } from '@/test/render';
import { handlers } from '../mocks/handlers';

const VPN = 'How do I connect to the VPN?';
const LEAVE = 'How is annual leave counted?';
const STORED_KEY = 'tsolve.session.chatbot.conversations';
const UUID = /^[0-9a-f-]{36}$/;

async function openChatbot() {
  const user = userEvent.setup();
  const view = renderApp('/chatbot', { role: 'EMPLOYEE' });
  const box = await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });
  return { user, box, ...view };
}
const list = () => screen.getByRole('list', { name: 'Conversations' });
const thread = () => screen.getByRole('region', { name: 'Conversation' });
const newButton = () => screen.getByRole('button', { name: 'New conversation', current: false });
const titles = () =>
  within(list())
    .getAllByRole('listitem')
    .map((item) => within(item).getAllByRole('button')[0]?.textContent);

async function ask(view: Awaited<ReturnType<typeof openChatbot>>, question: string) {
  await view.user.click(view.box);
  await view.user.paste(question);
  await view.user.keyboard('{Enter}');
  await waitFor(() => expect(view.box).toHaveValue(''));
  await screen.findByRole('button', { current: true });
}
function deleteButton(title: string) {
  const row = screen.getByRole('button', { name: title }).closest('li');
  if (!row) throw new Error('Missing conversation row');
  return within(row).getByRole('button', { name: 'Delete' });
}
function hold(method: 'get' | 'post' | 'delete', path: string) {
  let release = () => {};
  const waiting = new Promise<void>((resolve) => {
    release = resolve;
  });
  server.use(
    http[method](path, async ({ request }) => {
      await waiting;
      return getResponse(handlers, request);
    }),
  );
  return release;
}
const showMore = () => screen.queryByRole('button', { name: /Show more/ });
async function loaded(text: RegExp | string) {
  return within(await screen.findByRole('region', { name: 'Conversation' })).findByText(text);
}

describe('KnowledgeChatbotPage saved conversations', () => {
  beforeAll(async () => {
    await import('./KnowledgeChatbotPage');
  });
  beforeEach(() => {
    sessionStorage.clear();
    setDevUser('employee');
  });
  afterEach(() => {
    server.events.removeAllListeners();
    vi.restoreAllMocks();
  });

  it('AC-002.1 AC-002.3 AC-002.4 AC-002.5 AC-002.6 AC-002.9 AC-002.16 lists the server conversations newest first with the empty one open, loads every turn of a reopened one, sends its UUID with the follow-up, opens a single empty conversation, and replaces unavailable Wiki links (BUG-382)', async () => {
    const first = await askChatbot({ question: VPN });
    await askChatbot({ question: LEAVE, chatSessionId: first.chatSessionId });
    await askChatbot({ question: 'expense' });
    const sent: ChatbotAsk[] = [];
    server.events.on('request:start', async ({ request }) => {
      if (request.method === 'POST' && request.url.endsWith('/chatbot/answers'))
        sent.push((await request.clone().json()) as ChatbotAsk);
    });
    const view = await openChatbot();
    await screen.findByRole('button', { name: VPN }, { timeout: 5000 });

    expect(titles()).toEqual(['New conversation', 'expense', VPN]);
    expect(within(list()).getByRole('button', { name: 'New conversation' })).toHaveAttribute(
      'aria-current',
      'true',
    );
    expect(within(thread()).queryByRole('article')).not.toBeInTheDocument();
    expect(showMore()).not.toBeInTheDocument();

    await view.user.click(screen.getByRole('button', { name: VPN }));
    expect(screen.getByRole('button', { name: VPN })).toHaveAttribute('aria-current', 'true');
    await view.user.click(screen.getByRole('button', { name: VPN }));
    await loaded(/Install GlobalProtect/);
    expect(within(thread()).getByText(/Public holidays/)).toBeInTheDocument();
    expect(within(thread()).getAllByRole('list', { name: 'Citations' })).toHaveLength(2);
    expect(thread().textContent?.indexOf(VPN)).toBeLessThan(
      thread().textContent?.indexOf(LEAVE) ?? 0,
    );

    await ask(view, 'And on Mac?');
    expect(sent).toEqual([{ question: 'And on Mac?', chatSessionId: first.chatSessionId }]);
    await loaded('And on Mac?');
    expect(titles()).toEqual(['expense', VPN]);

    await view.user.click(newButton());
    await view.user.click(newButton());
    expect(titles()).toEqual(['New conversation', 'expense', VPN]);
    expect(within(thread()).queryByText(VPN)).not.toBeInTheDocument();

    await view.user.click(screen.getByRole('button', { name: 'expense' }));
    await loaded(msg('MSG110'));
    expect(within(thread()).queryByRole('link')).not.toBeInTheDocument();
  });

  it('AC-001.6 AC-002.2 AC-002.7 renders a successful answer while its conversation is refreshed, uses the first answer server id and title, and after a reload lists the server conversations with the empty one open and ignores old storage', async () => {
    const stored = '{"version":2,"conversations":[{"title":"Old local chat"}]}';
    sessionStorage.setItem(STORED_KEY, stored);
    const release = hold('get', '*/api/v1/chatbot/conversations/:id');
    const first = await openChatbot();
    await ask(first, VPN);
    await loaded(/Install GlobalProtect/);
    release();

    expect(titles()).toEqual([VPN]);
    const saved = (await listChatbotConversations()).content[0];
    expect(saved?.chatSessionId).toMatch(UUID);
    await loaded(VPN);
    expect(sessionStorage.getItem(STORED_KEY)).toBe(stored);
    first.unmount();

    const getItem = vi.spyOn(Storage.prototype, 'getItem');
    const setItem = vi.spyOn(Storage.prototype, 'setItem');
    await openChatbot();
    await screen.findByRole('button', { name: VPN }, { timeout: 5000 });
    expect(titles()).toEqual(['New conversation', VPN]);
    expect(within(thread()).queryByText(VPN)).not.toBeInTheDocument();
    expect(getItem).not.toHaveBeenCalledWith(STORED_KEY);
    expect(setItem.mock.calls.some(([key]) => key === STORED_KEY)).toBe(false);
  });

  it('AC-002.8 shows list loading, then MSG06 and Retry while a new question remains available, and retries a failed conversation (BUG-802)', async () => {
    const saved = await askChatbot({ question: VPN });
    let release = () => {};
    const waiting = new Promise<void>((resolve) => {
      release = resolve;
    });
    let fails = true;
    server.use(
      http.get('*/api/v1/chatbot/conversations', async ({ request }) => {
        await waiting;
        return fails ? problem(500) : getResponse(handlers, request);
      }),
    );
    const view = await openChatbot();
    expect(screen.getByRole('status', { name: 'Loading conversations' })).toBeInTheDocument();
    release();
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(newButton()).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Send' })).toBeEnabled();
    fails = false;
    // The kit ErrorState: the button is part of the alert.
    await view.user.click(within(screen.getByRole('alert')).getByRole('button', { name: 'Retry' }));
    await waitFor(() => expect(screen.queryByRole('alert')).not.toBeInTheDocument());

    // A 404 means the conversation is gone (BUG-389); any other failure offers Retry.
    const path = `*/api/v1/chatbot/conversations/${saved.chatSessionId}`;
    server.use(http.get(path, () => problem(500, 'MSG06')));
    await view.user.click(await screen.findByRole('button', { name: VPN }, { timeout: 5000 }));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG06'));
    server.use(http.get(path, ({ request }) => getResponse(handlers, request)));
    await view.user.click(within(screen.getByRole('alert')).getByRole('button', { name: 'Retry' }));
    await loaded(/Install GlobalProtect/);
    await view.user.click(newButton());
    await ask(view, LEAVE);
  });

  it('AC-002.12 AC-002.13 AC-002.14 asks MSG103 before deleting, keeps everything on Cancel and on a failed delete, ignores Cancel while the delete runs, removes the open and another conversation, and passes the UUID unchanged (BUG-809)', async () => {
    const answer = await askChatbot({ question: VPN });
    await askChatbot({ question: LEAVE });
    await askChatbot({ question: 'expense' });
    const requested: string[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.url.endsWith(`/conversations/${answer.chatSessionId}`))
        requested.push(`${request.method} ${new URL(request.url).pathname}`);
    });
    const view = await openChatbot();
    await screen.findByRole('button', { name: VPN }, { timeout: 5000 });

    await view.user.click(deleteButton(VPN));
    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG103', { title: VPN }));
    expect((await listChatbotConversations()).content).toHaveLength(3);
    await view.user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect((await listChatbotConversations()).content).toHaveLength(3);
    expect(titles()).toEqual(['New conversation', 'expense', LEAVE, VPN]);

    await view.user.click(screen.getByRole('button', { name: VPN }));
    await loaded(/Install GlobalProtect/);
    server.use(
      http.delete('*/api/v1/chatbot/conversations/:id', () => problem(404, 'MSG04'), {
        once: true,
      }),
    );
    await view.user.click(deleteButton(VPN));
    await view.user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(titles()).toEqual(['expense', LEAVE, VPN]);
    expect(within(thread()).getByText(VPN)).toBeInTheDocument();

    const release = hold('delete', '*/api/v1/chatbot/conversations/:id');
    const dialog = await screen.findByRole('dialog');
    // jsdom never ends the spinner's leave animation, so "loading" may prefix Delete (BUG-809).
    const retry = within(dialog).getByRole('button', { name: /Delete$/ });
    await waitFor(() => expect(retry).toBeEnabled());
    await view.user.click(retry);
    await waitFor(() => expect(requested.filter((r) => r.startsWith('DELETE'))).toHaveLength(2));
    await view.user.click(screen.getByRole('button', { name: 'Cancel' }));
    await view.user.keyboard('{Escape}');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    release();
    await waitFor(() => expect(titles()).toEqual(['New conversation', 'expense', LEAVE]));
    expect(within(thread()).queryByText(VPN)).not.toBeInTheDocument();
    expect(requested).toContain(`DELETE /api/v1/chatbot/conversations/${answer.chatSessionId}`);
    expect(requested).toContain(`GET /api/v1/chatbot/conversations/${answer.chatSessionId}`);

    await view.user.click(screen.getByRole('button', { name: LEAVE }));
    await loaded(/Public holidays/);
    await view.user.click(deleteButton('expense'));
    await view.user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: /Delete/ }),
    );
    await waitFor(() => expect(titles()).toEqual([LEAVE]));
    expect(within(thread()).getByText(LEAVE)).toBeInTheDocument();
  });

  it('AC-002.15 disables Delete, list and New conversation while an answer is pending, and a confirmed delete does nothing then', async () => {
    await askChatbot({ question: VPN });
    const release = hold('post', '*/api/v1/chatbot/answers');
    const deletes: string[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.method === 'DELETE') deletes.push(request.url);
    });
    const view = await openChatbot();
    await screen.findByRole('button', { name: VPN }, { timeout: 5000 });
    await view.user.click(deleteButton(VPN));
    const dialog = await screen.findByRole('dialog');

    await view.user.click(view.box);
    await view.user.paste(LEAVE);
    await view.user.keyboard('{Enter}');
    await screen.findByTestId('pending-answer');
    for (const button of within(list()).getAllByRole('button')) expect(button).toBeDisabled();
    expect(newButton()).toBeDisabled();
    await view.user.click(within(dialog).getByRole('button', { name: 'Delete' }));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(deletes).toHaveLength(0);

    release();
    await screen.findByRole('button', { name: LEAVE });
    await view.user.click(
      within(screen.getByRole('dialog')).getByRole('button', { name: 'Cancel' }),
    );
    await waitFor(() => expect(deleteButton(VPN)).toBeEnabled());
    expect(deletes).toHaveLength(0);
  });

  it('AC-013.4 leaves a conversation deleted elsewhere when a question gets 404 or when it is opened (BUG-389)', async () => {
    const view = await openChatbot();
    await ask(view, VPN);
    const saved = (await listChatbotConversations()).content[0];
    if (!saved) throw new Error('Missing saved conversation');
    const other = await askChatbot({ question: LEAVE });
    await deleteChatbotConversation(saved.chatSessionId);
    await view.user.click(view.box);
    await view.user.paste('expense');
    await view.user.keyboard('{Enter}');
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() => expect(view.box).toHaveValue('expense'));
    await waitFor(() => expect(titles()).toEqual(['New conversation', LEAVE]));
    expect(within(list()).getByRole('button', { name: 'New conversation' })).toHaveAttribute(
      'aria-current',
      'true',
    );
    await view.user.keyboard('{Enter}');
    await waitFor(() => expect(titles()).toEqual(['expense', LEAVE]));

    if (!other.chatSessionId) throw new Error('Missing conversation id');
    await deleteChatbotConversation(other.chatSessionId);
    await view.user.click(screen.getByRole('button', { name: LEAVE }));
    await waitFor(() => expect(titles()).toEqual(['New conversation', 'expense']));
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();
  });

  it('AC-002.3 AC-002.16 shows the 10 newest conversations, keeps the button and the rows when the next page fails, shows it as loading, appends the next page, and reloads the loaded pages after an ask and a delete (KAN-382)', async () => {
    for (let i = 0; i < 11; i++) await askChatbot({ question: `Q${String(i).padStart(2, '0')}` });
    const view = await openChatbot();
    await screen.findByRole('button', { name: 'Q10' }, { timeout: 5000 });
    expect(titles()).toHaveLength(11);
    expect(screen.queryByRole('button', { name: 'Q00' })).not.toBeInTheDocument();

    server.use(http.get('*/api/v1/chatbot/conversations', () => problem(500), { once: true }));
    await view.user.click(showMore() as HTMLElement);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(showMore()).toBeEnabled();
    expect(titles()).toHaveLength(11);
    expect(screen.queryByRole('button', { name: 'Retry' })).not.toBeInTheDocument();

    const release = hold('get', '*/api/v1/chatbot/conversations');
    await view.user.click(showMore() as HTMLElement);
    await waitFor(() => expect(showMore()).toHaveClass('ant-btn-loading'), { timeout: 5000 });
    release();
    await screen.findByRole('button', { name: 'Q00' }, { timeout: 5000 });
    expect(titles()).toEqual([
      'New conversation',
      ...Array.from({ length: 11 }, (_, i) => `Q${String(10 - i).padStart(2, '0')}`),
    ]);
    expect(showMore()).not.toBeInTheDocument();

    // P1: nothing is shown twice after an ask.
    await ask(view, VPN);
    await waitFor(() => expect(titles()).toHaveLength(12), { timeout: 5000 });
    expect(titles().slice(0, 2)).toEqual([VPN, 'Q10']);
    expect(new Set(titles()).size).toBe(12);
    expect(titles().at(-1)).toBe('Q00');

    // P2: no row is skipped after a delete.
    await view.user.click(deleteButton('Q10'));
    await view.user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );
    await waitFor(() => expect(titles()).toHaveLength(11), { timeout: 5000 });
    expect(titles()[1]).toBe('Q09');
    expect(titles().at(-1)).toBe('Q00');
    expect(new Set(titles()).size).toBe(11);
  });
});
