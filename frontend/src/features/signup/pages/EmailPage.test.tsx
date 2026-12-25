import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { onTestFinished } from 'vitest';
import { server } from '@/mocks/server';
import type { SignupCodeRequest, SignupEmailCheck } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { TEXTS } from '../lib/texts';

const BASE = { host: 'tsolve.io.vn', role: null } as const;

async function open(path = '/signup') {
  const user = userEvent.setup();
  const view = renderApp(path, BASE);
  const email = await screen.findByRole('textbox', { name: 'Work email' }, { timeout: 5000 });
  return { user, email, ...view };
}

function recordCodeRequests() {
  const emails: Promise<string>[] = [];
  const onRequest = ({ request }: { request: Request }) => {
    const path = new URL(request.url).pathname;
    if (request.method === 'POST' && path === '/api/v1/signups/codes') {
      const body = request.clone().json();
      emails.push(body.then((data: SignupCodeRequest) => data.email));
    }
  };
  server.events.on('request:start', onRequest);
  onTestFinished(() => {
    server.events.removeListener('request:start', onRequest);
  });
  return emails;
}

describe('EmailPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-011.6 AC-001.1 AC-001.4 AC-001.14 serves only landing and sign-up on base domain, checks free-mail and non-Google domains, and sends a code', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/users', BASE);
    expect(
      await screen.findByText('This page does not exist.', {}, { timeout: 5000 }),
    ).toBeInTheDocument();

    await act(async () => {
      await router.navigate('/signup');
    });
    const email = await screen.findByRole('textbox', { name: 'Work email' }, { timeout: 5000 });
    expect(router.state.location.pathname).toBe('/signup');

    await user.click(email);
    await user.paste('lan@gmail.com');
    await user.tab();
    expect(await screen.findByText(TEXTS.freeMail)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send code' })).toBeDisabled();

    // Submitting without blurring also checks and refuses free-mail addresses.
    await user.clear(email);
    await user.paste('lan@yahoo.com');
    await waitFor(() => expect(screen.queryByText(TEXTS.freeMail)).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Send code' })).toBeEnabled();
    await user.keyboard('{Enter}');
    expect(await screen.findByText(TEXTS.freeMail)).toBeInTheDocument();

    await user.clear(email);
    await user.paste('lan@fpt.com');
    await user.tab();
    expect(await screen.findByText(TEXTS.notGoogle)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Send code' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Change the email' }));
    expect(email).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Continue anyway' }));
    expect(screen.getByRole('button', { name: 'Send code' })).toBeEnabled();

    await user.clear(email);
    await user.paste('lan@globex.com');
    await user.tab();
    await user.click(screen.getByRole('button', { name: 'Send code' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/code'));
    expect(await screen.findByText(TEXTS.codeSent('l***@globex.com'))).toBeInTheDocument();
  });

  it.each([{ how: 'a click' }, { how: 'Enter' }])(
    'AC-001.14 shows the Google warning before any code is requested when the email is sent with $how (BUG-506)',
    async ({ how }) => {
      const emails = recordCodeRequests();
      const { user, email, router } = await open();
      await user.click(email);
      await user.paste('lan@fpt.com');
      if (how === 'Enter') await user.keyboard('{Enter}');
      else await user.click(screen.getByRole('button', { name: 'Send code' }));
      await waitFor(() => {
        expect(emails).toHaveLength(0);
        expect(screen.getByText(TEXTS.notGoogle)).toBeInTheDocument();
      });

      await user.click(screen.getByRole('button', { name: 'Continue anyway' }));
      await user.click(email);
      await user.click(screen.getByRole('button', { name: 'Send code' }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/signup/code'));
      expect(await Promise.all(emails)).toEqual(['lan@fpt.com']);
    },
  );

  it.each([{ when: 'before' }, { when: 'after' }])(
    'AC-001.14 sends the code only to the new address when submitted $when the first check answers (BUG-506)',
    async ({ when }) => {
      let received = false;
      let release: () => void = () => undefined;
      const held = new Promise<void>((resolve) => {
        release = resolve;
      });
      onTestFinished(() => release());
      server.use(
        http.get(
          '*/api/v1/signups/email-checks',
          async () => {
            received = true;
            await held;
            return HttpResponse.json<SignupEmailCheck>({ freeMail: false, mxNotGoogle: false });
          },
          { once: true },
        ),
      );
      const emails = recordCodeRequests();
      const { user, email, router, queryClient } = await open();
      await user.click(email);
      await user.paste('lan@initech.com');
      await user.keyboard('{Enter}');
      await waitFor(() => expect(received).toBe(true));
      await user.clear(email);
      await user.paste('lan@globex.com');
      if (when === 'after') {
        release();
        await waitFor(() => expect(queryClient.isFetching()).toBe(0));
      }
      await user.click(screen.getByRole('button', { name: /Send code/ }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/signup/code'));
      expect(await Promise.all(emails)).toEqual(['lan@globex.com']);
    },
  );

  it('AC-001.3 AC-001.4 AC-001.5 AC-001.19 lets a code be asked for when the check fails, and shows the free-mail refusal, field error, MSG06 and the wait after too many codes', async () => {
    server.use(
      http.get('*/api/v1/signups/email-checks', () =>
        problem(429, undefined, { params: { retryAfterSeconds: 30 } }),
      ),
      http.post(
        '*/api/v1/signups/codes',
        () => problem(422, undefined, { params: { reason: 'FREE_MAIL' } }),
        { once: true },
      ),
      http.post(
        '*/api/v1/signups/codes',
        () => problem(400, 'MSG03', { fieldErrors: [{ field: 'email', code: 'MSG03' }] }),
        { once: true },
      ),
      http.post('*/api/v1/signups/codes', () => problem(500, 'MSG06'), { once: true }),
      http.post('*/api/v1/signups/codes', () =>
        problem(429, undefined, { params: { retryAfterSeconds: 45 } }),
      ),
    );
    const { user, email } = await open();
    await user.click(email);
    await user.tab(); // left empty: nothing to check yet
    await user.click(email);
    await user.paste('lan@fpt.com');
    await user.tab(); // the check answers 429: no warning, the code can be asked for
    expect(screen.queryByText(TEXTS.notGoogle)).not.toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send code' });
    await user.click(send);
    expect(await screen.findByText(TEXTS.freeMail)).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(msg('MSG03'))).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(TEXTS.tooMany(45))).toBeInTheDocument();
  });
});
