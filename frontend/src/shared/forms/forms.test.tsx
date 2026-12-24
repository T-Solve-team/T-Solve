import { act, cleanup, screen } from '@testing-library/react';
import { Form, Input } from 'antd';
import { ApiError } from '@/shared/api';
import { msg } from '@/shared/messages';
import { AppForm, FormField } from '@/shared/ui';
import { renderWithProviders } from '@/test/render';
import { applyApiErrors } from './apply-api-errors';
import { rules } from './rules';

type Values = { reason?: string; email?: string; days?: unknown };

function setup() {
  let formRef: ReturnType<typeof Form.useForm<Values>>[0] | undefined;
  function Harness() {
    const [form] = Form.useForm<Values>();
    formRef = form;
    return (
      <AppForm<Values> form={form}>
        <FormField<Values>
          name="reason"
          label="Reason"
          rules={[rules.required('Reason'), rules.maxLength('Reason', 5)]}
        >
          <Input.TextArea />
        </FormField>
        <FormField<Values> name="email" label="Email" rules={[rules.email()]}>
          <Input />
        </FormField>
        <FormField<Values> name="days" label="Days" rules={[rules.wholeNumberMin(1)]}>
          <Input />
        </FormField>
      </AppForm>
    );
  }
  renderWithProviders(<Harness />);
  if (!formRef) throw new Error('form not created');
  return formRef;
}

describe('form rules and server errors', () => {
  beforeEach(() => vi.useFakeTimers({ shouldAdvanceTime: true }));

  afterEach(async () => {
    cleanup();
    try {
      // Ant Design's delayed form state can outlive unmount; settle it before JSDOM closes.
      await act(() => vi.runOnlyPendingTimersAsync());
      expect(vi.getTimerCount()).toBe(0);
    } finally {
      vi.useRealTimers();
    }
  });

  it('validates required, maxLength, email and wholeNumberMin rules and puts server field errors under their field', async () => {
    const form = setup();

    await act(async () => {
      form.setFieldsValue({ reason: '   ' });
      await form.validateFields(['reason']).catch(() => undefined);
    });
    expect(await screen.findByText(msg('MSG01', { field_name: 'Reason' }))).toBeInTheDocument();

    await act(async () => {
      form.setFieldsValue({ reason: 'too long' });
      await form.validateFields(['reason']).catch(() => undefined);
    });
    expect(
      await screen.findByText(msg('MSG02', { field_name: 'Reason', max_length: 5 })),
    ).toBeInTheDocument();

    await act(async () => {
      form.setFieldsValue({ email: 'not-an-email' });
      await form.validateFields(['email']).catch(() => undefined);
    });
    expect(await screen.findByText(msg('MSG03'))).toBeInTheDocument();

    await act(async () => {
      form.setFieldsValue({ email: 'user@company.example' });
      await expect(form.validateFields(['email'])).resolves.toMatchObject({
        email: 'user@company.example',
      });
    });

    for (const valid of [undefined, null, '', 1, '5']) {
      await act(async () => {
        form.setFieldsValue({ days: valid });
        await expect(form.validateFields(['days'])).resolves.toBeDefined();
      });
    }

    for (const invalid of [0, 1.5, 'abc']) {
      await act(async () => {
        form.setFieldsValue({ days: invalid });
        await expect(form.validateFields(['days'])).rejects.toMatchObject({
          errorFields: [{ name: ['days'], errors: [msg('MSG44')] }],
        });
      });
    }
    expect(await screen.findByText(msg('MSG44'))).toBeInTheDocument();

    const error = new ApiError({
      status: 400,
      code: 'MSG01',
      fieldErrors: [{ field: 'reason', code: 'MSG01', params: { field_name: 'Reason' } }],
    });
    let applied = false;
    act(() => {
      applied = applyApiErrors(form, error);
    });
    expect(applied).toBe(true);
    expect(await screen.findByText(msg('MSG01', { field_name: 'Reason' }))).toBeInTheDocument();
  });

  it('returns false when the error has no field errors without leaking form timers (BUG-072)', () => {
    const form = setup();
    expect(applyApiErrors(form, new ApiError({ status: 409, code: 'MSG06' }))).toBe(false);
  });
});
