import { Alert, Checkbox, Flex, Form, Input, Select } from 'antd';
import { useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import {
  getGetConsoleOverviewQueryKey,
  getListWorkspaceLoadQueryKey,
  isUnauthorizedError,
  useReactivateWorkspace,
  useSuspendWorkspace,
  type ApiError,
  type WorkspaceActionRequest,
  type WorkspaceActionResult,
  type WorkspaceLoadRow,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { formatDateTime } from '@/shared/lib';
import { msg, showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';

type ActionFormValues = Omit<WorkspaceActionRequest, 'version'>;

const NOTE_MAX = 500;

/** The preset reasons of AC-008.1, in the order the spec gives them. */
const REASONS = [
  { value: 'LOAD', label: 'Load affecting other Workspaces' },
  { value: 'SECURITY', label: 'Security incident' },
  { value: 'COMPANY_REQUEST', label: 'Requested by the company' },
  { value: 'TERMS', label: 'Terms violation' },
  { value: 'OTHER', label: 'Other' },
];

/** AC-008.6: who changed the Workspace first, from the 409's params (status, operator, at). */
function conflictText(error: ApiError): string {
  const done = error.params.status === 'SUSPENDED' ? 'suspended' : 'reactivated';
  return `This workspace was already ${done} by ${String(error.params.operator)} at ${formatDateTime(String(error.params.at))}.`;
}

type WorkspaceActionDialogProps = {
  /** The Workspace to suspend (when Active) or reactivate (when Suspended); render the dialog only with one. */
  row: WorkspaceLoadRow;
  onClose: () => void;
  /** After the action succeeded; MSG130 / MSG132 is already shown. The parent closes the dialog. */
  onDone: (result: WorkspaceActionResult) => void;
};

/**
 * Suspend (MSG129) or Reactivate (MSG131) a Workspace with a preset reason, a note (required for Other) and
 * "Share the reason with the company" (STORY-008). A 409 shows who acted first and reloads the table.
 */
export function WorkspaceActionDialog({ row, onClose, onDone }: WorkspaceActionDialogProps) {
  const [form] = Form.useForm<ActionFormValues>();
  const [conflict, setConflict] = useState<string | null>(null);
  const queryClient = useQueryClient();
  // The dialog shows its own errors (409, field errors); the global handler still takes 401.
  const options = { mutation: { meta: { handlesOwnErrors: true } } };
  const suspend = useSuspendWorkspace(options);
  const reactivate = useReactivateWorkspace(options);
  const isSuspend = row.status === 'ACTIVE';
  const action = isSuspend ? suspend : reactivate;

  function reload() {
    void queryClient.invalidateQueries({ queryKey: getListWorkspaceLoadQueryKey() });
    void queryClient.invalidateQueries({ queryKey: getGetConsoleOverviewQueryKey() });
  }

  function handleSubmit(values: ActionFormValues) {
    action.mutate(
      { workspaceId: row.workspaceId, data: { ...values, version: row.version } },
      {
        onSuccess: (result) => {
          showMessage(isSuspend ? 'MSG130' : 'MSG132');
          reload();
          onDone(result);
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (error.status === 409) {
            setConflict(conflictText(error));
            reload();
          } else if (!applyApiErrors(form, error)) {
            showMessage(error.code, error.params);
          }
        },
      },
    );
  }

  return (
    <FormModal<ActionFormValues>
      isOpen
      title={isSuspend ? 'Suspend Workspace' : 'Reactivate Workspace'}
      kind={isSuspend ? 'danger' : 'form'}
      width={600}
      form={form}
      okText={isSuspend ? 'Suspend' : 'Reactivate'}
      isOkDanger={isSuspend}
      isOkDisabled={conflict !== null}
      isSubmitting={action.isPending}
      onSubmit={handleSubmit}
      onCancel={onClose}
    >
      <Flex vertical gap="middle">
        <Alert
          type="warning"
          showIcon
          title={msg(isSuspend ? 'MSG129' : 'MSG131', { company_name: row.companyName })}
        />
        {conflict && <Alert type="error" showIcon title={conflict} />}
        <FormField<ActionFormValues>
          name="reasonCode"
          label="Reason"
          rules={[{ required: true, message: msg('MSG01', { field_name: 'Reason' }) }]}
        >
          <Select
            aria-label="Reason"
            virtual={false}
            placeholder="Select a reason"
            options={REASONS}
          />
        </FormField>
        <FormField<ActionFormValues>
          name="note"
          label="Note"
          dependencies={['reasonCode']}
          rules={[
            // Required only for Other (AC-008.5).
            ({ getFieldValue }) => ({
              required: getFieldValue('reasonCode') === 'OTHER',
              whitespace: true,
              message: msg('MSG01', { field_name: 'Note' }),
            }),
            rules.maxLength('Note', NOTE_MAX),
          ]}
        >
          <Input.TextArea aria-label="Note" rows={3} count={{ show: true, max: NOTE_MAX }} />
        </FormField>
        <FormField<ActionFormValues> name="shareReason" valuePropName="checked" initialValue>
          <Checkbox>Share the reason with the company</Checkbox>
        </FormField>
      </Flex>
    </FormModal>
  );
}
