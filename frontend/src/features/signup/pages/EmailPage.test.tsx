import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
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

describe('EmailPage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-011.6 AC-001.1 serves only the landing page and the sign-up on the base domain and sends a code to a work email', async () => {
    const other = renderApp('/users', BASE);
    expect(
      await screen.findByText('This page does not exist.', {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    other.unmount();
    const { user, email, router } = await open('/signup');
    expect(router.state.location.pathname).toBe('/signup');
    await user.type(email, 'lan@globex.com');
    await user.tab();
    await user.click(screen.getByRole('button', { name: 'Send code' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/code'));
    expect(await screen.findByText(TEXTS.codeSent('l***@globex.com'))).toBeInTheDocument();
  });

  it('AC-001.4 refuses a free-mail address as soon as the field is left, and when the server says so', async () => {
    server.use(
      http.post('*/api/v1/signups/codes', () =>
        problem(422, undefined, { params: { reason: 'FREE_MAIL' } }),
      ),
    );
    const { user, email } = await open();
    await user.type(email, 'lan@gmail.com');
    await user.tab();
    expect(await screen.findByText(TEXTS.freeMail)).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Send code' })).toBeDisabled();
    await user.clear(email);
    await user.type(email, 'lan@company.vn');
    await waitFor(() => expect(screen.queryByText(TEXTS.freeMail)).not.toBeInTheDocument());
    expect(screen.getByRole('button', { name: 'Send code' })).toBeEnabled();
    await user.tab();
    await user.click(screen.getByRole('button', { name: 'Send code' }));
    expect(await screen.findByText(TEXTS.freeMail)).toBeInTheDocument();
  });

  it('AC-001.14 warns before any code when the email is not on Google, and lets the visitor change it or go on', async () => {
    const { user, email } = await open();
    await user.type(email, 'lan@fpt.com');
    await user.tab();
    expect(await screen.findByText(TEXTS.notGoogle)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Send code' })).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Change the email' }));
    expect(email).toHaveFocus();
    await user.click(screen.getByRole('button', { name: 'Continue anyway' }));
    expect(screen.getByRole('button', { name: 'Send code' })).toBeEnabled();
  });

  it('AC-001.3 AC-001.5 AC-001.19 lets a code be asked for without the check, and shows the server field error, MSG06 and the wait after too many codes', async () => {
    server.use(
      http.get('*/api/v1/signups/email-checks', () =>
        problem(429, undefined, { params: { retryAfterSeconds: 30 } }),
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
    await user.type(email, 'lan@fpt.com');
    await user.tab(); // the check answers 429: no warning, the code can be asked for
    expect(screen.queryByText(TEXTS.notGoogle)).not.toBeInTheDocument();
    const send = screen.getByRole('button', { name: 'Send code' });
    await user.click(send);
    expect(await screen.findByText(msg('MSG03'))).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await user.click(send);
    expect(await screen.findByText(TEXTS.tooMany(45))).toBeInTheDocument();
  });
});
