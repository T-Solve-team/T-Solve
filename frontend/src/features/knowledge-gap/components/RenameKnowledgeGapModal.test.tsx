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
  it('AC-010.5 pre-fills the title, enforces required (MSG01) and 120 code points (MSG02, BUG-446), submits the trimmed title, shows MSG05, invalidates list and detail, and closes on Cancel', async () => {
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
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    expect(titleInput).toHaveValue(gap.title);

    // Required: a blank title is refused.
    await user.clear(titleInput);
    await user.type(titleInput, '   ');
    await user.click(saveButton);
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Title' })),
    ).toBeInTheDocument();
    expect(submittedBodies).toHaveLength(0);

    // 121 characters are kept in the field (never cut) and refused.
    const tooLong = 'a'.repeat(121);
    await user.clear(titleInput);
    await user.paste(tooLong);
    expect(titleInput).toHaveValue(tooLong);
    await user.click(saveButton);
    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Title', max_length: 120 })),
    ).toBeInTheDocument();
    expect(submittedBodies).toHaveLength(0);

    // The limit counts code points: 121 emoji fail, 120 pass (BUG-446).
    const title121Emoji = '🚀'.repeat(121);
    await user.clear(titleInput);
    await user.paste(title121Emoji);
    expect(titleInput).toHaveValue(title121Emoji);
    expect(within(dialog).getByText(/^121\s*\/\s*120$/)).toBeInTheDocument();
    await user.click(saveButton);
    expect(
      await within(dialog).findByText(msg('MSG02', { field_name: 'Title', max_length: 120 })),
    ).toBeInTheDocument();
    expect(submittedBodies).toHaveLength(0);
    expect(onClose).not.toHaveBeenCalled();

    const title120Emoji = '🚀'.repeat(120);
    await user.clear(titleInput);
    await user.paste(title120Emoji);
    expect(within(dialog).getByText(/^120\s*\/\s*120$/)).toBeInTheDocument();
    await user.click(saveButton);
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(submittedBodies).toEqual([{ title: title120Emoji }]);
    await waitFor(() => expect(saveButton).toBeEnabled());

    // The title is trimmed before it is sent.
    await user.clear(titleInput);
    await user.paste('  SSO setup on Linux laptops  ');
    await user.click(saveButton);
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(2));
    expect(submittedBodies.at(-1)).toEqual({ title: 'SSO setup on Linux laptops' });
    await waitFor(() => expect(screen.getAllByText(msg('MSG05'))).toHaveLength(2));
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getListKnowledgeGapsQueryKey() });
    expect(invalidateSpy).toHaveBeenCalledWith({ queryKey: getGetKnowledgeGapQueryKey(gap.id) });

    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(onClose).toHaveBeenCalledTimes(3);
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
    const form = document.querySelector('form');
    if (!form) throw new Error('Missing form of the dialog');
    fireEvent.submit(form);
    fireEvent.keyDown(dialog, { key: 'Escape', keyCode: 27 });
    expect(onClose).not.toHaveBeenCalled();

    release();
    await waitFor(() => expect(onClose).toHaveBeenCalledTimes(1));
    expect(calls).toBe(1);
  });

  it('AC-010.7 shows the catalog message of every server error, keeps the dialog open and the typed title', async () => {
    const user = userEvent.setup();
    const onClose = vi.fn();
    renderWithProviders(
      <RenameKnowledgeGapModal gap={seededGap(GAP_IDS.hrReopened)} isOpen onClose={onClose} />,
      { role: 'PROJECT_MANAGER' },
    );

    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByRole('textbox', { name: 'Title' });
    const saveButton = within(dialog).getByRole('button', { name: 'Save' });
    await user.clear(titleInput);
    await user.paste('Linux SSO configuration');

    // The seeded handler: an assignee-only PM may not rename (403 MSG08).
    await user.click(saveButton);
    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();

    let calls = 0;
    let respond: () => Response | undefined = () => undefined;
    server.use(
      http.put('*/api/v1/knowledge-gaps/:gapId/title', () => {
        calls += 1;
        return respond();
      }),
    );
    const submitWith = async (response: () => Response | undefined) => {
      respond = response;
      await waitFor(() => expect(saveButton).toBeEnabled());
      await user.click(saveButton);
      await waitFor(() => expect(saveButton).toBeEnabled());
    };
    const titleMsg = (code: 'MSG01' | 'MSG02') =>
      msg(
        code,
        code === 'MSG01' ? { field_name: 'Title' } : { field_name: 'Title', max_length: 120 },
      );

    await submitWith(() =>
      problem(400, 'MSG02', {
        fieldErrors: [
          { field: 'title', code: 'MSG02', params: { field_name: 'Title', max_length: 120 } },
        ],
      }),
    );
    expect(await within(dialog).findByText(titleMsg('MSG02'))).toBeInTheDocument();

    await submitWith(() =>
      problem(400, 'MSG01', {
        fieldErrors: [{ field: 'title', code: 'MSG01', params: { field_name: 'Title' } }],
      }),
    );
    expect(await within(dialog).findByText(titleMsg('MSG01'))).toBeInTheDocument();

    await submitWith(() => problem(400, 'MSG02'));
    expect(await within(dialog).findByText(titleMsg('MSG02'))).toBeInTheDocument();

    await submitWith(() => problem(400, 'MSG01'));
    expect(await within(dialog).findByText(titleMsg('MSG01'))).toBeInTheDocument();

    await submitWith(() => problem(404, 'MSG04'));
    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    await submitWith(() => problem(409, 'MSG_NEW_KG_2'));
    expect(await screen.findByText(msg('MSG_NEW_KG_2'))).toBeInTheDocument();
    await submitWith(() => problem(500, 'MSG06'));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();

    // A 401 is left to the session handler: no message of its own.
    await submitWith(() => problem(401, 'MSG07'));
    expect(screen.queryByText(msg('MSG07'))).not.toBeInTheDocument();

    expect(calls).toBe(8);
    expect(onClose).not.toHaveBeenCalled();
    expect(titleInput).toHaveValue('Linux SSO configuration');
  });
});
