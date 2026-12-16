import { Button, Flex, Typography } from 'antd';
import { useEffect } from 'react';
import { useCheckSignupSiteName, type ApiError } from '@/shared/api';
import { env } from '@/shared/config/env';
import { msg, type MsgCode } from '@/shared/messages';
import { tokenHeaders } from '../lib/signupSession';
import { retryAfter, TEXTS } from '../lib/texts';

type SiteNameStatusProps = {
  /** The site name as typed, already debounced; empty shows nothing. */
  name: string;
  token: string;
  /** A suggestion was picked (AC-002.3). */
  onPick: (name: string) => void;
  /** The verification token is no longer valid (AC-002.4). */
  onExpired: () => void;
};

/**
 * The live answer of the site-name check (AC-002.2–AC-002.4): "Checking…" while it runs or waits after a 429,
 * the preview when available, or the refusal with up to three suggestions.
 */
export function SiteNameStatus({ name, token, onPick, onExpired }: SiteNameStatusProps) {
  const check = useCheckSignupSiteName(name, {
    query: {
      enabled: name !== '',
      retry: (_count, error: ApiError) => error.status === 429,
      retryDelay: (_count, error: ApiError) => retryAfter(error) * 1000,
    },
    request: tokenHeaders(token),
  });
  const expired = check.error?.status === 401;
  useEffect(() => {
    if (expired) onExpired();
  }, [expired, onExpired]);

  if (name === '' || expired) return null;
  if (!check.data || check.isFetching) {
    return <Typography.Text type="secondary">{TEXTS.checking}</Typography.Text>;
  }
  if (check.data.available) {
    return (
      <Typography.Text type="success">
        https://{name}.{env.baseDomain} is available
      </Typography.Text>
    );
  }
  return (
    <Flex vertical gap="small" align="start">
      <Typography.Text type="danger">{msg(check.data.code as MsgCode)}</Typography.Text>
      {check.data.suggestions.length > 0 && (
        <Flex gap="small" wrap>
          {check.data.suggestions.map((suggestion) => (
            <Button key={suggestion} size="small" onClick={() => onPick(suggestion)}>
              {suggestion}
            </Button>
          ))}
        </Flex>
      )}
    </Flex>
  );
}
