/**
 * The Reporter's answer page (tracker STORY-017, design "Web answer page"): opening a Solved or Not solved link
 * records the answer once; Not solved may then add a one-line reason (AC-017.3).
 */
import { Alert, Button, Flex, Form, Input, Typography } from 'antd';
import { useEffect, useRef } from 'react';
import { useParams } from 'react-router';
import { useAddIssueAnswerReason, useAnswerIssue, type IssueAnswerView } from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { AppForm, FormField, LoadingState, SectionCard } from '@/shared/ui';
import { REASON_MAX, TEXTS } from '../lib/texts';
import styles from './AnswerPage.module.css';

type ReasonValues = { text: string };

export default function AnswerPage() {
  const { token = '' } = useParams();
  const answer = useAnswerIssue({ mutation: { meta: { handlesOwnErrors: true } } });
  const { mutate } = answer;
  // The answer is recorded once per opening, also under StrictMode's double effect (AC-017.1, AC-017.2).
  const sent = useRef(false);
  useEffect(() => {
    if (sent.current) return;
    sent.current = true;
    mutate({ token });
  }, [mutate, token]);

  return (
    <Flex justify="center" className={styles.page}>
      <div className={styles.card}>
        <SectionCard>
          {answer.isSuccess ? (
            <AnswerResult view={answer.data} token={token} />
          ) : answer.isError ? (
            <Flex vertical gap="small">
              <Alert type="error" showIcon title={msg('MSG06')} />
              {answer.error.status === 503 && <Typography.Text>{TEXTS.tryLater}</Typography.Text>}
            </Flex>
          ) : (
            <LoadingState />
          )}
        </SectionCard>
      </div>
    </Flex>
  );
}

function AnswerResult({ view, token }: { view: IssueAnswerView; token: string }) {
  const heading = (
    <Typography.Title level={1}>
      {view.issueKey}
      {view.summary ? ` · ${view.summary}` : ''}
    </Typography.Title>
  );
  if (!view.recorded) {
    return (
      <Flex vertical gap="small">
        {heading}
        {view.answer ? (
          <Typography.Text>{TEXTS.already(view.answer)}</Typography.Text>
        ) : (
          <Alert type="error" showIcon title={msg('MSG06')} />
        )}
        {view.reasonAllowed && <ReasonForm token={token} />}
      </Flex>
    );
  }
  return (
    <Flex vertical gap="small">
      {heading}
      {view.answer === 'SOLVED' ? (
        <>
          <Typography.Text>{TEXTS.solved}</Typography.Text>
          <Typography.Text>{TEXTS.reopen}</Typography.Text>
        </>
      ) : (
        <>
          <Typography.Text>{TEXTS.notSolved}</Typography.Text>
          {view.reasonAllowed && <ReasonForm token={token} />}
        </>
      )}
    </Flex>
  );
}

/** The optional one-line reason after Not solved (AC-017.3): sent once, then a thank-you. */
function ReasonForm({ token }: { token: string }) {
  const [form] = Form.useForm<ReasonValues>();
  const reason = useAddIssueAnswerReason({ mutation: { meta: { handlesOwnErrors: true } } });

  if (reason.isSuccess) return <Typography.Text>{TEXTS.reasonSent}</Typography.Text>;

  function send({ text }: ReasonValues) {
    reason.mutate(
      { token, data: { text: text.trim() } },
      {
        onError: (error) => {
          if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
        },
      },
    );
  }

  return (
    <AppForm<ReasonValues> form={form} requiredMark={false} onFinish={send}>
      <FormField<ReasonValues>
        name="text"
        label={TEXTS.reasonLabel}
        rules={[rules.required('Reason'), rules.maxLength('Reason', REASON_MAX)]}
      >
        <Input count={{ show: true, max: REASON_MAX }} />
      </FormField>
      <Button type="primary" htmlType="submit" loading={reason.isPending}>
        Send
      </Button>
    </AppForm>
  );
}
