import { MOCK_USERS } from '@/mocks/session';
import {
  approveTickets,
  getMe,
  getReviewQueue,
  getReviewQueueTicketIds,
  getReviewTicketDetail,
  rejectTickets,
  requestTicketChanges,
  updateUserRoles,
  updateUserStatus,
  getUserHandoverOptions,
  type ReviewQueueItem,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { DETAIL_TICKET_IDS, NEEDS_UPDATE_TICKET_IDS, seedReviewTickets, ticketUuid } from './data';
import { resetMockData } from './handlers';
import { reviewStore } from './state';

const IT_DEPARTMENT = '00000000-0000-4000-8000-0000000000d1';

function ticket(id: string) {
  const found = reviewStore.tickets.find((item) => item.ticketId === id);
  if (!found) throw new Error('Missing fixture');
  return found;
}

describe('review mock contract', () => {
  it('AC-005.1 AC-001.5 AC-001.1 returns UUID ids, refuses signed-out and Employee calls and returns only scoped Pending review tickets with server paging, Department and stable sorting (BUG-081, BUG-086)', async () => {
    const page = await getReviewQueue();
    const first = page.content[0];
    expect(first).toBeDefined();
    expect(first?.ticketId).toEqual(expect.stringMatching(/^[0-9a-f-]{36}$/));
    expect(first?.project.projectId).toEqual(expect.stringMatching(/^[0-9a-f-]{36}$/));
    const ids = (await getReviewQueueTicketIds()).ticketIds;

    for (const [actor, status] of [
      [null, 401],
      ['employee', 403],
    ] as const) {
      setDevUser(actor);
      await expect(getReviewQueue()).rejects.toMatchObject({ status });
      await expect(getReviewQueueTicketIds()).rejects.toMatchObject({ status });
      await expect(approveTickets({ ticketIds: ids.slice(0, 1) })).rejects.toMatchObject({
        status,
      });
    }
    setDevUser('pm');

    // fixture values that are missing are filled in by the handler
    const sparse = ticket(ticketUuid(3));
    sparse.version = undefined;
    sparse.solutionScope = undefined;
    sparse.reviewDueDate = null;
    sparse.enteredQueueAt = null;
    expect(ids).toHaveLength(58);
    expect(new Set(ids).size).toBe(58);
    expect((await getReviewQueue({ page: 1 })).content.map((item) => item.ticketId)).toEqual(
      ids.slice(20, 40),
    );
    expect((await getReviewQueueTicketIds({ departmentId: IT_DEPARTMENT })).ticketIds).toHaveLength(
      58,
    );
    expect(
      (await getReviewQueue({ departmentId: '00000000-0000-4000-8000-0000000000d2' })).content,
    ).toEqual([]);
    const filled = (await getReviewQueue({ size: 100 })).content.find(
      (item) => item.ticketId === sparse.ticketId,
    );
    expect(filled).toMatchObject({ version: 1, solutionScope: 'DEPARTMENT', reviewDueDate: '' });

    const sortKeys: Record<string, (item: ReviewQueueItem) => string> = {
      sourceTicketId: (item) => item.sourceTicketId,
      title: (item) => item.title,
      project: (item) => item.project.name,
      authorName: (item) => item.authorName ?? '',
      enteredQueueAt: (item) => item.enteredQueueAt ?? '',
      reviewDueDate: (item) => item.reviewDueDate,
      unknownField: (item) => item.reviewDueDate, // an unknown sort field falls back to the due date
    };
    for (const [field, key] of Object.entries(sortKeys)) {
      for (const order of ['asc', 'desc'] as const) {
        const values = (
          await getReviewQueue({ size: 100, sort: [`${field},${order}`] })
        ).content.map(key);
        for (const [index, value] of values.entries()) {
          const previous = values[index - 1];
          if (previous !== undefined) {
            expect(previous.localeCompare(value) * (order === 'asc' ? 1 : -1)).toBeLessThanOrEqual(
              0,
            );
          }
        }
      }
    }
    expect(
      (await getReviewQueue({ sort: ['sourceTicketId,desc'] })).content[0]?.sourceTicketId,
    ).toBe('ITSUP-1248');
    setDevUser('pm-km');
    expect((await getReviewQueueTicketIds()).ticketIds).toEqual([DETAIL_TICKET_IDS.unmanaged]);
    setDevUser('pm');

    expect(await approveTickets({ ticketIds: [first?.ticketId ?? ''] })).toEqual({ count: 1 });
  });

  it('AC-005.2 AC-005.3 refuses stale, mixed, invalid, empty, duplicate, oversized and malformed batches without writes and accepts exactly 500 (BUG-081)', async () => {
    const ids = (await getReviewQueueTicketIds()).ticketIds.slice(0, 2);
    const [firstId, secondId] = ids;
    if (firstId === undefined || secondId === undefined) throw new Error('Expected seeded Ticket');
    await approveTickets({ ticketIds: [firstId] });
    await expect(approveTickets({ ticketIds: ids })).rejects.toMatchObject({ status: 409 });
    expect((await getReviewQueueTicketIds()).ticketIds).toContain(secondId);

    const before = structuredClone(reviewStore);
    for (const [invalidId, status] of [
      [ticketUuid(999), 404],
      [DETAIL_TICKET_IDS.foreign, 404],
      [DETAIL_TICKET_IDS.unmanaged, 403],
      [DETAIL_TICKET_IDS.published, 409],
      [DETAIL_TICKET_IDS.rejected, 409],
      [DETAIL_TICKET_IDS.authored, 409],
    ] as const) {
      await expect(approveTickets({ ticketIds: [secondId, invalidId] })).rejects.toMatchObject({
        status,
      });
      expect(reviewStore, String(invalidId)).toEqual(before);
    }
    for (const invalidIds of [
      [],
      [secondId, secondId],
      ['bad-id'],
      Array.from({ length: 501 }, (_, i) => ticketUuid(i + 1)),
    ]) {
      await expect(approveTickets({ ticketIds: invalidIds })).rejects.toMatchObject({
        status: 400,
      });
    }
    // Serialize intentionally invalid transport data through the generated operation, without weakening its types.
    for (const payload of [
      null,
      {},
      { ticketIds: null },
      { ticketIds: [null] },
      { ticketIds: [1] },
      'not an object',
      { ticketIds: [secondId], useForWholeCompany: 'yes' },
    ]) {
      const request = { ticketIds: [secondId], toJSON: () => payload };
      await expect(approveTickets(request)).rejects.toMatchObject({ status: 400 });
    }
    const unreadable = await fetch('/api/v1/reviews/approve', { method: 'POST', body: '{' });
    expect(unreadable.status).toBe(400);
    expect(reviewStore).toEqual(before);

    const template = reviewStore.tickets[0];
    if (!template) throw new Error('Expected seeded Ticket');
    reviewStore.tickets = Array.from({ length: 500 }, (_, i) => ({
      ...structuredClone(template),
      ticketId: ticketUuid(3000 + i),
      status: 'PENDING_REVIEW',
    }));
    const ticketIds = reviewStore.tickets.map((item) => item.ticketId);
    expect(await approveTickets({ ticketIds })).toEqual({ count: 500 });
    expect(reviewStore.history.length).toBeGreaterThanOrEqual(500);
    expect(reviewStore.tickets.every((item) => item.status === 'PUBLISHED')).toBe(true);
  });

  it('AC-003.2 AC-004.2 validates required and raw 1000-character reason and comment, retaining valid text (BUG-081)', async () => {
    for (const field of ['reason', 'comment'] as const) {
      const id = ticketUuid(field === 'reason' ? 1 : 2);
      const send = (text: string) =>
        field === 'reason'
          ? rejectTickets({ ticketIds: [id], reason: text })
          : requestTicketChanges({ ticketIds: [id], comment: text });
      const before = structuredClone(reviewStore);
      await expect(send(' \n\t ')).rejects.toMatchObject({
        status: 400,
        code: 'MSG01',
        fieldErrors: [{ field, code: 'MSG01' }],
      });
      await expect(send('x'.repeat(1001))).rejects.toMatchObject({
        status: 400,
        code: 'MSG02',
        fieldErrors: [{ field, params: { max_length: 1000 } }],
      });
      expect(reviewStore).toEqual(before);
      const valid = ` ${'x'.repeat(998)} `;
      await send(valid);
      expect(reviewStore.history.at(-1)?.[field]).toBe(valid);
    }
  });

  it('AC-002.1 AC-003.3 AC-004.3 AC-005.7 AC-003.4 preserves immutable fields, appends exactly one history entry per Ticket for every action and refuses every later decision with 409 (BUG-081)', async () => {
    const user = await getMe();
    for (const [index, [action, status]] of (
      [
        ['APPROVE', 'PUBLISHED'],
        ['REJECT', 'REJECTED'],
        ['REQUEST_CHANGES', 'CHANGES_REQUESTED'],
      ] as const
    ).entries()) {
      const ids = [ticketUuid(1 + index * 2), ticketUuid(2 + index * 2)];
      const before = structuredClone(
        reviewStore.tickets.filter((item) => ids.includes(item.ticketId)),
      );
      const send = () =>
        action === 'APPROVE'
          ? approveTickets({ ticketIds: ids })
          : action === 'REJECT'
            ? rejectTickets({ ticketIds: ids, reason: '<b>reason</b>' })
            : requestTicketChanges({ ticketIds: ids, comment: '<b>comment</b>' });
      const historyBefore = reviewStore.history.length;
      expect(await send()).toEqual({ count: 2 });
      expect(reviewStore.history).toHaveLength(historyBefore + 2);
      for (const original of before) {
        expect(ticket(original.ticketId)).toEqual({
          ...original,
          status,
          lastReviewComment:
            action === 'REQUEST_CHANGES' ? '<b>comment</b>' : original.lastReviewComment,
        });
        const entry = reviewStore.history.find((item) => item.ticketId === original.ticketId);
        expect(entry).toMatchObject({
          actorId: user.user.id,
          action,
          beforeStatus: 'PENDING_REVIEW',
          afterStatus: status,
          reason: action === 'REJECT' ? '<b>reason</b>' : null,
          comment: action === 'REQUEST_CHANGES' ? '<b>comment</b>' : null,
        });
        expect(Number.isNaN(Date.parse(entry?.timestamp ?? ''))).toBe(false);
        expect((await getReviewTicketDetail(original.ticketId)).status).toBe(status);
      }
      const remainingIds = (await getReviewQueueTicketIds()).ticketIds;
      for (const id of ids) expect(remainingIds).not.toContain(id);
      const after = structuredClone(reviewStore);
      for (const later of [
        () => approveTickets({ ticketIds: ids }),
        () => rejectTickets({ ticketIds: ids, reason: 'Another rejection' }),
        () => requestTicketChanges({ ticketIds: ids, comment: 'Reconsider' }),
      ]) {
        await expect(later()).rejects.toMatchObject({ status: 409 });
        expect(reviewStore).toEqual(after);
      }
    }
  });

  it('AC-016.5 AC-003.3 whole-company approval widens only Department scope, and rejecting an Update re-opens the replaced version as Needs update (mock-internal)', async () => {
    const [department, other, projectOnly] = [ticketUuid(1), ticketUuid(2), ticketUuid(6)];
    expect(ticket(department).solutionScope).toBe('DEPARTMENT');
    expect(ticket(projectOnly).solutionScope).toBe('PROJECT');
    await approveTickets({ ticketIds: [department, projectOnly], useForWholeCompany: true });
    await approveTickets({ ticketIds: [other], useForWholeCompany: false });
    expect(ticket(department).solutionScope).toBe('COMPANY');
    expect(ticket(projectOnly).solutionScope).toBe('PROJECT');
    expect(ticket(other).solutionScope).toBe('DEPARTMENT');

    const update = ticket(ticketUuid(5));
    expect(update).toMatchObject({
      source: 'UPDATE',
      replacesTicketId: DETAIL_TICKET_IDS.published,
    });
    ticket(DETAIL_TICKET_IDS.published).status = 'UNPUBLISHED';
    // another Update replaces a version that is not unpublished, a missing one, and none at all
    for (const [id, replaces] of [
      [ticketUuid(7), DETAIL_TICKET_IDS.imported],
      [ticketUuid(8), ticketUuid(999)],
      [ticketUuid(9), null],
    ] as const) {
      Object.assign(ticket(id), { source: 'UPDATE', replacesTicketId: replaces });
    }
    await rejectTickets({
      ticketIds: [ticketUuid(5), ticketUuid(7), ticketUuid(8), ticketUuid(9)],
      reason: 'Not good enough',
    });
    expect(ticket(DETAIL_TICKET_IDS.published).status).toBe('NEEDS_UPDATE');
    expect(ticket(DETAIL_TICKET_IDS.imported).status).toBe('PUBLISHED');

    const user = MOCK_USERS.pm.user;
    const name = user.fullName;
    user.fullName = '';
    try {
      await approveTickets({ ticketIds: [ticketUuid(10)] });
    } finally {
      user.fullName = name;
    }
    expect(reviewStore.history.at(-1)?.actorName).toBe(user.email);
  });

  it('AC-004.4 AC-002.3 AC-006.6 refuses Request Changes on an imported Published Ticket with MSG18 and resolves Ticket Detail by status, author UUID and Workspace (BUG-081)', async () => {
    const before = structuredClone(reviewStore);
    await expect(
      requestTicketChanges({
        ticketIds: [ticketUuid(1), DETAIL_TICKET_IDS.imported],
        comment: 'More information',
      }),
    ).rejects.toMatchObject({ status: 400, code: 'MSG18' });
    expect(reviewStore).toEqual(before);

    const self = ticket(ticketUuid(3));
    self.authorId = (await getMe()).user.id;
    self.version = undefined;
    expect((await getReviewTicketDetail(self.ticketId)).version).toBe(1);
    await approveTickets({ ticketIds: [self.ticketId] });
    expect((await getReviewTicketDetail(NEEDS_UPDATE_TICKET_IDS.first)).status).toBe('PUBLISHED');
    await expect(getReviewTicketDetail('not-a-uuid')).rejects.toMatchObject({ status: 400 });

    setDevUser('tr');
    expect((await getReviewTicketDetail(DETAIL_TICKET_IDS.authored)).status).toBe(
      'CHANGES_REQUESTED',
    );
    await expect(getReviewTicketDetail(ticketUuid(1))).rejects.toMatchObject({
      status: 404,
      code: 'MSG04',
    });
    ticket(ticketUuid(1)).authorName = (await getMe()).user.fullName;
    await expect(getReviewTicketDetail(ticketUuid(1))).rejects.toMatchObject({
      status: 404,
      code: 'MSG04',
    });
    setDevUser('employee');
    expect((await getReviewTicketDetail(DETAIL_TICKET_IDS.published)).status).toBe('PUBLISHED');
    expect((await getReviewTicketDetail(DETAIL_TICKET_IDS.imported)).source).toBe('CSV');
    await expect(getReviewTicketDetail(DETAIL_TICKET_IDS.foreign)).rejects.toMatchObject({
      status: 404,
    });
    setDevUser(null);
    await expect(getReviewTicketDetail(ticketUuid(1))).rejects.toMatchObject({ status: 401 });
  });

  it('AC-001.5 resolves current rights after role removal and deactivation through existing APIs and resets all decisions and history (BUG-081)', async () => {
    await rejectTickets({ ticketIds: [ticketUuid(2)], reason: 'Review reason' });
    resetMockData();
    expect(reviewStore).toEqual({ tickets: seedReviewTickets(), history: [] });

    const before = structuredClone(reviewStore);
    setDevUser('admin');
    const options = await getUserHandoverOptions('10000000-0000-4000-8000-000000000003');
    const spaceHandovers = options.spaces.map(({ space, recipients }) => {
      const recipient = recipients[0];
      if (!recipient) throw new Error('Expected eligible Space recipient');
      return { spaceId: space.spaceId, recipientId: recipient.id };
    });
    await updateUserRoles('10000000-0000-4000-8000-000000000003', {
      roles: ['EMPLOYEE'],
      departmentId: null,
      spaceIds: [],
      spaceHandovers,
    });
    setDevUser('pm');
    await expect(approveTickets({ ticketIds: [ticketUuid(1)] })).rejects.toMatchObject({
      status: 403,
    });
    await expect(getReviewQueueTicketIds()).rejects.toMatchObject({ status: 403 });
    setDevUser('admin');
    await updateUserStatus('10000000-0000-4000-8000-000000000003', { status: 'DEACTIVATED' });
    setDevUser('pm');
    await expect(getReviewQueue()).rejects.toMatchObject({ status: 401 });
    await expect(approveTickets({ ticketIds: [ticketUuid(1)] })).rejects.toMatchObject({
      status: 401,
    });
    expect(reviewStore).toEqual(before);
  });
});
