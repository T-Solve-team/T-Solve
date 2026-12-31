import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { AuditEntry, AuditEntryPage } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const search = (router: ReturnType<typeof renderApp>['router']) =>
  new URLSearchParams(router.state.location.search);
const bodyRows = () => within(screen.getByRole('table')).getAllByRole('row').slice(1);

function mockTargets(targets: Pick<AuditEntry, 'resourceType' | 'resourceId' | 'resourceName'>[]) {
  server.use(
    http.get('*/api/v1/audit-events', () =>
      HttpResponse.json<AuditEntryPage>({
        content: targets.map<AuditEntry>((target, index) => ({
          id: String(index),
          createdAt: '2026-10-30T09:30:00Z',
          actor: 'a@company.example',
          action: 'DELETE',
          ...target,
          summary: null,
        })),
        page: { number: 0, size: 20, totalElements: targets.length, totalPages: 1 },
      }),
    ),
  );
}

/** A day of the open date picker (the first panel that shows it). */
function day(date: string) {
  const [cell] = screen.getAllByTitle(date);
  if (!cell) throw new Error(`No ${date} in the picker`);
  return cell;
}

describe('AuditLogPage', () => {
  beforeAll(async () => {
    await import('./AuditLogPage');
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('AC-001.1 AC-001.2 AC-001.12 AC-001.13 AC-001.14 lists all dates read-only in five columns with Vietnam time, then searches the trimmed email', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit-log', { user: 'admin-tr' });
    const table = await screen.findByRole('table', { name: 'Audit log' }, { timeout: 5000 });
    for (const name of ['Date and time', 'Actor', 'Action', 'Target', 'Summary']) {
      expect(
        within(table).getByRole('columnheader', { name: new RegExp(name) }),
      ).toBeInTheDocument();
    }
    expect(within(table).getAllByRole('row').slice(1)).toHaveLength(20);
    expect(screen.getAllByText('30/10/2026 16:30').length).toBeGreaterThan(0);
    expect(screen.getByText('Total 35 items')).toBeInTheDocument();
    expect(screen.getByPlaceholderText('From date')).toHaveValue('');
    expect(screen.getByPlaceholderText('To date')).toHaveValue('');
    for (const name of ['Edit', 'Delete', 'Export', 'Details']) {
      expect(screen.queryByRole('button', { name })).not.toBeInTheDocument();
    }
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    await user.type(screen.getByRole('searchbox', { name: 'Actor' }), '  FORMER.USER  {Enter}');
    await screen.findByText('former.user@company.example');
    expect(search(router).get('actor')).toBe('FORMER.USER');
  });

  // BUG-734 and BUG-736 are CSS: jsdom has no layout, so these pin what the CSS hangs on.
  it('lets a long Summary wrap instead of cutting it (BUG-734)', async () => {
    renderApp('/audit-log', { role: 'ADMIN' });
    const summary = await screen.findByText('Recorded action for ticket 2', {}, { timeout: 5000 });
    expect(summary.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it('lets a long Action name wrap instead of cutting it (BUG-737)', async () => {
    renderApp('/audit-log', { role: 'ADMIN' });
    const [action] = await screen.findAllByText(
      'Tracker configuration change',
      {},
      { timeout: 5000 },
    );
    expect(action?.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
  });

  it.each([
    ['former', 'Ticket · 53000000', '53000000-0000-4000-8000-000000000135', 'focus'],
    ['former', 'Ticket · 53000000', '53000000-0000-4000-8000-000000000135', 'hover'],
    ['lan', 'Ticket · SUP-2', '53000000-0000-4000-8000-000000000101', 'focus'],
    ['lan', 'Ticket · SUP-2', '53000000-0000-4000-8000-000000000101', 'hover'],
  ])(
    'AC-001.18 for actor %s shows %s and full id %s on %s (BUG-735, BUG-821)',
    async (actor, shown, id, trigger) => {
      const user = userEvent.setup();
      renderApp(`/audit-log?actor=${actor}`, { role: 'ADMIN' });
      const target = await screen.findByText(shown, {}, { timeout: 5000 });
      expect(target).toHaveAttribute('tabindex', '0');
      if (trigger === 'focus') act(() => target.focus());
      else await user.hover(target);
      expect(await screen.findByRole('tooltip')).toHaveTextContent(id);
    },
  );

  it('AC-001.18 labels known targets and preserves an unknown type (BUG-821)', async () => {
    const targets: [string, string | null, string][] = [
      ['USER', 'Lan Tran', 'User · Lan Tran'],
      ['PROJECT', 'SUP', 'Project · SUP'],
      ['DEPARTMENT', 'Operations', 'Department · Operations'],
      ['WIKI_SPACE', 'Support', 'Space · Support'],
      ['WIKI_FOLDER', 'Guides', 'Folder · Guides'],
      ['WIKI_DOCUMENT', 'On call', 'Wiki document · On call'],
      ['WORKSPACE', 'Example', 'Workspace · Example'],
      ['JIRA_MAPPING', null, 'Jira mapping · abc12345'],
      ['chat_session', null, 'Conversation · abc12345'],
      ['Other_type', null, 'Other_type · abc12345'],
    ];
    mockTargets(
      targets.map(([resourceType, resourceName]) => ({
        resourceType,
        resourceId: 'abc12345-0000-4000-8000-000000000001',
        resourceName,
      })),
    );
    renderApp('/audit-log', { role: 'ADMIN' });
    await screen.findByRole('table', { name: 'Audit log' }, { timeout: 5000 });
    for (const [, , shown] of targets) expect(screen.getByText(shown)).toBeInTheDocument();
  });

  it.each([
    ['USER', 'abc12345', 'User · abc12345'],
    ['USER', '', 'User'],
    ['WIKI_DOCUMENT', 'abc12345', 'Wiki document · abc12345'],
  ])(
    'AC-001.18 shows a %s Target with the id "%s" whole (BUG-735, BUG-821)',
    async (type, id, shown) => {
      mockTargets([{ resourceType: type, resourceId: id, resourceName: null }]);
      renderApp('/audit-log', { role: 'ADMIN' });
      const target = await screen.findByText(shown, {}, { timeout: 5000 });
      expect(target).not.toHaveAttribute('tabindex');
      expect(target.closest('td')).not.toHaveClass('ant-table-cell-ellipsis');
    },
  );

  it('gives the three filters one width rule (BUG-736)', async () => {
    renderApp('/audit-log', { role: 'ADMIN' });
    const filter = (label: string) => screen.getByText(label, { selector: 'label' }).parentElement;
    await screen.findByRole('table', { name: 'Audit log' }, { timeout: 5000 });
    for (const label of ['Actor', 'Action', 'Date range']) {
      expect(filter(label)?.className).toContain('filter');
    }
  });

  it('AC-001.3 combines all three filters and resets page when the action changes', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit-log?page=2&actor=DUONG&from=2026-10-01&to=2026-10-30', {
      role: 'ADMIN',
    });
    await screen.findByRole('table', { name: 'Audit log' }, { timeout: 5000 });
    await user.click(screen.getByRole('combobox', { name: 'Action' }));
    await user.click(await screen.findByRole('option', { name: 'Approve' }));
    await screen.findByText('Total 4 items');
    expect(search(router).has('page')).toBe(false);
    expect(search(router).get('action')).toBe('APPROVE');
    expect(bodyRows()).toHaveLength(4);
    expect(screen.queryByText('Foreign Workspace event')).not.toBeInTheDocument();
  });

  it('AC-001.4 restores Actor search and results with browser Back', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit-log?actor=former', { role: 'ADMIN' });
    await screen.findByText('former.user@company.example', {}, { timeout: 5000 });
    await user.clear(screen.getByRole('searchbox', { name: 'Actor' }));
    await user.type(screen.getByRole('searchbox', { name: 'Actor' }), 'LAN{Enter}');
    await screen.findByText('Total 17 items');
    expect(search(router).get('actor')).toBe('LAN');
    await act(() => router.navigate(-1));
    await screen.findByText('former.user@company.example');
    expect(screen.getByRole('searchbox', { name: 'Actor' })).toHaveValue('former');
  });

  it('AC-001.5 paginates and switches from default descending to ascending (BUG-159)', async () => {
    const user = userEvent.setup();
    const { router } = renderApp('/audit-log?from=2026-10-01&to=2026-10-30', { role: 'ADMIN' });
    await screen.findByText('Total 35 items', {}, { timeout: 5000 });
    await user.click(screen.getByTitle('Next Page'));
    await waitFor(() => expect(bodyRows()).toHaveLength(15));
    expect(search(router).get('page')).toBe('2');
    expect(search(router).get('from')).toBe('2026-10-01');
    await user.click(screen.getByRole('columnheader', { name: /Date and time/ }));
    await waitFor(() => expect(search(router).get('sort')).toBe('createdAt,asc'));
    expect(search(router).has('page')).toBe(false);
  });

  it('AC-001.6 AC-001.7 AC-001.10 shows LoadingState, then MSG04 when nothing matches, and sends a same-origin request with no Workspace selection fields', async () => {
    let finish: () => void = () => undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    let received: Request | undefined;
    server.use(
      // Returns nothing once released, so the feature's own mock answers.
      http.get('*/api/v1/audit-events', async ({ request }) => {
        received = request;
        await pending;
      }),
    );
    renderApp('/audit-log?actor=nobody-matches&workspaceId=foreign&tenant=other', {
      role: 'ADMIN',
    });
    await waitFor(() => expect(received).toBeDefined(), { timeout: 5000 });
    expect(screen.getByText('Loading ...')).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG04'))).not.toBeInTheDocument();
    finish();
    await screen.findByText(msg('MSG04'));

    if (!received) throw new Error('Audit request was not made');
    const url = new URL(received.url);
    expect(url.origin).toBe(window.location.origin);
    expect([...url.searchParams.keys()].sort()).toEqual(['actor', 'page', 'size', 'sort']);
    expect([...received.headers.keys()].some((key) => /tenant|workspace|site/i.test(key))).toBe(
      false,
    );
  });

  it('AC-001.8 AC-001.16 shows MSG39 for invalid URL dates without any request, then clears them and retries a failed request with the same filters', async () => {
    const user = userEvent.setup();
    const requests: string[] = [];
    let failing = true;
    server.use(
      http.get('*/api/v1/audit-events', ({ request }) => {
        requests.push(request.url);
        return failing
          ? problem(500, 'MSG06')
          : HttpResponse.json<AuditEntryPage>({
              content: [],
              page: { number: 0, size: 20, totalElements: 0, totalPages: 0 },
            });
      }),
    );
    const { router } = renderApp(
      '/audit-log?page=2&actor=former&action=IMPORT&from=2026-02-30&to=2026-03-01',
      { role: 'ADMIN' },
    );
    await screen.findByText(msg('MSG39'), {}, { timeout: 5000 });
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    expect(requests).toHaveLength(0);
    await user.click(screen.getByRole('button', { name: 'Clear date range' }));
    await screen.findByText(msg('MSG06'));
    expect(requests).toHaveLength(1);
    const params = search(router);
    expect(params.has('from') || params.has('to') || params.has('page')).toBe(false);

    failing = false;
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    await screen.findByText(msg('MSG04'));
    expect(requests).toHaveLength(2);
    expect(requests[0]).toBe(requests[1]);
  });

  it('AC-001.9 blocks a non-Admin without requesting audit entries', async () => {
    let requests = 0;
    server.use(
      http.get('*/api/v1/audit-events', () => {
        requests++;
        return problem(500);
      }),
    );
    renderApp('/audit-log', { role: 'EMPLOYEE' });
    expect(await screen.findByText(msg('MSG08'), {}, { timeout: 5000 })).toBeInTheDocument();
    expect(requests).toBe(0);
  });

  it('AC-001.15 displays the inclusive Vietnam date range from a shared URL, picks another one up to Vietnam today and clears it', async () => {
    // 17:01 UTC on 15/10 is already 16/10 in Vietnam.
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-10-15T17:01:00Z') });
    const user = userEvent.setup();
    const { router } = renderApp('/audit-log?from=2026-10-01&to=2026-10-01', { role: 'ADMIN' });
    await screen.findByText('former.user@company.example', {}, { timeout: 5000 });
    expect(screen.getByPlaceholderText('From date')).toHaveValue('01/10/2026');
    expect(screen.getByPlaceholderText('To date')).toHaveValue('01/10/2026');
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();

    await user.click(screen.getByPlaceholderText('From date'));
    expect(day('2026-10-16')).not.toHaveClass('ant-picker-cell-disabled');
    expect(day('2026-10-17')).toHaveClass('ant-picker-cell-disabled');
    await user.click(day('2026-10-02'));
    await user.click(day('2026-10-02'));
    await screen.findByText(msg('MSG04'));
    expect(search(router).get('from')).toBe('2026-10-02');
    expect(search(router).get('to')).toBe('2026-10-02');

    // The clear icon takes pointer events only on CSS hover, which jsdom does not apply.
    fireEvent.click(screen.getByRole('button', { name: 'Clear' }));
    await screen.findByText('Total 35 items');
    expect(search(router).has('from') || search(router).has('to')).toBe(false);
  });
});
