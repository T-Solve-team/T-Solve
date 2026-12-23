import { MOCK_USERS } from '@/mocks/session';
import { setDevUser } from '@/shared/auth';
import {
  DETAIL_TICKET_IDS,
  MOCK_NEEDS_UPDATE_ASSIGNEES,
  NEEDS_UPDATE_TICKET_IDS,
  ticketUuid,
} from './data';
import { reviewStore } from './state';

// Mock-internal contract of the Needs update handlers (STORY-018): the screens never send most of these requests,
// so the cases are kept for the handler branches no screen test reaches.

const IT = '00000000-0000-4000-8000-0000000000d1';
const HR = '00000000-0000-4000-8000-0000000000d2';
const HR_ASSIGNEE = '00000000-0000-4000-8000-000000000007';
const IT_ASSIGNEE = '00000000-0000-4000-8000-000000000004';
const { first, second, third, unmanaged } = NEEDS_UPDATE_TICKET_IDS;

async function call(method: string, path: string, body?: unknown, raw?: string) {
  const response = await fetch(path, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: raw ?? (body === undefined ? undefined : JSON.stringify(body)),
  });
  const text = await response.text();
  const json = (text ? JSON.parse(text) : {}) as Record<string, unknown>;
  return { status: response.status, json };
}

const get = (path: string) => call('GET', path);
const post = (path: string, body?: unknown, raw?: string) => call('POST', path, body, raw);

function ticket(id: string) {
  const found = reviewStore.tickets.find((item) => item.ticketId === id);
  if (!found) throw new Error('Missing fixture');
  return found;
}

type ListRow = {
  ticketId: string;
  sourceTicketId: string;
  title: string;
  project: { name: string };
};

function rows(json: Record<string, unknown>) {
  return json.content as ListRow[];
}

describe('Needs update mock contract', () => {
  it('AC-018.8 refuses signed-out and non-manager callers, validates the list request, sorts with a stable tie-break and fills missing fixture values', async () => {
    for (const [user, status] of [
      [null, 401],
      ['employee', 403],
    ] as const) {
      setDevUser(user);
      expect((await get('/api/v1/needs-update-tickets')).status).toBe(status);
      expect((await get(`/api/v1/needs-update-tickets/${first}/assignees`)).status).toBe(status);
      for (const path of ['assign-update', 'still-right', 'unpublish']) {
        expect((await post(`/api/v1/reviews/${path}`, {})).status).toBe(status);
      }
    }
    setDevUser('pm');

    const base = '/api/v1/needs-update-tickets';
    for (const query of [
      'departmentId=bad',
      'page=-1',
      'page=x',
      'size=0',
      'size=101',
      'sort=bogus,asc',
      'sort=title',
    ]) {
      const refused = await get(`${base}?${query}`);
      expect([query, refused.status, refused.json.code]).toEqual([query, 400, 'MSG06']);
    }

    // defaults: page 0, 20 rows, earliest entry first
    const defaults = await get(base);
    expect(rows(defaults.json).map((row) => row.ticketId)).toEqual([first, second, third]);
    expect((await get(`${base}?departmentId=${HR}`)).json.content).toEqual([]);
    expect(rows((await get(`${base}?departmentId=${IT}`)).json)).toHaveLength(3);

    const sortKeys = {
      sourceTicketId: (row: ListRow) => row.sourceTicketId,
      title: (row: ListRow) => row.title,
      project: (row: ListRow) => row.project.name,
    };
    for (const [field, key] of Object.entries(sortKeys)) {
      for (const order of ['asc', 'desc'] as const) {
        const values = rows((await get(`${base}?sort=${field},${order}`)).json).map(key);
        expect(values).toHaveLength(3);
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
    // equal entry times fall back to the ticket id
    ticket(second).enteredNeedsUpdateAt = ticket(first).enteredNeedsUpdateAt;
    const tied = rows((await get(`${base}?sort=enteredAt,desc`)).json).filter(
      (row) => row.ticketId !== third,
    );
    expect(tied.map((row) => row.ticketId)).toEqual([first, second].sort());

    // missing values and a Project outside the fixtures
    const ghost = ticket(third);
    ghost.enteredNeedsUpdateAt = undefined;
    ghost.enteredQueueAt = null;
    ghost.version = undefined;
    ghost.reportCount = undefined;
    ghost.ratingCount = undefined;
    ghost.wrongMarkCount = undefined;
    ghost.project = { projectId: ticketUuid(777), name: 'Ghost' };
    const pm = MOCK_USERS.pm;
    pm.projects.push({
      projectId: ticketUuid(777),
      jiraProjectKey: 'GHOST',
      departmentId: IT,
      departmentName: 'IT',
      roleInProject: 'PROJECT_MANAGER',
    });
    try {
      const row = rows((await get(base)).json).find((item) => item.ticketId === third);
      expect(row).toMatchObject({
        version: 1,
        enteredNeedsUpdateAt: '',
        reportCount: 0,
        ratingCount: 0,
        wrongMarkCount: 0,
        department: { departmentId: IT, name: 'IT' },
      });
    } finally {
      pm.projects.pop();
    }
  });

  it('AC-018.9 AC-018.10 lists eligible assignees and assigns one, refusing unknown, unmanaged, stale, ineligible and malformed requests', async () => {
    const assignees = (id: string) => get(`/api/v1/needs-update-tickets/${id}/assignees`);
    for (const [id, status] of [
      ['not-a-uuid', 400],
      [ticketUuid(999), 404],
      [unmanaged, 403],
      [ticketUuid(1), 409],
    ] as const) {
      expect([id, (await assignees(id)).status]).toEqual([id, status]);
    }
    const named = MOCK_NEEDS_UPDATE_ASSIGNEES.find((item) => item.id === IT_ASSIGNEE);
    if (!named) throw new Error('Missing assignee fixture');
    const original = named.fullName;
    const nameless = MOCK_NEEDS_UPDATE_ASSIGNEES.find(
      (item) => item.id === '00000000-0000-4000-8000-000000000003',
    );
    if (!nameless) throw new Error('Missing assignee fixture');
    const otherName = nameless.fullName;
    named.fullName = null; // accounts without a name are listed and sorted by their email
    nameless.fullName = null;
    try {
      const list = (await assignees(first)).json as unknown as { id: string }[];
      expect(list.map((item) => item.id)).toContain(IT_ASSIGNEE);
      expect(list).toHaveLength(3);

      const assign = '/api/v1/reviews/assign-update';
      const snapshot = structuredClone(reviewStore);
      for (const [body, raw] of [
        [undefined, '{'],
        [null, undefined],
        [{}, undefined],
        [{ ticketId: 'x', assigneeId: IT_ASSIGNEE }, undefined],
        [{ ticketId: first, assigneeId: 1 }, undefined],
        [{ ticketId: first, assigneeId: 'x' }, undefined],
        [{ ticketId: first, assigneeId: HR_ASSIGNEE }, undefined],
      ] as const) {
        expect((await post(assign, body, raw)).status).toBe(400);
      }
      for (const [ticketId, status] of [
        [ticketUuid(999), 404],
        [unmanaged, 403],
        [ticketUuid(1), 409],
      ] as const) {
        expect((await post(assign, { ticketId, assigneeId: IT_ASSIGNEE })).status).toBe(status);
      }
      expect(reviewStore).toEqual(snapshot);

      expect((await post(assign, { ticketId: first, assigneeId: IT_ASSIGNEE })).status).toBe(204);
      expect(ticket(first).assigneeName).toBe('bao.pham@company.example');
      named.fullName = original;
      expect((await post(assign, { ticketId: first, assigneeId: IT_ASSIGNEE })).status).toBe(204);
      expect(ticket(first).assigneeName).toBe(original);
    } finally {
      named.fullName = original;
      nameless.fullName = otherName;
    }
  });

  it('AC-018.9 AC-018.10 records Still right and Withdraw for eligible tickets only, with the actor email when the account has no name', async () => {
    const stillRight = '/api/v1/reviews/still-right';
    const unpublish = '/api/v1/reviews/unpublish';
    const snapshot = structuredClone(reviewStore);
    for (const path of [stillRight, unpublish]) {
      for (const [body, raw] of [
        [undefined, '{'],
        [null, undefined],
        [{ ticketIds: [] }, undefined],
        [{ ticketIds: ['x'] }, undefined],
        [{ ticketIds: [first, first] }, undefined],
      ] as const) {
        expect((await post(path, body, raw)).status).toBe(400);
      }
      for (const [id, status] of [
        [ticketUuid(999), 404],
        [unmanaged, 403],
      ] as const) {
        const refused = await post(path, { ticketIds: [id], reason: 'Still valid' });
        expect([path, id, refused.status]).toEqual([path, id, status]);
      }
    }
    expect((await post(unpublish, { ticketIds: [DETAIL_TICKET_IDS.rejected] })).status).toBe(409);
    for (const [reason, status, code] of [
      [undefined, 400, 'MSG01'],
      ['   ', 400, 'MSG01'],
      ['x'.repeat(1001), 400, 'MSG02'],
    ] as const) {
      const refused = await post(stillRight, { ticketIds: [first], reason });
      expect([refused.status, refused.json.code]).toEqual([status, code]);
    }
    for (const ticketIds of [[second], [ticketUuid(1)]]) {
      expect((await post(stillRight, { ticketIds, reason: 'Still valid' })).status).toBe(409);
    }
    expect(reviewStore).toEqual(snapshot);

    const pm = MOCK_USERS.pm;
    const name = pm.user.fullName;
    pm.user.fullName = '';
    try {
      expect((await post(stillRight, { ticketIds: [first], reason: 'Still valid' })).json).toEqual({
        count: 1,
      });
      expect(
        (await post(unpublish, { ticketIds: [third, DETAIL_TICKET_IDS.published] })).json,
      ).toEqual({ count: 2 });
    } finally {
      pm.user.fullName = name;
    }
    expect(reviewStore.history.map((entry) => [entry.action, entry.actorName])).toEqual([
      ['STILL_RIGHT', pm.user.email],
      ['UNPUBLISH', pm.user.email],
      ['UNPUBLISH', pm.user.email],
    ]);
    expect(ticket(first).status).toBe('PUBLISHED');
    expect(ticket(third).status).toBe('UNPUBLISHED');
  });
});
