/** 5.3 Import Ticket Preview with the Solution to write — spec STORY-015, STORY-017 (a file without Solutions). */
import { Button, Descriptions, Flex, Form, Input } from 'antd';
import { useRef, useState } from 'react';
import {
  type ApiError,
  type FillSolutionRequest,
  type ImportPreviewRowResponse,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { formatDate } from '@/shared/lib';
import { showMessage } from '@/shared/messages';
import { ConfirmDialog, ErrorState, FormField, FormModal, LoadingState } from '@/shared/ui';
import {
  useCountSolutions,
  useFillPreviewSolution,
  useImportPreviewRow,
  usePublishPreviewRow,
} from '../hooks/useImportPreview';
import { SECTIONS } from '../lib/import-row';
import { AiFillTags, AiFindings } from './AiFillTags';
import { jiraSnapshotItems } from './jira-snapshot';

type SolutionValues = Omit<FillSolutionRequest, 'rowNumbers'>;

type SolutionFormModalProps = {
  previewId: number;
  /** The row opened through Preview; null for Fill solution or a closed popup. */
  rowNo: number | null;
  /** Fill solution opens empty sections for these selected rows (AC-015.5). */
  rowNumbers?: number[];
  /** After the Solution is saved, also when Apply & publish then publishes the row. */
  onSuccess?: () => void;
  /** After Apply & publish: the row has left the preview (BUG-349). */
  onPublished?: (rowNo: number) => void;
  /** After the popup has shown the rejection, e.g. for the page to leave a preview that is gone (design Edge 10). */
  onError?: (error: ApiError) => void;
  onClose: () => void;
};

/**
 * The row's fields read-only and its Solution sections as fields with Apply (AC-015.2). Apply saves through
 * fill-solution; a rejection shows the backend's message at its field and keeps what was written (AC-015.3).
 */
export function SolutionFormModal({
  previewId,
  rowNo,
  rowNumbers = [],
  onSuccess,
  onPublished,
  onError,
  onClose,
}: SolutionFormModalProps) {
  const [form] = Form.useForm<SolutionValues>();
  const fill = useFillPreviewSolution(previewId);
  const publish = usePublishPreviewRow(previewId);
  const countSolutions = useCountSolutions(previewId);
  const isBusy = countSolutions.isPending || fill.isPending || publish.isPending;
  // The clicked button spins: Apply, or Apply & publish for both of its requests.
  const [isPublishing, setIsPublishing] = useState(false);
  // A double click reaches the handler twice before `isPending` renders: one request only.
  const isSending = useRef(false);
  // MSG36 is asked while this is set (AC-015.5).
  const [replacement, setReplacement] = useState<{ values: SolutionValues; count: number } | null>(
    null,
  );

  function save(values: SolutionValues) {
    const targets = rowNo === null ? rowNumbers : [rowNo];
    if (targets.length === 0 || isSending.current) return;
    isSending.current = true;
    fill.mutate(
      { previewId, data: { ...values, rowNumbers: targets } },
      {
        onSettled: () => {
          isSending.current = false;
        },
        onSuccess: () => {
          onSuccess?.();
          onClose();
        },
        onError: (error) => showError(error),
      },
    );
  }

  function showError(error: ApiError, isAboutPreview = true) {
    // The global MSG07 dialog is the one message for a 401 (guideline 06 §6).
    if (error.status === 401) return;
    if (!applyApiErrors(form, error)) showMessage(error.code, error.params);
    if (isAboutPreview) onError?.(error);
  }

  /** Apply & publish (AC-017.8): saves the Solution of this row, then publishes it; a rejection keeps the form. */
  function saveAndPublish(row: number) {
    if (isSending.current) return;
    form
      .validateFields()
      .then((values) => {
        if (isSending.current) return;
        isSending.current = true;
        setIsPublishing(true);
        const finish = () => {
          isSending.current = false;
          setIsPublishing(false);
        };
        fill.mutate(
          { previewId, data: { ...values, rowNumbers: [row] } },
          {
            onSuccess: () => {
              // Saved: the row is Valid even if publishing is then rejected.
              onSuccess?.();
              publish.mutate(
                { previewId, rowNo: row },
                {
                  onSettled: finish,
                  onSuccess: () => {
                    onPublished?.(row);
                    onClose();
                  },
                  // A 404 here may mean only the row is gone (AC-017.7): the hook reads the preview again, and
                  // the page leaves only if the preview itself is gone (BUG-350).
                  onError: (error) => showError(error, false),
                },
              );
            },
            onError: (error) => {
              finish();
              showError(error);
            },
          },
        );
      })
      // The form shows its own field errors.
      .catch(() => undefined);
  }

  function handleSubmit(values: SolutionValues) {
    if (isSending.current) return;
    if (rowNo !== null) {
      save(values);
      return;
    }
    isSending.current = true;
    countSolutions.mutate(rowNumbers, {
      onSuccess: (count) => {
        isSending.current = false;
        if (count > 0) setReplacement({ values, count });
        else save(values);
      },
      onError: (error) => {
        isSending.current = false;
        showError(error);
      },
    });
  }

  return (
    <>
      <FormModal<SolutionValues>
        isOpen={rowNo !== null || rowNumbers.length > 0}
        title="Import Ticket Preview"
        width={720}
        form={form}
        okText="Apply"
        isSubmitting={isBusy && !isPublishing}
        isOkDisabled={isPublishing}
        onSubmit={handleSubmit}
        onCancel={() => {
          if (!isSending.current) onClose();
        }}
      >
        {rowNo !== null ? (
          <Flex vertical gap="middle">
            <RowFields previewId={previewId} rowNo={rowNo} />
            <Flex justify="end">
              <Button
                loading={isPublishing}
                disabled={isBusy && !isPublishing}
                onClick={() => saveAndPublish(rowNo)}
              >
                Apply &amp; publish
              </Button>
            </Flex>
          </Flex>
        ) : (
          <SolutionFields />
        )}
      </FormModal>
      <ConfirmDialog
        isOpen={replacement !== null}
        code="MSG36"
        okText="Replace"
        params={{ count: replacement?.count ?? 0 }}
        onConfirm={() => {
          if (replacement) save(replacement.values);
          setReplacement(null);
        }}
        onCancel={() => setReplacement(null)}
      />
    </>
  );
}

function RowFields({ previewId, rowNo }: { previewId: number; rowNo: number }) {
  const row = useImportPreviewRow(previewId, rowNo);
  if (row.isPending) return <LoadingState />;
  if (row.isError) return <ErrorState error={row.error} onRetry={() => void row.refetch()} />;

  const { data } = row;
  return (
    <Flex vertical gap="middle">
      <AiFillTags row={data} />
      <Descriptions
        column={1}
        bordered
        size="small"
        items={[
          { key: 'ticketId', label: 'Ticket ID', children: data.ticketId },
          { key: 'title', label: 'Title', children: data.title },
          { key: 'description', label: 'Description', children: data.description },
          { key: 'author', label: 'Author', children: data.author },
          {
            key: 'resolvedDate',
            label: 'Resolved date',
            // Only Jira rows have a source URL.
            children: data.sourceUrl ? formatDate(data.resolvedDate) : data.resolvedDate,
          },
          ...jiraSnapshotItems(data),
        ]}
      />
      <AiFindings row={data} />
      {/* Mounted once the row is read, so each field starts from the row's saved section (edge case 51). */}
      <SolutionFields values={data} />
    </Flex>
  );
}

/** Only Root cause and Resolution steps are required (AC-002.4, AC-006.3, KAN-474). */
const REQUIRED_SECTIONS: ReadonlySet<string> = new Set(['rootCause', 'resolutionSteps']);

/** The Solution sections as fields, in template order — also on the Manual entry tab. */
export function SolutionFields({
  values,
}: {
  values?: Pick<ImportPreviewRowResponse, keyof SolutionValues>;
}) {
  return (
    <Flex vertical gap="middle">
      {SECTIONS.map(([label, field]) => (
        <FormField<SolutionValues>
          key={field}
          name={field}
          label={label}
          initialValue={values?.[field] ?? undefined}
          rules={REQUIRED_SECTIONS.has(field) ? [rules.required(label)] : []}
        >
          <Input.TextArea rows={3} />
        </FormField>
      ))}
    </Flex>
  );
}
