import { useMutation } from '@tanstack/react-query';
import { Form, Input } from 'antd';
import { useState } from 'react';
import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AppProviders } from '@/app/providers/AppProviders';
import { rules } from '@/shared/forms';
import { renderWithProviders } from '@/test/render';
import { FormField } from '../AppForm';
import { FormModal } from './FormModal';

type MutationFormProps = {
  onSubmit: () => void;
  request?: () => Promise<void>;
};

function MutationForm({ onSubmit, request }: MutationFormProps) {
  const [form] = Form.useForm<{ recipient: string }>();
  const mutation = useMutation({ mutationFn: request, meta: { handlesOwnErrors: true } });
  return (
    <FormModal
      isOpen
      title="Hand Over Responsibilities"
      form={form}
      okText="Save"
      isSubmitting={mutation.isPending}
      onSubmit={() => {
        onSubmit();
        if (request) mutation.mutate();
      }}
      onCancel={() => undefined}
    >
      <FormField name="recipient" label="Recipient" rules={[rules.required('Recipient')]}>
        <Input />
      </FormField>
    </FormModal>
  );
}

describe('FormModal submission', () => {
  it('submits once on double click and allows retry after failure (BUG-068)', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    let failRequest: (error: Error) => void = () => undefined;
    const request = new Promise<void>((_, reject) => {
      failRequest = reject;
    });
    renderWithProviders(<MutationForm onSubmit={onSubmit} request={() => request} />);
    await user.type(screen.getByRole('textbox', { name: 'Recipient' }), 'Alex');
    const save = screen.getByRole('button', { name: 'Save' });

    await user.dblClick(save);
    await waitFor(() => expect(save).toBeDisabled());
    expect(onSubmit).toHaveBeenCalledTimes(1);

    failRequest(new Error('Request failed'));
    await waitFor(() => expect(save).toBeEnabled());
    await user.click(save);
    await waitFor(() => expect(onSubmit).toHaveBeenCalledTimes(2));
  });

  it('submits again after the parent starts no request (BUG-068)', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    renderWithProviders(<MutationForm onSubmit={onSubmit} />);
    await user.type(screen.getByRole('textbox', { name: 'Recipient' }), 'Alex');
    const save = screen.getByRole('button', { name: 'Save' });

    await user.click(save);
    await waitFor(() => expect(onSubmit).toHaveBeenCalledTimes(1));
    await user.click(save);
    await waitFor(() => expect(onSubmit).toHaveBeenCalledTimes(2));
  });
});

function PendingForm({ action }: { action: string }) {
  const [form] = Form.useForm();
  const [isSubmitting, setSubmitting] = useState(true);
  return (
    <>
      <button onClick={() => setSubmitting(true)}>Start request</button>
      <button onClick={() => setSubmitting(false)}>Finish request</button>
      <FormModal
        isOpen
        title="Hand Over Responsibilities"
        form={form}
        okText={action}
        isSubmitting={isSubmitting}
        onSubmit={() => undefined}
        onCancel={() => undefined}
      >
        <Input aria-label="Recipient" defaultValue="Selected manager" />
      </FormModal>
    </>
  );
}

describe('FormModal action accessibility', () => {
  it('keeps Save and Deactivate as their accessible names during submission and spinner exit (BUG-075, BUG-076, BUG-077, BUG-078, BUG-079)', async () => {
    const user = userEvent.setup();
    const { rerender, queryClient } = renderWithProviders(<PendingForm action="Save" />);

    for (const [index, action] of (['Save', 'Deactivate'] as const).entries()) {
      if (index > 0) {
        rerender(
          <AppProviders queryClient={queryClient}>
            <PendingForm action={action} />
          </AppProviders>,
        );
        await user.click(screen.getByRole('button', { name: 'Start request' }));
      }
      const submit = screen.getByRole('button', { name: action });
      expect(submit).toBeDisabled();
      expect(submit).toHaveAttribute('aria-busy', 'true');
      await user.click(screen.getByRole('button', { name: 'Finish request' }));
      expect(screen.getByRole('button', { name: action })).toBe(submit);
      expect(submit).toBeEnabled();
      expect(submit).toHaveAttribute('aria-busy', 'false');
      expect(screen.getByRole('textbox', { name: 'Recipient' })).toHaveValue('Selected manager');
    }
  });
});
