import { Form, Select } from 'antd';
import {
  isUnauthorizedError,
  useListProjectMembers,
  type ApiError,
  type ReassignRequest,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { ErrorState, FormField, FormModal } from '@/shared/ui';

type Props = {
  projectId: string;
  isSubmitting: boolean;
  onSubmit: (
    data: ReassignRequest,
    callbacks: { onSuccess: () => void; onError: (error: ApiError) => void },
  ) => void;
  onClose: () => void;
};

/** Reassign Resolver (AC-009.14): a Project Manager picks one of the Project's Resolvers. */
export function ReassignResolverDialog({ projectId, isSubmitting, onSubmit, onClose }: Props) {
  const [form] = Form.useForm<ReassignRequest>();
  const members = useListProjectMembers(projectId);
  const resolvers = (members.data ?? [])
    .filter((member) => member.role === 'MEMBER')
    .map((member) => ({ value: member.userId, label: member.fullName || member.email }));

  return (
    <FormModal
      isOpen
      title="Reassign Resolver"
      form={form}
      okText="Reassign"
      isSubmitting={isSubmitting}
      isOkDisabled={!members.isSuccess}
      onSubmit={(data: ReassignRequest) => {
        if (isSubmitting) return;
        onSubmit(data, {
          onSuccess: () => {
            showMessage('MSG05');
            onClose();
          },
          onError: (error) => {
            if (isUnauthorizedError(error) || applyApiErrors(form, error)) return;
            showMessage(error.code, error.params);
          },
        });
      }}
      onCancel={() => {
        if (!isSubmitting) onClose();
      }}
    >
      {members.isError ? (
        <ErrorState error={members.error} onRetry={() => void members.refetch()} />
      ) : (
        <FormField<ReassignRequest>
          name="resolverId"
          label="Resolver"
          rules={[rules.required('Resolver')]}
        >
          <Select
            options={resolvers}
            loading={members.isPending}
            disabled={isSubmitting}
            virtual={false}
          />
        </FormField>
      )}
    </FormModal>
  );
}
