import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MemoryRouter } from 'react-router';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { resetSession, setDevUser, type DevUserId } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp, renderWithProviders } from '@/test/render';
import { LandingRedirect } from './guards';

/** `/me` answers this fixture user with a Workspace that has no company information yet (UC-10). */
function workspaceNotSetUp(user: DevUserId) {
  server.use(
    http.get('*/api/v1/me', () =>
      HttpResponse.json({ ...MOCK_USERS[user], workspaceReady: false }),
    ),
  );
}

const heading = (name: string) =>
  // The first findBy also loads the lazy page module: give it more time (guideline 10 §6).
  screen.findByRole('heading', { level: 1, name }, { timeout: 5000 });

describe('guards', () => {
  it('deniesJiraMappingWithoutAdmin_AC_012_9', async () => {
    const { router } = renderApp('/users/jira-mapping', { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/users/jira-mapping');
    expect(screen.queryByRole('heading', { name: 'Jira project roles' })).not.toBeInTheDocument();
  });

  it('AC-002.1 AC-002.2 opens a screen when the user has any of its roles and shows 403 with MSG08 in place when they have none', async () => {
    const { router } = renderApp('/solutions', { user: 'admin-tr' });
    expect(await heading('Solutions')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/solutions');

    await act(async () => {
      await router.navigate('/wiki/upload');
    });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/wiki/upload');
  });
});

describe('Workspace Setup', () => {
  it('AC-003.2 sends an Admin from "/" and "/users" to Workspace Setup, keeps My Profile (including trailing slash and other case, BUG-005), 404 and /dev/kit', async () => {
    workspaceNotSetUp('admin-tr');
    const { router } = renderApp('/', { user: 'admin-tr' });
    expect(await heading('Workspace Setup')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/workspace-setup');

    await act(async () => {
      await router.navigate('/users');
    });
    expect(await heading('Workspace Setup')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/workspace-setup');

    for (const profilePath of ['/profile', '/profile/', '/Profile']) {
      await act(async () => {
        await router.navigate(profilePath);
      });
      expect(await heading('My Profile')).toBeInTheDocument();
      expect(router.state.location.pathname).toBe(profilePath);
    }

    await act(async () => {
      await router.navigate('/no-such-screen');
    });
    expect(
      await screen.findByText('This page does not exist.', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/no-such-screen');

    await act(async () => {
      await router.navigate('/dev/kit');
    });
    expect(await heading('Kit (dev only)')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/dev/kit');
  });

  it('AC-003.3 does not redirect a user without the Admin role while the Workspace is not set up', async () => {
    workspaceNotSetUp('tr');
    const { router } = renderApp('/', { user: 'tr' });
    expect(await heading('Solutions')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/solutions');
  });

  it('AC-003.4 shows the session error page on protected and guest routes when /me fails, retries on Try again, and renders nothing for LandingRedirect when signed out', async () => {
    const user = userEvent.setup();
    server.use(http.get('*/api/v1/me', () => problem(500)));
    const first = renderApp('/users', { user: 'admin' });
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(first.router.state.location.pathname).toBe('/users');
    first.unmount();

    const guest = renderApp('/login', { role: null });
    expect(await screen.findByText(msg('MSG06'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(guest.router.state.location.pathname).toBe('/login');
    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(
      await screen.findByRole('button', { name: /sign in with google/i }, { timeout: 5000 }),
    ).toBeInTheDocument();
    guest.unmount();

    const { container, queryClient } = renderWithProviders(
      <MemoryRouter>
        <LandingRedirect />
      </MemoryRouter>,
      { role: null },
    );
    await waitFor(() => expect(queryClient.isFetching()).toBe(0));
    expect(container).toHaveTextContent(/^$/);
  });
});

describe('landing page in the app', () => {
  it('AC-003.1 sends each role combination from "/" to its landing page', async () => {
    const cases = [
      ['admin', '/users', 'User List'],
      ['pm', '/review', 'Review'],
      ['km', '/wiki', 'Wiki Home'],
      ['tr', '/solutions', 'Solutions'],
      ['employee', '/chatbot', 'Knowledge Chatbot'],
      ['pm-km', '/review', 'Review'],
    ] as const;

    const { router, queryClient } = renderApp('/', { user: cases[0][0] });
    for (const [index, [user, path, title]] of cases.entries()) {
      if (index > 0) {
        await act(async () => {
          setDevUser(user);
          await resetSession(queryClient);
          await router.navigate('/');
        });
      }
      expect(await heading(title)).toBeInTheDocument();
      await waitFor(() => expect(router.state.location.pathname).toBe(path));
    }
  });
});
