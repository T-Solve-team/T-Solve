import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import type { CurrentUser } from '@/shared/api';
import { dismissAcknowledgement, msg } from '@/shared/messages';
import { SESSION_QUERY_KEY, type DevUserId } from '@/shared/auth';
import { renderApp, renderWithProviders } from '@/test/render';
import { MyProfilePage } from './MyProfilePage';

/** The switch of AC-003.24: hidden as shipped; the section's own tests turn it on. */
const mySolutions = vi.hoisted(() => ({ enabled: false }));
vi.mock('../lib/mySolutionsEnabled', () => ({
  get MY_SOLUTIONS_ENABLED() {
    return mySolutions.enabled;
  },
}));

/** Makes `/me` answer a fixture user with changes (bad or edge data) instead of the dev user's own record. */
function meAs(base: DevUserId, overrides: Partial<CurrentUser>) {
  server.use(
    http.get('*/api/v1/me', () => HttpResponse.json({ ...MOCK_USERS[base], ...overrides })),
  );
}

/** Counts `POST /auth/logout`; `delayMs` keeps the request open so a second click can arrive. */
function signOutSpy(options: { delayMs?: number; fail?: boolean } = {}) {
  const spy = { calls: 0 };
  server.use(
    http.post('*/api/v1/auth/logout', async () => {
      spy.calls += 1;
      if (options.delayMs) await delay(options.delayMs);
      return options.fail ? problem(500) : new HttpResponse(null, { status: 204 });
    }),
  );
  return spy;
}

/** The Account card: a region named "Account" (the developer adds the accessible name). */
async function findAccountCard() {
  return within(await screen.findByRole('region', { name: 'Account' }, { timeout: 5000 }));
}

/** The Spaces card: a region named "Spaces" (the developer adds the accessible name, Q2). */
async function findSpacesCard() {
  return within(await screen.findByRole('region', { name: 'Spaces' }, { timeout: 5000 }));
}

/** The Spaces card once its spinner is gone, i.e. after the list, MSG142 or MSG06 has taken its place. */
async function findLoadedSpacesCard() {
  const region = await screen.findByRole('region', { name: 'Spaces' }, { timeout: 5000 });
  await waitFor(() => expect(within(region).queryByText(/Loading/)).not.toBeInTheDocument(), {
    timeout: 5000,
  });
  return within(region);
}

/** The text of each item of the list with this accessible name. */
function spaceNames(listName: string): string[] {
  return within(screen.getByRole('list', { name: listName }))
    .getAllByRole('listitem')
    .map((item) => item.textContent?.trim() ?? '');
}

const SPACES_URL = /\/api\/v1\/me\/spaces$/;
const SOLUTIONS_URL = /\/api\/v1\/me\/solutions(\/summary)?$/;

/** Counts `GET /me/spaces` requests while the real handler keeps answering. Call before `renderApp`. */
function spacesRequests() {
  const spy = { calls: 0 };
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'GET' && SPACES_URL.test(new URL(request.url).pathname)) spy.calls += 1;
  });
  return spy;
}

/** Counts `GET /me/solutions` and `GET /me/solutions/summary` requests. Call before `renderApp`. */
function solutionsRequests() {
  const spy = { list: 0, summary: 0 };
  server.events.on('request:start', ({ request }) => {
    const path = new URL(request.url).pathname;
    if (request.method !== 'GET' || !SOLUTIONS_URL.test(path)) return;
    if (path.endsWith('/summary')) spy.summary += 1;
    else spy.list += 1;
  });
  return spy;
}

/** Makes `/me/spaces` answer this list for every user. */
function spacesAre(spaces: { spaceId: string; name: string }[]) {
  server.use(http.get('*/api/v1/me/spaces', () => HttpResponse.json(spaces)));
}

/** The text of a label/value row, without the label and a trailing colon; null when the label is absent. */
function fieldValue(
  card: { queryByText: (text: string, options?: { exact: boolean }) => HTMLElement | null },
  label: string,
): string | null {
  const labelNode = card.queryByText(label, { exact: true });
  if (!labelNode) return null;
  let row: HTMLElement = labelNode;
  while (row.parentElement && row.textContent === labelNode.textContent) row = row.parentElement;
  return (row.textContent ?? '')
    .replace(label, '')
    .replace(/^\s*:?\s*/, '')
    .trim();
}

function projectRows() {
  const table = screen.getByRole('table', { name: 'Projects' });
  return within(table)
    .getAllByRole('row')
    .slice(1)
    .map((row) =>
      within(row)
        .getAllByRole('cell')
        .map((cell) => cell.textContent?.trim()),
    );
}

/** What the page shows for each fixture user (src/mocks/session.ts, src/features/my-profile/mocks/data.ts). */
type Person = {
  user: DevUserId;
  name: string;
  email: string;
  roles: string;
  /** The Department row (a Project Manager only); null = no row. */
  department: string | null;
  /** The Departments row; null = no row. */
  departments: string | null;
  /** The Projects table as [Jira key, Department, role] rows; null = the empty state MSG143. */
  projects: string[][] | null;
  /** The managed Space ("Spaces I manage"); null = no such list. */
  managed: string | null;
  /** How many Spaces "Spaces I can view" lists; 0 = MSG142. */
  viewable: number;
};

const PEOPLE: Person[] = [
  {
    user: 'employee',
    name: 'Trần Thị Lan',
    email: 'lan.tran@company.example',
    roles: 'Employee',
    department: null,
    departments: null,
    projects: null,
    managed: null,
    viewable: 0,
  },
  {
    user: 'tr',
    name: 'Phạm Quốc Bảo',
    email: 'bao.pham@company.example',
    roles: 'Employee, Ticket Resolver',
    department: null,
    departments: 'IT',
    projects: [['ITSUP', 'IT', 'Ticket Resolver']],
    managed: null,
    viewable: 3,
  },
  {
    user: 'tr-two-departments',
    name: 'Ngô Thị Mai',
    email: 'mai.ngo@company.example',
    roles: 'Employee, Ticket Resolver',
    department: null,
    departments: 'IT, HR',
    projects: [
      ['ITSUP', 'IT', 'Ticket Resolver'],
      ['HRHELP', 'HR', 'Ticket Resolver'],
    ],
    managed: null,
    viewable: 4,
  },
  {
    user: 'pm',
    name: 'Đỗ Minh Quân',
    email: 'quan.do@company.example',
    roles: 'Employee, Project Manager',
    department: 'IT',
    departments: 'IT',
    projects: [
      ['ITSUP', 'IT', 'Project Manager'],
      ['ITNET', 'IT', 'Project Manager'],
    ],
    managed: null,
    viewable: 2,
  },
  {
    user: 'km',
    name: 'Lê Thu Hương',
    email: 'huong.le@company.example',
    roles: 'Employee, Knowledge Manager',
    department: null,
    departments: null,
    projects: null,
    managed: 'IT Space',
    viewable: 3,
  },
  {
    user: 'admin',
    name: 'Nguyễn Văn An',
    email: 'an.nguyen@company.example',
    roles: 'Employee, Admin',
    department: null,
    departments: null,
    projects: null,
    managed: null,
    viewable: 1,
  },
  {
    user: 'pm-km',
    name: 'Võ Thanh Tâm',
    email: 'tam.vo@company.example',
    roles: 'Employee, Project Manager, Knowledge Manager',
    department: 'HR',
    departments: 'HR',
    projects: [['HRHELP', 'HR', 'Project Manager']],
    managed: 'HR Space',
    viewable: 2,
  },
  {
    user: 'admin-tr',
    name: 'Hoàng Minh Đức',
    email: 'duc.hoang@company.example',
    roles: 'Employee, Ticket Resolver, Admin',
    department: null,
    departments: 'IT',
    projects: [['ITSUP', 'IT', 'Ticket Resolver']],
    managed: null,
    viewable: 6,
  },
];

describe('MyProfilePage', () => {
  afterEach(() => {
    server.events.removeAllListeners();
    // A 401 test leaves the MSG07 dialog open, which keeps the module flag `sessionExpiredDialogOpen` true.
    dismissAcknowledgement('MSG07');
  });

  it('AC-003.1 AC-003.2 AC-003.3 AC-003.15 AC-003.16 AC-003.24 AC-002.7 edge 53 edge 54 edge 58 edge 72 edge 76 edge 81 shows each fixture user their Account, Projects (or MSG143) and Spaces cards, and no My Solutions', async () => {
    let solutionsCalls = 0;
    server.events.on('request:start', ({ request }) => {
      if (new URL(request.url).pathname.includes('/api/v1/me/solutions')) solutionsCalls += 1;
    });
    // The shipped switch is off (AC-003.24); this file's mock only turns it on inside the gating tests.
    expect(await vi.importActual('../lib/mySolutionsEnabled')).toMatchObject({
      MY_SOLUTIONS_ENABLED: false,
    });

    for (const person of PEOPLE) {
      const { container, router, unmount } = renderApp('/profile', { user: person.user });
      const card = await findAccountCard();

      // AC-003.1: from the session, read-only; the Department row is for a Project Manager only.
      expect(card.getByText('Account')).toBeVisible();
      expect(card.getByText(person.name)).toBeInTheDocument();
      expect(card.getByText(person.email)).toBeInTheDocument();
      expect(fieldValue(card, 'Roles')).toBe(person.roles);
      expect(fieldValue(card, 'Department')).toBe(person.department);
      expect(fieldValue(card, 'Departments')).toBe(person.departments);
      // AC-002.7: the Log out button.
      expect(card.getByRole('button', { name: 'Log out' })).toBeInTheDocument();

      // AC-003.1 / AC-003.16: the Projects table by Jira key, or MSG143 and no table.
      expect(await screen.findByText('Projects', { exact: true })).toBeInTheDocument();
      if (person.projects) {
        const table = await screen.findByRole('table', { name: 'Projects' });
        for (const name of ['Jira project key', 'Department', 'Role in Project']) {
          expect(within(table).getByRole('columnheader', { name })).toBeInTheDocument();
        }
        expect(within(table).queryByRole('columnheader', { name: /Project ID/ })).toBeNull();
        expect(projectRows()).toEqual(person.projects);
        expect(within(table).queryByText('Member')).not.toBeInTheDocument();
        expect(screen.queryByText(msg('MSG143'))).not.toBeInTheDocument();
      } else {
        expect(screen.getByText(msg('MSG143'))).toBeInTheDocument();
        expect(screen.queryByRole('table', { name: 'Projects' })).not.toBeInTheDocument();
        expect(screen.queryByRole('columnheader', { name: 'Jira project key' })).toBeNull();
      }

      // AC-003.15 / AC-003.2 / AC-003.3: the Spaces card whatever the Roles.
      const spaces = await findLoadedSpacesCard();
      expect(spaces.getByText('Spaces I can view')).toBeInTheDocument();
      expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
      if (person.managed) {
        const managed = screen.getByRole('list', { name: 'Spaces I manage' });
        expect(within(managed).getByText(person.managed)).toBeInTheDocument();
      } else {
        expect(screen.queryByText('Spaces I manage')).not.toBeInTheDocument();
      }
      if (person.viewable) {
        const names = spaceNames('Spaces I can view');
        expect(names).toHaveLength(person.viewable);
        expect(names).toEqual([...names].sort((a, b) => a.localeCompare(b, 'vi')));
        expect(screen.queryByText(msg('MSG142'))).not.toBeInTheDocument();
        // A long name is cut to one line with the full name as its title (edge 58).
        const viewable = screen.getByRole('list', { name: 'Spaces I can view' });
        for (const name of names) {
          const item = within(viewable).getByText(name);
          expect(item.closest('.ant-typography-ellipsis')).not.toBeNull();
          expect(item.closest('[title]')?.getAttribute('title')).toBe(name);
        }
        // Managed first, then viewable (edge 76): the same Space may appear in both.
        if (person.managed) {
          const managed = screen.getByRole('list', { name: 'Spaces I manage' });
          expect(managed.compareDocumentPosition(viewable) & Node.DOCUMENT_POSITION_FOLLOWING).toBe(
            Node.DOCUMENT_POSITION_FOLLOWING,
          );
          // km manages IT Space and can also view it: it is listed in both.
          if (person.user === 'km')
            expect(within(viewable).getByText(person.managed)).toBeInTheDocument();
        }
        if (person.user === 'admin-tr') expect(names.some((n) => n.length === 120)).toBe(true);
      } else {
        expect(spaces.getByText(msg('MSG142'))).toBeInTheDocument();
        expect(spaces.queryAllByRole('listitem')).toHaveLength(0);
        expect(screen.queryByRole('list', { name: 'Spaces I can view' })).not.toBeInTheDocument();
      }
      // The folder icons are decorative (edge 72).
      const icons = container.querySelectorAll('.anticon-folder-open, .anticon-folder');
      expect(icons).toHaveLength(person.viewable + (person.managed ? 1 : 0));
      icons.forEach((icon) => expect(icon).toHaveAttribute('aria-hidden', 'true'));

      // AC-003.24: no My Solutions section, whatever the Roles.
      expect(screen.queryByRole('region', { name: 'My Solutions' })).not.toBeInTheDocument();
      expect(screen.queryByText('My Solutions')).not.toBeInTheDocument();
      expect(screen.queryByRole('group', { name: 'Solution counts' })).not.toBeInTheDocument();

      // Edge 81: no personal data in the URL or the browser storage.
      expect(router.state.location.pathname).toBe('/profile');
      expect(router.state.location.search).toBe('');
      for (const storage of [window.localStorage, window.sessionStorage]) {
        for (let i = 0; i < storage.length; i += 1) {
          const key = storage.key(i) ?? '';
          const stored = `${key} ${storage.getItem(key) ?? ''}`;
          expect(stored).not.toMatch(/profile/i);
          expect(stored).not.toContain(person.email);
          expect(stored).not.toContain(person.name);
        }
      }
      unmount();
    }
    expect(solutionsCalls).toBe(0);
  });

  it('edge 54 edge 55 hides the Department row for a non-PM whose session carries a department, and shows five Roles in ROLES order whatever the order in /me', async () => {
    meAs('tr', { department: MOCK_USERS.pm.department });
    const first = renderApp('/profile', { user: 'tr' });
    const card = await findAccountCard();
    expect(card.getByText('Phạm Quốc Bảo')).toBeInTheDocument();
    expect(card.queryByText('Department', { exact: true })).not.toBeInTheDocument();
    first.unmount();

    meAs('admin-tr', {
      roles: ['ADMIN', 'KNOWLEDGE_MANAGER', 'TICKET_RESOLVER', 'PROJECT_MANAGER', 'EMPLOYEE'],
    });
    renderApp('/profile', { user: 'admin-tr' });
    expect(fieldValue(await findAccountCard(), 'Roles')).toBe(
      'Employee, Ticket Resolver, Project Manager, Knowledge Manager, Admin',
    );
  });

  it('edge 74 cuts a long managed Space name to one line with the full name as its title', async () => {
    const name = 'x'.repeat(120);
    meAs('km', { managedSpaces: [{ spaceId: '00000000-0000-4000-8000-0000000000a9', name }] });
    renderApp('/profile', { user: 'km' });
    await screen.findByText('Spaces I manage', {}, { timeout: 5000 });
    const item = screen.getByText(name);
    expect(item.closest('.ant-typography-ellipsis')).not.toBeNull();
    expect(item.closest('[title]')?.getAttribute('title')).toBe(name);
  });

  it('AC-003.3 AC-003.15 edge 62 loads /me/spaces once, shows the card with a spinner and no MSG06 while it loads, then lists 40 Spaces in a plain list without paging', async () => {
    let release: () => void = () => {};
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    const spaces = Array.from({ length: 40 }, (_, index) => ({
      spaceId: `00000000-0000-4000-8000-${String(index + 1).padStart(12, '0')}`,
      name: `Space ${String(index + 1).padStart(2, '0')}`,
    }));
    server.use(
      http.get('*/api/v1/me/spaces', async () => {
        await gate;
        return HttpResponse.json(spaces);
      }),
    );
    const spy = spacesRequests();
    renderApp('/profile', { user: 'tr' });
    await findAccountCard();
    const region = screen.getByRole('region', { name: 'Spaces' });
    expect(within(region).getByText(/Loading/)).toBeInTheDocument();
    expect(within(region).queryByRole('list', { name: 'Spaces I can view' })).toBeNull();
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    release();
    const list = await within(region).findByRole('list', { name: 'Spaces I can view' });
    expect(within(list).getAllByRole('listitem')).toHaveLength(40);
    expect(within(list).getByText('Space 40')).toBeInTheDocument();
    expect(within(region).queryByText(/Loading/)).not.toBeInTheDocument();
    expect(region.querySelector('.ant-pagination')).toBeNull();
    expect(screen.queryByRole('button', { name: /Load more|Next/ })).not.toBeInTheDocument();
    expect(spy.calls).toBe(1);
  });

  it('edge 56 edge 79 shows MSG142 under "Spaces I can view" when /me/spaces answers [], keeps "Spaces I manage" for a Knowledge Manager and hides it when nothing is managed', async () => {
    spacesAre([]);
    const first = renderApp('/profile', { user: 'km' });
    await findAccountCard();
    const card = await findLoadedSpacesCard();
    expect(
      within(screen.getByRole('list', { name: 'Spaces I manage' })).getByText('IT Space'),
    ).toBeInTheDocument();
    expect(card.getByText('Spaces I can view')).toBeInTheDocument();
    expect(card.getByText(msg('MSG142'))).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Spaces I can view' })).not.toBeInTheDocument();
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    first.unmount();

    meAs('km', { managedSpaces: [] });
    renderApp('/profile', { user: 'km' });
    expect((await findAccountCard()).getByText('Lê Thu Hương')).toBeInTheDocument();
    const empty = await findLoadedSpacesCard();
    expect(screen.queryByText('Spaces I manage')).not.toBeInTheDocument();
    expect(empty.getByText(msg('MSG142'))).toBeInTheDocument();
    expect(empty.queryAllByRole('listitem')).toHaveLength(0);
  });

  it('AC-003.14 spaces shows MSG06 in place of "Spaces I can view" only (also on a failed refetch), keeps the account and "Spaces I manage", and a 401 opens the MSG07 dialog with no MSG06 (edge 66, edge 67)', async () => {
    server.use(http.get('*/api/v1/me/spaces', () => problem(500)));
    const first = renderApp('/profile', { user: 'km' });
    const card = await findSpacesCard();
    expect(await card.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
    expect(
      within(screen.getByRole('list', { name: 'Spaces I manage' })).getByText('IT Space'),
    ).toBeInTheDocument();
    const account = await findAccountCard();
    expect(account.getByText('Lê Thu Hương')).toBeInTheDocument();
    expect(account.getByText('huong.le@company.example')).toBeInTheDocument();
    expect(account.getByText('Roles')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Try again/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'Spaces I can view' })).not.toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG06'))).toHaveLength(1);
    first.unmount();

    // A background refetch that fails replaces the list at once instead of showing it next to MSG06.
    server.resetHandlers();
    const second = renderApp('/profile', { user: 'tr' });
    await findLoadedSpacesCard();
    expect(screen.getByRole('list', { name: 'Spaces I can view' })).toBeInTheDocument();
    server.use(http.get('*/api/v1/me/spaces', () => problem(500)));
    await second.queryClient.refetchQueries({
      predicate: (query) => JSON.stringify(query.queryKey).includes('spaces'),
    });
    const region = screen.getByRole('region', { name: 'Spaces' });
    expect(await within(region).findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(within(region).queryByRole('list', { name: 'Spaces I can view' })).toBeNull();
    second.unmount();

    server.use(http.get('*/api/v1/me/spaces', () => problem(401)));
    renderApp('/profile', { user: 'tr' });
    expect(await screen.findByRole('dialog', {}, { timeout: 5000 })).toHaveTextContent(
      msg('MSG07'),
    );
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
  });

  it('AC-003.1 shows only a spinner and no card while the session loads', async () => {
    server.use(http.get('*/api/v1/me', () => delay('infinite')));
    renderWithProviders(<MyProfilePage />, { user: 'tr' });
    expect(await screen.findByText(/Loading/)).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Account' })).not.toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Spaces' })).not.toBeInTheDocument();
  });

  describe('My Solutions section: role gating and failures', () => {
    beforeEach(() => {
      mySolutions.enabled = true;
    });
    afterEach(() => {
      mySolutions.enabled = false;
    });

    async function findSolutionsRegion() {
      return within(await screen.findByRole('region', { name: 'My Solutions' }, { timeout: 5000 }));
    }

    it('AC-003.20 shows the My Solutions section only for Ticket Resolver and Project Manager, and sends no My Solutions or summary request for the other Roles', async () => {
      const spy = solutionsRequests();
      for (const user of ['employee', 'km', 'admin'] as const) {
        const { unmount } = renderApp('/profile', { user });
        await findAccountCard();
        await findLoadedSpacesCard();
        expect(screen.queryByRole('region', { name: 'My Solutions' })).not.toBeInTheDocument();
        expect(screen.queryByText('My Solutions')).not.toBeInTheDocument();
        expect(screen.queryByRole('group', { name: 'Solution counts' })).not.toBeInTheDocument();
        expect(screen.queryByText('Pending review')).not.toBeInTheDocument();
        unmount();
      }
      expect(spy).toEqual({ list: 0, summary: 0 });

      for (const user of ['tr', 'pm', 'pm-km', 'admin-tr'] as const) {
        const before = spy.list;
        const { unmount } = renderApp('/profile', { user });
        const region = await findSolutionsRegion();
        if (user === 'admin-tr') {
          expect(await region.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
        } else {
          const table = await region.findByRole('table', { name: 'My Solutions' });
          if (user === 'pm') expect(within(table).getAllByRole('row').slice(1)).toHaveLength(8);
        }
        expect(spy.list - before).toBe(1);
        unmount();
      }
    });

    it('AC-003.20 AC-003.14 shows MSG08 for a 403 and MSG06 for a 500 in the My Solutions section only, with no retry, and keeps the other cards (edge 66)', async () => {
      server.use(http.get('*/api/v1/me/solutions', () => problem(403, 'MSG08')));
      const first = renderApp('/profile', { user: 'tr' });
      const forbidden = await findSolutionsRegion();
      expect(await forbidden.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
        msg('MSG08'),
      );
      expect(forbidden.queryByRole('table')).not.toBeInTheDocument();
      expect((await findAccountCard()).getByText('Phạm Quốc Bảo')).toBeInTheDocument();
      expect(await screen.findByRole('table', { name: 'Projects' })).toBeInTheDocument();
      expect((await findLoadedSpacesCard()).getByText('Spaces I can view')).toBeInTheDocument();
      first.unmount();

      server.use(http.get('*/api/v1/me/solutions', () => problem(500)));
      const second = renderApp('/profile', { user: 'tr' });
      const failed = await findSolutionsRegion();
      expect(await failed.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
        msg('MSG06'),
      );
      expect(failed.queryByRole('button', { name: /Retry|Try again/ })).not.toBeInTheDocument();
      expect((await findAccountCard()).getByText('Phạm Quốc Bảo')).toBeInTheDocument();
      expect(await screen.findByRole('table', { name: 'Projects' })).toBeInTheDocument();
      expect((await findLoadedSpacesCard()).getByText('Spaces I can view')).toBeInTheDocument();
      // The Spaces card is not the one that failed.
      expect(screen.getAllByText(msg('MSG06'))).toHaveLength(1);
      second.unmount();

      server.use(http.get('*/api/v1/me/spaces', () => problem(500)));
      renderApp('/profile', { user: 'tr' });
      const both = await findSolutionsRegion();
      expect(await both.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(msg('MSG06'));
      const spaces = await findSpacesCard();
      expect(await spaces.findByRole('alert', {}, { timeout: 5000 })).toHaveTextContent(
        msg('MSG06'),
      );
      expect(screen.getAllByText(msg('MSG06'))).toHaveLength(2);
      expect((await findAccountCard()).getByText('Phạm Quốc Bảo')).toBeInTheDocument();
      expect(await screen.findByRole('table', { name: 'Projects' })).toBeInTheDocument();
    });

    it('edge 67 a 401 on /me/solutions opens the MSG07 dialog and shows no MSG06 in the section', async () => {
      server.use(http.get('*/api/v1/me/solutions', () => problem(401)));
      renderApp('/profile', { user: 'tr' });
      expect(await screen.findByRole('dialog', {}, { timeout: 5000 })).toHaveTextContent(
        msg('MSG07'),
      );
      const region = await findSolutionsRegion();
      expect(region.queryByText(msg('MSG06'))).not.toBeInTheDocument();
    });
  });

  describe('AC-002.7 Log out', () => {
    it('AC-002.7 edge 80 one click sends one logout request, opens Login and leaves no profile data in the cache or the document, and Back shows no profile', async () => {
      const user = userEvent.setup();
      const spy = signOutSpy();
      const { router, queryClient } = renderApp('/profile', { user: 'pm-km' });
      const card = await findAccountCard();
      await user.click(card.getByRole('button', { name: 'Log out' }));
      await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
      expect(spy.calls).toBe(1);
      const leftovers = queryClient
        .getQueryCache()
        .getAll()
        .filter((query) => query.queryKey[0] !== SESSION_QUERY_KEY[0]);
      expect(leftovers).toHaveLength(0);
      expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeNull();
      expect(screen.queryByText('tam.vo@company.example')).not.toBeInTheDocument();
      expect(screen.queryByText('HR Space')).not.toBeInTheDocument();
      await router.navigate(-1);
      expect(router.state.location.pathname).toBe('/login');
      expect(screen.queryByText('tam.vo@company.example')).not.toBeInTheDocument();
    });

    it('AC-002.7 edge 57 a double click sends one logout request while the button is loading and leaves no profile data behind', async () => {
      const user = userEvent.setup();
      const spy = signOutSpy({ delayMs: 150 });
      const { router, queryClient } = renderApp('/profile', { user: 'pm-km' });
      const card = await findAccountCard();
      await user.dblClick(card.getByRole('button', { name: 'Log out' }));
      await waitFor(() =>
        expect(
          within(screen.getByRole('region', { name: 'Account' })).getByRole('button', {
            name: /Log out/,
          }),
        ).toHaveClass('ant-btn-loading'),
      );
      await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
      expect(spy.calls).toBe(1);
      expect(queryClient.getQueryData(SESSION_QUERY_KEY)).toBeNull();
      expect(screen.queryByText('Võ Thanh Tâm')).not.toBeInTheDocument();
      expect(screen.queryByText('tam.vo@company.example')).not.toBeInTheDocument();
    });

    it('AC-002.7 edge 72 the Log out button is reachable with Tab and runs with Enter, and Login still opens when logout fails (fe-foundation AC-008.3)', async () => {
      const user = userEvent.setup();
      const spy = signOutSpy({ fail: true });
      const { router } = renderApp('/profile', { user: 'km' });
      const card = await findAccountCard();
      const button = card.getByRole('button', { name: 'Log out' });
      for (let i = 0; i < 40 && document.activeElement !== button; i += 1) await user.tab();
      expect(button).toHaveFocus();
      await user.keyboard('{Enter}');
      await waitFor(() => expect(router.state.location.pathname).toBe('/login'));
      expect(spy.calls).toBe(1);
    });
  });
});
