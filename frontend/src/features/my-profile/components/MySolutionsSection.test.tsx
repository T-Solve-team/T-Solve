import type { BoundFunctions, queries } from '@testing-library/dom';
import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { delay, http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { MY_SOLUTIONS } from '../mocks/data';

// The section is hidden as shipped (AC-003.24); these tests cover it switched on.
vi.mock('../lib/mySolutionsEnabled', () => ({ MY_SOLUTIONS_ENABLED: true }));

const SOLUTIONS_URL = /\/api\/v1\/me\/solutions$/;
const SUMMARY_URL = /\/api\/v1\/me\/solutions\/summary$/;
const ELLIPSIS = '.ant-typography-ellipsis, .ant-table-cell-ellipsis';
const HEADERS = ['Ticket ID', 'Title', 'Project', 'Status', 'Latest decision', 'Date'];
const NETWORK = '00000000-0000-4000-8000-0000000000c2';
const TR = MY_SOLUTIONS.tr ?? [];
const ticketId = (i: number) =>
  `00000000-0000-4000-8000-${(0x1000 + i).toString(16).padStart(12, '0')}`;

type Scoped = BoundFunctions<typeof queries>;
type User = ReturnType<typeof userEvent.setup>;

/** The My Solutions card: a region named "My Solutions" (the developer adds the accessible name). */
async function findMySolutionsCard() {
  return within(await screen.findByRole('region', { name: 'My Solutions' }, { timeout: 5000 }));
}

/** The table named "My Solutions" once it has rows. */
async function findTable() {
  return within(await screen.findByRole('table', { name: 'My Solutions' }, { timeout: 5000 }));
}

/** Records every `GET /me/solutions` query string and counts the summary requests. Call before `renderApp`. */
function requests() {
  const spy = { calls: 0, summary: 0, queries: [] as string[] };
  server.events.on('request:start', ({ request }) => {
    if (request.method !== 'GET') return;
    const url = new URL(request.url);
    if (SOLUTIONS_URL.test(url.pathname)) {
      spy.calls += 1;
      spy.queries.push(url.search);
    }
    if (SUMMARY_URL.test(url.pathname)) spy.summary += 1;
  });
  return spy;
}

const COUNTERS = [
  ['PENDING_REVIEW', 'Pending review'],
  ['CHANGES_REQUESTED', 'Changes requested'],
  ['PUBLISHED', 'Published'],
  ['REJECTED', 'Rejected'],
  ['EXPIRED', 'Expired'],
  ['UNPUBLISHED', 'Unpublished'],
] as const;

const trCount = (status: string) => TR.filter((row) => row.status === status).length;

/** The number shown with a counter label. */
function counterValue(counters: Scoped, label: string) {
  let node: HTMLElement | null = counters.getByText(label, { exact: true });
  while (node && !/\d/.test(node.textContent ?? '')) node = node.parentElement;
  if (!node) throw new Error(`no value next to ${label}`);
  return (node.textContent ?? '').replace(label, '').trim();
}

/** Waits until every counter shows `count(status)`. */
async function expectCounters(count: (status: string) => number) {
  const counters = within(await screen.findByRole('group', { name: 'Solution counts' }));
  for (const [status, label] of COUNTERS) {
    await waitFor(() => expect(counterValue(counters, label)).toBe(String(count(status))));
  }
}

/** Opens the select named `label` and clicks the option with that title. */
async function pickFilter(user: User, label: string, option: string) {
  await user.click(screen.getByRole('combobox', { name: label }));
  const found = await waitFor(() => {
    const el = screen
      .getAllByTitle(option)
      .find((e) => e.classList.contains('ant-select-item-option'));
    if (!el) throw new Error(`no option ${option}`);
    return el;
  });
  await user.click(found);
}

/** Clicks a page number once the pager is clickable (it is not while the table loads). */
async function clickPage(user: User, card: Scoped, title: string) {
  await waitFor(() =>
    expect(getComputedStyle(card.getByTitle(title)).pointerEvents).not.toBe('none'),
  );
  await user.click(card.getByTitle(title));
}

function bodyRows(table: Scoped) {
  return table.getAllByRole('row').slice(1);
}

function cellsOf(row: HTMLElement) {
  return within(row).getAllByRole('cell');
}

function rowOf(table: Scoped, key: string) {
  const row = bodyRows(table).find((r) => within(r).queryByText(key) !== null);
  if (!row) throw new Error(`no row for ${key}`);
  return row;
}

/** The ticket keys of the rows now in the table, re-queried each time. */
function keys() {
  const table = within(screen.getByRole('table', { name: 'My Solutions' }));
  return bodyRows(table).map((r) => cellsOf(r)[0]?.textContent?.trim());
}

function generatedRows(count: number) {
  return Array.from({ length: count }, (_, i) => ({
    ticketId: ticketId(i),
    ticketKey: `GEN-${100 + i}`,
    title: `Generated ${i}`,
    projectId: '00000000-0000-4000-8000-0000000000c1',
    projectName: 'Helpdesk',
    status: 'PUBLISHED',
    updatedAt: '2026-10-29T12:00:00Z',
    canOpen: true,
    latestDecision: null,
  }));
}

/** Makes `/me/solutions` serve `rows` with offset paging, like the real endpoint (`page` 0-based, `size`). */
function solutionsAre(rows: readonly object[], delayMs: (page: number) => number) {
  server.use(
    http.get('*/api/v1/me/solutions', async ({ request }) => {
      const q = new URL(request.url).searchParams;
      const page = Number(q.get('page') ?? 0);
      const size = Number(q.get('size') ?? 20);
      await delay(delayMs(page));
      return HttpResponse.json({
        content: rows.slice(page * size, (page + 1) * size),
        page: {
          size,
          number: page,
          totalElements: rows.length,
          totalPages: Math.ceil(rows.length / size),
        },
      });
    }),
  );
}

/** Waits for a tooltip showing `text` (an older tooltip may still be fading out). */
async function expectTooltip(text: string) {
  await waitFor(() =>
    expect(screen.getAllByRole('tooltip').some((t) => t.textContent === text)).toBe(true),
  );
}

describe('MySolutionsSection', () => {
  afterEach(() => {
    server.events.removeAllListeners();
  });

  it("AC-003.11 AC-003.12 AC-003.23 edge 58 edge 69 edge 72 edge 73 lists tr's newest Solutions with the six columns, shows Date in Vietnam time, the latest decision on one line with a tooltip or '—', cuts a 200-character title, shows a plain Ticket ID when canOpen is false, and opens Ticket Detail from the first link with Tab and Enter", async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/profile', { user: 'tr' });
    const table = await findTable();
    expect(table.getAllByRole('columnheader').map((h) => h.textContent?.trim())).toEqual(HEADERS);
    const rows = bodyRows(table);
    expect(rows).toHaveLength(20);
    expect(cellsOf(rows[0] as HTMLElement).map((c) => c.textContent?.trim())).toEqual([
      'SUP-100',
      'Khắc phục lỗi đăng nhập VPN số 0',
      'Helpdesk',
      'Pending review',
      '—',
      '31/10/2026',
    ]);
    // Edge 73: 2026-10-30T16:59:59Z is still the 30th in UTC+7.
    expect(cellsOf(rowOf(table, 'SUP-101'))[5]?.textContent?.trim()).toBe('30/10/2026');
    expect(table.getAllByText('Dự án Hạ tầng').length).toBeGreaterThan(0);

    // AC-003.23: "—" for no decision and for a decision without a comment.
    for (const key of ['SUP-100', 'SUP-102']) {
      expect(cellsOf(rowOf(table, key))[4]?.textContent?.trim()).toBe('—');
    }
    const comment = 'Please add the steps you tried first.';
    const decision = within(rowOf(table, 'SUP-101')).getByText(comment);
    expect(decision.closest(ELLIPSIS)).not.toBeNull();
    await user.hover(decision);
    await expectTooltip(comment);
    await user.unhover(decision);

    // Edge 58: a 200-character title stays on one line, the full title in a tooltip.
    const long = 'A'.repeat(200);
    const title = within(rowOf(table, 'SUP-105')).getByText(long);
    expect(title.closest(ELLIPSIS)).not.toBeNull();
    await user.hover(title);
    await expectTooltip(long);

    // AC-003.12 / edge 69: a row that cannot be opened has no link and ignores a click.
    const closed = rowOf(table, 'SUP-103');
    expect(within(closed).queryByRole('link')).toBeNull();
    expect(within(closed).queryByRole('button')).toBeNull();
    await user.click(within(closed).getByText('SUP-103'));
    expect(router.state.location.pathname).toBe('/profile');

    // Edge 72: from the Date range end input to the first Ticket ID link, then Enter opens Ticket Detail.
    const link = table.getByRole('link', { name: 'SUP-100' });
    const end = within(screen.getByRole('group', { name: 'Date range' })).getByPlaceholderText(
      'End date',
    );
    end.focus();
    expect(end).toHaveFocus();
    for (let i = 0; i < 5 && document.activeElement !== link; i += 1) await user.tab();
    expect(link).toHaveFocus();
    await user.keyboard('{Enter}');
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${ticketId(0)}`));
  });

  it("AC-003.11 AC-003.21 edge 65 edge 89 pages tr's 45 Solutions by 20 with no size changer, keeps the old rows while the next page loads and the filters in the URL and the request, and loads the summary once", async () => {
    const user = userEvent.setup();
    const spy = requests();
    // Page 2 answers slowly so the old rows are seen to stay; every other page at once.
    solutionsAre(TR, (page) => (page === 1 ? 600 : 0));
    const { router, container } = renderApp('/profile?from=2026-10-01&to=2026-10-31', {
      user: 'tr',
    });
    const card = await findMySolutionsCard();
    const table = await findTable();
    for (const title of ['1', '2', '3']) expect(card.getByTitle(title)).toBeInTheDocument();
    expect(container.querySelector('.ant-pagination-options-size-changer')).toBeNull();
    expect(spy.summary).toBe(1);

    await clickPage(user, card, '2');
    expect(within(bodyRows(table)[0] as HTMLElement).getByText('SUP-100')).toBeInTheDocument();
    expect(await screen.findByText('SUP-120', {}, { timeout: 5000 })).toBeInTheDocument();
    expect(router.state.location.search).toBe('?from=2026-10-01&to=2026-10-31&page=2');

    await clickPage(user, card, '3');
    await waitFor(() =>
      expect(router.state.location.search).toBe('?from=2026-10-01&to=2026-10-31&page=3'),
    );
    expect(await screen.findByText('SUP-140')).toBeInTheDocument();
    expect(keys()).toHaveLength(5);
    expect(keys()[0]).toBe('SUP-140');
    const last = new URLSearchParams(spy.queries[spy.queries.length - 1]);
    expect(last.get('page')).toBe('2');
    expect(last.get('size')).toBe('20');
    expect(last.get('from')).toBe('2026-10-01');
    expect(last.get('to')).toBe('2026-10-31');
    expect(last.has('sort')).toBe(false);
    expect(spy.summary).toBe(1);
  });

  it('edge 59 reads ?page=abc, 0, -3 and 1.5 as page 1 and requests page=0', async () => {
    const spy = requests();
    for (const value of ['abc', '0', '-3', '1.5']) {
      const before = spy.queries.length;
      const { unmount } = renderApp(`/profile?page=${value}`, { user: 'tr' });
      const table = await findTable();
      expect(within(bodyRows(table)[0] as HTMLElement).getByText('SUP-100')).toBeInTheDocument();
      expect(new URLSearchParams(spy.queries[before]).get('page')).toBe('0');
      unmount();
    }
  });

  it('edge 61 shows one page for 1 and 20 Solutions and a page 2 with one row for 21', async () => {
    const user = userEvent.setup();
    for (const count of [1, 20]) {
      solutionsAre(generatedRows(count), () => 0);
      const { container, unmount } = renderApp('/profile', { user: 'tr' });
      const table = await findTable();
      expect(bodyRows(table)).toHaveLength(count);
      expect(container.querySelector('.ant-pagination-item-2')).toBeNull();
      unmount();
    }
    solutionsAre(generatedRows(21), () => 0);
    renderApp('/profile', { user: 'tr' });
    const card = await findMySolutionsCard();
    await findTable();
    await clickPage(user, card, '2');
    await waitFor(() => expect(keys()).toHaveLength(1));
  });

  it('edge 63 AC-003.13 AC-003.21 moves ?page=4 to the last page with history replace, and for a resolver with no Solutions an empty list goes to page 1 with MSG04, the columns, six 0 counters and no pager (BUG-090)', async () => {
    const first = renderApp('/profile?page=4', { user: 'tr' });
    const table = await findTable();
    await waitFor(() => expect(first.router.state.location.search).toBe('?page=3'));
    expect(first.router.state.historyAction).toBe('REPLACE');
    // BUG-090: wait with a cheap text query, then check the row once. A role query (bodyRows) inside waitFor re-runs on
    // every DOM change and blocks the render it waits for: under load it used up the whole 1 s.
    expect(await table.findByText('SUP-140')).toBeInTheDocument();
    expect(within(bodyRows(table)[0] as HTMLElement).getByText('SUP-140')).toBeInTheDocument();
    first.unmount();

    const second = renderApp('/profile?page=2', { user: 'tr-two-departments' });
    const card = await findMySolutionsCard();
    expect(await card.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(card.getAllByRole('columnheader').map((h) => h.textContent?.trim())).toEqual(HEADERS);
    expect(second.container.querySelector('.ant-pagination')).toBeNull();
    await expectCounters(() => 0);
    await waitFor(() => expect(second.router.state.location.search).not.toBe('?page=2'));
    expect(second.router.state.location.search).toMatch(/^(\?page=1)?$/);
  });

  it('edge 64 AC-003.12 AC-003.22 going back from Ticket Detail keeps the filters and page 2 (BUG-088)', async () => {
    const user = userEvent.setup();
    const search = '?from=2026-10-01&to=2026-10-31&page=2';
    const { router } = renderApp(`/profile${search}`, { user: 'tr' });
    const table = await findTable();
    await user.click(table.getByRole('link', { name: 'SUP-120' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${ticketId(20)}`));
    // The router state runs ahead of React's commit: wait until the old section has really left the DOM.
    await waitFor(
      () => expect(screen.queryByRole('region', { name: 'My Solutions' })).not.toBeInTheDocument(),
      { timeout: 5000 },
    );
    await router.navigate(-1);
    expect(router.state.location.pathname).toBe('/profile');
    expect(router.state.location.search).toBe(search);
    // Re-query each try: a table found mid-render can be replaced before the assertion runs.
    await waitFor(
      () => {
        const again = within(screen.getByRole('table', { name: 'My Solutions' }));
        expect(within(bodyRows(again)[0] as HTMLElement).getByText('SUP-120')).toBeInTheDocument();
      },
      { timeout: 5000 },
    );
    const group = within(screen.getByRole('group', { name: 'Date range' }));
    expect(group.getByPlaceholderText<HTMLInputElement>('Start date').value).toBe('01/10/2026');
    expect(group.getByPlaceholderText<HTMLInputElement>('End date').value).toBe('31/10/2026');
  });

  it('edge 65 AC-003.21 edge 85 shows a spinner in the section and one in the counters at once, then the table while the counters still load, and "All Projects" instead of a raw projectId', async () => {
    let release: () => void = () => {};
    const gate = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.get('*/api/v1/me/solutions/summary', () => delay('infinite')),
      http.get('*/api/v1/me/solutions', async ({ request }) => {
        await gate;
        const projectId = new URL(request.url).searchParams.get('projectId');
        const rows = TR.filter((r) => !projectId || r.projectId === projectId);
        return HttpResponse.json({
          content: rows.slice(0, 20),
          page: { size: 20, number: 0, totalElements: rows.length, totalPages: 1 },
        });
      }),
    );
    renderApp(`/profile?projectId=${NETWORK}`, { user: 'tr' });
    const card = await findMySolutionsCard();
    // Two spinners: the counters' own (AC-003.21) and the table's.
    expect(card.getAllByText(/Loading/)).toHaveLength(2);
    const counters = within(screen.getByRole('group', { name: 'Solution counts' }));
    expect(counters.getByText(/Loading/)).toBeInTheDocument();
    for (const [, label] of COUNTERS) expect(counters.queryByText(label)).not.toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'My Solutions' })).not.toBeInTheDocument();

    release();
    await findTable();
    expect(counters.getByText(/Loading/)).toBeInTheDocument();
    // The Project is kept in the URL but its name is not known yet: the select shows the placeholder.
    const project = screen.getByRole('combobox', { name: 'Project' }).closest('.ant-select');
    expect(project).toHaveTextContent('All Projects');
    expect(project).not.toHaveTextContent(NETWORK);
  });

  it('AC-003.13 AC-003.21 AC-003.22 no match: shows MSG04 in the table area and the filters, the counters are not refetched and do not change when filtering or clearing', async () => {
    const user = userEvent.setup();
    const spy = requests();
    renderApp('/profile', { user: 'tr' });
    await findTable();
    await expectCounters(trCount);
    expect(spy.summary).toBe(1);

    await pickFilter(user, 'Status', 'Expired');
    await pickFilter(user, 'Project', 'Helpdesk');
    const card = await findMySolutionsCard();
    expect(await card.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(card.getAllByRole('columnheader').map((h) => h.textContent?.trim())).toEqual(HEADERS);
    expect(document.querySelector('.ant-pagination')).toBeNull();
    expect(
      screen.getByRole('combobox', { name: 'Status' }).closest('.ant-select'),
    ).toHaveTextContent('Expired');
    expect(
      screen.getByRole('combobox', { name: 'Project' }).closest('.ant-select'),
    ).toHaveTextContent('Helpdesk');
    await expectCounters(trCount);
    expect(spy.summary).toBe(1);
    expect(screen.queryByText(msg('MSG06'))).not.toBeInTheDocument();

    for (const label of ['Status', 'Project']) {
      const clear = screen
        .getByRole('combobox', { name: label })
        .closest('.ant-select')
        ?.querySelector('.ant-select-clear');
      if (!clear) throw new Error(`no clear icon on ${label}`);
      await user.click(clear);
    }
    await waitFor(() => expect(keys()).toHaveLength(20));
    await expectCounters(trCount);
    expect(spy.summary).toBe(1);
  });
});
