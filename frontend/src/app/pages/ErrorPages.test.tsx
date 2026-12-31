import { screen } from '@testing-library/react';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const slow = { timeout: 5000 };

describe('error pages', () => {
  it('AC-002.2 shows the 403 page in place with a link to the start page (BUG-819)', async () => {
    const { router } = renderApp('/users', { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG08'), {}, slow)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/users');
    expect(screen.getByRole('link', { name: 'Go to the start page' })).toHaveAttribute('href', '/');
  });

  it.each([
    ['/nothing-here', 'This page does not exist.'],
    ['/users', msg('MSG08')],
  ])('draws no picture on %s (BUG-770)', async (path, text) => {
    renderApp(path, { role: 'EMPLOYEE' });
    const message = await screen.findByText(text, {}, slow);
    expect(message.closest('.ant-result')?.querySelector('svg')).toBeNull();
  });
});
