import { DatePicker, Flex, Form, Select, type FormRule } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useEffect, useMemo, useRef, useState } from 'react';
import {
  isUnauthorizedError,
  type KnowledgeGapAssignee,
  type KnowledgeGapDetail,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { APP_TIME_ZONE } from '@/shared/lib';
import { msg, showMessage } from '@/shared/messages';
import { ErrorState, FormField, FormModal } from '@/shared/ui';
import {
  useAssignKnowledgeGapAction,
  useKnowledgeGapAssigneeSearch,
} from '../hooks/useKnowledgeGapActions';

const SEARCH_DELAY_MS = 300;

type AssignFormValues = {
  assigneeId?: string;
  dueDate?: Dayjs | null;
};

type AssigneeSelectOption = {
  value: string;
  label: string;
};

type AssignKnowledgeGapModalProps = {
  gap: Pick<KnowledgeGapDetail, 'id' | 'assignee' | 'dueDate'>;
  isOpen: boolean;
  onClose: () => void;
};

function todayInWorkspaceZone(now = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: APP_TIME_ZONE,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(now);
  // formatToParts always returns the year, month and day parts asked for above.
  const { year, month, day } = Object.fromEntries(
    parts.map((part) => [part.type, part.value]),
  ) as Record<'year' | 'month' | 'day', string>;
  return `${year}-${month}-${day}`;
}

function assigneeLabel(assignee: KnowledgeGapAssignee): string {
  return assignee.fullName ? `${assignee.fullName} (${assignee.email})` : assignee.email;
}

const DUE_DATE_RULES: FormRule[] = [
  {
    required: true,
    type: 'object',
    message: msg('MSG01', { field_name: 'Due date' }),
  },
  {
    validator: (_rule, value: Dayjs | null | undefined) => {
      // An empty Due date is the required rule's error, not this one's.
      return value?.isBefore(dayjs(todayInWorkspaceZone()), 'day')
        ? Promise.reject(new Error(msg('MSG_NEW_KG_1')))
        : Promise.resolve();
    },
  },
];

/**
 * Assign Knowledge gap dialog (knowledge-gap STORY-004, AC-010.5, AC-010.7).
 * Searches eligible Accounts and requires a due date no earlier than today.
 */
export function AssignKnowledgeGapModal({ gap, isOpen, onClose }: AssignKnowledgeGapModalProps) {
  const [form] = Form.useForm<AssignFormValues>();
  const [search, setSearch] = useState('');
  const [q, setQ] = useState('');
  const [pickedOption, setPickedOption] = useState<AssigneeSelectOption | null>(null);
  const assignees = useKnowledgeGapAssigneeSearch(q, isOpen);
  const assign = useAssignKnowledgeGapAction();
  const submitting = useRef(false);

  useEffect(() => {
    const timer = setTimeout(() => setQ(search.trim()), SEARCH_DELAY_MS);
    return () => clearTimeout(timer);
  }, [search]);

  const initialDueDate = useMemo(
    () => (gap.dueDate ? dayjs(gap.dueDate) : undefined),
    [gap.dueDate],
  );

  const fetchedOptions: AssigneeSelectOption[] = (assignees.data ?? []).map((account) => ({
    value: account.id,
    label: assigneeLabel(account),
  }));
  const fallbackOption: AssigneeSelectOption | null =
    pickedOption ?? (gap.assignee ? { value: gap.assignee.id, label: gap.assignee.name } : null);
  const options =
    search.trim() === '' &&
    fallbackOption &&
    !fetchedOptions.some((option) => option.value === fallbackOption.value)
      ? [fallbackOption, ...fetchedOptions]
      : fetchedOptions;

  function resetAndClose() {
    setSearch('');
    setQ('');
    setPickedOption(null);
    onClose();
  }

  function handleSubmit(values: AssignFormValues) {
    if (submitting.current || !values.assigneeId || !values.dueDate) return;
    submitting.current = true;
    assign.mutate(
      {
        gapId: gap.id,
        data: {
          assigneeId: values.assigneeId,
          dueDate: values.dueDate.format('YYYY-MM-DD'),
        },
      },
      {
        onSuccess: resetAndClose,
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (applyApiErrors(form, error)) return;
          if (error.code === 'MSG_NEW_KG_1') {
            form.setFields([{ name: 'dueDate', errors: [msg('MSG_NEW_KG_1')] }]);
            return;
          }
          showMessage(error.code, error.params);
        },
        onSettled: () => {
          submitting.current = false;
        },
      },
    );
  }

  return (
    <FormModal<AssignFormValues>
      isOpen={isOpen}
      title="Assign"
      form={form}
      okText="Save"
      isSubmitting={assign.isPending}
      onSubmit={handleSubmit}
      onCancel={resetAndClose} // antd ignores Cancel and Escape while isSubmitting (confirmLoading)
    >
      <Flex vertical gap="middle">
        {assignees.isError && (
          <ErrorState error={assignees.error} onRetry={() => void assignees.refetch()} />
        )}
        <FormField<AssignFormValues>
          name="assigneeId"
          label="Assignee"
          initialValue={gap.assignee?.id}
          rules={[rules.required('Assignee')]}
        >
          <Select<string, AssigneeSelectOption>
            aria-label="Assignee"
            showSearch
            filterOption={false}
            onSearch={setSearch}
            onSelect={(value, option) => setPickedOption({ value, label: option.label })}
            loading={assignees.isFetching}
            disabled={assign.isPending}
            notFoundContent={assignees.isFetching ? undefined : msg('MSG04')}
            virtual={false}
            options={options}
          />
        </FormField>
        <FormField<AssignFormValues>
          name="dueDate"
          label="Due date"
          initialValue={initialDueDate}
          rules={DUE_DATE_RULES}
        >
          <DatePicker
            format="DD/MM/YYYY"
            disabled={assign.isPending}
            disabledDate={(date) => date.format('YYYY-MM-DD') < todayInWorkspaceZone()}
          />
        </FormField>
      </Flex>
    </FormModal>
  );
}
