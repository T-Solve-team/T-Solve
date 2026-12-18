import type { BoundFunctions, queries } from '@testing-library/dom';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { msg } from '@/shared/messages';
import { STATUS_TAGS } from '@/shared/ui';
import { renderApp } from '@/test/render';
import { MY_SOLUTIONS } from '../mocks/data';

// The section is hidden as shipped (AC-003.24); these tests cover it switched on.
vi.mock('../lib/mySolutionsEnabled', () => ({ MY_SOLUTIONS_ENABLED: true }));

type Scoped = BoundFunctions<typeof queries>;
type User = ReturnType<typeof userEvent.setup>;

const SOLUTIONS_URL = /\/api\/v1\/me\/solutions$/;
const NETWORK = '00000000-0000-4000-8000-0000000000c2';
const TR = MY_SOLUTIONS.tr ?? [];

/** The Status options in the counters' order (decision Q7), not the enum order. */
const STATUS_ORDER = [
  'PENDING_REVIEW',
  'CHANGES_REQUESTED',
  'PUBLISHED',
  'REJECTED',
  'EXPIRED',
  'UNPUBLISHED',
] as const;

/** Records every `GET /me/solutions` query string while the real handler keeps answering. Call before `renderApp`. */
function solutionsRequests() {
  const spy = { queries: [] as string[] };
  server.events.on('request:start', ({ request }) => {
    const url = new URL(request.url);
    if (request.method === 'GET' && SOLUTIONS_URL.test(url.pathname)) spy.queries.push(url.search);
  });
  return spy;
}

function lastParams(spy: { queries: string[] }) {
  return new URLSearchParams(spy.queries[spy.queries.length - 1]);
}

async function findTable() {
  return within(await screen.findByRole('table', { name: 'My Solutions' }, { timeout: 5000 }));
}

function bodyRows(table: Scoped) {
  return table.getAllByRole('row').slice(1);
}

/** The ticket keys of the rows now in the table, re-queried each time. */
function keys() {
  const table = within(screen.getByRole('table', { name: 'My Solutions' }));
  return bodyRows(table).map((r) => within(r).getAllByRole('cell')[0]?.textContent?.trim());
}

function combo(label: string) {
  return screen.getByRole('combobox', { name: label });
}

/** What a select shows now (its selection or placeholder text). */
function shown(label: string) {
  return combo(label).closest('.ant-select')?.textContent ?? '';
}

function findOption(title: string): Promise<HTMLElement> {
  return waitFor(() => {
    const option = screen
      .getAllByTitle(title)
      .find((el) => el.classList.contains('ant-select-item-option'));
    if (!option) throw new Error(`no option ${title}`);
    return option;
  });
}

async function pick(user: User, label: string, option: string) {
  await user.click(combo(label));
  await user.click(await findOption(option));
}

async function optionsOf(user: User, label: string) {
  await user.click(combo(label));
  const all = await findOption(label === 'Status' ? 'All statuses' : 'All Projects');
  // The other select's list stays in the DOM after it closed: take the options of this select's own list.
  const titles = Array.from(
    all.closest('.ant-select-dropdown')?.querySelectorAll('.ant-select-item-option') ?? [],
  ).map((el) => el.getAttribute('title') ?? '');
  await user.keyboard('{Escape}');
  return titles;
}

/** The clear icon of a select, or null while it has no value. */
function clearIcon(label: string) {
  return combo(label).closest('.ant-select')?.querySelector('.ant-select-clear') ?? null;
}

function clearOf(label: string) {
  const clear = clearIcon(label);
  if (!clear) throw new Error(`no clear icon on ${label}`);
  return clear;
}

function rangeInputs() {
  const group = within(screen.getByRole('group', { name: 'Date range' }));
  return {
    start: group.getByPlaceholderText<HTMLInputElement>('Start date'),
    end: group.getByPlaceholderText<HTMLInputElement>('End date'),
  };
}

describe('SolutionFilters', () => {
  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-003.22 shows the three filters with their defaults and options, filters by Status and Project, resets to page 1 with history replace, and each clear icon removes only its own parameter (review N4)', async () => {
    const user = userEvent.setup();
    const spy = solutionsRequests();
    const { router } = renderApp('/profile?page=2', { user: 'tr' });
    await findTable();
    await waitFor(() => expect(keys()[0]).toBe('SUP-120'));
    const params = () => new URLSearchParams(router.state.location.search);

    // Defaults: nothing selected, no "Clear filters" button, no clear icon, no filter in the first request.
    expect(shown('Status')).toContain('All statuses');
    expect(shown('Project')).toContain('All Projects');
    expect(rangeInputs().start.value).toBe('');
    expect(rangeInputs().end.value).toBe('');
    expect(screen.queryByRole('button', { name: /clear filters/i })).not.toBeInTheDocument();
    expect(clearIcon('Status')).toBeNull();
    expect(clearIcon('Project')).toBeNull();
    const first = new URLSearchParams(spy.queries[0]);
    for (const key of ['status', 'projectId', 'from', 'to']) expect(first.has(key)).toBe(false);

    // Options: "All statuses" and the six Status Tag labels; "All Projects" and the summary's Projects by name.
    expect(await optionsOf(user, 'Status')).toEqual([
      'All statuses',
      ...STATUS_ORDER.map((s) => STATUS_TAGS[s].label),
    ]);
    const names = [...new Set(TR.map((r) => r.projectName))].sort((a, b) => a.localeCompare(b));
    await waitFor(async () => {
      expect(await optionsOf(user, 'Project')).toEqual(['All Projects', ...names]);
    });
    expect(names).toContain('Dự án Hạ tầng');

    // Status: in the URL and the request, back to page 1 with history replace.
    await pick(user, 'Status', 'Expired');
    await waitFor(() => expect(router.state.location.search).toBe('?status=EXPIRED'));
    expect(router.state.historyAction).toBe('REPLACE');
    await waitFor(() => expect(keys()).toHaveLength(7));
    expect(lastParams(spy).toString()).toBe('status=EXPIRED&page=0&size=20');
    expect(keys()[0]).toBe('SUP-105');
    for (const row of bodyRows(await findTable())) {
      expect(within(row).getByText('Expired')).toBeInTheDocument();
    }
    await waitFor(() => expect(clearIcon('Status')).not.toBeNull());

    // Project combines with Status.
    await pick(user, 'Project', 'Network operations');
    await waitFor(() => expect(params().get('projectId')).toBe(NETWORK));
    expect(params().get('status')).toBe('EXPIRED');
    await waitFor(() => expect(keys()).toEqual(['SUP-105', 'SUP-117', 'SUP-129', 'SUP-141']));
    expect(lastParams(spy).get('status')).toBe('EXPIRED');
    expect(lastParams(spy).get('projectId')).toBe(NETWORK);
    for (const row of bodyRows(await findTable())) {
      expect(within(row).getByText('Network operations')).toBeInTheDocument();
    }
    await waitFor(() => expect(clearIcon('Project')).not.toBeNull());

    // Clearing one filter removes only its parameter.
    await user.click(clearOf('Status'));
    await waitFor(() => expect(params().has('status')).toBe(false));
    expect(params().get('projectId')).toBe(NETWORK);
    expect(shown('Status')).toContain('All statuses');
    await user.click(clearOf('Project'));
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(keys()).toHaveLength(20));
  });

  it('AC-003.22 edge 86 a start day alone changes neither the URL nor the request (review S1), and with the end day the Date range is sent as days, inclusive in Vietnam time', async () => {
    const user = userEvent.setup();
    const spy = solutionsRequests();
    const { router } = renderApp('/profile', { user: 'tr' });
    await findTable();
    const before = spy.queries.length;
    const { start, end } = rangeInputs();
    await user.click(start);
    await user.keyboard('30/10/2026{Enter}');
    await delay(300);
    expect(router.state.location.search).toBe('');
    expect(spy.queries).toHaveLength(before);
    // ... and the end day completes the range: days, inclusive in Vietnam time (edge 86).
    await user.click(end);
    await user.keyboard('30/10/2026{Enter}');
    await waitFor(() =>
      expect(router.state.location.search).toBe('?from=2026-10-30&to=2026-10-30'),
    );
    await waitFor(() => expect(keys()).toEqual(['SUP-101', 'SUP-102', 'SUP-103']));
    expect(lastParams(spy).get('from')).toBe('2026-10-30');
    expect(lastParams(spy).get('to')).toBe('2026-10-30');
    expect(keys()).not.toContain('SUP-100');
    expect(rangeInputs().start.value).toBe('30/10/2026');
    expect(rangeInputs().end.value).toBe('30/10/2026');
  });

  it('AC-003.22 a shared URL fills the filters and the table, and clearing Status, Project and the Date range one by one removes only that parameter', async () => {
    const user = userEvent.setup();
    const spy = solutionsRequests();
    const { router } = renderApp(
      `/profile?status=EXPIRED&projectId=${NETWORK}&from=2026-10-01&to=2026-10-31`,
      { user: 'tr' },
    );
    await findTable();
    await waitFor(() => expect(shown('Status')).toContain('Expired'));
    await waitFor(() => expect(shown('Project')).toContain('Network operations'));
    expect(rangeInputs().start.value).toBe('01/10/2026');
    expect(rangeInputs().end.value).toBe('31/10/2026');
    const first = new URLSearchParams(spy.queries[0]);
    expect(first.get('status')).toBe('EXPIRED');
    expect(first.get('projectId')).toBe(NETWORK);
    expect(first.get('from')).toBe('2026-10-01');
    expect(first.get('to')).toBe('2026-10-31');
    await waitFor(() => expect(keys()).toHaveLength(4));
    const params = () => new URLSearchParams(router.state.location.search);

    await user.click(clearOf('Status'));
    await waitFor(() => expect(params().has('status')).toBe(false));
    expect(params().get('projectId')).toBe(NETWORK);
    expect(params().get('from')).toBe('2026-10-01');
    await user.click(clearOf('Project'));
    await waitFor(() => expect(params().has('projectId')).toBe(false));
    expect(params().get('from')).toBe('2026-10-01');
    expect(params().get('to')).toBe('2026-10-31');

    const picker = rangeInputs().start.closest('.ant-picker')?.querySelector('.ant-picker-clear');
    if (!picker) throw new Error('no clear icon on the Date range');
    // antd keeps the clear icon at pointer-events: none until the picker is hovered or focused.
    const pickerRoot = picker.closest('.ant-picker') as HTMLElement;
    await user.hover(pickerRoot);
    await user.click(rangeInputs().start);
    await waitFor(() => expect(pickerRoot).toHaveClass('ant-picker-focused'));
    await user.click(picker);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    await waitFor(() => expect(keys()).toHaveLength(20));
    expect(keys()[0]).toBe('SUP-100');
  });

  it('AC-003.22 a one-sided shared URL ?from=… is honoured: from is sent without to, the start input shows it and the URL is unchanged (review S1)', async () => {
    const spy = solutionsRequests();
    const { router } = renderApp('/profile?from=2026-10-30', { user: 'tr' });
    await findTable();
    await waitFor(() => expect(rangeInputs().start.value).toBe('30/10/2026'));
    expect(rangeInputs().end.value).toBe('');
    const first = new URLSearchParams(spy.queries[0]);
    expect(first.get('from')).toBe('2026-10-30');
    expect(first.has('to')).toBe(false);
    await delay(300);
    expect(router.state.location.search).toBe('?from=2026-10-30');
  });

  it('edge 85 drops an invalid status, projectId, from, to or a reversed range from the URL and the request without a message, and keeps the valid parameters', async () => {
    const cases = [
      // One mount per kind of mistake: a status that is not one, a projectId that is no UUID, an impossible day, a day
      // in the wrong format.
      {
        search: 'status=FOO&projectId=not-a-uuid&from=2026-02-30&to=31/10/2026',
        url: '',
        start: '',
      },
      // The status is case sensitive; to before from drops both days.
      { search: 'status=expired&from=2026-10-31&to=2026-10-01', url: '', start: '' },
      // A valid parameter beside an invalid one stays (Q6).
      { search: 'status=FOO&from=2026-10-01', url: '?from=2026-10-01', start: '01/10/2026' },
    ];
    for (const { search, url, start } of cases) {
      const spy = solutionsRequests();
      const { router, unmount } = renderApp(`/profile?${search}`, { user: 'tr' });
      await findTable();
      await waitFor(() => expect(keys()[0]).toBe('SUP-100'));
      expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
      const dropped = search
        .split('&')
        .map((p) => p.split('=')[0] ?? '')
        .filter((name) => !url.includes(`${name}=`));
      for (const query of spy.queries) {
        const sent = new URLSearchParams(query);
        for (const name of dropped) expect(sent.has(name)).toBe(false);
      }
      expect(shown('Status')).toContain('All statuses');
      expect(shown('Project')).toContain('All Projects');
      expect(rangeInputs().start.value).toBe(start);
      expect(rangeInputs().end.value).toBe('');
      // The dropped values are also removed from the URL with history replace (Q6).
      await waitFor(() => expect(router.state.location.search).toBe(url));
      expect(router.state.historyAction).toBe('REPLACE');
      unmount();
      server.events.removeAllListeners();
    }
  });

  it('edge 85 a well-formed projectId that is not one of my Projects, even the nil UUID, is dropped once the summary has loaded and is never a bad request or MSG06', async () => {
    const statuses: number[] = [];
    server.events.on('response:mocked', ({ request, response }) => {
      if (SOLUTIONS_URL.test(new URL(request.url).pathname)) statuses.push(response.status);
    });
    const spy = solutionsRequests();
    for (const projectId of [
      '00000000-0000-4000-8000-0000000000c9',
      '00000000-0000-0000-0000-000000000000',
    ]) {
      const { router, unmount } = renderApp(`/profile?projectId=${projectId}`, { user: 'tr' });
      await findTable();
      await waitFor(() => expect(router.state.location.search).toBe(''));
      expect(router.state.historyAction).toBe('REPLACE');
      await waitFor(() => expect(keys()[0]).toBe('SUP-100'));
      expect(lastParams(spy).has('projectId')).toBe(false);
      expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();
      unmount();
    }
    expect(statuses.length).toBeGreaterThan(0);
    expect(statuses).not.toContain(400);
  });

  it('edge 87 edge 65 the table keeps its old rows with a busy state while it refetches, and the last filter picked wins while the table loads (review N3)', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('*/api/v1/me/solutions', async ({ request }) => {
        const status = new URL(request.url).searchParams.get('status');
        await delay(status === 'EXPIRED' ? 600 : 150);
        const rows = TR.filter((r) => !status || r.status === status);
        return HttpResponse.json({
          content: rows.slice(0, 20),
          page: { size: 20, number: 0, totalElements: rows.length, totalPages: 1 },
        });
      }),
    );
    const { router } = renderApp('/profile', { user: 'tr' });
    await findTable();
    const spinning = () => document.querySelector('.ant-spin-spinning');
    await waitFor(() => expect(spinning()).toBeNull());
    await pick(user, 'Status', 'Expired');
    await waitFor(() => expect(spinning()).not.toBeNull());
    expect(keys()[0]).toBe('SUP-100');
    expect(screen.queryByText(/Loading/)).not.toBeInTheDocument();
    await pick(user, 'Status', 'Published');
    await waitFor(() => expect(keys()[0]).toBe('SUP-102'), { timeout: 5000 });
    await delay(800);
    expect(keys()[0]).toBe('SUP-102');
    expect(keys()).toHaveLength(8);
    expect(router.state.location.search).toBe('?status=PUBLISHED');
    expect(spinning()).toBeNull();
  });

  it('edge 88 edge 85 while the summary fails the Project filter shows only "All Projects", a kept projectId shows "All Projects" and not the raw UUID, and the other filters still work (review N1)', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('*/api/v1/me/solutions/summary', () => HttpResponse.json({}, { status: 500 })),
    );
    renderApp(`/profile?projectId=${NETWORK}`, { user: 'tr' });
    await findTable();
    expect(
      (await screen.findAllByText(msg('MSG06'), {}, { timeout: 5000 })).length,
    ).toBeGreaterThan(0);
    expect(shown('Project')).toContain('All Projects');
    expect(shown('Project')).not.toContain(NETWORK);
    expect(await optionsOf(user, 'Project')).toEqual(['All Projects']);
    await pick(user, 'Status', 'Expired');
    await waitFor(() => expect(keys()).toEqual(['SUP-105', 'SUP-117', 'SUP-129', 'SUP-141']));
  });
});
