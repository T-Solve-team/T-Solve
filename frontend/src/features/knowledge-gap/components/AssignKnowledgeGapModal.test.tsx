import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  type AssignKnowledgeGapRequest,
  type KnowledgeGapDetail,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { todayIn } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { ASSIGNEE_IDS, GAP_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { AssignKnowledgeGapModal } from './AssignKnowledgeGapModal';

const FUTURE_DUE_DATE_INPUT = '31/12/2099';
const FUTURE_DUE_DATE_ISO = '2099-12-31';
const BAO_LABEL = 'Phạm Quốc Bảo (bao.pham@company.example)';
const HUONG_LABEL = 'Lê Thu Hương (huong.le@company.example)';

function seededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

async function fillAssignment(
  user: ReturnType<typeof userEvent.setup>,
  dialog: HTMLElement,
  { search = 'bao', optionLabel = BAO_LABEL, dueDate = FUTURE_DUE_DATE_INPUT } = {},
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
  it('AC-010.5 requires Assignee and Due date (MSG01), debounces the assignee search into one request, submits the assignment, shows MSG05, invalidates list and detail, and closes on Cancel', async () => {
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
    onTestFinished(() => {
      server.events.removeListener('request:start', onRequest);
    });
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as AssignKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <AssignKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries');

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Assignee' })),
    ).toBeInTheDocument();
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Due date' })),
    ).toBeInTheDocument();
    expect(submittedBodies).toHaveLength(0);
    expect(onClose).not.toHaveBeenCalled();

    const assigneeSelect = within(dialog).getByRole('combobox', { name: 'Assignee' });
    await user.click(assigneeSelect);
    expect(await screen.findByText(HUONG_LABEL)).toBeInTheDocument();
    expect(searchQueries).toEqual([null]);

    await user.type(assigneeSelect, 'bao');
    // The 300 ms debounce plus the request fit in the shared 5 s wait (src/test/setup.ts).
    await waitFor(() => expect(screen.queryByText(HUONG_LABEL)).not.toBeInTheDocument());
    expect(searchQueries).toEqual([null, 'bao']);
    await user.click(await screen.findByText(BAO_LABEL));

    const dueDateInput = within(dialog).getByLabelText('Due date');
    await user.click(dueDateInput);
    await user.type(dueDateInput, `${FUTURE_DUE_DATE_INPUT}{Tab}`);
    expect(dueDateInput).toHaveValue(FUTURE_DUE_DATE_INPUT);

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([
      { assigneeId: ASSIGNEE_IDS.tr, dueDate: FUTURE_DUE_DATE_ISO },
    ]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getGetKnowledgeGapQueryKey(gap.id) });

    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(onClose).toHaveBeenCalledTimes(2);
  });

  it('AC-010.5 rejects a past due date (MSG_NEW_KG_1) and a cleared one (MSG01) without sending a request', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () => {
        calls += 1;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={seededGap(GAP_IDS.itOverdue)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Assign' });
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(await within(dialog).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();

    const clearIcon = dialog.querySelector('.ant-picker-clear');
    if (!clearIcon) throw new Error('Missing clear icon of the Due date');
    fireEvent.mouseDown(clearIcon);
    fireEvent.click(clearIcon);
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Due date' })),
    ).toBeInTheDocument();
    expect(calls).toBe(0);
    expect(onClose).not.toHaveBeenCalled();
  });

  it("AC-010.5 takes today from the Workspace's time zone (BUG-575)", async () => {
    const user = userEvent.setup();
    // Pago Pago (UTC-11) starts a day 25 hours after Kiritimati (UTC+14): always an earlier date there.
    const dueDate = todayIn('Pacific/Pago_Pago');
    const gap = { ...seededGap(GAP_IDS.itOverdue), dueDate };
    const save = async () => {
      const dialog = await screen.findByRole('dialog', { name: 'Assign' });
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));
      return dialog;
    };

    const late = renderWithProviders(
      <AssignKnowledgeGapModal gap={gap} isOpen onClose={vi.fn()} timeZone="Pacific/Kiritimati" />,
      { role: 'PROJECT_MANAGER' },
    );
    expect(await within(await save()).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();
    late.unmount();

    const onClose = vi.fn();
    renderWithProviders(
      <AssignKnowledgeGapModal gap={gap} isOpen onClose={onClose} timeZone="Pacific/Pago_Pago" />,
      { role: 'PROJECT_MANAGER' },
    );
    server.use(http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () => HttpResponse.json(gap)));
    await save();
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect(screen.queryByText(msg('MSG_NEW_KG_1'))).not.toBeInTheDocument();
  });

  it('AC-010.5 disables Save while pending and blocks a duplicate submit and a close (Edge 21)', async () => {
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
    const form = document.querySelector('form');
    if (!form) throw new Error('Missing form of the dialog');
    fireEvent.submit(form);
    fireEvent.keyDown(dialog, { key: 'Escape', keyCode: 27 });
    expect(onClose).not.toHaveBeenCalled();

    release();
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });

  it('AC-010.7 shows the catalog message of every server error and keeps the dialog input (Edge 36)', async () => {
    const user = userEvent.setup();
    let calls = 0;
    let respond: () => Response | undefined = () => undefined;
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/assignment', () => {
        calls += 1;
        return respond();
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
    const submitWith = async (response: () => Response | undefined) => {
      respond = response;
      await waitFor(() => expect(saveButton).toBeEnabled());
      await user.click(saveButton);
      await waitFor(() => expect(saveButton).toBeEnabled());
    };

    await submitWith(() =>
      problem(400, 'MSG_NEW_KG_1', { fieldErrors: [{ field: 'dueDate', code: 'MSG_NEW_KG_1' }] }),
    );
    expect(await within(dialog).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();

    await submitWith(() => problem(400, 'MSG_NEW_KG_1'));
    expect(await within(dialog).findByText(msg('MSG_NEW_KG_1'))).toBeInTheDocument();

    for (const [status, code] of [
      [403, 'MSG08'],
      [400, 'MSG06'],
      [404, 'MSG04'],
      [409, 'MSG_NEW_KG_2'],
    ] as const) {
      await submitWith(() => problem(status, code));
      expect(await screen.findByText(msg(code))).toBeInTheDocument();
    }

    // A 401 is left to the session handler: no message of its own.
    await submitWith(() => problem(401, 'MSG07'));
    expect(screen.queryByText(msg('MSG07'))).not.toBeInTheDocument();

    expect(calls).toBe(7);
    expect(onClose).not.toHaveBeenCalled();
    expect(within(dialog).getByText(BAO_LABEL)).toBeInTheDocument();
    expect(within(dialog).getByLabelText('Due date')).toHaveValue(FUTURE_DUE_DATE_INPUT);
  });

  it('AC-010.7 shows MSG06 with Try again when loading assignees fails and recovers on retry, labelling an Account without a name by its email', async () => {
    const user = userEvent.setup();
    let fails = true;
    server.use(
      http.get('*/api/v1/knowledge-gaps/assignees', () =>
        fails
          ? problem(500, 'MSG06')
          : HttpResponse.json([
              { id: ASSIGNEE_IDS.tr, fullName: 'Phạm Quốc Bảo', email: 'bao.pham@company.example' },
              { id: ASSIGNEE_IDS.km, fullName: null, email: 'no.name@company.example' },
            ]),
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
    expect(await screen.findByText(BAO_LABEL)).toBeInTheDocument();
    expect(screen.getByText('no.name@company.example')).toBeInTheDocument();
  });
});
