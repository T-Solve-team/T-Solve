import { act, screen, waitFor } from '@testing-library/react';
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

/** Requests a code for `email` and stores it in this tab as the email step does. */
async function storeAttempt(email = 'lan@globex.com') {
  const sent = await requestSignupCode({ email });
  sessionStorage.setItem('signup.email', email);
  sessionStorage.setItem('signup.attempt', JSON.stringify(sent));
  return sent;
}

/** A code sent to `email` in this tab, as the email step leaves it. */
async function codeStep(email = 'lan@globex.com') {
  const sent = await storeAttempt(email);
  const view = renderApp('/signup/code', BASE);
  await screen.findByText(TEXTS.codeSent(sent.maskedEmail), {}, { timeout: 5000 });
  return { user: userEvent.setup(), sent, ...view };
}

async function enter(user: ReturnType<typeof userEvent.setup>, code: string) {
  await user.click(screen.getByRole('textbox', { name: 'OTP Input 1' }));
  await user.paste(code);
}

describe('CodePage', () => {
  beforeEach(() => sessionStorage.clear());

  it('AC-001.6 AC-001.11 AC-001.12 AC-001.13 redirects without an attempt, verifies a six-digit code and stops at an existing Workspace', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/signup/code', BASE);
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup'), { timeout: 5000 });

    const sent = await storeAttempt('lan@globex.com');
    await act(async () => {
      await router.navigate('/signup/code');
    });
    await screen.findByText(TEXTS.codeSent(sent.maskedEmail));
    await enter(user, MOCK_CODE);
    await waitFor(() => expect(router.state.location.pathname).toBe('/signup/company'));

    const existing = await storeAttempt('an@acme.com');
    await act(async () => {
      await router.navigate('/signup/code');
    });
    await screen.findByText(TEXTS.codeSent(existing.maskedEmail));
    await enter(user, MOCK_CODE);
    expect(
      await screen.findByText(TEXTS.existing('https://acme.tsolve.io.vn')),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Open Workspace' })).toHaveAttribute(
      'href',
      'https://acme.tsolve.io.vn',
    );
  });

  it('AC-001.7 AC-001.8 shows tries left, stays locked at the fifth wrong code, handles expired attempts and shows MSG06 on failure', async () => {
    const { user, router } = await codeStep();
    for (const left of [4, 3, 2, 1]) {
      await enter(user, '000000');
      expect(
        await screen.findByText(`The code is not correct. ${left} tries left.`),
      ).toBeInTheDocument();
    }
    await enter(user, '000000');
    expect(
      await screen.findByText('Too many wrong codes. Request a new code.'),
    ).toBeInTheDocument();

    server.use(
      http.post('*/api/v1/signups/codes/verify', () => problem(500, 'MSG06'), { once: true }),
    );
    await enter(user, MOCK_CODE);
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();

    // Even the right code stays locked once five wrong tries were recorded (AC-001.8).
    await enter(user, MOCK_CODE);
    expect(
      await screen.findByText('Too many wrong codes. Request a new code.'),
    ).toBeInTheDocument();

    sessionStorage.setItem(
      'signup.attempt',
      JSON.stringify({ attemptId: 'attempt-expired', maskedEmail: 'e***@globex.com' }),
    );
    await act(async () => {
      await router.navigate('/signup');
    });
    await act(async () => {
      await router.navigate('/signup/code');
    });
    await screen.findByText(TEXTS.codeSent('e***@globex.com'));
    await enter(user, MOCK_CODE);
    expect(await screen.findByText('This code has expired.')).toBeInTheDocument();
  });

  it('AC-001.5 AC-001.11 AC-001.13 resends a code after 60 seconds, shows the wait on 429 and moves on when verified on another device', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true });
    try {
      const { user, router } = await codeStep();
      expect(screen.getByRole('button', { name: /Resend code in \d+ s/ })).toBeDisabled();
      await act(async () => {
        await vi.advanceTimersByTimeAsync(60_000);
      });
      await user.click(screen.getByRole('button', { name: 'Resend code' }));
      expect(await screen.findByRole('button', { name: /Resend code in \d+ s/ })).toBeDisabled();
      server.use(
        http.post(
          '*/api/v1/signups/codes',
          () => problem(429, undefined, { params: { retryAfterSeconds: 30 } }),
          { once: true },
        ),
      );
      await act(async () => {
        await vi.advanceTimersByTimeAsync(60_000);
      });
      await user.click(screen.getByRole('button', { name: 'Resend code' }));
      expect(await screen.findByText(TEXTS.tooMany(30))).toBeInTheDocument();

      const raw = sessionStorage.getItem('signup.attempt');
      if (!raw) throw new Error('Expected resent signup attempt');
      const current = JSON.parse(raw) as { attemptId: string };
      await verifySignupCode({ attemptId: current.attemptId, code: MOCK_CODE });
      await act(async () => {
        await vi.advanceTimersByTimeAsync(3_000);
      });
      await waitFor(() => expect(router.state.location.pathname).toBe('/signup/company'));
    } finally {
      vi.useRealTimers();
    }
  });
});
