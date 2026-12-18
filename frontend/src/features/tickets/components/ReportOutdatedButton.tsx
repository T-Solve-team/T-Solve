import { useQueryClient } from '@tanstack/react-query';
import { Button, Flex, Form, Input } from 'antd';
import { useRef, useState } from 'react';
import {
  getGetReviewTicketDetailQueryKey,
  getGetTicketsQueryKey,
  isUnauthorizedError,
  type TicketReportRequest,
  useGetReviewTicketDetail,
  useReportTicketOutdated,
} from '@/shared/api';
import { useSession } from '@/shared/auth';
import { applyApiErrors, rules } from '@/shared/forms';
import { showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';

const UUID_PATTERN = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const REASON_MAX = 1000;

/** Opens the "Report outdated or wrong" dialog for a Published Ticket on Ticket Detail (AC-012.7). */
export function ReportOutdatedButton({ ticketId }: { ticketId: string }) {
  const queryClient = useQueryClient();
  const detail = useGetReviewTicketDetail(ticketId, {
    query: { enabled: UUID_PATTERN.test(ticketId) },
  });
  const { hasRole } = useSession();
  const [form] = Form.useForm<TicketReportRequest>();
  const [isOpen, setIsOpen] = useState(false);
  const submitting = useRef(false);
  const report = useReportTicketOutdated({
    mutation: { meta: { handlesOwnErrors: true } },
  });

  const ticket = detail.data;
  const canReport =
    !!ticket &&
    !detail.isError &&
    ticket.status === 'PUBLISHED' &&
    (hasRole('TICKET_RESOLVER') || hasRole('PROJECT_MANAGER'));

  if (!canReport && !isOpen) {
    return null;
  }

  function handleSubmit(values: TicketReportRequest) {
    if (submitting.current) return;
    submitting.current = true;
    report.mutate(
      { ticketId, data: { reason: values.reason } },
      {
        onSuccess: () => {
          setIsOpen(false);
          const ticketRoot = getGetTicketsQueryKey()[0];
          void queryClient.invalidateQueries({
            predicate: ({ queryKey }) =>
              typeof queryKey[0] === 'string' &&
              (queryKey[0] === ticketRoot || queryKey[0].startsWith(`${ticketRoot}/`)),
          });
        },
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (!applyApiErrors(form, error)) {
            showMessage(error.code, error.params);
            setIsOpen(false);
          }
        },
        onSettled: () => {
          submitting.current = false;
          void queryClient.invalidateQueries({
            queryKey: getGetReviewTicketDetailQueryKey(ticketId),
          });
        },
      },
    );
  }

  return (
    <Flex>
      {canReport && (
        <Button disabled={detail.isFetching || report.isPending} onClick={() => setIsOpen(true)}>
          Report outdated or wrong
        </Button>
      )}
      <FormModal<TicketReportRequest>
        isOpen={isOpen}
        title="Report outdated or wrong"
        form={form}
        okText="Send"
        isSubmitting={report.isPending}
        onSubmit={handleSubmit}
        onCancel={() => setIsOpen(false)} // antd ignores Cancel and Escape while isSubmitting (confirmLoading)
      >
        <FormField<TicketReportRequest>
          name="reason"
          label="Reason"
          rules={[rules.required('Reason'), rules.maxLength('Reason', REASON_MAX)]}
        >
          <Input.TextArea rows={4} count={{ show: true, max: REASON_MAX }} />
        </FormField>
      </FormModal>
    </Flex>
  );
}
