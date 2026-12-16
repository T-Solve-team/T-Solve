/** Sign-up step 3: company name and site name, then submit (STORY-002). */
import { Alert, Button, Flex, Form, Input, Typography } from 'antd';
import { useCallback, useEffect, useState } from 'react';
import { Navigate, useLocation, useNavigate } from 'react-router';
import { useSubmitSignup } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { AppForm, FormField } from '@/shared/ui';
import { SiteNameStatus } from '../components/SiteNameStatus';
import { useDebounced } from '../hooks/useDebounced';
import { signupSession, tokenHeaders } from '../lib/signupSession';
import { suggestSiteName } from '../lib/suggestSiteName';
import { reasonOf, TEXTS } from '../lib/texts';

type CompanyValues = { companyName: string; siteName: string };

const COMPANY_MAX = 200;

/** The token of a Verify link (`#token=…`, AC-001.9), of the code step, or of this tab. */
function tokenOf(hash: string, state: unknown): string | null {
  const fromLink = new URLSearchParams(hash.slice(1)).get('token');
  return fromLink ?? (state as { token?: string } | null)?.token ?? signupSession.token();
}

export function CompanyPage() {
  const location = useLocation();
  const { hash, pathname } = location;
  const state: unknown = location.state;
  const navigate = useNavigate();
  const token = tokenOf(hash, state);
  // Keep the token in this tab only and take it out of the address (spec, Interface Contracts).
  useEffect(() => {
    if (token) signupSession.setToken(token);
    if (hash) void navigate(pathname, { replace: true });
  }, [token, hash, pathname, navigate]);
  return token ? <CompanyForm token={token} /> : <Navigate to="/signup" replace />;
}

function CompanyForm({ token }: { token: string }) {
  const navigate = useNavigate();
  const [form] = Form.useForm<CompanyValues>();
  // AC-002.1: the site name follows the company name until the visitor edits it.
  const [edited, setEdited] = useState(false);
  const [refusal, setRefusal] = useState<string | null>(null);
  const siteName = Form.useWatch('siteName', form) ?? '';
  const checkedName = useDebounced(siteName.trim(), 300);
  const submit = useSubmitSignup({
    mutation: { meta: { handlesOwnErrors: true } },
    request: tokenHeaders(token),
  });

  const expired = useCallback(() => {
    signupSession.clearToken();
    void navigate('/signup', { state: { notice: TEXTS.verifyAgain } });
  }, [navigate]);

  function pick(name: string) {
    setEdited(true);
    form.setFieldValue('siteName', name);
  }

  function send(values: CompanyValues) {
    setRefusal(null);
    submit.mutate(
      { data: { companyName: values.companyName.trim(), siteName: values.siteName.trim() } },
      {
        onSuccess: ({ email }) => {
          signupSession.clearToken();
          void navigate('/signup/done', { state: { email } });
        },
        onError: (error) => {
          const reason = reasonOf(error);
          if (error.status === 401) expired();
          else if (reason === 'PROVISIONING') setRefusal(TEXTS.provisioning);
          else if (reason === 'COMPANY_NAME_TOO_LONG')
            form.setFields([{ name: 'companyName', errors: [TEXTS.companyTooLong] }]);
          else if (error.fieldErrors.some((field) => field.field === 'email'))
            setRefusal(msg('MSG138'));
          else if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <AppForm<CompanyValues>
      form={form}
      onFinish={send}
      onValuesChange={(changed: Partial<CompanyValues>) => {
        if (changed.siteName !== undefined) setEdited(true);
        else if (changed.companyName !== undefined && !edited)
          form.setFieldValue('siteName', suggestSiteName(changed.companyName));
      }}
    >
      <Flex vertical gap="middle">
        <Typography.Text type="secondary">{TEXTS.timeLeft}</Typography.Text>
        <FormField<CompanyValues>
          name="companyName"
          label="Company name"
          rules={[
            rules.required('Company name'),
            {
              // Runs after the required rule passed (validateFirst), so there is a value.
              validator: (_rule, value: string) =>
                value.trim().length > COMPANY_MAX
                  ? Promise.reject(new Error(TEXTS.companyTooLong))
                  : Promise.resolve(),
            },
          ]}
        >
          <Input />
        </FormField>
        <FormField<CompanyValues>
          name="siteName"
          label="Site name"
          rules={[rules.required('Site name')]}
          extra={TEXTS.siteFixed}
        >
          <Input maxLength={63} />
        </FormField>
        <SiteNameStatus name={checkedName} token={token} onPick={pick} onExpired={expired} />
        {refusal && <Alert type="error" showIcon title={refusal} />}
        <Button type="primary" htmlType="submit" loading={submit.isPending}>
          Send sign-up
        </Button>
      </Flex>
    </AppForm>
  );
}
