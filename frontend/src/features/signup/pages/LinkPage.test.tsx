import { screen, waitFor } from '@testing-library/react';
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

  it('AC-001.10 says why the link cannot be used and sends a new code from this tab, or shows the wait on 429', async () => {
    sessionStorage.setItem('signup.email', 'lan@globex.com');
    const first = await openLink('?reason=expired&email=l***@globex.com');
    expect(screen.getByText('This code has expired.')).toBeInTheDocument();
    await first.user.click(
      screen.getByRole('button', { name: 'Send a new code to l***@globex.com' }),
    );
    await waitFor(() => expect(first.router.state.location.pathname).toBe('/signup/code'));
    first.unmount();

    server.use(
      http.post('*/api/v1/signups/codes', () =>
        problem(429, undefined, { params: { retryAfterSeconds: 20 } }),
      ),
    );
    const second = await openLink('?reason=locked&email=l***@globex.com');
    await second.user.click(screen.getByRole('button', { name: /Send a new code/ }));
    expect(await screen.findByText(TEXTS.tooMany(20))).toBeInTheDocument();
    expect(second.router.state.location.pathname).toBe('/signup');
  });

  it('AC-001.10 AC-002.13 continues a used link on this browser, and starts over elsewhere or for an unknown link', async () => {
    sessionStorage.setItem('signup.token', 'token-kept');
    const used = await openLink('?reason=used&email=l***@globex.com');
    await used.user.click(screen.getByRole('button', { name: 'Continue sign-up' }));
    await waitFor(() => expect(used.router.state.location.pathname).toBe('/signup/company'));
    used.unmount();

    sessionStorage.clear();
    const elsewhere = await openLink('?reason=replaced&email=l***@globex.com');
    await elsewhere.user.click(screen.getByRole('button', { name: /Send a new code/ }));
    await waitFor(() => expect(elsewhere.router.state.location.pathname).toBe('/signup'));
    elsewhere.unmount();

    const unknown = await openLink('');
    expect(screen.getByText(TEXTS.linkInvalid)).toBeInTheDocument();
    await unknown.user.click(screen.getByRole('button', { name: 'Start sign-up' }));
    await waitFor(() => expect(unknown.router.state.location.pathname).toBe('/signup'));
    unknown.unmount();

    sessionStorage.setItem('signup.email', 'lan@globex.com');
    renderApp('/signup/done', BASE);
    expect(
      await screen.findByText(TEXTS.done('lan@globex.com'), {}, { timeout: 5000 }),
    ).toBeInTheDocument();
  });
});
