import {
  getMySolutionSummary,
  getMySolutions,
  getMyViewableSpaces,
  isApiError,
  type MySolution,
} from '@/shared/api';
import { setDevUser, type DevUserId } from '@/shared/auth';
import { MY_SOLUTIONS } from './data';

// The screens never send a wrong parameter, a foreign user id or a missing session, and they never read the
// backend-only rules below. These tests mirror the backend criteria on the mock, so the mock keeps answering like it.
// They are the only tests of those criteria and of the handler branches no screen reaches.

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

const VIEWABLE_COUNTS: [DevUserId, number][] = [
  ['employee', 0],
  ['tr', 3],
  ['tr-two-departments', 4],
  ['pm', 2],
  ['km', 3],
  ['admin', 1],
  ['pm-km', 2],
  ['admin-tr', 6],
];
const STATUSES = [
  'PENDING_REVIEW',
  'CHANGES_REQUESTED',
  'PUBLISHED',
  'REJECTED',
  'UNPUBLISHED',
  'EXPIRED',
] as const;
const DECISIONS = ['APPROVE', 'REQUEST_CHANGES', 'REJECT'];
const ROW_KEYS = [
  'canOpen',
  'latestDecision',
  'projectId',
  'projectName',
  'status',
  'ticketId',
  'ticketKey',
  'title',
  'updatedAt',
];
const FOREIGN_PROJECT = '00000000-0000-4000-8000-0000000000aa';
const NO_SOLUTIONS: DevUserId[] = ['tr-two-departments', 'admin-tr'];
const NO_ROLE: DevUserId[] = ['employee', 'km', 'admin'];
const SUMMARY_URL = '/api/v1/me/solutions/summary';

async function rejection(call: () => Promise<unknown>) {
  try {
    await call();
  } catch (error) {
    if (isApiError(error)) return error;
  }
  throw new Error('expected an ApiError');
}

async function allRows(user: DevUserId) {
  setDevUser(user);
  return (await getMySolutions({ size: 100 })).content;
}

/** The calendar day of an instant in UTC+7 (AC-003.19). */
function dayInUtc7(iso: string) {
  return new Date(Date.parse(iso) + 7 * 3_600_000).toISOString().slice(0, 10);
}

async function rawGet(path: string, query: string) {
  const response = await fetch(`${path}${query}`, { credentials: 'include' });
  return { status: response.status, body: (await response.json()) as Record<string, unknown> };
}

const rawSolutions = (query: string) => rawGet('/api/v1/me/solutions', query);

function fieldNames(body: Record<string, unknown>) {
  const errors = body.fieldErrors as { field: string; code: string }[];
  return errors.map((error) => error.field).sort();
}

function countsOf(user: DevUserId) {
  const rows = MY_SOLUTIONS[user] ?? [];
  return Object.fromEntries(
    STATUSES.map((status) => [status, rows.filter((row) => row.status === status).length]),
  );
}

/** Runs `body` with the fixture of `user` replaced (or removed), then restores it. */
async function withFixture(
  user: DevUserId,
  rows: MySolution[] | undefined,
  body: () => Promise<void>,
) {
  const original = MY_SOLUTIONS[user];
  if (rows === undefined) delete MY_SOLUTIONS[user];
  else MY_SOLUTIONS[user] = rows;
  try {
    await body();
  } finally {
    if (original === undefined) delete MY_SOLUTIONS[user];
    else MY_SOLUTIONS[user] = original;
  }
}

describe('my-profile mock contract', () => {
  it('contract mirror of AC-003.4 AC-003.5 answers every user their own Spaces sorted by name in the SpaceRef shape, [] for an employee, and ignores userId and workspaceId', async () => {
    for (const [user, count] of VIEWABLE_COUNTS) {
      setDevUser(user);
      const spaces = await getMyViewableSpaces();
      expect(spaces).toHaveLength(count);
      const names = spaces.map((space) => space.name);
      expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'vi')));
      for (const space of spaces) {
        expect(Object.keys(space).sort()).toEqual(['name', 'spaceId']);
        expect(space.spaceId).toMatch(UUID);
      }
      expect(new Set(spaces.map((space) => space.spaceId)).size).toBe(count);
      if (user === 'km') expect(names).toContain('IT Space');
      if (user === 'pm-km') expect(names).toContain('HR Space');
      if (user === 'admin-tr') expect(names.some((name) => name.length === 120)).toBe(true);
    }
    setDevUser('employee');
    await expect(getMyViewableSpaces()).resolves.toEqual([]);

    setDevUser('km');
    const kmSpaces = await getMyViewableSpaces();
    setDevUser('tr');
    const own = await getMyViewableSpaces();
    const foreign = await rawGet(
      '/api/v1/me/spaces',
      `?userId=${kmSpaces[0]?.spaceId}&workspaceId=00000000-0000-4000-8000-0000000000ff`,
    );
    expect(foreign.status).toBe(200);
    expect(foreign.body).toEqual(own);
    expect(own).not.toEqual(kmSpaces);
  });

  it('contract mirror of AC-003.6 AC-003.7 AC-003.8 edge 1 answers the first page, the MySolution shape, paging, ties by ticket id, the fixture mix, an empty page for a resolver with no Solutions, and ignores userId and workspaceId', async () => {
    setDevUser('tr');
    const first = await getMySolutions();
    expect(first.content).toHaveLength(20);
    expect(first.page).toMatchObject({ number: 0, size: 20, totalElements: 45, totalPages: 3 });
    const times = first.content.map((row) => Date.parse(row.updatedAt));
    expect(times).toEqual([...times].sort((a, b) => b - a));

    const rows = await allRows('tr');
    expect(rows).toHaveLength(45);
    const groups = new Map<string, string[]>();
    for (const row of rows) {
      expect(Object.keys(row).sort()).toEqual(ROW_KEYS);
      expect(row.projectId).toMatch(UUID);
      expect(row.ticketId).toMatch(UUID);
      expect('latestDecision' in row).toBe(true);
      if (row.latestDecision !== null) {
        expect(DECISIONS).toContain(row.latestDecision.action);
        expect(['string', 'object']).toContain(typeof row.latestDecision.comment);
        expect(Number.isNaN(Date.parse(row.latestDecision.decidedAt))).toBe(false);
      }
      groups.set(row.updatedAt, [...(groups.get(row.updatedAt) ?? []), row.ticketId]);
    }
    const ties = [...groups.values()].filter((ids) => ids.length > 1);
    expect(ties.length).toBeGreaterThan(0);
    for (const ids of ties) expect(ids).toEqual([...ids].sort());

    expect(new Set(rows.map((row) => row.status))).toEqual(new Set(STATUSES));
    expect(rows.some((row) => /[ăâđêôơưáàảãạéèíìóòúùýỳ]/i.test(row.title))).toBe(true);
    expect(rows.some((row) => row.title.length === 200)).toBe(true);
    expect(rows.some((row) => !row.canOpen)).toBe(true);
    expect(rows.some((row) => row.canOpen)).toBe(true);
    expect(new Set(rows.map((row) => row.projectId)).size).toBeGreaterThan(1);
    expect(rows.some((row) => row.latestDecision?.comment)).toBe(true);
    expect(rows.some((row) => row.latestDecision && row.latestDecision.comment === null)).toBe(
      true,
    );
    expect(rows.some((row) => row.latestDecision === null)).toBe(true);

    const slice = await getMySolutions({ page: 1, size: 10 });
    expect(slice.content).toEqual(rows.slice(10, 20));
    const pages = await Promise.all([0, 1, 2].map((page) => getMySolutions({ page })));
    expect(pages.map((p) => p.content.length)).toEqual([20, 20, 5]);
    expect(new Set(pages.flatMap((p) => p.content.map((row) => row.ticketId))).size).toBe(45);
    const past = await getMySolutions({ page: 3 });
    expect(past.content).toEqual([]);
    expect(past.page).toMatchObject({ totalElements: 45, totalPages: 3 });

    for (const user of NO_SOLUTIONS) {
      setDevUser(user);
      const empty = await getMySolutions();
      expect(empty.content).toEqual([]);
      expect(empty.page.totalElements).toBe(0);
    }

    setDevUser('tr');
    const own = await getMySolutions();
    const foreign = await rawSolutions(
      `?userId=${FOREIGN_PROJECT}&workspaceId=00000000-0000-4000-8000-0000000000ff`,
    );
    expect(foreign.status).toBe(200);
    expect(foreign.body).toEqual(own);
    setDevUser('pm');
    expect(await getMySolutions()).not.toEqual(own);
  });

  it('contract mirror of AC-003.9 answers 400 MSG06 with one fieldErrors entry per wrong parameter, and 200 for a UUID Java accepts', async () => {
    setDevUser('tr');
    const pageError = await rejection(() => getMySolutions({ page: -1 }));
    expect(pageError).toMatchObject({ status: 400, code: 'MSG06' });
    expect(pageError.fieldErrors).toEqual([
      expect.objectContaining({ field: 'page', code: 'MSG06' }),
    ]);

    const wrong: [string, string[]][] = [
      ['size=0', ['size']],
      ['size=101', ['size']],
      ['size=abc', ['size']],
      ['status=DONE', ['status']],
      ['projectId=abc', ['projectId']],
      ['from=31-10-2026', ['from']],
      ['to=2026-13-40', ['to']],
      ['from=2026-10-31&to=2026-10-30', ['to']],
      ['page=-1&size=0', ['page', 'size']],
    ];
    for (const [query, fields] of wrong) {
      const { status, body } = await rawSolutions(`?${query}`);
      expect(status).toBe(400);
      expect(fieldNames(body)).toEqual(fields);
      for (const error of body.fieldErrors as { code: string }[]) expect(error.code).toBe('MSG06');
    }

    for (const projectId of [
      '00000000-0000-0000-0000-000000000000',
      'ffffffff-ffff-ffff-ffff-ffffffffffff',
    ]) {
      const { status, body } = await rawSolutions(`?projectId=${projectId}`);
      expect(status).toBe(200);
      expect(body.content).toEqual([]);
    }
  });

  it('contract mirror of AC-003.19 filters by status, Project and inclusive UTC+7 days, combined with AND, and ignores extra parameters', async () => {
    const full = await allRows('tr');
    for (const status of STATUSES) {
      const result = await getMySolutions({ status, size: 100 });
      expect(result.content.length).toBeGreaterThan(0);
      expect(result.content.every((row) => row.status === status)).toBe(true);
      expect(result.page.totalElements).toBe(full.filter((row) => row.status === status).length);
    }

    const projectId = full[0]?.projectId ?? '';
    const byProject = await getMySolutions({ projectId, size: 100 });
    expect(byProject.content.every((row) => row.projectId === projectId)).toBe(true);
    expect(byProject.page.totalElements).toBe(full.filter((r) => r.projectId === projectId).length);
    const foreign = await getMySolutions({ projectId: FOREIGN_PROJECT });
    expect(foreign.content).toEqual([]);
    expect(foreign.page.totalElements).toBe(0);

    const times = full.map((row) => row.updatedAt);
    expect(times).toContain('2026-10-30T16:59:59Z');
    expect(times).toContain('2026-10-30T17:00:00Z');
    const day = async (from: string, to: string) =>
      (await getMySolutions({ from, to, size: 100 })).content;
    const on30 = await day('2026-10-30', '2026-10-30');
    const on31 = await day('2026-10-31', '2026-10-31');
    expect(on30.map((r) => r.updatedAt)).toContain('2026-10-30T16:59:59Z');
    expect(on30.map((r) => r.updatedAt)).not.toContain('2026-10-30T17:00:00Z');
    expect(on31.map((r) => r.updatedAt)).toContain('2026-10-30T17:00:00Z');
    expect(on31.map((r) => r.updatedAt)).not.toContain('2026-10-30T16:59:59Z');
    expect(await day('2026-10-30', '2026-10-31')).toEqual(
      full.filter((r) => ['2026-10-30', '2026-10-31'].includes(dayInUtc7(r.updatedAt))),
    );
    const first = on30[0];
    const combined = await getMySolutions({
      status: first?.status,
      projectId: first?.projectId,
      from: '2026-10-30',
      to: '2026-10-30',
      size: 100,
    });
    expect(combined.content).toEqual(
      full.filter(
        (r) =>
          r.status === first?.status &&
          r.projectId === first?.projectId &&
          dayInUtc7(r.updatedAt) === '2026-10-30',
      ),
    );

    const plain = await getMySolutions();
    const extra = await rawSolutions('?sort=title,asc&foo=bar');
    expect(extra.status).toBe(200);
    expect(extra.body).toEqual(plain);
  });

  it('contract mirror of AC-003.18 AC-003.8 answers the summary: six counts and sorted Projects of the own Solutions, ignoring every parameter; zeros for no Solutions', async () => {
    setDevUser('tr');
    const plain = await getMySolutionSummary();
    expect(Object.keys(plain.counts).sort()).toEqual([...STATUSES].sort());
    expect(plain.counts).toEqual(countsOf('tr'));
    for (const status of STATUSES) {
      expect(plain.counts[status]).toBeGreaterThan(0);
      const page = await getMySolutions({ status, size: 100 });
      expect(page.page.totalElements).toBe(plain.counts[status]);
    }
    expect(Object.values(plain.counts).reduce((a, b) => a + b, 0)).toBe(45);

    for (const project of plain.projects) {
      expect(Object.keys(project).sort()).toEqual(['name', 'projectId']);
      expect(project.projectId).toMatch(UUID);
    }
    expect(new Set(plain.projects.map((p) => p.projectId)).size).toBe(plain.projects.length);
    expect(new Map(plain.projects.map((p) => [p.projectId, p.name]))).toEqual(
      new Map((MY_SOLUTIONS.tr ?? []).map((r) => [r.projectId, r.projectName])),
    );
    const names = plain.projects.map((p) => p.name);
    expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b)));

    const projectId = MY_SOLUTIONS.tr?.[0]?.projectId ?? '';
    const filtered = await rawGet(
      SUMMARY_URL,
      `?status=EXPIRED&projectId=${projectId}&from=2026-10-01&to=2026-10-02&page=2&size=5`,
    );
    expect(filtered.status).toBe(200);
    expect(filtered.body).toEqual(plain);

    for (const user of ['pm', 'pm-km'] as DevUserId[]) {
      setDevUser(user);
      const { counts, projects } = await getMySolutionSummary();
      expect(Object.values(counts).reduce((a, b) => a + b, 0)).toBe(8);
      expect(counts).toEqual(countsOf(user));
      expect(Object.keys(counts).sort()).toEqual([...STATUSES].sort());
      expect(projects.length).toBeGreaterThan(0);
    }

    for (const user of NO_SOLUTIONS) {
      setDevUser(user);
      const summary = await getMySolutionSummary();
      expect(Object.keys(summary.counts).sort()).toEqual([...STATUSES].sort());
      expect(Object.values(summary.counts)).toEqual([0, 0, 0, 0, 0, 0]);
      expect(summary.projects).toEqual([]);
    }

    // DRAFT and NEEDS_UPDATE are in no counter.
    const [row] = MY_SOLUTIONS.tr ?? [];
    if (!row) throw new Error('no fixture row');
    await withFixture(
      'tr',
      [
        { ...row, status: 'DRAFT' },
        { ...row, ticketId: FOREIGN_PROJECT, status: 'NEEDS_UPDATE' },
      ],
      async () => {
        setDevUser('tr');
        expect(Object.values((await getMySolutionSummary()).counts)).toEqual([0, 0, 0, 0, 0, 0]);
      },
    );
  });

  it('contract mirror of AC-003.10 AC-003.17 answers 401 MSG07 with nobody signed in before the role check, 403 MSG08 without Ticket Resolver or Project Manager (checked on every call), and 200 with either role, with or without fixture rows', async () => {
    setDevUser(null);
    for (const call of [getMyViewableSpaces, getMySolutions, getMySolutionSummary]) {
      expect(await rejection(() => call())).toMatchObject({ status: 401, code: 'MSG07' });
    }

    for (const user of NO_ROLE) {
      // Fixture rows exist, so only the role can cause the 403.
      await withFixture(user, MY_SOLUTIONS.tr, async () => {
        setDevUser(user);
        for (const call of [getMySolutions, getMySolutionSummary]) {
          expect(await rejection(() => call())).toMatchObject({ status: 403, code: 'MSG08' });
        }
      });
    }

    expect(await allRows('tr')).toHaveLength(45);
    expect((await allRows('pm')).length).toBeGreaterThan(0);
    expect(await allRows('pm-km')).toEqual(await allRows('pm'));
    for (const user of NO_SOLUTIONS) expect(await allRows(user)).toEqual([]);

    // The role is there but the fixture has no entry: 200 with nothing, not 403.
    for (const user of ['tr-two-departments', 'pm'] as DevUserId[]) {
      await withFixture(user, undefined, async () => {
        setDevUser(user);
        const page = await getMySolutions();
        expect(page.content).toEqual([]);
        expect(page.page.totalElements).toBe(0);
        const summary = await getMySolutionSummary();
        expect(Object.values(summary.counts)).toEqual([0, 0, 0, 0, 0, 0]);
        expect(summary.projects).toEqual([]);
      });
    }
  });
});
