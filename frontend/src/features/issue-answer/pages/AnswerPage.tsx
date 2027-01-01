/**
 * The Reporter's answer page (tracker STORY-017, design "Web answer page"): a Solved or Not solved link shows the Issue
 * and records the answer only when the Reporter confirms it, so a link opened by mistake or by a mail scanner changes
 * nothing; Not solved may then add a one-line reason (AC-017.3).
 */
import { Alert, Button, Flex, Form, Input, Typography } from 'antd';
import { useRef } from 'react';
import { useParams } from 'react-router';
import {
  useAddIssueAnswerReason,
  useAnswerIssue,
  useGetIssueAnswer,
  type IssueAnswerPreview,
  type IssueAnswerView,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import {
  AppForm,
  ErrorState,
  FormField,
  LoadingState,
  SectionCard,
  SignedOutPage,
} from '@/shared/ui';
import { REASON_MAX, TEXTS } from '../lib/texts';
import styles from './AnswerPage.module.css';

type ReasonValues = { text?: string };

export default function AnswerPage() {
  const { token = '' } = useParams();
  const link = useGetIssueAnswer(token);
  const answer = useAnswerIssue({ mutation: { meta: { handlesOwnErrors: true } } });
  // A double click must not send twice: the second reply would say "You already answered".
  const sending = useRef(false);

  function confirm() {
    if (sending.current) return;
    sending.current = true;
    answer.mutate({ token }, { onSettled: () => (sending.current = false) });
  }

  return (
    <SignedOutPage product="T-Solve">
      <Flex component="main" justify="center" align="flex-start" className={styles.page}>
        <div className={styles.card}>
          <SectionCard bodyClassName={styles.cardBody}>
            <div aria-live="polite">
              {answer.isSuccess ? (
                <AnswerResult view={answer.data} token={token} />
              ) : link.isPending ? (
                <>
                  <h1 className={styles.hidden}>T-Solve</h1>
                  <LoadingState />
                </>
              ) : link.isError && link.error.status === 404 ? (
                <Alert
                  type="error"
                  showIcon
                  title={<h1 className={styles.errorTitle}>{TEXTS.invalidLink}</h1>}
                />
              ) : link.isError ? (
                <>
                  <h1 className={styles.hidden}>T-Solve</h1>
                  <ErrorState onRetry={() => void link.refetch()} />
                </>
              ) : link.data.confirmable ? (
                <Flex vertical gap="middle" align="start">
                  <Confirmation link={link.data} />
                  <Button type="primary" size="large" loading={answer.isPending} onClick={confirm}>
                    {link.data.answer === 'SOLVED' ? TEXTS.solvedButton : TEXTS.notSolvedButton}
                  </Button>
                  {answer.isError && (
                    <Flex vertical gap="small" className={styles.stretch}>
                      <Alert type="error" showIcon title={msg('MSG06')} />
                      {answer.error.status === 503 && (
                        <Typography.Text>{TEXTS.tryLater}</Typography.Text>
                      )}
                    </Flex>
                  )}
                </Flex>
              ) : (
                <AnswerResult
                  view={{ ...link.data, recorded: false, closed: false }}
                  token={token}
                />
              )}
            </div>
          </SectionCard>
        </div>
      </Flex>
    </SignedOutPage>
  );
}

function IssueHeading({ issue }: { issue: Pick<IssueAnswerView, 'issueKey' | 'summary'> }) {
  return (
    <Typography.Title level={1} className={styles.issue}>
      <span className={styles.nowrap}>{issue.issueKey}</span>
      {issue.summary ? ` · ${issue.summary}` : ''}
    </Typography.Title>
  );
}

function Confirmation({ link }: { link: IssueAnswerPreview }) {
  return (
    <Flex vertical gap="small" className={styles.stretch}>
      <IssueHeading issue={link} />
      <Typography.Text>
        {link.answer === 'SOLVED' ? TEXTS.confirmSolved : TEXTS.confirmNotSolved}
      </Typography.Text>
    </Flex>
  );
}

function AnswerResult({ view, token }: { view: IssueAnswerView; token: string }) {
  const heading = <IssueHeading issue={view} />;
  if (!view.recorded) {
    return (
      <Flex vertical gap="small">
        {heading}
        <Typography.Text>
          {view.answer ? TEXTS.already(view.answer) : TEXTS.expiredLink}
        </Typography.Text>
        {view.reasonAllowed && <ReasonForm token={token} />}
      </Flex>
    );
  }
  return (
    <Flex vertical gap="small">
      {heading}
      {view.answer === 'SOLVED' ? (
        <>
          <Typography.Text>{view.closed ? TEXTS.solved : TEXTS.solvedNotClosed}</Typography.Text>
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
    const trimmed = text?.trim();
    if (!trimmed) return;
    reason.mutate(
      { token, data: { text: trimmed } },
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
        rules={[rules.maxLength('Reason', REASON_MAX)]}
      >
        <Input count={{ show: true, max: REASON_MAX }} />
      </FormField>
      <Button type="primary" htmlType="submit" loading={reason.isPending}>
        Send
      </Button>
    </AppForm>
  );
}
