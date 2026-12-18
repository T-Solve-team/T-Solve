import { Form, Input, type FormRule } from 'antd';
import { useRef } from 'react';
import {
  isUnauthorizedError,
  type KnowledgeGapDetail,
  type RenameKnowledgeGapRequest,
} from '@/shared/api';
import { applyApiErrors, rules } from '@/shared/forms';
import { msg, showMessage } from '@/shared/messages';
import { FormField, FormModal } from '@/shared/ui';
import { useRenameKnowledgeGapAction } from '../hooks/useKnowledgeGapActions';

const TITLE_MAX = 120;

function countCodePoints(text: string): number {
  return [...text].length;
}

function maxCodePoints(label: string, max: number): FormRule {
  return {
    // The Input always holds a string (the gap's title or what the user typed).
    validator: (_rule, value: string) => {
      return countCodePoints(value.trim()) <= max
        ? Promise.resolve()
        : Promise.reject(new Error(msg('MSG02', { field_name: label, max_length: max })));
    },
  };
}

type RenameKnowledgeGapModalProps = {
  gap: Pick<KnowledgeGapDetail, 'id' | 'title'>;
  isOpen: boolean;
  onClose: () => void;
};

/**
 * Rename Knowledge gap dialog (knowledge-gap STORY-007, AC-010.5, AC-010.7).
 * Enforces a trimmed 1 to 120 character title without truncating pasted input.
 */
export function RenameKnowledgeGapModal({ gap, isOpen, onClose }: RenameKnowledgeGapModalProps) {
  const [form] = Form.useForm<RenameKnowledgeGapRequest>();
  const rename = useRenameKnowledgeGapAction();
  const submitting = useRef(false);

  function handleSubmit(values: RenameKnowledgeGapRequest) {
    if (submitting.current) return;
    submitting.current = true;
    rename.mutate(
      {
        gapId: gap.id,
        data: { title: values.title.trim() },
      },
      {
        onSuccess: onClose,
        onError: (error) => {
          if (isUnauthorizedError(error)) return;
          if (applyApiErrors(form, error)) return;
          if (error.code === 'MSG01') {
            form.setFields([
              {
                name: 'title',
                errors: [msg('MSG01', { field_name: 'Title', ...error.params })],
              },
            ]);
            return;
          }
          if (error.code === 'MSG02') {
            form.setFields([
              {
                name: 'title',
                errors: [
                  msg('MSG02', { field_name: 'Title', max_length: TITLE_MAX, ...error.params }),
                ],
              },
            ]);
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
    <FormModal<RenameKnowledgeGapRequest>
      isOpen={isOpen}
      title="Rename"
      form={form}
      okText="Save"
      isSubmitting={rename.isPending}
      onSubmit={handleSubmit}
      onCancel={onClose} // antd ignores Cancel and Escape while isSubmitting (confirmLoading)
    >
      <FormField<RenameKnowledgeGapRequest>
        name="title"
        label="Title"
        initialValue={gap.title}
        rules={[rules.required('Title'), maxCodePoints('Title', TITLE_MAX)]}
      >
        <Input
          count={{ show: true, max: TITLE_MAX, strategy: countCodePoints }}
          disabled={rename.isPending}
        />
      </FormField>
    </FormModal>
  );
}
