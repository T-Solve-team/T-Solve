import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderApp } from '@/test/render';

describe('AppShell', () => {
  it('AC-004.6 opens the same menu in a drawer and closes it when a page is chosen', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/wiki', { role: 'EMPLOYEE' });
    await screen.findByRole('heading', { level: 1, name: 'Wiki Home' }, { timeout: 5000 });
    await user.click(screen.getByRole('button', { name: 'Open menu' }));
    const drawer = await screen.findByRole('dialog', { name: 'Menu' });
    const items = within(drawer).getAllByRole('menuitem');
    expect(items.map((item) => item.textContent)).toEqual([
      'Knowledge Chatbot',
      'Wiki',
      'Issue Assist',
    ]);

    await user.click(within(drawer).getByRole('link', { name: 'Issue Assist' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/issue-assist'));
    await waitFor(() => expect(document.querySelector('.ant-drawer-open')).toBeNull());
  });

  it('AC-004.7 lets a keyboard user skip the menu, without a hash in the address', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/wiki', { role: 'EMPLOYEE' });
    await screen.findByRole('heading', { level: 1, name: 'Wiki Home' }, { timeout: 5000 });
    await user.tab();
    const skip = screen.getByRole('link', { name: 'Skip to content' });
    expect(skip).toHaveFocus();
    await user.keyboard('{Enter}');
    expect(screen.getByRole('main')).toHaveFocus();
    expect(router.state.location.hash).toBe('');
  });

  it('AC-004.8 moves a lost focus to the new page title, and leaves a kept one alone', async () => {
    const { router } = renderApp('/wiki', { role: 'EMPLOYEE' });
    await screen.findByRole('heading', { level: 1, name: 'Wiki Home' }, { timeout: 5000 });
    await act(() => router.navigate('/issue-assist'));
    const title = await screen.findByRole('heading', { level: 1, name: 'Issue Assist' });
    expect(title).toHaveFocus();

    const menuLink = screen.getByRole('link', { name: 'Wiki' });
    act(() => menuLink.focus());
    await act(() => router.navigate('/wiki'));
    await screen.findByRole('heading', { level: 1, name: 'Wiki Home' });
    expect(menuLink).toHaveFocus();
  });
});
