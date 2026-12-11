import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import {
  getGetKnowledgeGapQueryKey,
  getListKnowledgeGapsQueryKey,
  type KnowledgeGapDetail,
  type RenameKnowledgeGapRequest,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { GAP_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { RenameKnowledgeGapModal } from './RenameKnowledgeGapModal';

function seededGap(id: string): KnowledgeGapDetail {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

describe('RenameKnowledgeGapModal', () => {
  it('AC-010.5 pre-fills the title, submits the trimmed title, shows MSG05 and invalidates list and detail', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itUnassigned);
    const submittedBodies: RenameKnowledgeGapRequest[] = [];
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as RenameKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    const { queryClient } = renderWithProviders(
      <RenameKnowledgeGapModal gap={gap} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );
    const invalidateSpy = vi.spyOn(queryClient, 'invalidateQueries');

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');
    expect(titleInput).toHaveValue(gap.title);

    await user.clear(titleInput);
    await user.paste('  SSO setup on Linux laptops  ');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([{ title: 'SSO setup on Linux laptops' }]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
    expect(invalidateSpy).toHaveBeenCalledWith({
      queryKey: getGetKnowledgeGapQueryKey(gap.id),
    });
  });

  it('AC-010.5 enforces required title (MSG01) and 120-character limit (MSG02) without cutting pasted text', async () => {
    const user = userEvent.setup();
    let calls = 0;
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', () => {
        calls += 1;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');

    await user.clear(titleInput);
    await user.type(titleInput, '   ');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Title' })),
    ).toBeInTheDocument();
    expect(calls).toBe(0);

    const tooLong = 'a'.repeat(121);
    await user.clear(titleInput);
    await user.paste(tooLong);
    expect(titleInput).toHaveValue(tooLong);

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Title', max_length: 120 })),
    ).toBeInTheDocument();
    expect(calls).toBe(0);
    expect(onClose).not.toHaveBeenCalled();
  });

  it('120 emoji pass and 121 show MSG02 (BUG-446)', async () => {
    const user = userEvent.setup();
    const submittedBodies: RenameKnowledgeGapRequest[] = [];
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', async ({ request }) => {
        submittedBodies.push((await request.clone().json()) as RenameKnowledgeGapRequest);
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');

    const title121Emoji = '🚀'.repeat(121);
    await user.clear(titleInput);
    await user.paste(title121Emoji);
    expect(titleInput).toHaveValue(title121Emoji);
    expect(within(dialog).getByText(/^121\s*\/\s*120$/)).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Title', max_length: 120 })),
    ).toBeInTheDocument();
    expect(submittedBodies).toHaveLength(0);
    expect(onClose).not.toHaveBeenCalled();

    const title120Emoji = '🚀'.repeat(120);
    await user.clear(titleInput);
    await user.paste(title120Emoji);
    expect(titleInput).toHaveValue(title120Emoji);
    expect(within(dialog).getByText(/^120\s*\/\s*120$/)).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Save' }));
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([{ title: title120Emoji }]);
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
  });

  it('AC-010.5 disables Save while rename is pending and prevents duplicate submits', async () => {
    const user = userEvent.setup();
    let calls = 0;
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', async () => {
        calls += 1;
        await pending;
        return undefined;
      }),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');
    await user.clear(titleInput);
    await user.paste('Linux SSO login loop');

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

  it('AC-010.7 shows MSG08 for an assignee-only PM and keeps the typed title', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.hrReopened)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');
    await user.clear(titleInput);
    await user.paste('Updated onboarding checklist');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(titleInput).toHaveValue('Updated onboarding checklist');
  });

  it('AC-010.7 shows server MSG02 field error and keeps the typed title', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', () =>
        problem(400, 'MSG02', {
          fieldErrors: [
            { field: 'title', code: 'MSG02', params: { field_name: 'Title', max_length: 120 } },
          ],
        }),
      ),
    );

    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');
    await user.clear(titleInput);
    await user.paste('Linux SSO configuration');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Title', max_length: 120 })),
    ).toBeInTheDocument();
    expect(onClose).not.toHaveBeenCalled();
    expect(titleInput).toHaveValue('Linux SSO configuration');
  });

  it.each([
    {
      label: 'with fieldErrors',
      response: () =>
        problem(400, 'MSG01', {
          fieldErrors: [{ field: 'title', code: 'MSG01', params: { field_name: 'Title' } }],
        }),
    },
    { label: 'without fieldErrors', response: () => problem(400, 'MSG01') },
  ])(
    'AC-010.7 shows server MSG01 for title ($label), keeps the dialog open and sends one request',
    async ({ response }) => {
      const user = userEvent.setup();
      let calls = 0;
      server.use(
        http.put('*/api/v1/knowledge-gaps/:gapId/title', () => {
          calls += 1;
          return response();
        }),
      );

      const onClose = vi.fn();
      renderWithProviders(
        <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Rename' });
      const titleInput = within(dialog).getByRole('textbox', { name: 'Title' });
      await user.clear(titleInput);
      await user.paste('Linux SSO configuration');
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));

      expect(
        await within(dialog).findByText(msg('MSG01', { field_name: 'Title' })),
      ).toBeInTheDocument();
      expect(calls).toBe(1);
      expect(onClose).not.toHaveBeenCalled();
      expect(titleInput).toHaveValue('Linux SSO configuration');
    },
  );

  it.each([
    { status: 404, code: 'MSG04' as const },
    { status: 409, code: 'MSG_NEW_KG_2' as const },
    { status: 500, code: 'MSG06' as const },
  ])(
    'AC-010.7 shows $code on HTTP $status, keeps the dialog open and sends one request',
    async ({ status, code }) => {
      const user = userEvent.setup();
      let calls = 0;
      server.use(
        http.put('*/api/v1/knowledge-gaps/:gapId/title', () => {
          calls += 1;
          return problem(status, code);
        }),
      );

      const onClose = vi.fn();
      renderWithProviders(
        <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.itUnassigned)} isOpen onClose={onClose} />,
        { role: 'PROJECT_MANAGER' },
      );

      const dialog = await screen.findByRole('dialog', { name: 'Rename' });
      const titleInput = within(dialog).getByRole('textbox', { name: 'Title' });
      await user.clear(titleInput);
      await user.paste('Linux SSO configuration');
      await user.click(within(dialog).getByRole('button', { name: 'Save' }));

      expect(await screen.findByText(msg(code))).toBeInTheDocument();
      expect(calls).toBe(1);
      expect(onClose).not.toHaveBeenCalled();
      expect(titleInput).toHaveValue('Linux SSO configuration');
    },
  );
});
