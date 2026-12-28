import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import type { CurrentUser } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import formStyles from '../components/CsvImportForm.module.css';

const PM = MOCK_USERS.pm; // manages ITSUP and ITNET (IT)
const ITSUP_ID = '00000000-0000-4000-8000-000000000101';

function csvFile(name = 'tickets.csv', size?: number): File {
  const file = new File(['ticket_id,title\n'], name, { type: 'text/csv' });
  if (size !== undefined) Object.defineProperty(file, 'size', { value: size });
  return file;
}

function fileInput(): HTMLInputElement {
  const input = document.querySelector<HTMLInputElement>('input[type="file"]');
  if (!input) throw new Error('no file input');
  return input;
}

function signInAs(user: CurrentUser) {
  server.use(http.get('*/api/v1/me', () => HttpResponse.json(user)));
}

/** Import Tickets with the mock Project Manager; resolves once the CSV form is shown. */
async function openImport(options: { applyAccept?: boolean } = {}) {
  const user = userEvent.setup(options);
  const view = renderApp('/import', { role: 'PROJECT_MANAGER' });
  await screen.findByRole('button', { name: 'Upload' });
  return { user, ...view };
}

async function chooseProject(user: ReturnType<typeof userEvent.setup>, label: string) {
  await user.click(screen.getByRole('combobox', { name: 'Project' }));
  await user.click(await screen.findByTitle(label));
}

/** Counts the upload requests that reach the mock backend. */
function countUploads() {
  const calls = { count: 0 };
  server.events.on('request:start', ({ request }) => {
    if (request.method === 'POST' && new URL(request.url).pathname === '/api/v1/imports/csv') {
      calls.count += 1;
    }
  });
  return calls;
}

/** Records the importType that each template download asks for. */
function captureTemplateTypes() {
  const asked: (string | null)[] = [];
  server.events.on('request:start', ({ request }) => {
    const url = new URL(request.url);
    if (url.pathname === '/api/v1/imports/csv/template') {
      asked.push(url.searchParams.get('importType'));
    }
  });
  return asked;
}

describe('ImportTicketsPage', () => {
  beforeAll(async () => {
    await import('./ImportTicketsPage');
  });

  afterEach(() => {
    server.events.removeAllListeners();
    vi.restoreAllMocks();
  });

  it('AC-008.1 AC-008.2 AC-015.1 shows the tabs Jira, CSV and Manual entry with CSV selected, the Import type choice and only the Projects the user manages, with Jira key and Department', async () => {
    const hrMember = {
      projectId: '00000000-0000-4000-8000-000000000201',
      jiraProjectKey: 'HRHELP',
      departmentId: '00000000-0000-4000-8000-0000000000d2',
      departmentName: 'HR',
      roleInProject: 'MEMBER' as const,
    };
    signInAs({ ...PM, projects: [...PM.projects, hrMember] });
    const { user } = await openImport();
    expect(screen.getByRole('tab', { name: 'CSV' })).toHaveAttribute('aria-selected', 'true');
    // the Jira tab works since KAN-45, Manual entry since KAN-133 (ticket-repository)
    expect(screen.getByRole('tab', { name: 'Jira' })).not.toHaveAttribute('aria-disabled', 'true');
    expect(screen.getByRole('tab', { name: 'Manual entry' })).not.toHaveAttribute(
      'aria-disabled',
      'true',
    );

    const group = screen.getByRole('radiogroup', { name: 'Import type' });
    expect(within(group).getByRole('radio', { name: 'Tickets with a Solution' })).toBeChecked();
    expect(
      within(group).getByRole('radio', { name: 'Tickets without a Solution' }),
    ).not.toBeChecked();

    await user.click(screen.getByRole('combobox', { name: 'Project' }));

    expect(await screen.findByTitle('ITSUP · IT')).toBeInTheDocument();
    expect(screen.getByTitle('ITNET · IT')).toBeInTheDocument();
    expect(screen.queryByTitle('HRHELP · HR')).not.toBeInTheDocument();
  });

  it('lines Download template up with the field labels (BUG-705)', async () => {
    await openImport();
    // jsdom has no layout: pin the class that drops the button padding; screenshots check the layout.
    expect(screen.getByRole('button', { name: 'Download template' })).toHaveClass(
      formStyles.template ?? 'missing',
    );
  });

  it('AC-008.3 AC-015.1 BUG-126 saves the template returned by the template endpoint as ticket-import-template.csv, keeps its URL alive until the download has started, and downloads the template of the chosen import type', async () => {
    const asked = captureTemplateTypes();
    const saved: { name?: string; blob?: Blob } = {};
    URL.createObjectURL = vi.fn((blob: Blob) => {
      saved.blob = blob;
      return 'blob:template';
    });
    const revoke = vi.fn();
    URL.revokeObjectURL = revoke;
    const revokedRightAfterClick: boolean[] = [];
    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(function (
      this: HTMLAnchorElement,
    ) {
      saved.name = this.download;
      // Runs once the code after click() in the same task is done, like a browser starting the download.
      queueMicrotask(() => revokedRightAfterClick.push(revoke.mock.calls.length > 0));
    });
    const { user } = await openImport();

    const download = screen.getByRole('button', { name: 'Download template' });
    await user.click(download);

    await waitFor(() => expect(click).toHaveBeenCalledOnce());
    expect(asked).toEqual(['WITH_SOLUTION']);
    expect(saved.name).toBe('ticket-import-template.csv');
    expect(await saved.blob?.text()).toMatch(/^ticket_id,title,description,author,resolved_date,/);
    await waitFor(() => expect(revokedRightAfterClick).toEqual([false]));
    await waitFor(() => expect(revoke).toHaveBeenCalledWith('blob:template'));

    // AC-015.1: the template of the chosen import type. The button was held before its first request.
    saved.name = undefined;
    await user.click(screen.getByRole('radio', { name: 'Tickets without a Solution' }));
    await waitFor(() => expect(download).not.toHaveClass('ant-btn-loading'));
    await user.click(download);

    await waitFor(() => expect(click).toHaveBeenCalledTimes(2));
    expect(asked).toEqual(['WITH_SOLUTION', 'WITHOUT_SOLUTION']);
    expect(saved.name).toBe('ticket-import-template.csv');
    expect(await saved.blob?.text()).toBe('ticket_id,title,description,author,resolved_date\n');
  });

  it('AC-015.1 sends the chosen import type with the upload and keeps the file when the type changes', async () => {
    const sent: (FormDataEntryValue | null)[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.method !== 'POST' || !request.url.endsWith('/api/v1/imports/csv')) return;
      void request
        .clone()
        .formData()
        .then((form) => sent.push(form.get('importType')));
    });
    const { user, router } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    await user.upload(fileInput(), csvFile());

    await user.click(screen.getByRole('radio', { name: 'Tickets without a Solution' }));
    expect(screen.getByText('tickets.csv')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Upload' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/import/preview'));
    await waitFor(() => expect(sent).toEqual(['WITHOUT_SOLUTION']));
  });

  it('AC-008.4 shows MSG01 at Project and CSV file and sends nothing when both are missing', async () => {
    const uploads = countUploads();
    const { user } = await openImport();

    await user.click(screen.getByRole('button', { name: 'Upload' }));

    expect(await screen.findByText(msg('MSG01', { field_name: 'Project' }))).toBeInTheDocument();
    expect(screen.getByText(msg('MSG01', { field_name: 'CSV file' }))).toBeInTheDocument();
    expect(uploads.count).toBe(0);
  });

  it('AC-008.4 shows MSG01 at Project when the user manages no Project (edge case 39)', async () => {
    signInAs({ ...PM, projects: [] });
    const uploads = countUploads();
    const { user } = await openImport();
    await user.upload(fileInput(), csvFile());

    await user.click(screen.getByRole('button', { name: 'Upload' }));

    expect(await screen.findByText(msg('MSG01', { field_name: 'Project' }))).toBeInTheDocument();
    expect(uploads.count).toBe(0);
  });

  it('AC-008.5 shows MSG27 for a file not .csv and MSG28 for one larger than 10 MB at the CSV file field, and keeps neither', async () => {
    const { user } = await openImport({ applyAccept: false });

    for (const [code, file] of [
      ['MSG27', csvFile('tickets.xlsx')],
      ['MSG28', csvFile('big.csv', 10 * 1024 * 1024 + 1)],
    ] as const) {
      await user.upload(fileInput(), file);

      expect(await screen.findByText(msg(code))).toBeInTheDocument();
      expect(screen.queryByText(file.name)).not.toBeInTheDocument();
    }
  });

  it('AC-008.6 AC-015.1 sends the chosen Project and file, then opens the Import Preview of the new preview', async () => {
    const sent: {
      projectId?: FormDataEntryValue | null;
      fileText?: string;
      importType?: FormDataEntryValue | null;
    } = {};
    server.events.on('request:start', ({ request }) => {
      if (request.method !== 'POST' || !request.url.endsWith('/api/v1/imports/csv')) return;
      void request
        .clone()
        .formData()
        .then(async (form) => {
          const file = form.get('file');
          sent.projectId = form.get('projectId');
          sent.fileText = typeof file === 'string' ? undefined : await file?.text();
          sent.importType = form.get('importType');
        });
    });
    const { user, router } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    await user.upload(fileInput(), csvFile());

    await user.click(screen.getByRole('button', { name: 'Upload' }));

    await waitFor(() => expect(router.state.location.pathname).toBe('/import/preview'));
    expect(router.state.location.search).toMatch(/^\?previewId=[1-9]\d*$/);
    await waitFor(() =>
      expect(sent).toEqual({
        projectId: ITSUP_ID,
        fileText: 'ticket_id,title\n',
        importType: 'WITH_SOLUTION',
      }),
    );
  });

  it('BUG-125 shows only the MSG07 dialog, not an Alert, when Upload answers 401', async () => {
    server.use(http.post('*/api/v1/imports/csv', () => problem(401, 'MSG07')));
    const { user } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    await user.upload(fileInput(), csvFile());

    await user.click(screen.getByRole('button', { name: 'Upload' }));

    expect(await screen.findByRole('dialog')).toHaveTextContent(msg('MSG07'));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-008.7 shows MSG29 with the missing columns and keeps the chosen Project and file, and MSG04 for an empty file, as the mock backend answers', async () => {
    const { user, router } = await openImport();
    await chooseProject(user, 'ITSUP · IT');

    // Held once: after a request the button's name keeps antd's loading icon ("loading Upload").
    const upload = screen.getByRole('button', { name: 'Upload' });
    await user.upload(fileInput(), csvFile('missing-columns.csv'));
    await user.click(upload);
    expect(await screen.findByRole('alert')).toHaveTextContent(
      msg('MSG29', { column_names: 'root_cause, resolution_steps' }),
    );
    expect(router.state.location.pathname).toBe('/import');
    expect(screen.getByText('missing-columns.csv')).toBeInTheDocument();
    expect(
      screen.getByRole('combobox', { name: 'Project' }).closest('.ant-select'),
    ).toHaveTextContent('ITSUP · IT');

    await user.upload(fileInput(), csvFile('empty.csv'));
    await waitFor(() => expect(upload).not.toHaveClass('ant-btn-loading'));
    await user.click(upload);
    await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(msg('MSG04')));
    expect(screen.getByText('empty.csv')).toBeInTheDocument();
  });

  it('AC-008.5 AC-008.7 clears the error of the previous file when another file is chosen (BUG-600)', async () => {
    const { user } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    const upload = screen.getByRole('button', { name: 'Upload' });
    const missingColumns = msg('MSG29', { column_names: 'root_cause, resolution_steps' });

    await user.upload(fileInput(), csvFile('missing-columns.csv'));
    await user.click(upload);
    expect(await screen.findByRole('alert')).toHaveTextContent(missingColumns);

    await user.upload(fileInput(), csvFile('big.csv', 10 * 1024 * 1024 + 1));
    expect(await screen.findByText(msg('MSG28'))).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await user.upload(fileInput(), csvFile('missing-columns.csv'));
    await waitFor(() => expect(upload).not.toHaveClass('ant-btn-loading'));
    await user.click(upload);
    expect(await screen.findByRole('alert')).toHaveTextContent(missingColumns);

    await user.upload(fileInput(), csvFile());
    expect(await screen.findByText('tickets.csv')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-008.7 shows a server MSG27 or MSG28 at the CSV file field, and MSG04 or MSG08 above the form', async () => {
    const { user } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    await user.upload(fileInput(), csvFile());
    // Held once: after a request the button's name keeps antd's loading icon.
    const upload = screen.getByRole('button', { name: 'Upload' });
    const answerWith = async (status: number, code: 'MSG04' | 'MSG08' | 'MSG27' | 'MSG28') => {
      server.use(http.post('*/api/v1/imports/csv', () => problem(status, code)));
      await waitFor(() => expect(upload).not.toHaveClass('ant-btn-loading'));
      await user.click(upload);
    };
    const field = screen.getByText('CSV file').closest('.ant-form-item');
    if (!(field instanceof HTMLElement)) throw new Error('no CSV file field');

    for (const [status, code] of [
      [400, 'MSG27'],
      [413, 'MSG28'],
    ] as const) {
      await answerWith(status, code);
      expect(await within(field).findByText(msg(code))).toBeInTheDocument();
      expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    }

    for (const [status, code] of [
      [400, 'MSG04'],
      [403, 'MSG08'],
    ] as const) {
      await answerWith(status, code);
      await waitFor(() => expect(screen.getByRole('alert')).toHaveTextContent(msg(code)));
      expect(screen.getByText('tickets.csv')).toBeInTheDocument();
    }
  });

  it('AC-008.8 shows Upload as loading and sends one upload for a double click (edge case 34)', async () => {
    let answer: () => void = () => {};
    const answered = new Promise<void>((resolve) => {
      answer = resolve;
    });
    server.use(
      http.post('*/api/v1/imports/csv', async () => {
        await answered;
        return problem(400, 'MSG04');
      }),
    );
    const uploads = countUploads();
    const { user } = await openImport();
    await chooseProject(user, 'ITSUP · IT');
    await user.upload(fileInput(), csvFile());
    const upload = screen.getByRole('button', { name: 'Upload' });

    await user.dblClick(upload);

    await waitFor(() => expect(upload).toHaveClass('ant-btn-loading'));
    expect(uploads.count).toBe(1);
    answer();
    await waitFor(() => expect(upload).not.toHaveClass('ant-btn-loading'));
    expect(uploads.count).toBe(1);
  });
});
