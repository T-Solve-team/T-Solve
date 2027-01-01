import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { getGetProjectSettingsQueryKey, type ProjectSettings } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { initialProjectSettings, ITNET_ID, ITSUP_ID } from '../mocks/data';
import { setMembersSource } from '../mocks/handlers';

const LAN = '00000000-0000-4000-8000-000000000002';

async function openSettings(projectId = ITSUP_ID) {
  renderApp(`${paths.projectDetail(projectId)}?tab=settings`, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('switch', { name: 'Issue Assist' }, { timeout: 5000 });
}

/** Records the body of every PUT .../settings of this test. */
function recordSaves() {
  const saves: unknown[] = [];
  server.events.on('request:start', async ({ request }) => {
    if (request.method === 'PUT' && new URL(request.url).pathname.endsWith('/settings')) {
      saves.push(await request.clone().json());
    }
  });
  return saves;
}

const fieldError = (field: string, code: 'MSG_NEW_PI_1' | 'MSG_NEW_PI_2' | 'MSG_NEW_PI_4') => ({
  field,
  code,
  params: {},
});

describe('ProjectSettingsTab', () => {
  beforeAll(async () => {
    await import('../pages/ProjectDetailPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-018.11 shows the answered issues and the Solved share of each threshold, or Not enough data', async () => {
    await openSettings();
    const table = await screen.findByRole('table', { name: 'Accuracy by threshold' });
    const rows = within(table).getAllByRole('row').slice(1);
    expect(
      rows.map((row) =>
        within(row)
          .getAllByRole('cell')
          .map((cell) => cell.textContent),
      ),
    ).toEqual([
      ['0.70', '40', '85%'],
      ['0.80', '25', '92%'],
    ]);
  });

  it('AC-018.11 says Not enough data below 30 answers', async () => {
    await openSettings(ITNET_ID);
    expect(await screen.findByText('Not enough data')).toBeInTheDocument();
    expect(screen.queryByRole('table', { name: 'Accuracy by threshold' })).not.toBeInTheDocument();
  });

  it('AC-018.12 shows MSG06 in place of the table and keeps the tab usable', async () => {
    server.use(http.get('*/api/v1/projects/:projectId/suggestion-accuracy', () => problem(500)));
    await openSettings();
    const section = screen.getByRole('region', { name: 'Accuracy by threshold' });
    expect(await within(section).findByRole('alert')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });

  it('AC-018.12 shows an Admin no table and sends no request', async () => {
    let calls = 0;
    server.events.on('request:start', ({ request }) => {
      if (request.url.includes('/suggestion-accuracy')) calls += 1;
    });
    renderApp(`${paths.projectDetail(ITSUP_ID)}?tab=settings`, { role: 'ADMIN' });
    await screen.findByRole('switch', { name: 'Issue Assist' }, { timeout: 5000 });
    expect(screen.queryByRole('region', { name: 'Accuracy by threshold' })).not.toBeInTheDocument();
    expect(calls).toBe(0);
  });

  it('AC-021.3 AC-018.7 AC-019.6 shows labels, help and placeholders (BUG-820)', async () => {
    await openSettings();

    expect(screen.getByRole('switch', { name: 'Issue Assist' })).toBeChecked();
    expect(screen.getByRole('combobox', { name: 'Confidence threshold' })).toBeInTheDocument();
    expect(screen.getByText('Workspace default (0.70)')).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Automatic closing' })).not.toBeChecked();
    expect(screen.getByRole('spinbutton', { name: 'Reminder after (working hours)' })).toHaveValue(
      '8',
    );
    expect(
      screen.getByRole('spinbutton', { name: 'Close after the reminder (working hours)' }),
    ).toHaveValue('16');
    expect(
      screen.getByText(
        'T-Solve reminds the Reporter after 8 working hours ' +
          'and closes the Issue 16 working hours later if nobody answers.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('combobox', { name: 'Default Resolver' })).toBeInTheDocument();
    expect(screen.getByText('Needs update')).toBeInTheDocument();
    expect(screen.getByRole('spinbutton', { name: 'Helpful rate below' })).toHaveAttribute(
      'placeholder',
      '0.5',
    );
    expect(screen.getByRole('spinbutton', { name: 'Minimum number of ratings' })).toHaveAttribute(
      'placeholder',
      '5',
    );
    expect(
      screen.getByRole('spinbutton', { name: 'Wrong marks from different Resolvers' }),
    ).toHaveAttribute('placeholder', '2');
    expect(
      screen.getByRole('spinbutton', { name: 'Wrong marks counted within (days)' }),
    ).toHaveAttribute('placeholder', '30');
    expect(screen.getByRole('spinbutton', { name: 'Review deadline (working days)' })).toHaveValue(
      '3',
    );
    expect(
      screen.getByText(
        'Working days the Project Manager has to review a Solution before it expires.',
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeEnabled();
  });

  it('AC-019.6 updates Automatic closing help before saving (BUG-820)', async () => {
    const user = userEvent.setup();
    await openSettings();
    const reminder = screen.getByRole('spinbutton', { name: 'Reminder after (working hours)' });
    const close = screen.getByRole('spinbutton', {
      name: 'Close after the reminder (working hours)',
    });
    const emptyHelp = 'T-Solve reminds the Reporter, then closes the Issue if nobody answers.';

    await user.clear(reminder);
    expect(screen.getByText(emptyHelp)).toBeInTheDocument();
    await user.type(reminder, '4');
    expect(
      screen.getByText(
        'T-Solve reminds the Reporter after 4 working hours ' +
          'and closes the Issue 16 working hours later if nobody answers.',
      ),
    ).toBeInTheDocument();
    await user.clear(close);
    expect(screen.getByText(emptyHelp)).toBeInTheDocument();
    await user.type(close, '10');
    expect(
      screen.getByText(
        'T-Solve reminds the Reporter after 4 working hours ' +
          'and closes the Issue 10 working hours later if nobody answers.',
      ),
    ).toBeInTheDocument();
  });

  it('AC-018.7 lists 0.50 to 0.95 and the Workspace default in the confidence threshold', async () => {
    const user = userEvent.setup();
    await openSettings();
    await user.click(screen.getByRole('combobox', { name: 'Confidence threshold' }));
    const options = await screen.findAllByRole('option');
    expect(options.map((option) => option.getAttribute('title'))).toEqual([
      'Workspace default (0.70)',
      ...['0.50', '0.55', '0.60', '0.65', '0.70', '0.75', '0.80', '0.85', '0.90', '0.95'],
    ]);
  });

  it('AC-020.1 offers None and the Resolvers of the Project as the default Resolver', async () => {
    const user = userEvent.setup();
    await openSettings();
    await user.click(screen.getByRole('combobox', { name: 'Default Resolver' }));
    const options = await screen.findAllByRole('option');
    expect(options.map((option) => option.getAttribute('aria-label'))).toEqual([
      'None',
      'Trần Thị Lan',
    ]);
  });

  it('AC-023.14 clears the removed default Resolver without losing other edits (BUG-680)', async () => {
    const user = userEvent.setup();
    const saves = recordSaves();
    setMembersSource('T_SOLVE');
    // Only the first read has a default Resolver. Removal clears it on the server.
    server.use(
      http.get(
        '*/api/v1/projects/:projectId/settings',
        () => HttpResponse.json({ ...initialProjectSettings()[ITSUP_ID], defaultResolverId: LAN }),
        { once: true },
      ),
    );
    const { queryClient } = renderApp(`${paths.projectDetail(ITSUP_ID)}?tab=settings`, {
      role: 'PROJECT_MANAGER',
    });
    expect(await screen.findByText('Trần Thị Lan', {}, { timeout: 5000 })).toBeInTheDocument();
    await user.click(screen.getByRole('switch', { name: 'Automatic closing' }));

    await user.click(screen.getByRole('tab', { name: 'Members' }));
    await user.click(await screen.findByRole('button', { name: 'Remove Trần Thị Lan' }));
    const dialog = within(await screen.findByRole('dialog'));
    await user.click(dialog.getByRole('button', { name: 'Remove' }));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());

    await user.click(screen.getByRole('tab', { name: 'Settings' }));
    expect(await screen.findByText('None')).toBeVisible();
    await waitFor(() =>
      expect(queryClient.getQueryData(getGetProjectSettingsQueryKey(ITSUP_ID))).toMatchObject({
        defaultResolverId: null,
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Save' }));
    await waitFor(() =>
      expect(saves[0]).toMatchObject({ defaultResolverId: null, autoClose: { enabled: true } }),
    );
  });

  it('AC-018.8 saves the full settings, shows MSG05 and keeps the stored values', async () => {
    const saves = recordSaves();
    const user = userEvent.setup();
    await openSettings();

    await user.click(screen.getByRole('switch', { name: 'Automatic closing' }));
    const helpful = screen.getByRole('spinbutton', { name: 'Helpful rate below' });
    await user.type(helpful, '0.4');
    await user.click(screen.getByRole('combobox', { name: 'Default Resolver' }));
    await user.click(await screen.findByTitle('Trần Thị Lan'));
    await user.click(screen.getByRole('combobox', { name: 'Confidence threshold' }));
    const options = await screen.findAllByTitle('0.80'); // also a cell of the accuracy table
    await user.click(options[options.length - 1] as HTMLElement);
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(saves).toEqual([
      {
        assistEnabled: true,
        confidenceThreshold: 0.8,
        autoClose: { enabled: true, reminderHours: 8, closeHours: 16 },
        defaultResolverId: LAN,
        needsUpdate: { helpfulRate: 0.4, minRatings: null, wrongMarks: null, wrongDays: null },
        reviewRange: 3,
        issueTypeIds: null,
      },
    ]);
    expect(screen.getByRole('switch', { name: 'Automatic closing' })).toBeChecked();
    expect(screen.getByRole('spinbutton', { name: 'Helpful rate below' })).toHaveValue('0.40');
  });

  it('AC-018.7 marks the required numbers, and only them, with * (BUG-658)', async () => {
    await openSettings();

    const marked = [...document.querySelectorAll('label.ant-form-item-required')].map(
      (label) => label.textContent,
    );
    expect(marked).toEqual([
      'Reminder after (working hours)',
      'Close after the reminder (working hours)',
      'Review deadline (working days)',
    ]);

    const user = userEvent.setup();
    const saves = recordSaves();
    await user.clear(screen.getByRole('spinbutton', { name: 'Review deadline (working days)' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(
      await screen.findAllByText(msg('MSG01', { field_name: 'Review deadline (working days)' })),
    ).toHaveLength(1);
    expect(saves).toEqual([]);
  });

  it('AC-018.8 keeps the unsaved values and shows each field error below its field', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/projects/:projectId/settings', () =>
        problem(400, 'MSG_NEW_PI_1', {
          fieldErrors: [
            fieldError('confidenceThreshold', 'MSG_NEW_PI_1'),
            fieldError('autoClose.reminderHours', 'MSG_NEW_PI_2'),
            fieldError('autoClose.closeHours', 'MSG_NEW_PI_2'),
            fieldError('defaultResolverId', 'MSG_NEW_PI_4'),
            {
              field: 'needsUpdate.minRatings',
              code: 'MSG_NEW_PI_3',
              params: { field_name: 'minRatings', min: 1, max: 100 },
            },
            { field: 'reviewRange', code: 'MSG44', params: {} },
          ],
        }),
      ),
    );
    await openSettings();

    await user.click(screen.getByRole('switch', { name: 'Issue Assist' }));
    const reviewRange = screen.getByRole('spinbutton', { name: 'Review deadline (working days)' });
    await user.clear(reviewRange);
    await user.type(reviewRange, '9');
    await user.type(screen.getByRole('spinbutton', { name: 'Minimum number of ratings' }), '500');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG_NEW_PI_1'))).toBeInTheDocument();
    expect(screen.getAllByText(msg('MSG_NEW_PI_2'))).toHaveLength(2);
    expect(screen.getByText(msg('MSG_NEW_PI_4'))).toBeInTheDocument();
    expect(
      screen.getByText(
        msg('MSG_NEW_PI_3', { field_name: 'Minimum number of ratings', min: 1, max: 100 }),
      ),
    ).toBeInTheDocument();
    expect(screen.getByText(msg('MSG44'))).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Issue Assist' })).not.toBeChecked();
    expect(screen.getByRole('spinbutton', { name: 'Minimum number of ratings' })).toHaveValue(
      '500',
    );
    expect(screen.getByRole('spinbutton', { name: 'Review deadline (working days)' })).toHaveValue(
      '9',
    );
  });

  it('AC-018.8 shows an error without a field as its message and keeps the values', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/projects/:projectId/settings', () =>
        problem(409, 'MSG_NEW_PI_5', { params: { project_key: 'ITSUP' } }),
      ),
    );
    await openSettings();

    await user.click(screen.getByRole('switch', { name: 'Automatic closing' }));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(
      await screen.findByText(msg('MSG_NEW_PI_5', { project_key: 'ITSUP' })),
    ).toBeInTheDocument();
    expect(screen.getByRole('switch', { name: 'Automatic closing' })).toBeChecked();
  });

  it('AC-018.8 shows MSG06 when the body is refused without a field (AC-018.5)', async () => {
    const user = userEvent.setup();
    server.use(http.put('*/api/v1/projects/:projectId/settings', () => problem(400, 'MSG06')));
    await openSettings();
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
  });

  it('AC-018.7 shows the stored settings, not the defaults, when the Project has its own', async () => {
    const stored: ProjectSettings = {
      assistEnabled: false,
      confidenceThreshold: 0.85,
      autoClose: { enabled: true, reminderHours: 4, closeHours: 10 },
      defaultResolverId: LAN,
      needsUpdate: { helpfulRate: 0.3, minRatings: 7, wrongMarks: 3, wrongDays: 14 },
      reviewRange: 5,
      issueTypeIds: null,
      defaults: {
        confidenceThreshold: 0.7,
        helpfulRate: 0.5,
        minRatings: 5,
        wrongMarks: 2,
        wrongDays: 30,
      },
    };
    server.use(http.get('*/api/v1/projects/:projectId/settings', () => HttpResponse.json(stored)));
    await openSettings();

    expect(screen.getByRole('switch', { name: 'Issue Assist' })).not.toBeChecked();
    expect(screen.getByText('0.85')).toBeInTheDocument();
    expect(screen.getByText('Trần Thị Lan')).toBeInTheDocument();
    expect(
      screen.getByRole('spinbutton', { name: 'Wrong marks counted within (days)' }),
    ).toHaveValue('14');
    expect(screen.getByRole('spinbutton', { name: 'Review deadline (working days)' })).toHaveValue(
      '5',
    );
  });

  it('AC-020.5 shows None, not a raw id, when the stored default Resolver is not a Resolver of the Project', async () => {
    const stored: ProjectSettings = {
      assistEnabled: true,
      confidenceThreshold: null,
      autoClose: { enabled: false, reminderHours: 8, closeHours: 16 },
      defaultResolverId: '99999999-9999-4999-8999-999999999999',
      needsUpdate: { helpfulRate: null, minRatings: null, wrongMarks: null, wrongDays: null },
      reviewRange: 3,
      issueTypeIds: null,
      defaults: {
        confidenceThreshold: 0.7,
        helpfulRate: 0.5,
        minRatings: 5,
        wrongMarks: 2,
        wrongDays: 30,
      },
    };
    server.use(http.get('*/api/v1/projects/:projectId/settings', () => HttpResponse.json(stored)));
    await openSettings();

    expect(screen.queryByText(stored.defaultResolverId as string)).not.toBeInTheDocument();
    expect(screen.getByText('None')).toBeInTheDocument();
  });

  it('AC-018.6 shows the settings of a Removed Project read-only, with no Save', async () => {
    await openSettings(ITNET_ID);

    expect(screen.getByRole('switch', { name: 'Issue Assist' })).toBeDisabled();
    expect(screen.getByRole('spinbutton', { name: 'Helpful rate below' })).toBeDisabled();
    expect(screen.getByRole('combobox', { name: 'Default Resolver' })).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Save' })).not.toBeInTheDocument();
  });

  it('AC-018.8 shows MSG06 with Try again when the settings cannot be loaded', async () => {
    const user = userEvent.setup();
    server.use(
      http.get('*/api/v1/projects/:projectId/settings', () => problem(500, 'MSG06'), {
        once: true,
      }),
    );
    renderApp(`${paths.projectDetail(ITSUP_ID)}?tab=settings`, { role: 'PROJECT_MANAGER' });
    const alert = await screen.findByRole('alert', {}, { timeout: 5000 });
    expect(alert).toHaveTextContent(msg('MSG06'));
    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    await waitFor(() =>
      expect(screen.getByRole('switch', { name: 'Issue Assist' })).toBeInTheDocument(),
    );
  });
});
