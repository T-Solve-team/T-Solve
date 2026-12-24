import { giveFeedback, isApiError, type ApiError, type TicketFeedbackRequest } from '@/shared/api';

/** The first Published ticket of the search mock (features/search/mocks/search-data.ts). */
const PUBLISHED_ID = '5ea70000-0000-4000-8000-000000000001';

async function errorOf(ticketId: string, body: TicketFeedbackRequest): Promise<ApiError> {
  try {
    await giveFeedback(ticketId, body);
  } catch (error) {
    if (isApiError(error)) return error;
    throw error;
  }
  throw new Error('expected the request to fail');
}

describe('feedback mock handlers', () => {
  it('AC-004.4 answers 204 for a valid or replacing body, 400 with MSG01 or MSG02 on the wrong field and 404 for a ticket that is not Published', async () => {
    await expect(giveFeedback(PUBLISHED_ID, { isHelpful: true })).resolves.toBeUndefined();
    await expect(
      giveFeedback(PUBLISHED_ID, { isHelpful: false, comment: 'x'.repeat(500) }),
    ).resolves.toBeUndefined();

    const missing = await errorOf(PUBLISHED_ID, { comment: 'Hi' } as TicketFeedbackRequest);
    expect(missing.status).toBe(400);
    expect(missing.fieldErrors).toEqual([
      { field: 'isHelpful', code: 'MSG01', params: { field_name: 'Helpful?' } },
    ]);

    const tooLong = await errorOf(PUBLISHED_ID, { isHelpful: true, comment: 'x'.repeat(501) });
    expect(tooLong.status).toBe(400);
    expect(tooLong.fieldErrors).toEqual([
      { field: 'comment', code: 'MSG02', params: { field_name: 'Comment', max_length: 500 } },
    ]);

    const unknown = await errorOf('00000000-0000-4000-8000-000000000999', { isHelpful: true });
    expect(unknown.status).toBe(404);
  });
});
