import {
  abandonSolutionUpdateDraft,
  getReviewTicketDetail,
  saveSolutionUpdateDraft,
  startSolutionUpdate,
  submitSolutionUpdateDraft,
} from '@/shared/api';

const CHAIN_V2_ID = '5ea70000-0000-4000-8000-000000000001';
const SEEDED_DRAFT_ID = '7a1c0000-0000-4000-8000-000000000029';
const SEEDED_DRAFT_OLD_ID = '7a1c0000-0000-4000-8000-000000000129';
const NEEDS_UPDATE_ID = '7a1c0000-0000-4000-8000-000000000030';
const UNKNOWN_ID = '00000000-0000-4000-8000-0000000000ff';
const CONFLICT = { status: 409, code: 'MSG06' };

// Mock-internal: the screens' own tests replace these handlers per case, so this test keeps the branches of
// handlers.ts that no screen sends (kept for coverage, not a spec criterion).
describe('tickets mock handlers', () => {
  it('serves Ticket Detail with versions and runs the Update Solution draft flow with its refusals', async () => {
    const chain = await getReviewTicketDetail(CHAIN_V2_ID);
    expect(chain.versions?.map((item) => item.version)).toEqual([1, 2]);
    await expect(getReviewTicketDetail(UNKNOWN_ID)).rejects.toBeDefined();

    // Unknown ids are left to the other features' mocks (whatever they answer).
    await Promise.allSettled([
      startSolutionUpdate(UNKNOWN_ID),
      saveSolutionUpdateDraft(UNKNOWN_ID, {}),
      submitSolutionUpdateDraft(UNKNOWN_ID),
      abandonSolutionUpdateDraft(UNKNOWN_ID),
    ]);

    // Only a Needs update Ticket without an open newer version can be updated.
    await expect(startSolutionUpdate(CHAIN_V2_ID)).rejects.toMatchObject(CONFLICT);
    const { ticketId: draftId } = await startSolutionUpdate(NEEDS_UPDATE_ID);
    expect((await getReviewTicketDetail(draftId)).status).toBe('DRAFT');
    expect((await getReviewTicketDetail(NEEDS_UPDATE_ID)).status).toBe('UNPUBLISHED');
    await expect(startSolutionUpdate(NEEDS_UPDATE_ID)).rejects.toMatchObject(CONFLICT);
    // The seeded Draft is still open, so its old Ticket cannot be updated again either.
    await expect(startSolutionUpdate(SEEDED_DRAFT_OLD_ID)).rejects.toMatchObject(CONFLICT);

    // A save without values keeps title and description and empties the Solution.
    await saveSolutionUpdateDraft(draftId, {});
    const emptied = await getReviewTicketDetail(draftId);
    expect(emptied.title).toBe('Smartcard login prompts twice on shared workstations');
    expect(emptied.solution).toMatchObject({ symptoms: null, rootCause: '', resolutionSteps: '' });
    await expect(submitSolutionUpdateDraft(draftId)).rejects.toMatchObject({
      status: 400,
      fieldErrors: [{ field: 'rootCause' }, { field: 'resolutionSteps' }],
    });

    await saveSolutionUpdateDraft(draftId, {
      title: 'New title',
      description: 'New description',
      resolvedDate: '2026-12-01',
      rootCause: 'x'.repeat(10001),
      resolutionSteps: 'Steps',
      symptoms: 'Symptoms',
      workaround: 'Workaround',
      scope: 'Scope',
    });
    await expect(submitSolutionUpdateDraft(draftId)).rejects.toMatchObject({
      status: 400,
      fieldErrors: [{ field: 'solution' }],
    });

    await saveSolutionUpdateDraft(draftId, { rootCause: 'Cause', resolutionSteps: 'Steps' });
    await submitSolutionUpdateDraft(draftId);
    const submitted = await getReviewTicketDetail(draftId);
    expect(submitted.status).toBe('PENDING_REVIEW');
    expect(submitted.reviewDueDate).not.toBeNull();
    await expect(saveSolutionUpdateDraft(draftId, {})).rejects.toMatchObject(CONFLICT);
    await expect(submitSolutionUpdateDraft(draftId)).rejects.toMatchObject(CONFLICT);
    await expect(abandonSolutionUpdateDraft(draftId)).rejects.toMatchObject(CONFLICT);

    // Abandoning a Draft removes it and puts the old Ticket back in Needs update.
    await abandonSolutionUpdateDraft(SEEDED_DRAFT_ID);
    await expect(getReviewTicketDetail(SEEDED_DRAFT_ID)).rejects.toBeDefined();
    expect((await getReviewTicketDetail(SEEDED_DRAFT_OLD_ID)).status).toBe('NEEDS_UPDATE');
  });
});
