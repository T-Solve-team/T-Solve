import { screen } from '@testing-library/react';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const slow = { timeout: 5000 };

describe('error pages', () => {
  it.each([
    ['/nothing-here', 'This page does not exist.'],
    ['/users', msg('MSG08')],
  ])('draws no picture on %s (BUG-770)', async (path, text) => {
    renderApp(path, { role: 'EMPLOYEE' });
    const message = await screen.findByText(text, {}, slow);
    expect(message.closest('.ant-result')?.querySelector('svg')).toBeNull();
  });
});
