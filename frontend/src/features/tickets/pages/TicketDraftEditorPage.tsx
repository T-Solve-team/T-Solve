/**
 * Draft editor for Update Solution (STORY-013, AC-013.13, AC-013.14, T8); also opens a new version sent back by
 * Request Changes, with MSG64 and without Abandon (AC-013.18, AC-013.19, D58).
 */
import { ArrowLeftOutlined } from '@ant-design/icons';
import { useQueryClient } from '@tanstack/react-query';
import { Alert, Button, DatePicker, Flex, Form, Input, Typography, type FormInstance } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useEffect, useRef, useState } from 'react';
import { Link, Navigate, useNavigate, useParams } from 'react-router';
import {
  getGetReviewTicketDetailQueryKey,
  getGetTicketsQueryKey,
  isUnauthorizedError,
  type ApiError,
  type ReviewTicketDetail,
  type TicketDraftRequest,
  useAbandonSolutionUpdateDraft,
  useGetReviewTicketDetail,
  useSaveSolutionUpdateDraft,
  useSubmitSolutionUpdateDraft,
} from '@/shared/api';
import { useSession } from '@/shared/auth';
import { rules } from '@/shared/forms';
import { APP_TIME_ZONE, formatDateTime } from '@/shared/lib';
import { msg, showMessage } from '@/shared/messages';
import { paths } from '@/shared/routing';
import {
  AppForm,
  ConfirmDialog,
  EmptyState,
  ErrorState,
  FormField,
  LoadingState,
  SectionCard,
  StatusTag,
  UnsavedChangesGuard,
} from '@/shared/ui';
import { changesRequestedText, isSentBackVersion } from '../sent-back-version';
import styles from './TicketDraftEditorPage.module.css';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const DATE_FORMAT = 'DD/MM/YYYY';
const TITLE_MAX = 200;
const DESCRIPTION_MAX = 10000;
const SOLUTION_MAX = 10000;

const SOLUTION_SECTIONS = [
  ['Symptoms', 'symptoms', false],
  ['Root cause', 'rootCause', true],
  ['Resolution steps', 'resolutionSteps', true],
  ['Workaround', 'workaround', false],
  ['Scope', 'scope', false],
] as const;

type DraftValues = Omit<TicketDraftRequest, 'resolvedDate'> & {
  resolvedDate?: Dayjs | null;
};

const isFuture = (date: Dayjs) =>
  date.format('YYYY-MM-DD') > dayjs().tz(APP_TIME_ZONE).format('YYYY-MM-DD');

function codePoints(value: string | undefined): number {
  return value ? [...value].length : 0;
}

function toDraftValues(ticket: ReviewTicketDetail): DraftValues {
  const resolved = ticket.resolvedDate ? dayjs(ticket.resolvedDate) : null;
  return {
    title: ticket.title,
    description: ticket.description,
    resolvedDate: resolved?.isValid() ? resolved : null,
    symptoms: ticket.solution.symptoms ?? '',
    rootCause: ticket.solution.rootCause ?? '',
    resolutionSteps: ticket.solution.resolutionSteps ?? '',
    workaround: ticket.solution.workaround ?? '',
    scope: ticket.solution.scope ?? '',
  };
}

function toDraftRequest(values: DraftValues): TicketDraftRequest {
  return {
    title: values.title,
    description: values.description,
    ...(values.resolvedDate ? { resolvedDate: values.resolvedDate.format('YYYY-MM-DD') } : {}),
    symptoms: values.symptoms,
    rootCause: values.rootCause,
    resolutionSteps: values.resolutionSteps,
    workaround: values.workaround,
    scope: values.scope,
  };
}

function applyDraftFieldErrors(form: FormInstance<DraftValues>, error: ApiError): string[] {
  const byField = new Map<string, string[]>();
  const unhandled: string[] = [];
  const fields = form.getFieldsValue();
  for (const fieldError of error.fieldErrors) {
    const name = fieldError.field === 'solution' ? 'rootCause' : fieldError.field;
    const message = msg(fieldError.code, fieldError.params);
    if (Object.hasOwn(fields, name)) {
      byField.set(name, [...(byField.get(name) ?? []), message]);
    } else {
      unhandled.push(message);
    }
  }
  form.setFields(
    [...byField].map(([name, errors]) => ({ name: name as keyof DraftValues, errors })),
  );
  return unhandled;
}

export function TicketDraftEditorPage() {
  const { ticketId = '' } = useParams();
  const validId = UUID_PATTERN.test(ticketId);
  const detail = useGetReviewTicketDetail(ticketId, { query: { enabled: validId } });

  useEffect(() => {
    if (detail.error && detail.error.status !== 403 && detail.error.status !== 404) {
      showMessage('MSG06');
    }
  }, [detail.error]);

  if (detail.error?.status === 403) {
    return <EmptyState code="MSG08" />;
  }
  if (!validId || detail.error?.status === 404) {
    return <EmptyState />;
  }
  if (detail.isError) {
    return <ErrorState error={detail.error} onRetry={() => void detail.refetch()} />;
  }
  if (detail.isPending || !detail.data) {
    return <LoadingState />;
  }
  if (detail.data.status !== 'DRAFT' && !isSentBackVersion(detail.data)) {
    return <Navigate to={paths.ticketDetail(detail.data.ticketId)} replace />;
  }

  return <DraftEditorForm key={detail.data.ticketId} ticket={detail.data} />;
}

function DraftEditorForm({ ticket }: { ticket: ReviewTicketDetail }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const { session } = useSession();
  const [form] = Form.useForm<DraftValues>();
  const [rejection, setRejection] = useState<string | null>(null);
  const [isAbandoning, setIsAbandoning] = useState(false);
  const isSending = useRef(false);
  /** The text as the server has it: what differs from it would be lost (AC-013.20). */
  const savedText = useRef(JSON.stringify(toDraftRequest(toDraftValues(ticket))));

  const save = useSaveSolutionUpdateDraft({ mutation: { meta: { handlesOwnErrors: true } } });
  const submit = useSubmitSolutionUpdateDraft({ mutation: { meta: { handlesOwnErrors: true } } });
  const abandon = useAbandonSolutionUpdateDraft({
    mutation: { meta: { handlesOwnErrors: true } },
  });
  const isBusy = save.isPending || submit.isPending || abandon.isPending;
  const isSentBack = isSentBackVersion(ticket);
  const sentBackText = isSentBack ? changesRequestedText(ticket) : null;
  const isReadOnly = Boolean(
    ticket.authorId && session?.user.id && ticket.authorId !== session.user.id,
  );

  function currentText(): string {
    return JSON.stringify(toDraftRequest(form.getFieldsValue()));
  }

  function invalidateTicketQueries() {
    const ticketRoot = getGetTicketsQueryKey()[0];
    void queryClient.invalidateQueries({
      queryKey: getGetReviewTicketDetailQueryKey(ticket.ticketId),
    });
    void queryClient.invalidateQueries({
      predicate: ({ queryKey }) =>
        typeof queryKey[0] === 'string' &&
        (queryKey[0] === ticketRoot || queryKey[0].startsWith(`${ticketRoot}/`)),
    });
  }

  function handleApiError(error: ApiError) {
    if (isUnauthorizedError(error)) return;
    if (error.fieldErrors.length > 0) {
      const unhandled = applyDraftFieldErrors(form, error);
      setRejection(unhandled.join(' ') || null);
      return;
    }
    showMessage(error.code, error.params);
  }

  async function handleSave() {
    if (isSending.current || isReadOnly) return;
    try {
      // Outside Draft the schema keeps both required sections, so a sent-back version checks them on Save (AC-013.5).
      await form.validateFields(
        isSentBack
          ? ['title', 'description', 'rootCause', 'resolutionSteps']
          : ['title', 'description'],
      );
    } catch {
      return;
    }
    isSending.current = true;
    setRejection(null);
    const values = form.getFieldsValue();
    save.mutate(
      { ticketId: ticket.ticketId, data: toDraftRequest(values) },
      {
        onSuccess: () => {
          savedText.current = JSON.stringify(toDraftRequest(values));
          showMessage('MSG05');
          void queryClient.invalidateQueries({
            queryKey: getGetReviewTicketDetailQueryKey(ticket.ticketId),
          });
        },
        onError: handleApiError,
        onSettled: () => {
          isSending.current = false;
        },
      },
    );
  }

  function handleSubmit(values: DraftValues) {
    if (isSending.current || isReadOnly) return;
    const totalSolution =
      codePoints(values.symptoms) +
      codePoints(values.rootCause) +
      codePoints(values.resolutionSteps) +
      codePoints(values.workaround) +
      codePoints(values.scope);
    if (totalSolution > SOLUTION_MAX) {
      form.setFields([
        {
          name: 'rootCause',
          errors: [msg('MSG02', { field_name: 'Solution', max_length: SOLUTION_MAX })],
        },
      ]);
      return;
    }
    isSending.current = true;
    setRejection(null);
    save.mutate(
      { ticketId: ticket.ticketId, data: toDraftRequest(values) },
      {
        onSuccess: () => {
          savedText.current = JSON.stringify(toDraftRequest(values));
          submit.mutate(
            { ticketId: ticket.ticketId },
            {
              onSuccess: () => {
                showMessage('MSG66');
                invalidateTicketQueries();
                // The editor is over: Back must not open it again.
                void navigate(paths.ticketDetail(ticket.ticketId), { replace: true });
              },
              onError: handleApiError,
              onSettled: () => {
                isSending.current = false;
              },
            },
          );
        },
        onError: (error) => {
          isSending.current = false;
          handleApiError(error);
        },
      },
    );
  }

  function handleAbandon() {
    if (isSending.current) return;
    isSending.current = true;
    abandon.mutate(
      { ticketId: ticket.ticketId },
      {
        onSuccess: () => {
          setIsAbandoning(false);
          savedText.current = currentText(); // the user has just thrown this text away
          invalidateTicketQueries();
          if (ticket.replacesTicketId) {
            void queryClient.invalidateQueries({
              queryKey: getGetReviewTicketDetailQueryKey(ticket.replacesTicketId),
            });
          }
          void navigate(
            ticket.replacesTicketId
              ? paths.ticketDetail(ticket.replacesTicketId)
              : paths.ticketList,
            { replace: true },
          );
        },
        onError: (error) => {
          setIsAbandoning(false);
          handleApiError(error);
        },
        onSettled: () => {
          isSending.current = false;
        },
      },
    );
  }

  return (
    <Flex vertical gap="large">
      <Flex align="center" justify="space-between" wrap gap="small">
        <Flex align="center" gap="small" wrap>
          <Typography.Title level={4} className={styles.heading}>
            {`${ticket.sourceTicketId} · Version ${ticket.version ?? 2}`}
          </Typography.Title>
          <StatusTag status={ticket.status} />
          <Typography.Text type="secondary">{ticket.project.name}</Typography.Text>
        </Flex>
        <Link
          to={
            ticket.replacesTicketId
              ? paths.ticketDetail(ticket.replacesTicketId)
              : paths.ticketDetail(ticket.ticketId)
          }
        >
          <ArrowLeftOutlined aria-hidden /> Back to Ticket Detail
        </Link>
      </Flex>

      <div className={styles.layout}>
        <SectionCard title="Draft Solution">
          <Flex vertical gap="middle">
            {rejection && <Alert type="error" showIcon title={rejection} />}
            <AppForm<DraftValues>
              name="ticketDraftEditor"
              form={form}
              initialValues={toDraftValues(ticket)}
              onFinish={handleSubmit}
            >
              <FormField<DraftValues>
                name="title"
                label="Title"
                rules={[rules.maxLength('Title', TITLE_MAX)]}
              >
                <Input disabled={isReadOnly} count={{ show: true, max: TITLE_MAX }} />
              </FormField>
              <FormField<DraftValues>
                name="description"
                label="Description"
                rules={[rules.maxLength('Description', DESCRIPTION_MAX)]}
              >
                <Input.TextArea
                  rows={4}
                  disabled={isReadOnly}
                  count={{ show: true, max: DESCRIPTION_MAX }}
                />
              </FormField>
              <FormField<DraftValues> name="resolvedDate" label="Resolved date">
                <DatePicker format={DATE_FORMAT} disabled={isReadOnly} disabledDate={isFuture} />
              </FormField>
              {sentBackText && (
                <Alert className={styles.sentBack} type="warning" showIcon title={sentBackText} />
              )}
              {SOLUTION_SECTIONS.map(([label, field, required]) => (
                <FormField<DraftValues>
                  key={field}
                  name={field}
                  label={label}
                  rules={required ? [rules.required(label)] : []}
                >
                  <Input.TextArea rows={3} disabled={isReadOnly} />
                </FormField>
              ))}
              <Flex gap="small" wrap>
                <Button
                  loading={save.isPending && !submit.isPending}
                  disabled={isBusy || isReadOnly}
                  onClick={() => void handleSave()}
                >
                  Save
                </Button>
                <Button
                  type="primary"
                  htmlType="submit"
                  loading={submit.isPending}
                  disabled={isBusy || isReadOnly}
                >
                  Submit
                </Button>
                {!isSentBack && (
                  <Button danger disabled={isBusy} onClick={() => setIsAbandoning(true)}>
                    Abandon
                  </Button>
                )}
              </Flex>
            </AppForm>
          </Flex>
        </SectionCard>

        {ticket.replacesTicketId && <PreviousVersionReports ticketId={ticket.replacesTicketId} />}
      </div>

      <UnsavedChangesGuard hasChanges={() => !isReadOnly && currentText() !== savedText.current} />
      <ConfirmDialog
        isOpen={isAbandoning}
        code="MSG42"
        okText="Delete draft"
        isDanger
        isConfirming={abandon.isPending}
        onConfirm={handleAbandon}
        onCancel={() => setIsAbandoning(false)} // antd ignores Cancel and Escape while isConfirming (confirmLoading)
      />
    </Flex>
  );
}

/** Reports of the old Ticket shown beside the Draft fields (AC-013.13, T8). */
function PreviousVersionReports({ ticketId }: { ticketId: string }) {
  const oldDetail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });

  const reports = oldDetail.data?.reports ?? [];

  return (
    <SectionCard title="Reports on previous version">
      {oldDetail.isPending ? (
        <LoadingState />
      ) : oldDetail.isError ? (
        <ErrorState
          sectionName="Reports on previous version"
          error={oldDetail.error}
          onRetry={() => void oldDetail.refetch()}
        />
      ) : reports.length === 0 ? (
        <EmptyState />
      ) : (
        <Flex vertical gap="small">
          {reports.map((report, index) => (
            <Flex
              key={`${report.reportedAt}-${index}`}
              vertical
              gap={2}
              className={styles.reportItem}
            >
              <Typography.Text strong>
                {report.reporter} · {formatDateTime(report.reportedAt)}
              </Typography.Text>
              <Typography.Text>{report.reason}</Typography.Text>
            </Flex>
          ))}
        </Flex>
      )}
    </SectionCard>
  );
}

export default TicketDraftEditorPage;
