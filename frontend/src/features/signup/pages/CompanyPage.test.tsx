import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { requestSignupCode, verifySignupCode, type SignupSiteNameCheck } from '@/shared/api';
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

async function fill(user: ReturnType<typeof userEvent.setup>, input: HTMLElement, value: string) {
  await user.clear(input);
  await user.click(input);
  await user.paste(value);
}

const company = () => screen.getByRole('textbox', { name: 'Company name' });
const site = () => screen.getByRole('textbox', { name: 'Site name' });

describe('CompanyPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-001.9 AC-001.15 AC-002.1 AC-002.2 AC-002.6 AC-002.7 AC-002.13 takes the link token, suggests and checks the site name live, and submits trimmed values to the done page', async () => {
    const bodies: unknown[] = [];
    const onRequest = async ({ request }: { request: Request }) => {
      if (request.method === 'POST' && new URL(request.url).pathname === '/api/v1/signups') {
        bodies.push(await request.clone().json());
      }
    };
    server.events.on('request:start', onRequest);
    try {
      const { user, token, router } = await companyStep();
      await waitFor(() => expect(router.state.location.hash).toBe(''));
      expect(sessionStorage.getItem('signup.token')).toBe(token);
      expect(screen.getByText(TEXTS.timeLeft)).toBeInTheDocument();
      expect(screen.getByText(TEXTS.siteFixed)).toBeInTheDocument();

      await fill(user, company(), 'Công ty TNHH Globex');
      expect(site()).toHaveValue('globex');
      expect(await screen.findByText(msg('MSG125'))).toBeInTheDocument();
      await user.click(screen.getByRole('button', { name: 'globex-vn' }));
      expect(
        await screen.findByText('https://globex-vn.tsolve.io.vn is available'),
      ).toBeInTheDocument();
      await user.type(company(), ' Group');
      expect(site()).toHaveValue('globex-vn');

      await fill(user, company(), '  Globex Việt Nam  ');
      await user.click(screen.getByRole('button', { name: 'Send sign-up' }));
      expect(await screen.findByText(TEXTS.done(EMAIL))).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/signup/done');
      expect(bodies).toEqual([{ companyName: 'Globex Việt Nam', siteName: 'globex-vn' }]);
      expect(sessionStorage.getItem('signup.token')).toBeNull();
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-002.3 AC-002.4 AC-002.5 shows reserved, invalid and 429 site-name checks and refuses a long name', async () => {
    server.use(
      http.get(
        '*/api/v1/signups/site-names/:name',
        () => problem(429, undefined, { params: { retryAfterSeconds: 1 } }),
        { once: true },
      ),
    );
    const { user } = await companyStep();
    await fill(user, site(), 'admin');
    expect(await screen.findByText(TEXTS.checking)).toBeInTheDocument();
    expect(await screen.findByText(msg('MSG139'), {}, { timeout: 5000 })).toBeInTheDocument();
    await fill(user, site(), '-bad');
    expect(await screen.findByText(msg('MSG126'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /-bad/ })).not.toBeInTheDocument();

    const send = screen.getByRole('button', { name: 'Send sign-up' });
    await fill(user, company(), 'x'.repeat(201));
    await user.click(send);
    expect(await screen.findByText(TEXTS.companyTooLong)).toBeInTheDocument();
  });

  it('AC-002.10 AC-002.12 keeps the values on every submit refusal', async () => {
    // Simulate a site name that looked available during check but is taken by submit (AC-002.10).
    server.use(
      http.get('*/api/v1/signups/site-names/acme', () =>
        HttpResponse.json<SignupSiteNameCheck>({ available: true, code: null, suggestions: [] }),
      ),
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
      http.post('*/api/v1/signups', () => problem(500, 'MSG06'), { once: true }),
    );
    const { user } = await companyStep();
    const send = screen.getByRole('button', { name: 'Send sign-up' });
    await fill(user, company(), 'Hooli');
    await fill(user, site(), 'acme');
    expect(await screen.findByText('https://acme.tsolve.io.vn is available')).toBeInTheDocument();

    // The 5th click hits the real mock POST /api/v1/signups handler, which rejects taken "acme" with 409 MSG125.
    for (const shown of [
      TEXTS.companyTooLong,
      msg('MSG138'),
      TEXTS.provisioning,
      msg('MSG06'),
      msg('MSG125'),
    ]) {
      await user.click(send);
      expect(await screen.findByText(shown)).toBeInTheDocument();
      expect(company()).toHaveValue('Hooli');
    }
  });

  it('AC-002.4 AC-002.9 returns to the email step with the email filled in when the token is refused or missing', async () => {
    sessionStorage.setItem('signup.email', EMAIL);
    sessionStorage.setItem('signup.token', 'token-gone');
    server.use(
      http.get('*/api/v1/signups/site-names/:name', () =>
        HttpResponse.json<SignupSiteNameCheck>({ available: true, code: null, suggestions: [] }),
      ),
    );
    const user = userEvent.setup();
    const { router } = renderApp('/signup/company', BASE);
    await screen.findByRole('textbox', { name: 'Company name' }, { timeout: 5000 });
    await fill(user, company(), 'Globex');
    await user.click(screen.getByRole('button', { name: 'Send sign-up' }));
    expect(await screen.findByText(TEXTS.verifyAgain)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup');
    expect(screen.getByRole('textbox', { name: 'Work email' })).toHaveValue(EMAIL);

    // The site-name check refuses a token of this tab that is no longer valid.
    server.resetHandlers();
    sessionStorage.setItem('signup.token', 'token-gone');
    await act(async () => {
      await router.navigate('/signup/company');
    });
    await fill(user, await screen.findByRole('textbox', { name: 'Site name' }), 'globex-vn');
    expect(await screen.findByText(TEXTS.verifyAgain)).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup');

    sessionStorage.clear();
    await act(async () => {
      await router.navigate('/signup/company');
    });
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'));
  });
});
