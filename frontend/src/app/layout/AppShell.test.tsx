import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderApp } from '@/test/render';
import shellCss from './AppShell.module.css?raw';

describe('AppShell', () => {
  it('shows a long page title in full instead of cutting it off (BUG-688)', async () => {
    renderApp('/dashboard', { role: 'ADMIN' });
    const title = await screen.findByRole(
      'heading',
      { level: 1, name: 'Knowledge Dashboard' },
      { timeout: 5000 },
    );
    expect(title).not.toHaveClass('ant-typography-ellipsis');
  });

  // jsdom has no layout, so this reads the style sheet.
  it('keeps a two-line title inside the 72 px header on a phone (BUG-689)', () => {
    const phone = shellCss.slice(shellCss.indexOf('@media (max-width: 575px)'));
    const title = /\.title\.title \{\s*font-size: (\d+)px;\s*line-height: ([\d.]+);/.exec(phone);
    expect(2 * Number(title?.[1]) * Number(title?.[2])).toBeLessThan(72);
  });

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

    await act(() => router.navigate(-1));
    await screen.findByRole('heading', { level: 1, name: 'Wiki Home' });
    expect(document.querySelector('.ant-drawer-open')).toBeNull();

    // The item of the page already shown navigates nowhere, but the menu still goes away.
    await user.click(screen.getByRole('button', { name: 'Open menu' }));
    const again = await screen.findByRole('dialog', { name: 'Menu' });
    await user.click(within(again).getByRole('link', { name: 'Wiki' }));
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
    expect(document.getElementById('main-content')).toHaveFocus();
    expect(screen.getByRole('main')).toContainElement(document.getElementById('main-content'));
    expect(router.state.location.hash).toBe('');
  });

  it('AC-004.7 AC-004.8 keeps the skip link first after the start page led on to the landing page', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/', { role: 'EMPLOYEE' });
    await screen.findByRole('heading', { level: 1, name: 'Knowledge Chatbot' }, { timeout: 5000 });
    expect(router.state.location.pathname).toBe('/chatbot');
    expect(screen.getByRole('heading', { level: 1 })).not.toHaveFocus();
    await user.tab();
    expect(screen.getByRole('link', { name: 'Skip to content' })).toHaveFocus();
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
