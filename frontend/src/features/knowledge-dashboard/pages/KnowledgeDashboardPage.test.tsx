import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { getResponse, http, HttpResponse } from 'msw';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import { problem } from '@/shared/api/mocks';
import type { KnowledgeDashboard } from '@/shared/api';
import type { Role } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp, renderWithProviders } from '@/test/render';
import { presetRange } from '../hooks/useDashboardFilters';
import { handlers } from '../mocks/handlers';
import { KnowledgeDashboardPage } from './KnowledgeDashboardPage';

const IT = '00000000-0000-4000-8000-0000000000d1';
const HR = '00000000-0000-4000-8000-0000000000d2';
const ITSUP = '00000000-0000-4000-8000-000000000101';

function recordRequests() {
  const requests: URL[] = [];
  server.use(
    http.get('*/api/v1/dashboard', ({ request }) => {
      requests.push(new URL(request.url));
      return undefined;
    }),
  );
  return requests;
}

/** The page without the app shell, which every query by role would otherwise walk too. */
function renderPage(search = '', role: Role = 'ADMIN') {
  const router = createMemoryRouter([{ path: '*', element: <KnowledgeDashboardPage /> }], {
    initialEntries: [`${paths.knowledgeDashboard}${search}`],
  });
  return { router, ...renderWithProviders(<RouterProvider router={router} />, { role }) };
}

// The CSS pointer-events check walks the whole dashboard on every click.
const setupUser = () => userEvent.setup({ pointerEventsCheck: 0 });

async function choose(label: string, option: string) {
  const user = setupUser();
  await user.click(screen.getByRole('combobox', { name: label }));
  await user.click(await screen.findByRole('option', { name: option }));
}

async function enterDate(label: string, date: string) {
  const user = setupUser();
  await user.click(screen.getByRole('textbox', { name: label }));
  await user.paste(date);
  await user.keyboard('{Enter}');
}

async function clearDate(label: string) {
  const picker = screen.getByRole('textbox', { name: label }).closest<HTMLElement>('.ant-picker');
  if (!picker) throw new Error(`No date picker for "${label}"`);
  await setupUser().click(within(picker).getByRole('button', { name: /clear|close/i }));
}

async function ready() {
  await screen.findByRole('heading', { name: 'Solution outcomes' }, { timeout: 5000 });
}

function expectScopeNote(note: string | null) {
  const gaps = within(screen.getByRole('region', { name: 'Knowledge gaps' }));
  if (note) expect(gaps.getByText(note)).toBeVisible();
  else expect(gaps.queryByText(/^Figures count /)).not.toBeInTheDocument();
  const chatbot = within(screen.getByRole('region', { name: 'Chatbot' }));
  expect(chatbot.getByText('Whole company')).toBeVisible();
  expect(chatbot.queryByText(/^Figures count /)).not.toBeInTheDocument();
}

/** A Project Manager whose session names no single own Department (none, or several). */
function withoutOwnDepartment() {
  server.use(
    http.get('*/api/v1/me', () =>
      HttpResponse.json({ ...MOCK_USERS.pm, department: null, departments: [] }),
    ),
  );
}

describe('KnowledgeDashboardPage', () => {
  it('AC-005.1 AC-005.2 AC-005.9 shows the variant C sections from one request, then requests each preset once', async () => {
    const requests = recordRequests();
    const { router } = renderApp(paths.knowledgeDashboard, { role: 'ADMIN' });
    await ready();
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((heading) => heading.textContent),
    ).toEqual([
      'What Issue Assist did',
      'Resolution time',
      'Chatbot',
      'Solutions',
      'Knowledge gaps',
      'Solution outcomes',
      'Knowledge coverage',
      'Reuse & feedback',
    ]);
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.get('from')).toBe(presetRange('30d').from);
    expect(screen.getByText('Last 30 days')).toBeInTheDocument();
    // An Admin who is not a Project Manager gets the rated tickets as plain text.
    expect(screen.getByText('Restore access to the shared drive')).toBeInTheDocument();
    expect(
      screen.queryByRole('link', { name: 'Restore access to the shared drive' }),
    ).not.toBeInTheDocument();

    for (const [period, label] of [
      ['7d', 'Last 7 days'],
      ['90d', 'Last 90 days'],
    ] as const) {
      await choose('Period', label);
      await ready();
      const params = new URLSearchParams(router.state.location.search);
      expect(params.get('period')).toBe(period);
      expect(params.get('from')).toBe(presetRange(period).from);
      expect(requests.at(-1)?.searchParams.get('from')).toBe(params.get('from'));
      expect(requests.at(-1)?.searchParams.get('to')).toBe(params.get('to'));
    }
    expect(requests).toHaveLength(3);
  });

  it("AC-005.2 ignores dates left in the URL for a preset, which ends today in the Workspace's own time zone (BUG-575)", async () => {
    // 24/12 in Vietnam, still 23/12 in Pago Pago (UTC-11).
    vi.useFakeTimers({ toFake: ['Date'], now: new Date('2026-12-24T03:00:00Z') });
    onTestFinished(() => void vi.useRealTimers());
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.admin, timeZone: 'Pacific/Pago_Pago' }),
      ),
    );
    const requests = recordRequests();
    renderPage('?period=7d&from=2026-01-01&to=2026-01-07');
    await ready();
    expect(screen.getByText('Last 7 days')).toBeInTheDocument();
    expect(requests[0]?.searchParams.get('from')).toBe('2026-12-17');
    expect(requests[0]?.searchParams.get('to')).toBe('2026-12-23');
  });

  it('AC-005.3 sends a custom request only while both dates are entered', async () => {
    const requests = recordRequests();
    const { router } = renderPage();
    const param = (name: string) => new URLSearchParams(router.state.location.search).get(name);
    await ready();
    await choose('Period', 'Custom range');
    expect(await screen.findByText(msg('MSG39'))).toBeInTheDocument();
    await enterDate('From date', '01/01/2026');
    expect(requests).toHaveLength(1);
    await enterDate('To date', '07/01/2026');
    await ready();
    expect(requests).toHaveLength(2);
    expect(param('from')).toBe('2026-01-01');
    expect(param('to')).toBe('2026-01-07');
    expect(screen.queryByText(msg('MSG39'))).not.toBeInTheDocument();

    await clearDate('From date');
    expect(screen.getByText(msg('MSG39'))).toBeInTheDocument();
    expect(param('from')).toBeNull();
    expect(param('to')).toBe('2026-01-07');
    await clearDate('To date');
    expect(param('to')).toBeNull();
    expect(param('period')).toBe('custom');
    expect(requests).toHaveLength(2);
  });

  it('AC-005.3 blocks invalid custom dates without a request', async () => {
    const requests = recordRequests();
    const { router, queryClient } = renderPage('?period=custom');
    // The Admin's Department filter is enabled once the session is loaded and a request could start.
    await waitFor(() => expect(screen.getByRole('combobox', { name: 'Department' })).toBeEnabled());
    for (const dates of [
      '',
      '&from=2026-01-01',
      '&from=2026-02-02&to=2026-02-01',
      '&from=2099-01-01&to=2099-01-02',
      '&from=2024-01-01&to=2025-01-01',
      '&from=2026-02-30&to=2026-03-01',
    ]) {
      await act(() => router.navigate(`${paths.knowledgeDashboard}?period=custom${dates}`));
      expect(screen.getByRole('alert'), dates).toHaveTextContent(msg('MSG39'));
      expect(queryClient.isFetching(), dates).toBe(0);
    }
    // Dates without a period mean a custom range.
    await act(() => router.navigate(`${paths.knowledgeDashboard}?from=2026-01-01&to=2026-01-07`));
    await ready();
    expect(screen.getByText('Custom range')).toBeInTheDocument();
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.get('from')).toBe('2026-01-01');
    expect(requests[0]?.searchParams.get('to')).toBe('2026-01-07');
  });

  it('AC-005.4 offers Admin Department options and clears the Project atomically on Department change', async () => {
    const requests = recordRequests();
    const { router } = renderPage();
    await ready();
    expect(screen.getByText('All Departments')).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Project' })).toBeDisabled();
    await choose('Department', 'IT');
    await ready();
    await choose('Project', 'ITSUP');
    await ready();
    expect(requests.at(-1)?.searchParams.get('projectId')).toBe(ITSUP);
    await choose('Department', 'HR');
    await ready();
    expect(requests).toHaveLength(4);
    expect(requests.at(-1)?.searchParams.get('departmentId')).toBe(HR);
    expect(requests.at(-1)?.searchParams.has('projectId')).toBe(false);
    expect(new URLSearchParams(router.state.location.search).has('projectId')).toBe(false);
    await setupUser().click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'HRHELP' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'ITSUP' })).not.toBeInTheDocument();
  });

  it('AC-005.4 AC-005.9 fixes the Project Manager Department, offers its Projects and links rated tickets', async () => {
    const requests = recordRequests();
    // Another Department in the URL does not widen the scope.
    renderPage(`?departmentId=${HR}`, 'PROJECT_MANAGER');
    await ready();
    expect(screen.getByRole('combobox', { name: 'Department' })).toBeDisabled();
    expect(screen.getByText('IT')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Restore access to the shared drive' }),
    ).toBeInTheDocument();
    await setupUser().click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'ITSUP' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'ITNET' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: 'HRHELP' })).not.toBeInTheDocument();
    expect(requests).toHaveLength(1);
    expect(requests[0]?.searchParams.get('departmentId')).toBe(IT);
  });

  it('AC-005.4 lets a Project Manager with several Departments choose one and its Project (BUG-608)', async () => {
    withoutOwnDepartment();
    server.use(
      http.get('*/api/v1/dashboard', async ({ request }) => {
        const answer = await getResponse(handlers, request.clone());
        const body = (await answer?.json()) as KnowledgeDashboard;
        const departments = [
          { departmentId: HR, name: 'HR' },
          { departmentId: IT, name: 'IT' },
        ];
        return HttpResponse.json({ ...body, options: { ...body.options, departments } });
      }),
    );
    const requests = recordRequests();
    renderPage(`?projectId=${ITSUP}`, 'PROJECT_MANAGER');
    await ready();
    expect(screen.getByText('All Departments')).toBeInTheDocument();
    expect(requests[0]?.searchParams.has('departmentId')).toBe(false);
    expectScopeNote('Figures count all Departments available to you.');

    await choose('Department', 'IT');
    await ready();
    expect(requests.at(-1)?.searchParams.get('departmentId')).toBe(IT);
    expect(requests.at(-1)?.searchParams.has('projectId')).toBe(false);
    await choose('Project', 'ITSUP');
    await ready();
    expect(requests.at(-1)?.searchParams.get('projectId')).toBe(ITSUP);
    expectScopeNote('Figures count the whole Department.');
  });

  it('AC-005.4 fixes the Department of a Project Manager without one whose Projects all sit in one', async () => {
    withoutOwnDepartment();
    renderPage('', 'PROJECT_MANAGER');
    await ready();
    expect(screen.getByRole('combobox', { name: 'Department' })).toBeDisabled();
    expect(screen.getByText('IT')).toBeInTheDocument();
    await setupUser().click(screen.getByRole('combobox', { name: 'Project' }));
    expect(await screen.findByRole('option', { name: 'ITSUP' })).toBeInTheDocument();
  });

  it('AC-005.5 restores filters after Back and remounting the saved URL', async () => {
    const search = `?period=custom&from=2026-01-01&to=2026-01-07&departmentId=${IT}&projectId=${ITSUP}`;
    const view = renderPage(search);
    await ready();
    await choose('Department', 'HR');
    await ready();
    await act(() => view.router.navigate(-1));
    await ready();
    expect(view.router.state.location.search).toBe(search);
    expect(screen.getByRole('textbox', { name: 'From date' })).toHaveValue('01/01/2026');
    expect(screen.getByRole('textbox', { name: 'To date' })).toHaveValue('07/01/2026');
    expect(screen.getByTitle('ITSUP')).toBeInTheDocument();
    view.unmount();
    renderPage(search);
    await ready();
    expect(screen.getByText('Custom range')).toBeInTheDocument();
    expect(screen.getByText('IT')).toBeInTheDocument();
    expect(screen.getByTitle('ITSUP')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'To date' })).toHaveValue('07/01/2026');
  });

  it('AC-005.7 shows LoadingState while pending, then MSG06, and retries the same filters only on request', async () => {
    let finish = () => {};
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    let failing = true;
    const requests: string[] = [];
    server.use(
      http.get('*/api/v1/dashboard', async ({ request }) => {
        requests.push(request.url);
        if (!failing) return undefined;
        await pending;
        return problem(500, 'MSG06');
      }),
    );
    const search = `?period=custom&from=2026-01-01&to=2026-01-07&departmentId=${IT}&projectId=${ITSUP}`;
    const { router } = renderPage(search);
    try {
      await waitFor(() => expect(requests).toHaveLength(1));
      expect(screen.getByText('Loading ...')).toBeInTheDocument();
    } finally {
      finish();
    }
    await screen.findByText(msg('MSG06'));
    expect(requests).toHaveLength(1);
    failing = false;
    await setupUser().click(screen.getByRole('button', { name: 'Try again' }));
    await ready();
    expect(requests).toHaveLength(2);
    expect(requests[0]).toBe(requests[1]);
    expect(router.state.location.search).toBe(search);
  });

  it('AC-005.7 shows no raw Department or Project id when the options never arrive (BUG-804)', async () => {
    server.use(http.get('*/api/v1/dashboard', () => problem(500, 'MSG06')));
    renderPage(`?departmentId=${IT}&projectId=${ITSUP}`);
    await screen.findByText(msg('MSG06'), {}, { timeout: 5000 });
    expect(screen.queryByText(IT)).not.toBeInTheDocument();
    expect(screen.queryByText(ITSUP)).not.toBeInTheDocument();
  });

  it('AC-005.11 AC-008.12 says which scope Knowledge gaps count only when a Project is selected', async () => {
    const { router } = renderPage(`?departmentId=${IT}`);
    await ready();
    expectScopeNote(null);
    await act(() =>
      router.navigate(`${paths.knowledgeDashboard}?departmentId=${IT}&projectId=${ITSUP}`),
    );
    await ready();
    expectScopeNote('Figures count the whole Department.');
    await act(() => router.navigate(`${paths.knowledgeDashboard}?projectId=${ITSUP}`));
    await ready();
    expectScopeNote('Figures count the whole Workspace.');
  });
});
