import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { renderApp } from '@/test/render';
import { TEXTS } from '../lib/texts';

const BASE = { host: 'tsolve.io.vn', role: null } as const;

async function openLink(query: string) {
  const view = renderApp(`/signup/link${query}`, BASE);
  await screen.findByRole('alert', {}, { timeout: 5000 });
  return { user: userEvent.setup(), ...view };
}

describe('LinkPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-001.10 names no email on the button when the link carries none (BUG-805)', async () => {
    await openLink('?reason=expired');
    expect(screen.getByRole('button', { name: 'Send a new code' })).toBeInTheDocument();
  });

  it('AC-001.10 AC-002.13 handles unusable links, resends or shows 429, continues in this browser and shows the done page', async () => {
    sessionStorage.setItem('signup.email', 'lan@globex.com');
    const { user, router } = await openLink('?reason=expired&email=l***@globex.com');
    expect(screen.getByText('This code has expired.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Send a new code to l***@globex.com' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/code'));

    server.use(
      http.post(
        '*/api/v1/signups/codes',
        () => problem(429, undefined, { params: { retryAfterSeconds: 20 } }),
        { once: true },
      ),
    );
    await act(async () => {
      await router.navigate('/signup/link?reason=locked&email=l***@globex.com');
    });
    await user.click(await screen.findByRole('button', { name: /Send a new code/ }));
    expect(await screen.findByText(TEXTS.tooMany(20))).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup');

    sessionStorage.setItem('signup.token', 'token-kept');
    await act(async () => {
      await router.navigate('/signup/link?reason=used&email=l***@globex.com');
    });
    await user.click(await screen.findByRole('button', { name: 'Continue sign-up' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/company'));

    sessionStorage.clear();
    await act(async () => {
      await router.navigate('/signup/link?reason=replaced&email=l***@globex.com');
    });
    await user.click(await screen.findByRole('button', { name: /Send a new code/ }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));

    await act(async () => {
      await router.navigate('/signup/link');
    });
    expect(await screen.findByText(TEXTS.linkInvalid)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Start sign-up' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));

    sessionStorage.setItem('signup.email', 'lan@globex.com');
    await act(async () => {
      await router.navigate('/signup/done');
    });
    expect(await screen.findByText(TEXTS.done('lan@globex.com'))).toBeInTheDocument();
  });
});
