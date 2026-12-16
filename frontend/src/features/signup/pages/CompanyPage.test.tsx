import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { requestSignupCode, verifySignupCode } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { MOCK_CODE } from '../mocks/handlers';
import { TEXTS } from '../lib/texts';

const BASE = { host: 'tsolve.io.vn', role: null } as const;
const EMAIL = 'lan@globex.com';

/** A verification token for EMAIL, as the code step or the Verify link gives it. */
async function verifiedToken() {
  const { attemptId } = await requestSignupCode({ email: EMAIL });
  sessionStorage.setItem('signup.email', EMAIL);
  return (await verifySignupCode({ attemptId, code: MOCK_CODE })).verificationToken as string;
}

async function companyStep(path?: string) {
  const token = await verifiedToken();
  const view = renderApp(path ?? `/signup/company#token=${token}`, BASE);
  await screen.findByRole('textbox', { name: 'Company name' }, { timeout: 5000 });
  return { user: userEvent.setup(), token, ...view };
}

const company = () => screen.getByRole('textbox', { name: 'Company name' });
const site = () => screen.getByRole('textbox', { name: 'Site name' });

describe('CompanyPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-001.9 AC-001.15 AC-002.1 AC-002.2 AC-002.6 takes the link token, suggests the site name until edited and checks it live', async () => {
    const { user, token, router } = await companyStep();
    await waitFor(() => expect(router.state.location.hash).toBe(''));
    expect(sessionStorage.getItem('signup.token')).toBe(token);
    expect(screen.getByText(TEXTS.timeLeft)).toBeInTheDocument();
    expect(screen.getByText(TEXTS.siteFixed)).toBeInTheDocument();
    await user.type(company(), 'Công ty TNHH Globex');
    expect(site()).toHaveValue('globex');
    expect(await screen.findByText(msg('MSG125'))).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'globex-vn' }));
    expect(
      await screen.findByText('https://globex-vn.tsolve.io.vn is available'),
    ).toBeInTheDocument();
    await user.type(company(), ' Group');
    expect(site()).toHaveValue('globex-vn');
  });

  it('AC-002.3 AC-002.4 shows MSG126 and MSG139 without suggestions, and Checking… until a 429 has passed', async () => {
    server.use(
      http.get(
        '*/api/v1/signups/site-names/:name',
        () => problem(429, undefined, { params: { retryAfterSeconds: 1 } }),
        { once: true },
      ),
    );
    const { user } = await companyStep();
    await user.type(site(), 'admin');
    expect(await screen.findByText(TEXTS.checking)).toBeInTheDocument();
    expect(await screen.findByText(msg('MSG139'), {}, { timeout: 5000 })).toBeInTheDocument();
    await user.clear(site());
    await user.type(site(), '-bad');
    expect(await screen.findByText(msg('MSG126'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /-bad/ })).not.toBeInTheDocument();
  });

  it('AC-002.7 AC-002.13 sends the trimmed values and shows the done page with the email', async () => {
    const bodies: unknown[] = [];
    server.events.on('request:start', async ({ request }) => {
      if (request.method === 'POST' && new URL(request.url).pathname === '/api/v1/signups') {
        bodies.push(await request.clone().json());
      }
    });
    const { user, router } = await companyStep();
    await user.type(company(), '  Globex Việt Nam  ');
    await user.clear(site());
    await user.type(site(), 'globex-vn');
    await user.click(screen.getByRole('button', { name: 'Send sign-up' }));
    expect(await screen.findByText(TEXTS.done(EMAIL))).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup/done');
    expect(bodies).toEqual([{ companyName: 'Globex Việt Nam', siteName: 'globex-vn' }]);
    expect(sessionStorage.getItem('signup.token')).toBeNull();
    server.events.removeAllListeners();
  });

  it('AC-002.5 AC-002.10 AC-002.12 refuses a long name and keeps the values on every refusal of the submit', async () => {
    server.use(
      http.post(
        '*/api/v1/signups',
        () => problem(400, undefined, { params: { reason: 'COMPANY_NAME_TOO_LONG' } }),
        { once: true },
      ),
      http.post(
        '*/api/v1/signups',
        () => problem(409, 'MSG138', { fieldErrors: [{ field: 'email', code: 'MSG138' }] }),
        { once: true },
      ),
      http.post(
        '*/api/v1/signups',
        () => problem(409, undefined, { params: { reason: 'PROVISIONING' } }),
        { once: true },
      ),
      http.post(
        '*/api/v1/signups',
        () => problem(409, 'MSG125', { fieldErrors: [{ field: 'siteName', code: 'MSG125' }] }),
        { once: true },
      ),
      http.post('*/api/v1/signups', () => problem(500, 'MSG06'), { once: true }),
    );
    const { user } = await companyStep();
    const send = screen.getByRole('button', { name: 'Send sign-up' });
    await user.click(company());
    await user.paste('x'.repeat(201));
    await user.click(send);
    expect(await screen.findByText(TEXTS.companyTooLong)).toBeInTheDocument();
    await user.clear(company());
    // A free site name, so only the refused submit shows MSG125.
    await user.type(company(), 'Hooli');
    for (const shown of [
      TEXTS.companyTooLong,
      msg('MSG138'),
      TEXTS.provisioning,
      msg('MSG125'),
      msg('MSG06'),
    ]) {
      await user.click(send);
      expect(await screen.findByText(shown)).toBeInTheDocument();
      expect(company()).toHaveValue('Hooli');
    }
  });

  it('AC-002.4 AC-002.9 returns to the email step with the email filled in when the token is refused', async () => {
    const { user, router, unmount } = await companyStep();
    server.use(http.post('*/api/v1/signups', () => problem(401), { once: true }));
    await user.type(company(), 'Globex');
    await user.click(screen.getByRole('button', { name: 'Send sign-up' }));
    expect(await screen.findByText(TEXTS.verifyAgain)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup');
    expect(screen.getByRole('textbox', { name: 'Work email' })).toHaveValue(EMAIL);
    unmount();

    // The site-name check refuses a token of this tab that is no longer valid.
    sessionStorage.setItem('signup.token', 'token-gone');
    const again = renderApp('/signup/company', BASE);
    await userEvent
      .setup()
      .type(
        await screen.findByRole('textbox', { name: 'Site name' }, { timeout: 5000 }),
        'globex-vn',
      );
    expect(await screen.findByText(TEXTS.verifyAgain)).toBeInTheDocument();
    expect(again.router.state.location.pathname).toBe('/signup');
    again.unmount();

    sessionStorage.clear();
    const none = renderApp('/signup/company', BASE);
    await waitFor(() => expect(none.router.state.location.pathname).toBe('/signup'), {
      timeout: 5000,
    });
  });
});
