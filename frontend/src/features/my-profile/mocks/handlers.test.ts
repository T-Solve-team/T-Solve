import { getMyViewableSpaces } from '@/shared/api';
import { setDevUser, type DevUserId } from '@/shared/auth';

// The screens never send a foreign user id or a missing session. These tests mirror the backend criteria on the mock,
// so the mock keeps answering like it.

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

async function rawGet(path: string, query: string) {
  const response = await fetch(`${path}${query}`, { credentials: 'include' });
  return { status: response.status, body: (await response.json()) as Record<string, unknown> };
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

  it('contract mirror of AC-003.10 answers 401 MSG07 with nobody signed in', async () => {
    setDevUser(null);
    const answer = await rawGet('/api/v1/me/spaces', '');
    expect(answer.status).toBe(401);
    expect(answer.body.code).toBe('MSG07');
  });
});
