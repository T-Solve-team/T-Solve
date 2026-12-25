import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import dayjs from 'dayjs';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import {
  getGetManualTicketDraftQueryKey,
  type ManualTicketDraft,
  type ManualTicketRequest,
} from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { APP_TIME_ZONE } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const ITSUP_ID = '00000000-0000-4000-8000-000000000101';

/** Import Tickets on the Manual entry tab, as the mock Project Manager. */
async function openManualTab(path = '/import?tab=manual') {
  const user = userEvent.setup();
  const view = renderApp(path, { role: 'PROJECT_MANAGER' });
  await screen.findByRole('button', { name: 'Save as draft' });
  return { user, ...view };
}

async function chooseProject() {
  fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Project' }));
  fireEvent.click(await screen.findByTitle('ITSUP · IT'));
}

async function openManualDraft() {
  fireEvent.click(screen.getByRole('tab', { name: /^Drafts/ }));
  const row = await screen.findByRole('row', { name: /Manual/ });
  fireEvent.click(within(row).getByRole('button', { name: /^Open Draft/ }));
}

/** The Project select, which shows the chosen Project. */
function chosenProject() {
  return screen.getByRole('combobox', { name: 'Project' }).closest('.ant-select');
}

const FIELDS = {
  'Ticket ID': 'ITSUP-2001',
  Title: 'VPN drops every hour',
  Description: 'The VPN client disconnects every hour.',
  Symptoms: 'The VPN disconnects.',
  'Root cause': 'An old client version.',
  'Resolution steps': 'Update the client.',
  Scope: 'Windows laptops.',
};

function setFields(values: Partial<typeof FIELDS>) {
  for (const [label, value] of Object.entries(values)) {
    fireEvent.change(screen.getByLabelText(label), { target: { value } });
  }
}

function evidenceInput(): HTMLElement {
  return screen.getByLabelText('Evidence');
}

/** A handler that answers an error without reading the body aborts the clone that is still being read. */
function ignoreAbort(error: unknown) {
  if (!(error instanceof Error && error.name === 'AbortError')) throw error;
}

function captureMultipart(path: string) {
  const bodies: FormData[] = [];
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST' && new URL(request.url).pathname === path) {
      void request
        .clone()
        .formData()
        .then((body) => bodies.push(body))
        .catch(ignoreAbort);
    }
  });
  return bodies;
}

function entryOf(form: FormData | undefined): ManualTicketRequest {
  return JSON.parse(form?.get('entry') as string) as ManualTicketRequest;
}

describe('ManualEntryForm', () => {
  beforeAll(async () => {
    await import('../pages/ImportTicketsPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
  });

  it('AC-006.3 AC-006.9 AC-006.14 AC-006.16 AC-006.22 validates required fields, shows server field, unknown, inline and MSG31 errors keeping input, deduplicates double clicks, saves with optional sections empty and sends multipart Evidence returning 201', async () => {
    const draftBodies = captureMultipart('/api/v1/imports/manual/drafts');
    const saveBodies = captureMultipart('/api/v1/imports/manual');
    const statuses: number[] = [];
    server.events.on('response:mocked', ({ request, response }) => {
      if (request.method === 'POST' && new URL(request.url).pathname === '/api/v1/imports/manual') {
        statuses.push(response.status);
      }
    });

    const { user } = await openManualTab();

    // AC-006.9: Save as draft without Project shows MSG01 under Project and sends nothing.
    setFields({ Title: 'No Project' });
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Project' }))).toBeInTheDocument();
    expect(draftBodies).toHaveLength(0);

    // AC-006.3: Root cause and Resolution steps are required; Symptoms and Scope are optional.
    await chooseProject();
    const { Symptoms: _s, Scope: _sc, ...withoutOptional } = FIELDS;
    const { 'Root cause': _r, 'Resolution steps': _rs, ...withoutRequired } = withoutOptional;
    setFields(withoutRequired);
    fireEvent.click(screen.getByRole('button', { name: 'Publish' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Root cause' }))).toBeInTheDocument();
    expect(screen.getByText(msg('MSG01', { field_name: 'Resolution steps' }))).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG01', { field_name: 'Symptoms' }))).not.toBeInTheDocument();
    expect(screen.queryByText(msg('MSG01', { field_name: 'Scope' }))).not.toBeInTheDocument();
    expect(saveBodies).toHaveLength(0);

    // AC-006.16: Server MSG34 field error under Evidence keeps the file and shows no Alert.
    server.use(
      http.post('*/api/v1/imports/manual/drafts', () =>
        problem(400, 'MSG34', {
          fieldErrors: [{ field: 'files', code: 'MSG34', params: { file_name: 'vpn.log' } }],
        }),
      ),
    );
    await user.upload(evidenceInput(), new File(['log'], 'vpn.log'));
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    const fileError = await screen.findByText(msg('MSG34', { file_name: 'vpn.log' }));
    expect(fileError.closest('.ant-form-item')).toHaveTextContent('Evidence');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(screen.getByText('vpn.log')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Remove vpn.log' }));

    // AC-006.14: Unknown field error in Alert, alone and alongside a known field error.
    const titleError = {
      field: 'title',
      code: 'MSG02' as const,
      params: { field_name: 'Title', max_length: 200 },
    };
    for (const withKnownField of [false, true]) {
      let requests = 0;
      server.use(
        http.post('*/api/v1/imports/manual/drafts', () => {
          requests += 1;
          return problem(400, 'MSG06', {
            fieldErrors: [
              { field: 'draftId', code: 'MSG04' },
              ...(withKnownField ? [titleError] : []),
            ],
          });
        }),
      );
      // A loading button drops the click; its name may keep antd's loading icon.
      const draft = screen.getByRole('button', { name: /Save as draft$/ });
      await waitFor(() => expect(draft).not.toHaveClass('ant-btn-loading'));
      expect(draft).toBeEnabled();
      fireEvent.click(draft);
      await waitFor(() => expect(requests).toBe(1));
      expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG04'));
      if (withKnownField) {
        expect(
          await screen.findByText(msg(titleError.code, titleError.params)),
        ).toBeInTheDocument();
      }
      expect(screen.getByLabelText('Title')).toHaveValue(FIELDS.Title);
    }

    // Fill all fields plus Resolved date (picks today, exercising the future-date guard and serialization).
    setFields(FIELDS);
    const today = dayjs().tz(APP_TIME_ZONE).format('YYYY-MM-DD');
    fireEvent.mouseDown(screen.getByLabelText('Resolved date'));
    fireEvent.click(screen.getByLabelText('Resolved date'));
    fireEvent.click(await screen.findByTitle(today));

    // AC-006.14: Multiple field errors (including two on the same field and solution → symptoms) keep input.
    server.use(
      http.post('*/api/v1/imports/manual', () =>
        problem(400, 'MSG02', {
          fieldErrors: [
            titleError,
            { field: 'title', code: 'MSG01', params: { field_name: 'Title' } },
            { field: 'resolvedDate', code: 'MSG39' },
            {
              field: 'solution',
              code: 'MSG02',
              params: { field_name: 'Solution', max_length: 10000 },
            },
          ],
        }),
      ),
    );
    fireEvent.click(screen.getByRole('button', { name: 'Publish' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Title' }))).toBeInTheDocument();
    expect(
      screen.getByText(msg('MSG02', { field_name: 'Title', max_length: 200 })),
    ).toBeInTheDocument();
    expect(screen.getByText(msg('MSG39'))).toBeInTheDocument();
    expect(
      screen.getByText(msg('MSG02', { field_name: 'Solution', max_length: 10000 })),
    ).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue(FIELDS.Title);
    expect(screen.getByLabelText('Scope')).toHaveValue(FIELDS.Scope);
    expect(chosenProject()).toHaveTextContent('ITSUP · IT');

    // AC-006.14: Rejection without field errors shows Alert above the form.
    server.use(http.post('*/api/v1/imports/manual', () => problem(403, 'MSG08')));
    fireEvent.click(screen.getByRole('button', { name: 'Publish' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(msg('MSG08'));
    expect(screen.getByLabelText('Title')).toHaveValue(FIELDS.Title);

    // Double click sends one Save request only.
    let answer: () => void = () => {};
    const answered = new Promise<void>((resolve) => {
      answer = resolve;
    });
    server.use(
      http.post('*/api/v1/imports/manual', async () => {
        await answered;
        return problem(403, 'MSG08');
      }),
    );
    const beforeDouble = saveBodies.length;
    const saveButton = screen.getByRole('button', { name: 'Publish' });
    fireEvent.click(saveButton);
    fireEvent.click(saveButton);
    await waitFor(() => expect(saveButton).toHaveClass('ant-btn-loading'));
    await waitFor(() => expect(saveBodies).toHaveLength(beforeDouble + 1));
    answer();
    await waitFor(() => expect(saveButton).not.toHaveClass('ant-btn-loading'));
    expect(saveBodies).toHaveLength(beforeDouble + 1);

    // AC-006.14: Taken Ticket ID hits the real mock handler → MSG31 under Ticket ID.
    server.resetHandlers();
    setFields({ 'Ticket ID': 'ITSUP-0871' });
    fireEvent.click(saveButton);
    expect(await screen.findByText(msg('MSG31', { ticket_id: 'ITSUP-0871' }))).toBeInTheDocument();
    expect(screen.getByLabelText('Ticket ID')).toHaveValue('ITSUP-0871');

    // AC-006.3 & AC-006.14: Save with Symptoms and Scope empty returns HTTP 201, MSG32, sends resolvedDate and clears form.
    setFields({ 'Ticket ID': FIELDS['Ticket ID'], Symptoms: '', Scope: '' });
    const beforeOptionalSave = saveBodies.length;
    fireEvent.click(saveButton);
    expect(await screen.findByText(msg('MSG32', { created: 1, skipped: 0 }))).toBeInTheDocument();
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue(''));
    expect(screen.getByLabelText('Ticket ID')).toHaveValue('');
    expect(entryOf(saveBodies[beforeOptionalSave])).toMatchObject({
      projectId: ITSUP_ID,
      ticketId: 'ITSUP-2001',
      resolvedDate: today,
      draftId: null,
    });
    expect(statuses.at(-1)).toBe(201);

    // AC-006.22: Multipart Evidence sent with entry (no keepEvidenceIds) and cleared after Save.
    await chooseProject();
    setFields(FIELDS);
    await user.upload(evidenceInput(), [
      new File(['log contents'], 'vpn.log'),
      new File(['pdf'], 'report.pdf'),
    ]);
    expect(await screen.findByText('vpn.log')).toBeInTheDocument();
    const beforeEvidenceSave = saveBodies.length;
    fireEvent.click(screen.getByRole('button', { name: /Publish$/ }));
    await waitFor(() => expect(saveBodies).toHaveLength(beforeEvidenceSave + 1));
    const multipart = saveBodies[beforeEvidenceSave];
    expect(entryOf(multipart)).toMatchObject({ ticketId: FIELDS['Ticket ID'] });
    expect(entryOf(multipart)).not.toHaveProperty('keepEvidenceIds');
    expect(
      multipart?.getAll('files').map((file) => (typeof file === 'string' ? file : file.name)),
    ).toEqual(['vpn.log', 'report.pdf']);
    await waitFor(() => expect(screen.queryByText('vpn.log')).not.toBeInTheDocument());
    expect(screen.queryByText('report.pdf')).not.toBeInTheDocument();
  });

  it('AC-006.23 asks before typed text is lost by a menu click or another Draft, keeps it behind the Drafts tab, and lets go once it is saved or published', async () => {
    const { user, router } = await openManualTab();
    expect(screen.getByText('Published at once, without review.')).toBeInTheDocument();
    await chooseProject();
    await user.click(screen.getByRole('link', { name: 'Solutions' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/solutions'));

    await act(() => router.navigate('/import?tab=manual'));
    await screen.findByRole('button', { name: 'Save as draft' });
    await chooseProject();
    setFields({ Title: 'Half written' });
    await user.click(screen.getByRole('link', { name: 'Solutions' }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG_NEW_LEAVE_1'));
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(router.state.location.pathname).toBe('/import');

    await user.click(screen.getByRole('tab', { name: /^Drafts/ }));
    await user.click(screen.getByRole('tab', { name: 'New import' }));
    expect(screen.getByLabelText('Title')).toHaveValue('Half written');
    act(() => void router.navigate('/import?tab=manual&draftId=801'));
    await waitFor(() => expect(router.state.location.search).not.toContain('draftId'));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Cancel' }),
    );

    await user.click(screen.getByRole('button', { name: 'Save as draft' }));
    await screen.findByText(msg('MSG41'));
    await user.click(screen.getByRole('link', { name: 'Solutions' }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/solutions'));
  });

  it('AC-006.24 preselects the only Project the user manages', async () => {
    const { projects } = MOCK_USERS.pm;
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.pm, projects: projects.slice(0, 1) }),
      ),
    );
    await openManualTab();
    expect(chosenProject()).toHaveTextContent('ITSUP · IT');
  });

  it('AC-006.9 Save as draft shows MSG41, lists the Draft and keeps its id for the next save', async () => {
    const bodies = captureMultipart('/api/v1/imports/manual/drafts');
    await openManualTab();
    await chooseProject();
    setFields({ Title: 'Half written' });

    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));

    expect(await screen.findByText(msg('MSG41'))).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('tab', { name: 'Drafts (2)' }));
    const table = await screen.findByRole('table', { name: 'Drafts' });
    expect(await within(table).findByText('Manual')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('tab', { name: 'New import' }));
    expect(screen.getByLabelText('Title')).toHaveValue('Half written');

    // the loading icon's leave motion never ends in jsdom: it stays in the button's name
    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeEnabled(),
    );
    fireEvent.click(screen.getByRole('button', { name: /Save as draft$/ }));
    await waitFor(() => expect(bodies).toHaveLength(2));
    expect(entryOf(bodies[0])).toMatchObject({
      projectId: ITSUP_ID,
      title: 'Half written',
      draftId: null,
    });
    expect(entryOf(bodies[1]).draftId).toEqual(expect.any(Number));
  });

  it('AC-006.18 shows an error with Try again when the Evidence of a saved Draft cannot be reloaded and keeps the actions disabled until it loads', async () => {
    const { user } = await openManualTab();
    await chooseProject();
    setFields({ Title: 'Original title' });
    await user.upload(evidenceInput(), [
      new File(['first'], 'first.log'),
      new File(['second'], 'second.txt'),
    ]);
    // Fail the post-save Evidence reload once to exercise ErrorState + retry while actions stay disabled.
    server.use(
      http.get('*/api/v1/imports/manual/drafts/:previewId', () => problem(500, 'MSG06'), {
        once: true,
      }),
    );

    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));

    expect(await screen.findByText(msg('MSG41'))).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Original title');
    const retryReload = await screen.findByRole('button', { name: 'Try again' });
    expect(retryReload.closest('[role="alert"]')).toHaveTextContent(msg('MSG06'));
    expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeDisabled();

    fireEvent.click(retryReload);

    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeEnabled(),
    );
  });

  it('AC-006.11 AC-006.18 AC-006.19 reopens Evidence, removes a kept file and never sends new files twice (BUG-648)', async () => {
    const bodies = captureMultipart('/api/v1/imports/manual/drafts');
    const { user, router } = await openManualTab();
    await chooseProject();
    setFields({ Title: 'Original title' });
    await user.upload(evidenceInput(), [
      new File(['first'], 'first.log'),
      new File(['second'], 'second.txt'),
    ]);
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    await screen.findByText(msg('MSG41'));
    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeEnabled(),
    );

    // Saving again reuses draftId and sends kept Evidence ids instead of uploading new files twice.
    fireEvent.click(screen.getByRole('button', { name: /Save as draft$/ }));
    await waitFor(() => expect(bodies).toHaveLength(2));
    expect(bodies[0]?.getAll('files')).toHaveLength(2);
    expect(bodies[1]?.getAll('files')).toHaveLength(0);
    const saved = entryOf(bodies[1]);
    expect(saved.keepEvidenceIds).toHaveLength(2);
    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeEnabled(),
    );

    // Open on a Manual Draft navigates to ?tab=manual&draftId=N and shows saved fields and Evidence.
    await act(() => router.navigate('/import?tab=manual'));
    await openManualDraft();
    await waitFor(() => expect(router.state.location.search).toMatch(/^\?tab=manual&draftId=\d+$/));
    expect(router.state.location.pathname).toBe('/import');
    expect(await screen.findByText('first.log')).toBeInTheDocument();
    expect(screen.getByText('second.txt')).toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Original title');

    // AC-008.9: a look at the Drafts keeps the reopened Draft and what was changed in it, without a question.
    setFields({ Title: 'Changed, not saved' });
    fireEvent.click(screen.getByRole('tab', { name: /^Drafts/ }));
    await screen.findByRole('table', { name: 'Drafts' });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole('tab', { name: 'New import' }));
    await waitFor(() => expect(router.state.location.search).toMatch(/^\?draftId=\d+$/));
    expect(screen.getByLabelText('Title')).toHaveValue('Changed, not saved');
    expect(screen.getByText('first.log')).toBeInTheDocument();

    // Edit Title, remove a kept file, Save as draft, and reopen to verify persisted edits.
    setFields({ Title: 'Saved edit' });
    fireEvent.click(screen.getByRole('button', { name: 'Remove first.log' }));
    fireEvent.click(screen.getByRole('button', { name: /Save as draft$/ }));
    await waitFor(() => expect(bodies).toHaveLength(3));
    expect(entryOf(bodies[2]).keepEvidenceIds).toEqual(saved.keepEvidenceIds?.slice(1));
    expect(bodies[2]?.getAll('files')).toHaveLength(0);
    await waitFor(() =>
      expect(screen.getByRole('button', { name: /Save as draft$/ })).toBeEnabled(),
    );

    // AC-006.23: a stored file taken out after the save is a change too.
    fireEvent.click(screen.getByRole('button', { name: 'Remove second.txt' }));
    act(() => void router.navigate('/solutions'));
    const question = await screen.findByRole('dialog');
    expect(question).toHaveTextContent(msg('MSG_NEW_LEAVE_1'));
    fireEvent.click(within(question).getByRole('button', { name: 'Leave' }));
    // The old form can still ask whether to leave until it unmounts.
    expect(await screen.findByRole('heading', { level: 1, name: 'Solutions' })).toBeInTheDocument();

    await act(() => router.navigate('/import?tab=manual'));
    await openManualDraft();
    expect(await screen.findByText('second.txt')).toBeInTheDocument();
    expect(screen.queryByText('first.log')).not.toBeInTheDocument();
    expect(screen.getByLabelText('Title')).toHaveValue('Saved edit');
  });

  it('AC-008.9 starts an empty form when the Draft open in it is deleted from the list', async () => {
    const { router } = await openManualTab();
    await chooseProject();
    setFields({ Title: 'Soon deleted' });
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    await screen.findByText(msg('MSG41'));
    await openManualDraft();
    await waitFor(() => expect(router.state.location.search).toMatch(/draftId=\d+$/));
    await waitFor(() => expect(screen.queryByText(/Loading/)).not.toBeInTheDocument());
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue('Soon deleted'));
    setFields({ Title: 'Changed, then deleted' });

    fireEvent.click(screen.getByRole('tab', { name: /^Drafts/ }));
    const row = await screen.findByRole('row', { name: /Manual/ });
    fireEvent.click(within(row).getByRole('button', { name: /^Delete Draft/ }));
    fireEvent.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );
    await waitFor(() => expect(router.state.location.search).toBe('?tab=drafts'));
    expect(screen.queryByText(msg('MSG_NEW_LEAVE_1'))).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue(''));
    fireEvent.click(screen.getByRole('tab', { name: 'New import' }));
    expect(await screen.findByRole('textbox', { name: 'Title' })).toHaveValue('');

    // The same for a Draft that was saved and never reopened: the address does not name it.
    await chooseProject();
    setFields({ Title: 'Saved once' });
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    await waitFor(() =>
      expect(screen.getByRole('tab', { name: 'Drafts (2)' })).toBeInTheDocument(),
    );
    fireEvent.click(screen.getByRole('tab', { name: /^Drafts/ }));
    const again = await screen.findByRole('row', { name: /Manual/ });
    fireEvent.click(within(again).getByRole('button', { name: /^Delete Draft/ }));
    fireEvent.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );
    await waitFor(() => expect(screen.getByLabelText('Title')).toHaveValue(''));
    fireEvent.click(screen.getByRole('tab', { name: 'New import' }));
    expect(await screen.findByRole('textbox', { name: 'Title' })).toHaveValue('');

    // Later text is guarded again, on Back too.
    await chooseProject();
    setFields({ Title: 'New text' });
    act(() => void router.navigate('/solutions'));
    expect(await screen.findByText(msg('MSG_NEW_LEAVE_1'))).toBeInTheDocument();
  });

  it('AC-006.11 AC-006.12 Open on a Manual Draft goes to the Manual entry tab with its id; reopening it after Save shows MSG04 instead of cached fields', async () => {
    const { router } = await openManualTab();
    await chooseProject();
    setFields(FIELDS);
    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));
    await screen.findByText(msg('MSG41'));
    await openManualDraft();
    await waitFor(() => expect(router.state.location.search).toBe('?tab=manual&draftId=801'));
    expect(router.state.location.pathname).toBe('/import');
    await waitFor(() => expect(screen.getByRole('button', { name: 'Publish' })).toBeEnabled());
    fireEvent.click(screen.getByRole('button', { name: 'Publish' }));
    await screen.findByText(msg('MSG32', { created: 1, skipped: 0 }));
    await waitFor(() => expect(router.state.location.search).not.toContain('draftId'));

    await act(() => router.navigate('/import?tab=manual&draftId=801'));

    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByLabelText('Title')).not.toBeInTheDocument();
  });

  it('AC-006.11 AC-006.14 a reopened Draft fills every field, and a failed background refetch keeps the form and entered fields', async () => {
    const draft: ManualTicketDraft = {
      previewId: 801,
      projectId: ITSUP_ID,
      ticketId: 'ITSUP-2002',
      title: 'Printer offline',
      description: 'The printer shows offline.',
      resolvedDate: '2026-09-28',
      symptoms: 'Offline.',
      rootCause: 'Driver.',
      resolutionSteps: 'Reinstall.',
      workaround: 'Print to PDF.',
      scope: 'Floor 3.',
      savedAt: '2026-10-16T02:30:00Z',
      evidence: [],
    };
    server.use(http.get('*/api/v1/imports/manual/drafts/801', () => HttpResponse.json(draft)));

    const { queryClient } = await openManualTab('/import?tab=manual&draftId=801');

    expect(screen.getByRole('tab', { name: 'Manual entry' })).toHaveAttribute(
      'aria-selected',
      'true',
    );
    expect(chosenProject()).toHaveTextContent('ITSUP · IT');
    expect(screen.getByLabelText('Ticket ID')).toHaveValue('ITSUP-2002');
    expect(screen.getByLabelText('Title')).toHaveValue('Printer offline');
    expect(screen.getByLabelText('Description')).toHaveValue('The printer shows offline.');
    expect(screen.getByLabelText('Resolved date')).toHaveValue('28/09/2026');
    expect(screen.getByLabelText('Symptoms')).toHaveValue('Offline.');
    expect(screen.getByLabelText('Root cause')).toHaveValue('Driver.');
    expect(screen.getByLabelText('Resolution steps')).toHaveValue('Reinstall.');
    expect(screen.getByLabelText('Workaround')).toHaveValue('Print to PDF.');
    expect(screen.getByLabelText('Scope')).toHaveValue('Floor 3.');

    // AC-006.14: a failed background refetch keeps the form.
    setFields({ Title: 'Unsaved edit' });
    server.use(http.get('*/api/v1/imports/manual/drafts/801', () => problem(500, 'MSG06')));

    await act(() => queryClient.refetchQueries({ queryKey: getGetManualTicketDraftQueryKey(801) }));
    fireEvent.click(screen.getByRole('tab', { name: 'Manual entry' }));

    expect(screen.getByLabelText('Title')).toHaveValue('Unsaved edit');
    expect(screen.getByRole('button', { name: 'Save as draft' })).toBeInTheDocument();
  });

  it('AC-006.11 a Draft load failure without data shows the error screen with Try again', async () => {
    renderApp('/import?tab=manual&draftId=801', { role: 'PROJECT_MANAGER' });

    expect(await screen.findByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByLabelText('Title')).not.toBeInTheDocument();

    server.use(
      http.get('*/api/v1/imports/manual/drafts/801', () =>
        HttpResponse.json<ManualTicketDraft>({
          previewId: 801,
          projectId: ITSUP_ID,
          title: 'Recovered title',
          savedAt: '2026-10-16T02:30:00Z',
          evidence: [],
        }),
      ),
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Try again' }));
    expect(await screen.findByLabelText('Title')).toHaveValue('Recovered title');
  });

  it('AC-008.1 an unknown tab value falls back to CSV', async () => {
    renderApp('/import?tab=unknown', { role: 'PROJECT_MANAGER' });

    expect(await screen.findByRole('button', { name: 'Upload' })).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'CSV' })).toHaveAttribute('aria-selected', 'true');
  });

  it('AC-006.14 shows only the MSG07 dialog, not an Alert, when Manual save answers 401', async () => {
    server.use(http.post('*/api/v1/imports/manual/drafts', () => problem(401, 'MSG07')));
    await openManualTab();
    await chooseProject();

    fireEvent.click(screen.getByRole('button', { name: 'Save as draft' }));

    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG07'));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
