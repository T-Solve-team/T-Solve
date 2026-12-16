/** Sign-up step 4: waiting for approval (AC-002.13). */
import { Typography } from 'antd';
import { useLocation } from 'react-router';
import { signupSession } from '../lib/signupSession';
import { TEXTS } from '../lib/texts';

export function DonePage() {
  const email = (useLocation().state as { email?: string } | null)?.email ?? signupSession.email();
  return <Typography.Text>{TEXTS.done(email)}</Typography.Text>;
}
