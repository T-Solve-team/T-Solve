/** Sign-up step 1: the work email (STORY-001). */
import { Alert, Button, Flex, Form, Input } from 'antd';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router';
import {
  getCheckSignupEmailQueryOptions,
  isApiError,
  useCheckSignupEmail,
  useRequestSignupCode,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { AppForm, FormField } from '@/shared/ui';
import { signupSession } from '../lib/signupSession';
import { reasonOf, retryAfter, TEXTS } from '../lib/texts';

type EmailValues = { email: string };

const LOOKS_LIKE_EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function EmailPage() {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const notice = (useLocation().state as { notice?: string } | null)?.notice;
  const [form] = Form.useForm<EmailValues>();
  // The email last checked (AC-001.4, AC-001.14) and the one whose Google warning was accepted.
  const [checked, setChecked] = useState('');
  const [accepted, setAccepted] = useState('');
  const [sending, setSending] = useState('');
  const [refusal, setRefusal] = useState<string | null>(null);
  const check = useCheckSignupEmail({ email: checked }, { query: { enabled: checked !== '' } });
  const request = useRequestSignupCode({ mutation: { meta: { handlesOwnErrors: true } } });
  // The check speaks only for the email it was made for: editing the email takes its answer away.
  const current = String(Form.useWatch('email', form) ?? '').trim();
  const answer = current === checked ? check.data : undefined;
  const freeMail = answer?.freeMail === true;
  const warn = answer?.mxNotGoogle === true && accepted !== current;

  function fieldEmail() {
    // initialValues always set the field, so it holds a string.
    return String(form.getFieldValue('email')).trim();
  }

  function checkOnBlur() {
    const email = fieldEmail();
    if (LOOKS_LIKE_EMAIL.test(email)) setChecked(email);
  }

  async function send({ email }: EmailValues) {
    const address = email.trim();
    if (sending === address || request.isPending) return;
    setRefusal(null);
    setChecked(address);
    setSending(address);
    try {
      const result = await queryClient.fetchQuery(
        getCheckSignupEmailQueryOptions({ email: address }),
      );
      if (result.freeMail || (result.mxNotGoogle && accepted !== address)) return;
    } catch (error) {
      // API failures allow a code request (AC-001.19), but cancellation stops it.
      if (!isApiError(error)) return;
    } finally {
      setSending((pending) => (pending === address ? '' : pending));
    }
    if (fieldEmail() !== address) return;
    request.mutate(
      { data: { email: address } },
      {
        onSuccess: (sent) => {
          signupSession.setEmail(address);
          signupSession.setAttempt(sent);
          void navigate('/signup/code');
        },
        onError: (error) => {
          if (error.status === 429) setRefusal(TEXTS.tooMany(retryAfter(error)));
          else if (reasonOf(error) === 'FREE_MAIL')
            form.setFields([{ name: 'email', errors: [TEXTS.freeMail] }]);
          else if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <AppForm<EmailValues>
      form={form}
      initialValues={{ email: signupSession.email() }}
      onFinish={(values) => void send(values)}
    >
      <Flex vertical gap="middle">
        {notice && <Alert type="info" showIcon title={notice} />}
        <FormField<EmailValues>
          name="email"
          label="Work email"
          rules={[rules.required('Work email'), rules.email()]}
          validateStatus={freeMail ? 'error' : undefined}
          help={freeMail ? TEXTS.freeMail : undefined}
        >
          <Input type="email" autoComplete="email" onBlur={checkOnBlur} />
        </FormField>
        {refusal && <Alert type="error" showIcon title={refusal} />}
        {warn ? (
          <Alert
            type="warning"
            showIcon
            title={TEXTS.notGoogle}
            action={
              <Flex vertical gap="small">
                <Button size="small" onClick={() => setAccepted(current)}>
                  Continue anyway
                </Button>
                <Button size="small" type="link" onClick={() => form.focusField('email')}>
                  Change the email
                </Button>
              </Flex>
            }
          />
        ) : (
          <Button
            type="primary"
            htmlType="submit"
            disabled={freeMail}
            loading={(sending !== '' && sending === current) || request.isPending}
          >
            Send code
          </Button>
        )}
      </Flex>
    </AppForm>
  );
}
