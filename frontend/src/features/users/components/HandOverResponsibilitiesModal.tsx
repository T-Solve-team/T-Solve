/** 1.3.3 Hand Over Responsibilities — D3 replaces the generic confirmation. */
import { Alert, Flex, Form, Select } from 'antd';
import { isUnauthorizedError, type ApiError, type UpdateUserStatusRequest } from '@/shared/api';
import { rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { ErrorState, FormField, FormModal, LoadingState } from '@/shared/ui';
import { useUserHandoverOptions } from '../hooks/useUserDetail';

type Handovers = Pick<UpdateUserStatusRequest, 'spaceHandovers'>;
type HandOverResponsibilitiesModalProps = {
  userId: string;
  userName: string;
  isSubmitting: boolean;
  scope?: { spaceIds: string[] };
  /** The Account is already Deactivated: the popup completes an open hand-over (AC-013.14). */
  isCompletion?: boolean;
  onCancel: () => void;
  onSubmit: (values: Handovers, onError: (error: ApiError) => void) => void;
};

export function HandOverResponsibilitiesModal({
  userId,
  userName,
  isSubmitting,
  scope,
  isCompletion = false,
  onCancel,
  onSubmit,
}: HandOverResponsibilitiesModalProps) {
  const options = useUserHandoverOptions(userId);
  const [form] = Form.useForm<Handovers>();
  const spaces = (options.data?.spaces ?? []).filter(
    (item) => !scope || scope.spaceIds.includes(item.space.spaceId),
  );
  const fields = spaces.map(({ space, recipients }, index) => ({
    id: space.spaceId,
    label: space.name,
    recipients,
    name: ['spaceHandovers', index, 'recipientId'] satisfies [
      'spaceHandovers',
      number,
      'recipientId',
    ],
    error: recipients.length ? undefined : msg('MSG118'),
  }));
  const unavailable =
    !options.isSuccess || options.isFetching || fields.some((field) => !field.recipients.length);

  function submit(values: Handovers) {
    if (!options.data || unavailable || isSubmitting) return;
    onSubmit(
      {
        spaceHandovers: spaces.map((item, index) => ({
          spaceId: item.space.spaceId,
          recipientId: values.spaceHandovers?.[index]?.recipientId ?? '',
        })),
      },
      (error) => {
        if (isUnauthorizedError(error)) return;
        const recipientErrors = error.fieldErrors.flatMap((item) => {
          const field = fields.find(
            (field) => field.name.join('.') === item.field.replace(/\[(\d+)\]/g, '.$1'),
          );
          return field ? [{ name: field.name, errors: [msg(item.code, item.params)] }] : [];
        });
        form.setFields(recipientErrors);
        // Role assignment errors can target fields outside this popup; keep those visible too.
        if (!recipientErrors.length || recipientErrors.length < error.fieldErrors.length)
          showMessage(error.code, error.params);
      },
    );
  }

  return (
    <FormModal<Handovers>
      isOpen
      title="Hand Over Responsibilities"
      form={form}
      okText={scope ? 'Save' : isCompletion ? 'Hand over' : 'Deactivate'}
      isOkDanger={!scope && !isCompletion}
      isOkDisabled={unavailable}
      isSubmitting={isSubmitting}
      onSubmit={submit}
      onCancel={onCancel}
    >
      <Flex vertical gap="middle">
        <Alert
          type="warning"
          showIcon
          title={msg('MSG_NEW_2', {
            user_name: userName,
            responsibilities: 'Spaces',
            action: scope ? 'updating roles and assignments' : 'deactivation',
          })}
        />
        {options.isPending && <LoadingState />}
        {options.isError && (
          <ErrorState error={options.error} onRetry={() => void options.refetch()} />
        )}
        {fields.map((field) => (
          <div key={field.id}>
            {field.error && <Alert type="error" title={field.error} />}
            <FormField<Handovers>
              name={field.name}
              label={field.label}
              rules={[rules.required(field.label)]}
            >
              <Select
                virtual={false}
                disabled={
                  isSubmitting ||
                  !options.isSuccess ||
                  options.isFetching ||
                  !field.recipients.length
                }
                options={field.recipients.map((recipient) => ({
                  value: recipient.id,
                  label: recipient.fullName
                    ? `${recipient.fullName} (${recipient.email})`
                    : recipient.email,
                }))}
              />
            </FormField>
          </div>
        ))}
      </Flex>
    </FormModal>
  );
}
