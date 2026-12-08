import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { setDevUser } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

// A separate file gives session expiry its own global MSG07 dialog guard, and clicking OK resets it between tests.
describe('KnowledgeChatbotPage Jira issue, session expired', () => {
  beforeAll(async () => {
    await import('./KnowledgeChatbotPage');
  });

  async function expectSessionExpiredAndDismiss(user: ReturnType<typeof userEvent.setup>) {
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG07'));
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'OK' }));
  }

  it('AC-016.4 leaves a 401 on getChatbotIssueAccess to MSG07 without showing MSG06', async () => {
    const user = userEvent.setup();
    server.use(http.get('*/api/v1/chatbot/issue-access', () => problem(401)));

    renderApp('/chatbot', { role: 'EMPLOYEE' });
    await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });

    await expectSessionExpiredAndDismiss(user);
  });

  it('AC-016.6 leaves a 401 on draftChatbotIssue to MSG07 without showing MSG06', async () => {
    const user = userEvent.setup();
    renderApp('/chatbot', { role: 'EMPLOYEE' });
    const box = await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });

    await user.click(box);
    await user.paste('Who won the football match yesterday?');
    await user.keyboard('{Enter}');
    const button = await screen.findByRole('button', { name: 'Create issue' });
    setDevUser(null);
    server.use(http.post('*/api/v1/chatbot/answers/:answerId/issue-draft', () => problem(401)));

    await user.click(button);

    await expectSessionExpiredAndDismiss(user);
  });

  it('AC-016.9 leaves a 401 on createChatbotIssue to MSG07 without showing MSG06', async () => {
    const user = userEvent.setup();
    renderApp('/chatbot', { role: 'EMPLOYEE' });
    const box = await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });

    await user.click(box);
    await user.paste('Who won the football match yesterday?');
    await user.keyboard('{Enter}');
    await user.click(await screen.findByRole('button', { name: 'Create issue' }));
    const card = await screen.findByRole('region', { name: 'Create Jira issue' });
    setDevUser(null);
    server.use(http.post('*/api/v1/chatbot/answers/:answerId/jira-issue', () => problem(401)));

    await user.click(within(card).getByRole('button', { name: 'Create in Jira' }));

    await waitFor(() => expect(screen.getByRole('dialog')).toHaveTextContent(msg('MSG07')));
    await expectSessionExpiredAndDismiss(user);
  });
});
