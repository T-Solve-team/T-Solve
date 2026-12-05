import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ProjectConnectionTest } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

/** Add projects popup on 3.1 (project-integration STORY-009, KAN-495), against the feature's mocks. */

type User = ReturnType<typeof userEvent.setup>;
const LIST = '/api/v1/projects/jira-projects';
const TEST = '/api/v1/projects/connection-test';
const PROJECTS = '/api/v1/projects';

/** Records the Add projects requests the app sends; the mocks still answer them. */
function spyOnRequests() {
  const seen = { lists: 0, tests: [] as string[], creates: [] as unknown[] };
  server.events.on('request:start', async ({ request }) => {
    const path = new URL(request.url).pathname;
    if (request.method === 'GET' && path === LIST) seen.lists += 1;
    if (request.method !== 'POST') return;
    const body: unknown = await request.clone().json();
    if (path === TEST) seen.tests.push((body as { jiraProjectKey: string }).jiraProjectKey);
    if (path === PROJECTS) seen.creates.push(body);
  });
  return seen;
}

async function renderPopup() {
  const user = userEvent.setup();
  const spy = spyOnRequests();
  renderApp('/jira-integration', { role: 'PROJECT_MANAGER' });
  await user.click(await screen.findByRole('button', { name: 'Add project' }, { timeout: 5000 }));
  const dialog = await screen.findByRole('dialog', { name: 'Add projects' });
  await within(dialog).findByRole('checkbox', { name: 'Select HR' }, { timeout: 5000 });
  return { user, spy, dialog };
}

const select = (dialog: HTMLElement, key: string) =>
  within(dialog).getByRole('checkbox', { name: `Select ${key}` });
const button = (dialog: HTMLElement, name: string | RegExp) =>
  within(dialog).getByRole('button', { name });

async function choose(user: User, dialog: HTMLElement, ...keys: string[]) {
  for (const key of keys) await user.click(select(dialog, key));
  await user.click(button(dialog, /^Next/));
}

/** Waits until every chosen row has finished its connection test. */
async function settled(dialog: HTMLElement) {
  await waitFor(
    () => expect(within(dialog).queryByLabelText(/^Testing /)).not.toBeInTheDocument(),
    {
      timeout: 5000,
    },
  );
}

describe('Add projects popup', () => {
  it('AC-009.1 opens at Choose projects and sends one list request', async () => {
    const { dialog, spy } = await renderPopup();
    expect(within(dialog).getByText('Choose projects')).toBeInTheDocument();
    expect(spy.lists).toBe(1);
  });

  it('AC-009.2 lists the projects with their state and disables the linked ones', async () => {
    const { dialog } = await renderPopup();
    const table = within(dialog).getByRole('table', { name: 'Jira projects' });
    const headers = within(table)
      .getAllByRole('columnheader')
      .map((h) => h.textContent);
    expect(headers).toEqual(expect.arrayContaining(['Key', 'Name', 'In T-Solve']));
    expect(within(table).getByText('This Department')).toBeInTheDocument();
    expect(within(table).getByText('Removed')).toBeInTheDocument();
    expect(within(table).getByText('Already linked')).toBeInTheDocument();
    expect(select(dialog, 'OPS')).toBeDisabled();
    expect(select(dialog, 'SUP')).toBeDisabled();
    expect(select(dialog, 'OLD')).toBeEnabled();
    expect(select(dialog, 'HR')).toBeEnabled();
  });

  it('AC-009.3 filters by key or name ignoring case, keeps the selection and shows MSG04 for no match', async () => {
    const { user, dialog } = await renderPopup();
    await user.click(select(dialog, 'NEW'));
    const search = within(dialog).getByRole('searchbox', { name: 'Search' });
    await user.type(search, 'PEOPLE');
    expect(select(dialog, 'HR')).toBeInTheDocument();
    expect(within(dialog).queryByRole('checkbox', { name: 'Select OPS' })).not.toBeInTheDocument();
    await user.clear(search);
    await user.type(search, 'zzz');
    expect(within(dialog).getByText(msg('MSG04'))).toBeInTheDocument();
    await user.clear(search);
    expect(select(dialog, 'NEW')).toBeChecked();
  });

  it('AC-009.3 the header checkbox selects every selectable row shown', async () => {
    const { user, dialog } = await renderPopup();
    const table = within(dialog).getByRole('table', { name: 'Jira projects' });
    const [all] = within(table).getAllByRole('checkbox');
    if (all === undefined) throw new Error('no header checkbox');
    await user.click(all);
    for (const key of ['HR', 'MISSING', 'NEW', 'OLD']) expect(select(dialog, key)).toBeChecked();
    expect(select(dialog, 'OPS')).not.toBeChecked();
    expect(within(dialog).getByText('4 selected')).toBeInTheDocument();
  });

  it('AC-009.4 shows the count and enables Next only with a selection', async () => {
    const { user, dialog } = await renderPopup();
    expect(within(dialog).getByText('0 selected')).toBeInTheDocument();
    expect(button(dialog, 'Next')).toBeDisabled();
    await user.click(select(dialog, 'HR'));
    await user.click(select(dialog, 'NEW'));
    expect(within(dialog).getByText('2 selected')).toBeInTheDocument();
    expect(button(dialog, 'Next (2)')).toBeEnabled();
  });

  it('AC-009.5 shows the error of the list with Try again', async () => {
    server.use(http.get(`*${LIST}`, () => problem(503, 'MSG06'), { once: true }));
    const user = userEvent.setup();
    renderApp('/jira-integration', { role: 'PROJECT_MANAGER' });
    await user.click(await screen.findByRole('button', { name: 'Add project' }, { timeout: 5000 }));
    const dialog = await screen.findByRole('dialog', { name: 'Add projects' });
    expect(
      await within(dialog).findByText(msg('MSG06'), {}, { timeout: 5000 }),
    ).toBeInTheDocument();
    await user.click(button(dialog, 'Try again'));
    expect(
      await within(dialog).findByRole('checkbox', { name: 'Select HR' }, { timeout: 5000 }),
    ).toBeInTheDocument();
  });

  it('AC-009.6 AC-009.7 tests each chosen project and shows its settings in key order', async () => {
    const { user, dialog, spy } = await renderPopup();
    await choose(user, dialog, 'OLD', 'HR');
    expect(within(dialog).getByText('Settings')).toBeInTheDocument();
    await settled(dialog);
    expect([...spy.tests].sort()).toEqual(['HR', 'OLD']);
    const table = within(dialog).getByRole('table', { name: 'Project settings' });
    const keys = within(table)
      .getAllByRole('row')
      .slice(1)
      .map((row) => row.textContent ?? '');
    expect(keys[0]).toContain('HR');
    expect(keys[1]).toContain('OLD');
    // OLD reconnects with its stored Review deadline 7; HR is new with 3.
    expect(within(dialog).getByRole('spinbutton', { name: 'Review deadline of OLD' })).toHaveValue(
      '7',
    );
    expect(within(dialog).getByRole('spinbutton', { name: 'Review deadline of HR' })).toHaveValue(
      '3',
    );
  });

  it('AC-009.8 shows the message of a failed test on its row and leaves it out of Save', async () => {
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'MISSING', 'NEW');
    await settled(dialog);
    expect(within(dialog).getByText(msg('MSG48', { tracker_name: 'Jira' }))).toBeInTheDocument();
    expect(button(dialog, 'Save 1 projects')).toBeEnabled();
  });

  it('AC-009.9 Apply to all copies the Review deadline into every row', async () => {
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'HR', 'NEW');
    await settled(dialog);
    const forAll = within(dialog).getByRole('spinbutton', { name: 'Review deadline for all' });
    await user.clear(forAll);
    await user.type(forAll, '9');
    await user.click(button(dialog, 'Apply to all'));
    expect(within(dialog).getByRole('spinbutton', { name: 'Review deadline of HR' })).toHaveValue(
      '9',
    );
    expect(within(dialog).getByRole('spinbutton', { name: 'Review deadline of NEW' })).toHaveValue(
      '9',
    );
  });

  it('AC-009.10 removes a row, returns to step 1 after the last, and Back keeps the selection', async () => {
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'HR', 'NEW');
    await settled(dialog);
    await user.click(button(dialog, 'Back'));
    expect(select(dialog, 'HR')).toBeChecked();
    expect(select(dialog, 'NEW')).toBeChecked();
    await user.click(button(dialog, 'Next (2)'));
    await user.click(button(dialog, 'Remove HR'));
    expect(within(dialog).queryByRole('button', { name: 'Remove HR' })).not.toBeInTheDocument();
    await user.click(button(dialog, 'Remove NEW'));
    expect(within(dialog).getByText('0 selected')).toBeInTheDocument();
  });

  it('AC-009.7 shows the Review deadline with its help text and no Done statuses field (KAN-496)', async () => {
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'HR');
    await settled(dialog);
    expect(within(dialog).getAllByText('Review deadline (days)').length).toBeGreaterThan(0);
    expect(
      within(dialog).getByText(
        'Days the Project Manager has to review a Solution before the ticket expires.',
      ),
    ).toBeInTheDocument();
    expect(within(dialog).queryByText('Done statuses')).not.toBeInTheDocument();
    expect(within(dialog).queryByRole('combobox')).not.toBeInTheDocument();
  });

  it('AC-009.11 checks the Review deadline before any Save request', async () => {
    const { user, dialog, spy } = await renderPopup();
    await choose(user, dialog, 'HR', 'NEW');
    await settled(dialog);
    const newRange = within(dialog).getByRole('spinbutton', { name: 'Review deadline of NEW' });
    await user.clear(newRange);
    await user.type(newRange, '0');
    await user.click(button(dialog, 'Save 2 projects'));
    expect(await within(dialog).findByText(msg('MSG44'))).toBeInTheDocument();
    await user.clear(newRange);
    await user.click(button(dialog, 'Save 2 projects'));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Review deadline (days)' })),
    ).toBeInTheDocument();
    expect(spy.creates).toHaveLength(0);
  });

  it('AC-009.12 sends every status of a project that has none in the Done category (KAN-496)', async () => {
    server.use(
      http.post(`*${TEST}`, async ({ request }) => {
        const { jiraProjectKey } = (await request.json()) as { jiraProjectKey: string };
        return HttpResponse.json<ProjectConnectionTest>({
          jiraProjectKey,
          statuses: [
            { id: '1', name: 'Open', done: false },
            { id: '2', name: 'Shipped', done: false },
          ],
          reconnect: false,
          doneStatusIds: [],
          reviewRange: 3,
        });
      }),
    );
    const { user, dialog, spy } = await renderPopup();
    await choose(user, dialog, 'HR');
    await settled(dialog);
    await user.click(button(dialog, 'Save 1 projects'));
    await waitFor(() => expect(spy.creates).toHaveLength(1), { timeout: 5000 });
    expect(spy.creates[0]).toEqual({
      jiraProjectKey: 'HR',
      doneStatusIds: ['1', '2'],
      reviewRange: 3,
    });
  });

  it('AC-009.12 AC-009.13 saves each row in order, closes, shows MSG05 once and refreshes the Projects', async () => {
    const { user, dialog, spy } = await renderPopup();
    await choose(user, dialog, 'NEW', 'HR');
    await settled(dialog);
    await user.click(button(dialog, 'Save 2 projects'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument(), {
      timeout: 5000,
    });
    expect(spy.creates).toEqual([
      { jiraProjectKey: 'HR', doneStatusIds: ['10002', '10003'], reviewRange: 3 },
      { jiraProjectKey: 'NEW', doneStatusIds: ['10002', '10003'], reviewRange: 3 },
    ]);
    expect(await screen.findAllByText(msg('MSG05'))).toHaveLength(1);
    expect(await screen.findByText('NEW', {}, { timeout: 5000 })).toBeInTheDocument();
  });

  it('AC-009.14 keeps failed rows with their message and takes the saved ones out', async () => {
    server.use(
      http.post(
        `*${PROJECTS}`,
        () =>
          problem(409, 'MSG49', {
            params: { tracker_name: 'Jira', department_name: 'Customer Support' },
            fieldErrors: [
              {
                field: 'jiraProjectKey',
                code: 'MSG49',
                params: { tracker_name: 'Jira', department_name: 'Customer Support' },
              },
            ],
          }),
        { once: true },
      ),
    );
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'HR', 'NEW');
    await settled(dialog);
    await user.click(button(dialog, 'Save 2 projects'));
    expect(
      await within(dialog).findByText(
        msg('MSG49', { tracker_name: 'Jira', department_name: 'Customer Support' }),
        {},
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(within(dialog).getByRole('button', { name: 'Remove HR' })).toBeInTheDocument();
    expect(within(dialog).queryByRole('button', { name: 'Remove NEW' })).not.toBeInTheDocument();
    expect(await screen.findAllByText(msg('MSG05'))).toHaveLength(1);
  });

  it('AC-009.15 ignores Cancel and Escape while a connection test runs', async () => {
    let release: () => void = () => undefined;
    const held = new Promise<void>((resolve) => {
      release = resolve;
    });
    server.use(
      http.post(
        `*${TEST}`,
        async () => {
          await held;
          return undefined;
        },
        { once: true },
      ),
    );
    const { user, dialog } = await renderPopup();
    await choose(user, dialog, 'HR');
    expect(within(dialog).getByLabelText('Testing HR')).toBeInTheDocument();
    expect(button(dialog, 'Back')).toBeDisabled();
    await user.keyboard('{Escape}');
    expect(screen.getByRole('dialog', { name: 'Add projects' })).toBeInTheDocument();
    release();
    await settled(dialog);
  });

  it('AC-009.16 AC-009.17 reopens empty after an idle Cancel and has no Project key field', async () => {
    const { user, dialog } = await renderPopup();
    expect(within(dialog).queryByRole('textbox', { name: 'Project key' })).not.toBeInTheDocument();
    await user.click(select(dialog, 'HR'));
    await user.click(button(dialog, 'Cancel'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await user.click(screen.getByRole('button', { name: 'Add project' }));
    const again = await screen.findByRole('dialog', { name: 'Add projects' });
    await within(again).findByRole('checkbox', { name: 'Select HR' }, { timeout: 5000 });
    expect(within(again).getByText('0 selected')).toBeInTheDocument();
    expect(select(again, 'HR')).not.toBeChecked();
  });

  it('AC-009.18 does not test a project again after Back and Next', async () => {
    const { user, dialog, spy } = await renderPopup();
    await choose(user, dialog, 'HR');
    await settled(dialog);
    await user.click(button(dialog, 'Back'));
    await user.click(button(dialog, 'Next (1)'));
    await settled(dialog);
    expect(spy.tests).toEqual(['HR']);
  });
});
