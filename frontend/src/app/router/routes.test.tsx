import { screen, waitFor } from '@testing-library/react';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

describe('routing and access', () => {
  it.each([
    ['ADMIN', '/users', 'User List'],
    ['PROJECT_MANAGER', '/review', 'Review'],
    ['TICKET_RESOLVER', '/solutions', 'Solutions'],
  ] as const)(
    'AC-003.1 sends %s from "/" to their landing page (BUG-002)',
    async (role, path, title) => {
      const { router } = renderApp('/', { role });
      // The first findBy also loads the lazy page module: give it more time (guideline 10 §6).
      expect(
        await screen.findByRole('heading', { level: 1, name: title }, { timeout: 5000 }),
      ).toBeInTheDocument();
      expect(router.state.location.pathname).toBe(path);
    },
  );

  it('AC-002.2 shows 403 with MSG08 when the role may not open the screen, keeping the URL', async () => {
    const { router } = renderApp('/review-queue', { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/review-queue');
  });

  it('AC-002.3 sends a signed-out user to Login with a returnTo link', async () => {
    const { router } = renderApp('/tickets/42', { role: null });
    await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(router.state.location.search).toBe(`?returnTo=${encodeURIComponent('/tickets/42')}`);
  });

  it('AC-002.4 sends a signed-in user away from Login to their landing page', async () => {
    const { router } = renderApp('/login', { role: 'TICKET_RESOLVER' });
    await waitFor(() => expect(router.state.location.pathname).toBe('/solutions'));
  });

  it.each([null, 'TICKET_RESOLVER'] as const)(
    'AC-002.6 opens a public screen for %s outside the AppShell, with no redirect',
    async (role) => {
      const { router } = renderApp('/answer/mock-solved-token', { role });
      expect(
        await screen.findByRole('heading', { level: 1 }, { timeout: 5000 }),
      ).toBeInTheDocument();
      expect(screen.queryByRole('menu', { name: 'Main menu' })).toBeNull();
      expect(router.state.location.pathname).toBe('/answer/mock-solved-token');
    },
  );

  it('AC-005.5 shows 404 for an unknown path', async () => {
    renderApp('/no-such-screen');
    expect(await screen.findByText('This page does not exist.')).toBeInTheDocument();
  });

  it("AC-004.3 shows the user's menu and highlights the list of a detail screen", async () => {
    renderApp('/wiki/documents/42', { role: 'TICKET_RESOLVER' });
    const menu = await screen.findByRole('menu', { name: 'Main menu' });
    const items = await waitFor(() => {
      const found = menu.querySelectorAll('[role="menuitem"]');
      expect(found).toHaveLength(5);
      return found;
    });
    expect([...items].map((item) => item.textContent)).toEqual([
      'Solutions',
      'Knowledge gaps',
      'Issue Assist',
      'Knowledge Chatbot',
      'Wiki',
    ]);
    expect(menu.querySelector('.ant-menu-item-selected')?.textContent).toBe('Wiki');
  });
});
