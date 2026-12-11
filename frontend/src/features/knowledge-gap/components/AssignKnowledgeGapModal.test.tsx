import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  type AssignKnowledgeGapRequest,
  type KnowledgeGapDetail,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { ASSIGNEE_IDS, GAP_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { AssignKnowledgeGapModal } from './AssignKnowledgeGapModal';

const FUTURE_DUE_DATE_INPUT = '31/12/2099';
const FUTURE_DUE_DATE_ISO = '2099-12-31';

function seededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

async function fillAssignment(
  user: ReturnType<typeof userEvent.setup>,
  dialog: HTMLElement,
  {
    search = 'bao',
    optionLabel = 'Phạm Quốc Bảo (bao.pham@company.example)',
    dueDate = FUTURE_DUE_DATE_INPUT,
  }: { search?: string; optionLabel?: string; dueDate?: string } = {},
) {
  const assigneeSelect = within(dialog).getByRole('combobox', { name: 'Assignee' });
  await user.click(assigneeSelect);
  await user.type(assigneeSelect, search);
  await user.click(await screen.findByText(optionLabel));

  const dueDateInput = within(dialog).getByLabelText('Due date');
  await user.click(dueDateInput);
  await user.clear(dueDateInput);
  await user.type(dueDateInput, `${dueDate}{Tab}`);
  expect(dueDateInput).toHaveValue(dueDate);
}

describe('AssignKnowledgeGapModal', () => {
  it('AC-010.5 searches assignees, submits assignment with due date, shows MSG05 and invalidates list and detail', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itUnassigned);
    const searchQueries: (string | null)[] = [];
    const submittedBodies: AssignKnowledgeGapRequest[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/knowledge-gaps/assignees')) {
        searchQueries.push(url.searchParams.get('q'));
      }
    };
    server.events.on('request:start', onRequest);
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as AssignKnowledgeGapRequest);
        return undefined;
      }),
    );

    try {
      const onClose = vi.fn();
      const { queryClient } = renderWithProviders(
        <AssignKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );
      const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries');

      const dialog = await screen.findByRole('dialog', { name: 'Assign' });
      const assigneeSelect = within(dialog).getByRole('combobox', { name: 'Assignee' });
      await user.click(assigneeSelect);
      expect(
        await screen.findByText('Lê Thu Hương (huong.le@company.example)'),
      ).toBeInTheDocument();

      await user.type(assigneeSelect, 'bao');
      await waitFor(() =>
        expect(
          screen.queryByText('Lê Thu Hương (huong.le@company.example)'),
        ).not.toBeInTheDocument(),
      );
      expect(searchQueries).toContain('bao');

      await user.click(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'));

      const dueDateInput = within(dialog).getByLabelText('Due date');
      await user.click(dueDateInput);
      await user.type(dueDateInput, `${FUTURE_DUE_DATE_INPUT}{Tab}`);
      expect(dueDateInput).toHaveValue(FUTURE_DUE_DATE_INPUT);

      await user.click(within(dialog).getByRole('button', { name: 'Save' }));

      await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
      expect(submittedBodies).toEqual([
        {
          assigneeId: ASSIGNEE_IDS.tr,
          dueDate: FUTURE_DUE_DATE_ISO,
        },
      ]);
      expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
      expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
      expect(invalidateSpy).toHaveBeenCalledWith({
        queryKey: getGetKnowledgeGapQueryKey(gap.id),
      });
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-010.5 debounces rapid assignee search input into one request', async () => {
    const user = userEvent.setup();
    const searchQueries: (string | null)[] = [];
    const onRequest = ({ request }: { request: Request }) => {
      const url = new URL(request.url);
      if (url.pathname.endsWith('/knowledge-gaps/assignees')) {
        searchQueries.push(url.searchParams.get('q'));
      }
    };
    server.events.on('request:start', onRequest);

    try {
      const onClose = vi.fn();
      renderWithProviders(
        <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Assign' });
      const assigneeSelect = within(dialog).getByRole('combobox', { name: 'Assignee' });
      await user.click(assigneeSelect);
      expect(
        await screen.findByText('Lê Thu Hương (huong.le@company.example)'),
      ).toBeInTheDocument();
      expect(searchQueries).toEqual([null]);

      await user.type(assigneeSelect, 'bao');
      // The 300 ms debounce plus the request fit in the shared 5 s wait (src/test/setup.ts).
      await waitFor(() =>
        expect(
          screen.queryByText('Lê Thu Hương (huong.le@company.example)'),
        ).not.toBeInTheDocument(),
      );
      expect(
        await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'),
      ).toBeInTheDocument();
      expect(searchQueries).toEqual([null, 'bao']);
    } finally {
      server.events.removeListener('request:start', onRequest);
    }
  });

  it('AC-010.5 requires Assignee and Due date (MSG01) and rejects a past due date (MSG_NEW_KG_1) without sending a request', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () => {
        calls += 1;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    const unassignedView = renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Assignee' })),
    ).toBeInTheDocument();
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Due date' })),
    ).toBeInTheDocument();
    expect(calls).toBe(0);
    expect(onClose).not.toHaveBeenCalled();
    unassignedView.unmount();

    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itOverdue)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );
    const overdueDialog = await screen.findByRole('dialog', { name: 'Assign' });
    await user.click(within(overdueDialog).getByRole('button', { name: 'Save' }));

    expect(await within(overdueDialog).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();
    expect(calls).toBe(0);
    expect(onClose).not.toHaveBeenCalled();
  });

  it('AC-010.5 disables Save while pending and blocks a duplicate submit (Edge 21)', async () => {
    const user = userEvent.setup();
    let calls = 0;
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', async () => {
        calls += 1;
        await pending;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await fillAssignment(user, dialog);

    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    await user.click(saveButton);

    await waitFor(() => expect(saveButton).toBeDisabled());
    expect(saveButton).toHaveAttribute('aria-busy', 'true');
    fireEvent.click(saveButton);
    fireEvent.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(onClose).not.toHaveBeenCalled();

    release();
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });

  it('AC-010.7 shows MSG_NEW_KG_1 from the server and keeps the dialog input (Edge 36)', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () =>
        problem(400, 'MSG_NEW_KG_1', {
          fieldErrors: [{ field: 'dueDate', code: 'MSG_NEW_KG_1' }],
        }),
      ),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await fillAssignment(user, dialog);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await within(dialog).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(
      within(dialog).getByText('Phạm Quốc Bảo (bao.pham@company.example)'),
    ).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Due date')).toHaveValue(FUTURE_DUE_DATE_INPUT);
  });

  it('AC-010.7 shows MSG08 for an assignee-only PM and keeps the dialog input (Edge 36)', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.hrReopened)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await fillAssignment(user, dialog);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(
      within(dialog).getByText('Phạm Quốc Bảo (bao.pham@company.example)'),
    ).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Due date')).toHaveValue(FUTURE_DUE_DATE_INPUT);
  });

  it('AC-010.7 shows MSG_NEW_KG_2 when the topic is closed and keeps the dialog input (Edge 36)', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itClosed)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    const dueDateInput = within(dialog).getByLabelText('Due date');
    await user.click(dueDateInput);
    await user.clear(dueDateInput);
    await user.type(dueDateInput, `${FUTURE_DUE_DATE_INPUT}{Tab}`);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG_NEW_KG_2'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(within(dialog).getByLabelText('Due date')).toHaveValue(FUTURE_DUE_DATE_INPUT);
  });

  it.each([
    { status: 400, code: 'MSG06' as const },
    { status: 404, code: 'MSG04' as const },
    { status: 409, code: 'MSG_NEW_KG_2' as const },
  ])(
    'AC-010.7 shows $code on HTTP $status, keeps the dialog open and sends one request',
    async ({ status, code }) => {
      const user = userEvent.setup();
      let calls = 0;
      server.use(
        http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () => {
          calls += 1;
          return problem(status, code);
        }),
      );

      const onClose = vi.fn();
      renderWithProviders(
        <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Assign' });
      await fillAssignment(user, dialog);
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));

      expect(await screen.findByText(msg(code))).toBeInTheDocument();
      expect(calls).toBe(1);
      expect(screen.getByRole('dialog', { name: 'Assign' })).toBeInTheDocument();
      expect(onClose).not.toHaveBeenCalled();
      expect(
        within(dialog).getByText('Phạm Quốc Bảo (bao.pham@company.example)'),
      ).toBeInTheDocument();
      expect(within(dialog).getByLabelText('Due date')).toHaveValue(FUTURE_DUE_DATE_INPUT);
    },
  );

  it('AC-010.7 shows MSG06 with Try again when loading assignees fails and recovers on retry', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/knowledge-gaps/assignees', () =>
        fails ? problem(500, 'MSG06') : undefined,
      ),
    );

    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={vi.fn()} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    const alert = await within(dialog).findByRole('alert');
    expect(alert).toHaveTextContent(msg('MSG06'));

    fails = false;
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() => expect(within(dialog).queryByRole('alert')).not.toBeInTheDocument());

    await user.click(within(dialog).getByRole('combobox', { name: 'Assignee' }));
    expect(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)')).toBeInTheDocument();
  });
});
