/** Sign-up step 2: the 6-digit code, the Verify link on another device, Resend (STORY-001). */
import { Alert, Button, Flex, Input, Typography } from 'antd';
import { useState } from 'react';
import { Link, Navigate, useNavigate } from 'react-router';
import {
  useGetSignupAttempt,
  useRequestSignupCode,
  useVerifySignupCode,
  type SignupVerified,
} from '@/shared/api';
import { msg } from '@/shared/messages';
import { ExistingWorkspace } from '../components/ExistingWorkspace';
import { useCountdown } from '../hooks/useCountdown';
import { signupSession, type SignupAttempt } from '../lib/signupSession';
import { REASONS, reasonOf, retryAfter, TEXTS } from '../lib/texts';

/** SIGNUP_CODE_RESEND_SECONDS default (AC-001.5): the backend refuses an earlier resend anyway. */
const RESEND_SECONDS = 60;
/** AC-001.11: the code step asks every 3 seconds whether the email was verified elsewhere. */
const POLL_MS = 3000;

export function CodePage() {
  const stored = signupSession.attempt();
  return stored ? <CodeStep initial={stored} /> : <Navigate to="/signup" replace />;
}

/** "Resend code", usable once RESEND_SECONDS have passed since this code was sent (AC-001.13). */
function ResendButton({ loading, onClick }: { loading: boolean; onClick: () => void }) {
  const left = useCountdown(RESEND_SECONDS);
  return (
    <Button disabled={left > 0} loading={loading} onClick={onClick}>
      {left > 0 ? `Resend code in ${left} s` : 'Resend code'}
    </Button>
  );
}

function CodeStep({ initial }: { initial: SignupAttempt }) {
  const navigate = useNavigate();
  const [attempt, setAttempt] = useState(initial);
  const [code, setCode] = useState('');
  const [message, setMessage] = useState<string | null>(null);
  const [existing, setExisting] = useState<string | null>(null);
  const verify = useVerifySignupCode({ mutation: { meta: { handlesOwnErrors: true } } });
  const resend = useRequestSignupCode({ mutation: { meta: { handlesOwnErrors: true } } });
  const poll = useGetSignupAttempt(attempt.attemptId, {
    query: { refetchInterval: (query) => (query.state.data?.verified ? false : POLL_MS) },
  });

  /** A verified email goes on to the company step, or stops at its existing Workspace (AC-001.12). */
  function proceed(result: SignupVerified) {
    if (result.existingWorkspaceSite) setExisting(result.existingWorkspaceSite);
    else void navigate('/signup/company', { state: { token: result.verificationToken } });
  }

  // Verified on another device (AC-001.11): the poll answers what the verify would have.
  const elsewhere = poll.data?.verified ? poll.data : null;
  const site = existing ?? elsewhere?.existingWorkspaceSite;
  if (site) return <ExistingWorkspace site={site} />;
  if (elsewhere)
    return <Navigate to="/signup/company" replace state={{ token: elsewhere.verificationToken }} />;

  function submit(value: string) {
    setCode(value);
    setMessage(null);
    verify.mutate(
      { data: { attemptId: attempt.attemptId, code: value } },
      {
        onSuccess: proceed,
        onError: (error) => {
          const reason = reasonOf(error);
          const tries =
            reason === 'WRONG_CODE' ? ` ${String(error.params.triesLeft)} tries left.` : '';
          // A reason the page does not know (or no reason, e.g. a 500) is shown as MSG06.
          setMessage(`${REASONS[reason] ?? msg('MSG06')}${tries}`);
          setCode('');
        },
      },
    );
  }

  function sendAgain() {
    setMessage(null);
    resend.mutate(
      { data: { email: signupSession.email() } },
      {
        onSuccess: (sent) => {
          signupSession.setAttempt(sent);
          setAttempt(sent);
        },
        onError: (error) => setMessage(TEXTS.tooMany(retryAfter(error))),
      },
    );
  }

  return (
    <Flex vertical gap="middle">
      <Typography.Title level={2}>Check your email</Typography.Title>
      <Typography.Text>{TEXTS.codeSent(attempt.maskedEmail)}</Typography.Text>
      <Input.OTP
        aria-label="Code"
        length={6}
        value={code}
        disabled={verify.isPending}
        formatter={(value) => value.replace(/\D/g, '')}
        onChange={submit}
      />
      {message && <Alert type="error" showIcon title={message} />}
      <Flex gap="middle" align="center" wrap>
        {/* A new attempt mounts a new button, which counts down again. */}
        <ResendButton key={attempt.attemptId} loading={resend.isPending} onClick={sendAgain} />
        <Link to="/signup">Change the email</Link>
      </Flex>
    </Flex>
  );
}
