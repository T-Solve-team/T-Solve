/** Sign-up step 1: the work email (STORY-001). */
import { Alert, Button, Flex, Form, Input } from 'antd';
import { useState } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { useCheckSignupEmail, useRequestSignupCode } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { AppForm, FormField } from '@/shared/ui';
import { signupSession } from '../lib/signupSession';
import { reasonOf, retryAfter, TEXTS } from '../lib/texts';

type EmailValues = { email: string };

const LOOKS_LIKE_EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;

export function EmailPage() {
  const navigate = useNavigate();
  const notice = (useLocation().state as { notice?: string } | null)?.notice;
  const [form] = Form.useForm<EmailValues>();
  // The email last checked on blur (AC-001.4, AC-001.14), and whether its Google warning was accepted.
  const [checked, setChecked] = useState('');
  const [accepted, setAccepted] = useState(false);
  const [refusal, setRefusal] = useState<string | null>(null);
  const check = useCheckSignupEmail({ email: checked }, { query: { enabled: checked !== '' } });
  const request = useRequestSignupCode({ mutation: { meta: { handlesOwnErrors: true } } });
  // The check speaks only for the email it was made for: editing the email takes its answer away.
  const current = String(Form.useWatch('email', form) ?? '').trim();
  const answer = current === checked ? check.data : undefined;
  const freeMail = answer?.freeMail === true;
  const warn = answer?.mxNotGoogle === true && !accepted;

  function checkOnBlur() {
    // initialValues always set the field, so it holds a string.
    const email = String(form.getFieldValue('email')).trim();
    if (LOOKS_LIKE_EMAIL.test(email)) {
      setChecked(email);
      setAccepted(false);
    }
  }

  function send({ email }: EmailValues) {
    const address = email.trim();
    setRefusal(null);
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
      onFinish={send}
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
                <Button size="small" onClick={() => setAccepted(true)}>
                  Continue anyway
                </Button>
                <Button size="small" type="link" onClick={() => form.focusField('email')}>
                  Change the email
                </Button>
              </Flex>
            }
          />
        ) : (
          <Button type="primary" htmlType="submit" disabled={freeMail} loading={request.isPending}>
            Send code
          </Button>
        )}
      </Flex>
    </AppForm>
  );
}
