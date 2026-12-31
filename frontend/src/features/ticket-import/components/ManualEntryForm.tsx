import { useQueryClient } from '@tanstack/react-query';
import {
  Alert,
  Button,
  DatePicker,
  Flex,
  Form,
  Input,
  Select,
  Typography,
  type FormInstance,
} from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useEffect, useRef, useState, type RefObject } from 'react';
import { useLocation, useNavigate, useSearchParams, type Location } from 'react-router';
import {
  getGetManualTicketDraftQueryKey,
  getGetManualTicketDraftQueryOptions,
  getListImportDraftsQueryKey,
  useCreateManualTicket,
  useGetManualTicketDraft,
  useSaveManualTicketDraft,
  type ApiError,
  type ManualTicketDraft,
  type ManualTicketRequest,
} from '@/shared/api';
import { rules } from '@/shared/forms';
import { APP_TIME_ZONE } from '@/shared/lib';
import { parseGapToSolve, paths, type GapToSolve } from '@/shared/routing';
import { msg, showMessage } from '@/shared/messages';
import {
  AppForm,
  ErrorState,
  EvidenceUpload,
  FormField,
  LoadingState,
  UnsavedChangesGuard,
  type EvidenceUploadValue,
} from '@/shared/ui';
import { onlyProjectId, useManagedProjectOptions } from '../hooks/useManagedProjects';
import { SolutionFields } from './SolutionFormModal';

type ManualValues = Omit<ManualTicketRequest, 'resolvedDate' | 'draftId' | 'keepEvidenceIds'> & {
  resolvedDate?: Dayjs | null;
  files?: EvidenceUploadValue;
};

const DATE_FORMAT = 'DD/MM/YYYY';

const isFuture = (date: Dayjs) =>
  date.format('YYYY-MM-DD') > dayjs().tz(APP_TIME_ZONE).format('YYYY-MM-DD');

type ManualEntryFormProps = {
  /** The form keeps the id of the Draft it holds here; the page sets it to null when that Draft is deleted. */
  openDraftIdRef: RefObject<number | null>;
};

/**
 * Manual entry tab of 5.1 Import Tickets — UC-22, STORY-006. With `?draftId=N` it first loads that Manual Draft
 * (AC-006.11); the form is mounted again for each Draft so it starts from the Draft's fields.
 */
export function ManualEntryForm({ openDraftIdRef }: ManualEntryFormProps) {
  const [searchParams] = useSearchParams();
  const draftId = Number(searchParams.get('draftId')) || null;
  const draft = useGetManualTicketDraft(draftId ?? 0, { query: { enabled: draftId !== null } });

  if (draftId === null) return <ManualEntryFields openDraftIdRef={openDraftIdRef} />;
  if (draft.isPending) return <LoadingState />;
  if (draft.isError && !draft.data)
    return <ErrorState error={draft.error} onRetry={() => void draft.refetch()} />;
  return <ManualEntryFields key={draftId} draft={draft.data} openDraftIdRef={openDraftIdRef} />;
}

function toValues(draft: ManualTicketDraft): ManualValues {
  const resolved = draft.resolvedDate ? dayjs(draft.resolvedDate) : null;
  return {
    projectId: draft.projectId,
    ticketId: draft.ticketId,
    title: draft.title,
    description: draft.description,
    resolvedDate: resolved?.isValid() ? resolved : null,
    files: draftEvidence(draft),
  };
}

function draftEvidence(draft: ManualTicketDraft): EvidenceUploadValue {
  return {
    keptFiles: draft.evidence.map(({ evidenceId, fileName, fileSize }) => ({
      id: evidenceId,
      name: fileName,
      size: fileSize,
    })),
    newFiles: [],
  };
}

/** What the user would lose: the typed text and the choice of files. The Project alone is one click. */
function typedText({ projectId: _projectId, files, ...entry }: Partial<ManualValues>): string {
  const filled = Object.entries(entry).filter(([, value]) => value);
  const fileNames = [
    ...(files?.keptFiles ?? []).map((file) => file.id),
    ...(files?.newFiles ?? []).map((file) => file.name),
  ];
  return filled.length > 0 || fileNames.length > 0 ? JSON.stringify([filled, fileNames]) : '';
}

const opensOtherDraft = (current: Location, next: Location) =>
  new URLSearchParams(current.search).get('draftId') !==
  new URLSearchParams(next.search).get('draftId');

/** Server field errors under their fields; `solution` (the total Solution length) under the first section. */
function showFieldErrors(form: FormInstance<ManualValues>, error: ApiError): string[] {
  const byField = new Map<string, string[]>();
  const unhandled: string[] = [];
  const fields = form.getFieldsValue();
  for (const fieldError of error.fieldErrors) {
    const name = fieldError.field === 'solution' ? 'symptoms' : fieldError.field;
    const message = msg(fieldError.code, fieldError.params);
    if (Object.hasOwn(fields, name)) {
      byField.set(name, [...(byField.get(name) ?? []), message]);
    } else {
      unhandled.push(message);
    }
  }
  form.setFields(
    [...byField].map(([name, errors]) => ({ name: name as keyof ManualValues, errors })),
  );
  return unhandled;
}

/**
 * Project *, Ticket ID *, Title *, Description *, Resolved date and the Solution sections; Publish publishes the
 * Ticket (MSG32, form cleared), Save as draft keeps it as a Manual Draft (MSG41). A rejection shows each message
 * at its field and keeps every value (AC-006.14).
 */
function ManualEntryFields({
  draft,
  openDraftIdRef,
}: ManualEntryFormProps & { draft?: ManualTicketDraft }) {
  const [form] = Form.useForm<ManualValues>();
  const navigate = useNavigate();
  const location = useLocation();
  // The Knowledge gap this Solution answers, when the user came from its page (knowledge-gap AC-010.11).
  const [gap] = useState<GapToSolve | null>(() => (draft ? null : parseGapToSolve(location.state)));
  const [isGapAnswered, setGapAnswered] = useState(false);
  const [, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const projects = useManagedProjectOptions();
  const [draftId, setDraftId] = useState<number | null>(draft?.previewId ?? null);
  const [rejection, setRejection] = useState<string | null>(null);
  const [evidenceReloadId, setEvidenceReloadId] = useState<number | null>(null);
  const [hasReloadError, setHasReloadError] = useState(false);
  // A double click reaches the handler twice before `isPending` renders: one request only.
  const isSending = useRef(false);
  // The text of the last Save as draft: only what came after it can be lost.
  const savedText = useRef('');
  useEffect(() => {
    openDraftIdRef.current = draftId;
  }, [draftId, openDraftIdRef]);
  const hasChanges = () => {
    // Its Draft was just deleted from the list: the text goes with it, without a second question.
    if (draftId !== null && openDraftIdRef.current === null) return false;
    const text = typedText(form.getFieldsValue());
    return form.isFieldsTouched() && text !== '' && text !== savedText.current;
  };

  const create = useCreateManualTicket({ mutation: { meta: { handlesOwnErrors: true } } });
  const saveDraft = useSaveManualTicketDraft({ mutation: { meta: { handlesOwnErrors: true } } });
  const isBusy = create.isPending || saveDraft.isPending || evidenceReloadId !== null;

  const refreshDrafts = () =>
    queryClient.invalidateQueries({ queryKey: getListImportDraftsQueryKey() });

  function request(values: ManualValues): ManualTicketRequest {
    const { files, ...entry } = values;
    return {
      ...entry,
      resolvedDate: values.resolvedDate?.format('YYYY-MM-DD') ?? null,
      draftId,
      ...(draftId !== null
        ? { keepEvidenceIds: files?.keptFiles.map((file) => file.id) ?? [] }
        : {}),
    };
  }

  function onError(error: ApiError) {
    // The global MSG07 dialog is the one message for a 401 (guideline 06 §6).
    if (error.status === 401) return;
    const unhandled = showFieldErrors(form, error);
    if (error.fieldErrors.length === 0) unhandled.push(msg(error.code, error.params));
    setRejection(unhandled.join(' ') || null);
  }

  function send(mutate: () => void) {
    if (isSending.current || evidenceReloadId !== null) return;
    isSending.current = true;
    setRejection(null);
    mutate();
  }

  function handleSave(values: ManualValues) {
    send(() =>
      create.mutate(
        { data: { entry: request(values), files: values.files?.newFiles ?? [] } },
        {
          onSettled: () => {
            isSending.current = false;
          },
          onSuccess: ({ created, skipped }) => {
            showMessage('MSG32', { created, skipped });
            if (draftId !== null) {
              queryClient.removeQueries({ queryKey: getGetManualTicketDraftQueryKey(draftId) });
            }
            form.resetFields();
            if (gap) {
              form.setFieldsValue({ title: '', description: '' });
              setGapAnswered(true);
            }
            setDraftId(null);
            // A reopened Draft is deleted with the save (AC-006.12); a changed draftId mounts an empty form.
            setSearchParams(
              (params) => {
                params.delete('draftId');
                return params;
              },
              { replace: true },
            );
            void refreshDrafts();
          },
          onError,
        },
      ),
    );
  }

  async function reloadEvidence(previewId: number, sent?: ManualValues) {
    setHasReloadError(false);
    try {
      const savedDraft = await queryClient.fetchQuery(
        getGetManualTicketDraftQueryOptions(previewId),
      );
      const files = draftEvidence(savedDraft);
      form.setFieldValue('files', files);
      if (sent) savedText.current = typedText({ ...sent, files });
      setEvidenceReloadId(null);
    } catch {
      // The save already succeeded. Block another send until we know the stored Evidence ids.
      setHasReloadError(true);
    }
  }

  async function handleSaveDraft() {
    try {
      await form.validateFields(['projectId']);
    } catch {
      return;
    }
    const values = form.getFieldsValue();
    send(() =>
      saveDraft.mutate(
        { data: { entry: request(values), files: values.files?.newFiles ?? [] } },
        {
          onSettled: () => {
            isSending.current = false;
          },
          onSuccess: (saved) => {
            showMessage('MSG41');
            savedText.current = typedText(values);
            queryClient.removeQueries({
              queryKey: getGetManualTicketDraftQueryKey(saved.previewId),
            });
            setDraftId(saved.previewId);
            setEvidenceReloadId(saved.previewId);
            void refreshDrafts();
            void reloadEvidence(saved.previewId, values);
          },
          onError,
        },
      ),
    );
  }

  return (
    <Flex vertical gap="middle">
      <UnsavedChangesGuard hasChanges={hasChanges} replacesForm={opensOtherDraft} />
      {gap && (
        <Alert
          type={isGapAnswered ? 'success' : 'info'}
          showIcon
          title={
            isGapAnswered
              ? `Close the Knowledge gap "${gap.title}" by linking it to the Solution you published.`
              : `You are writing the Solution for the Knowledge gap "${gap.title}".`
          }
          action={
            isGapAnswered && (
              <Button
                type="primary"
                onClick={() => void navigate(`${paths.knowledgeGapDetail(gap.id)}?close=true`)}
              >
                Close the Knowledge gap
              </Button>
            )
          }
        />
      )}
      {rejection && <Alert type="error" showIcon title={rejection} />}
      {hasReloadError && evidenceReloadId !== null && (
        <ErrorState sectionName="Evidence" onRetry={() => void reloadEvidence(evidenceReloadId)} />
      )}
      {/* name: field ids differ from the other tabs' (label → input). */}
      <AppForm<ManualValues>
        name="manualEntry"
        form={form}
        initialValues={
          draft
            ? toValues(draft)
            : { projectId: onlyProjectId(projects), title: gap?.title, description: gap?.example }
        }
        onFinish={handleSave}
      >
        <FormField<ManualValues>
          name="projectId"
          label="Project"
          rules={[rules.required('Project')]}
        >
          <Select options={projects} virtual={false} />
        </FormField>
        <FormField<ManualValues>
          name="ticketId"
          label="Ticket ID"
          rules={[rules.required('Ticket ID'), rules.maxLength('Ticket ID', 50)]}
        >
          <Input count={{ show: true, max: 50 }} />
        </FormField>
        <FormField<ManualValues>
          name="title"
          label="Title"
          rules={[rules.required('Title'), rules.maxLength('Title', 200)]}
        >
          <Input count={{ show: true, max: 200 }} />
        </FormField>
        <FormField<ManualValues>
          name="description"
          label="Description"
          rules={[rules.required('Description'), rules.maxLength('Description', 10000)]}
        >
          <Input.TextArea rows={4} count={{ show: true, max: 10000 }} />
        </FormField>
        <FormField<ManualValues> name="resolvedDate" label="Resolved date">
          <DatePicker format={DATE_FORMAT} disabledDate={isFuture} />
        </FormField>
        <SolutionFields values={draft} />
        <FormField<ManualValues> name="files" label="Evidence">
          <EvidenceUpload disabled={isBusy} />
        </FormField>
        <Flex gap="small" align="center" wrap>
          <Button type="primary" htmlType="submit" loading={create.isPending} disabled={isBusy}>
            Publish
          </Button>
          <Button
            loading={saveDraft.isPending}
            disabled={isBusy}
            onClick={() => void handleSaveDraft()}
          >
            Save as draft
          </Button>
          <Typography.Text type="secondary">Published at once, without review.</Typography.Text>
        </Flex>
      </AppForm>
    </Flex>
  );
}
