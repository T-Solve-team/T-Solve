import { screen } from '@testing-library/react';
import { renderApp } from '@/test/render';
import conversationStyles from '../components/Conversation.module.css';
import conversationCss from '../components/Conversation.module.css?raw';
import questionCss from '../components/QuestionBox.module.css?raw';
import styles from './KnowledgeChatbotPage.module.css';
import pageCss from './KnowledgeChatbotPage.module.css?raw';

/** 12.1 look and layout (KAN-684). jsdom applies no CSS Module: each test pins the element and the rule it carries. */
async function openChatbot() {
  renderApp('/chatbot', { role: 'EMPLOYEE' });
  await screen.findByRole('textbox', { name: 'Question' }, { timeout: 5000 });
  return {
    thread: screen.getByRole('region', { name: 'Conversation' }),
    list: screen.getByRole('complementary', { name: 'Conversations' }),
  };
}

describe('KnowledgeChatbotPage look and layout', () => {
  it('draws the frame with the navy line of the other screens (BUG-705)', async () => {
    const { thread } = await openChatbot();
    expect(thread.parentElement).toHaveClass(styles.page ?? 'missing');
    expect(pageCss).toMatch(
      /\.page \{[^}]*border: var\(--ant-line-width\) solid var\(--ant-color-border\);/,
    );
  });

  it('draws a square-cornered question box and Send button (BUG-706)', async () => {
    await openChatbot();
    const send = screen.getByRole('button', { name: 'Send' });
    expect(send).not.toHaveClass('ant-btn-circle');
    expect(questionCss).toMatch(/\.row \{[^}]*border-radius: var\(--ant-border-radius\);/);
  });

  it('writes "Ask the Knowledge Chatbot" in the heading font (BUG-707)', async () => {
    await openChatbot();
    const heading = screen.getByRole('heading', { name: 'Ask the Knowledge Chatbot' });
    expect(heading.parentElement).toHaveClass(conversationStyles.intro ?? 'missing');
    expect(conversationCss).toMatch(/\.intro h2 \{[^}]*font-family: var\(--font-heading\);/);
  });

  it('puts the question box before the conversation list, in reading order too (BUG-708)', async () => {
    const { thread, list } = await openChatbot();
    expect(thread.compareDocumentPosition(list) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(pageCss).toMatch(/\.page > section \{[^}]*grid-area: 1 \/ 2;/);
    expect(pageCss).toMatch(/\.page > aside \{[^}]*grid-area: 1 \/ 1;/);
  });

  it('keeps the pressed citation marker solid while it is hovered', () => {
    expect(conversationCss).toMatch(
      /\.marker\[aria-pressed='true'\]:not\(:disabled\):hover \{[^}]*background: var\(--ant-color-primary\);\s*color: var\(--ant-color-text-light-solid\);/,
    );
  });
});
