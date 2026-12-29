import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ReviewTicketDetail, TicketDraftRequest } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import type { Role } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const OLD_ID = '00000000-0038-4000-8000-000000000201';
const DRAFT_ID = '00000000-0038-4000-8000-000000000202';
const MANAGED_PROJECT = '00000000-0000-4000-8000-000000000101';
const TR_USER_ID = '00000000-0000-4000-8000-000000000004';
const TIMEOUT = { timeout: 5000 };

const SOLUTION_TOO_LONG = msg('MSG02', { field_name: 'Solution', max_length: 10000 });
const TITLE_TOO_LONG = msg('MSG02', { field_name: 'Title', max_length: 200 });

function makeOldTicket(): ReviewTicketDetail {
  return {
    ticketId: OLD_ID,
    sourceTicketId: 'UPD-201',
    title: 'VPN certificate renewal',
    description: 'Users lose VPN access after 90 days.',
    project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
    department: { id: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    resolvedDate: '2026-11-20',
    sourceLink: null,
    source: 'SOLUTION_FORM',
    status: 'UNPUBLISHED',
    solutionScope: 'DEPARTMENT',
    authorId: TR_USER_ID,
    authorName: 'Phạm Quốc Bảo',
    reviewDueDate: null,
    solution: {
      symptoms: 'VPN disconnects with TLS error',
      rootCause: 'Client certificate expired',
      resolutionSteps: 'Renew the client certificate from the portal.',
      workaround: 'Use webmail temporarily',
      scope: 'Remote laptops',
    },
    evidence: [],
    lastReviewComment: null,
    useCount: 0,
    canDecide: false,
    reports: [
      {
        reporter: 'Đỗ Minh Quân',
        reportedAt: '2026-12-07T08:30:00Z',
        reason: 'Portal URL changed in Q4.',
      },
      {
        reporter: 'Ngô Thị Mai',
        reportedAt: '2026-12-07T09:15:00Z',
        reason: 'Steps miss the macOS keychain step.',
      },
    ],
    version: 1,
    replacesTicketId: null,
    replacedByTicketId: null,
    versions: [],
  };
}

function makeDraftTicket(overrides: Partial<ReviewTicketDetail> = {}): ReviewTicketDetail {
  return {
    ticketId: DRAFT_ID,
    sourceTicketId: 'UPD-201',
    title: 'VPN certificate renewal',
    description: 'Users lose VPN access after 90 days.',
    project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
    department: { id: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    resolvedDate: '2026-11-20',
    sourceLink: null,
    source: 'UPDATE',
    status: 'DRAFT',
    solutionScope: 'DEPARTMENT',
    authorId: TR_USER_ID,
    authorName: 'Phạm Quốc Bảo',
    reviewDueDate: null,
    solution: {
      symptoms: 'VPN disconnects with TLS error',
      rootCause: 'Client certificate expired',
      resolutionSteps: 'Renew the client certificate from the portal.',
      workaround: 'Use webmail temporarily',
      scope: 'Remote laptops',
    },
    evidence: [],
    lastReviewComment: null,
    useCount: 0,
    canDecide: false,
    reports: [],
    version: 2,
    replacesTicketId: OLD_ID,
    replacedByTicketId: null,
    versions: [
      {
        ticketId: OLD_ID,
        version: 1,
        status: 'UNPUBLISHED',
        writer: 'Phạm Quốc Bảo',
        createdAt: '2026-11-20T08:00:00Z',
      },
      {
        ticketId: DRAFT_ID,
        version: 2,
        status: 'DRAFT',
        writer: 'Phạm Quốc Bảo',
        createdAt: '2026-12-08T08:00:00Z',
      },
    ],
    ...overrides,
  };
}

/** Message toasts with `text`; they never expire in jsdom, so this only grows. */
function toastsWith(text: string): number {
  return Array.from(document.querySelectorAll('.ant-message-notice')).filter((toast) =>
    toast.textContent?.includes(text),
  ).length;
}

function openEditor(
  overrides: Partial<ReviewTicketDetail> = {},
  options: {
    role?: Role;
    /** The JSON the Draft is sent as, e.g. with properties left out. */
    draftBody?: (draft: ReviewTicketDetail) => object;
    /** Answers the old Ticket's detail instead of the stored old Ticket (undefined = the stored one). */
    oldAnswer?: () => Response | undefined;
    /** The abandon request waits for this promise, so a test can act while it is pending. */
    holdAbandon?: Promise<void>;
    /** A save waits for this promise, so a test can act while it is pending. */
    holdSave?: Promise<void>;
  } = {},
) {
  let oldTicket = makeOldTicket();
  let draft = makeDraftTicket(overrides);
  const savedBodies: TicketDraftRequest[] = [];
  let submittedCount = 0;
  let abandonedCount = 0;

  server.use(
    http.get('*/api/v1/tickets/:ticketId', ({ params }) => {
      if (params.ticketId === OLD_ID) return options.oldAnswer?.() ?? HttpResponse.json(oldTicket);
      if (params.ticketId === DRAFT_ID) {
        return HttpResponse.json(options.draftBody ? options.draftBody(draft) : draft);
      }
      return problem(404, 'MSG04');
    }),
    http.put('*/api/v1/tickets/:ticketId/draft', async ({ request }) => {
      const body = (await request.json()) as TicketDraftRequest;
      await options.holdSave;
      savedBodies.push(body);
      draft = {
        ...draft,
        title: body.title ?? draft.title,
        description: body.description ?? draft.description,
        resolvedDate: body.resolvedDate ?? null,
        solution: {
          symptoms: body.symptoms ?? null,
          rootCause: body.rootCause ?? '',
          resolutionSteps: body.resolutionSteps ?? '',
          workaround: body.workaround ?? null,
          scope: body.scope ?? null,
        },
      };
      return new HttpResponse(null, { status: 204 });
    }),
    http.post('*/api/v1/tickets/:ticketId/submit', () => {
      submittedCount += 1;
      draft = {
        ...draft,
        status: 'PENDING_REVIEW',
        reviewDueDate: '2026-12-11T00:00:00+07:00',
      };
      return new HttpResponse(null, { status: 204 });
    }),
    http.delete('*/api/v1/tickets/:ticketId/draft', async () => {
      await options.holdAbandon;
      abandonedCount += 1;
      oldTicket = { ...oldTicket, status: 'NEEDS_UPDATE' };
      return new HttpResponse(null, { status: 204 });
    }),
  );

  const view = renderApp(`/tickets/${DRAFT_ID}/edit`, { role: options.role ?? 'TICKET_RESOLVER' });
  return {
    ...view,
    savedBodies,
    getSubmittedCount: () => submittedCount,
    getAbandonedCount: () => abandonedCount,
  };
}

describe('TicketDraftEditorPage', () => {
  it('AC-013.13 AC-013.14 renders the copied Draft fields and old reports, blocks an over-long title, saves without required sections, checks them on Submit and shows the Ticket as Pending review', async () => {
    const user = userEvent.setup();
    let releaseSave = () => {};
    const holdSave = new Promise<void>((resolve) => {
      releaseSave = resolve;
    });
    const { router, savedBodies, getSubmittedCount } = openEditor({}, { holdSave });

    const title = await screen.findByLabelText('Title', {}, TIMEOUT);
    expect(title).toHaveValue('VPN certificate renewal');
    expect(screen.getByLabelText('Description')).toHaveValue(
      'Users lose VPN access after 90 days.',
    );
    expect(screen.getByLabelText('Symptoms')).toHaveValue('VPN disconnects with TLS error');
    const rootCause = screen.getByLabelText('Root cause');
    expect(rootCause).toHaveValue('Client certificate expired');
    expect(screen.getByLabelText('Resolution steps')).toHaveValue(
      'Renew the client certificate from the portal.',
    );
    expect(screen.getByLabelText('Workaround')).toHaveValue('Use webmail temporarily');
    expect(screen.getByLabelText('Scope')).toHaveValue('Remote laptops');
    expect(screen.getByText('UPD-201 · Version 2')).toBeInTheDocument();
    const back = screen.getByRole('link', { name: 'Back to Ticket Detail' });
    expect(back).toHaveAttribute('href', `/tickets/${OLD_ID}`);
    // BUG-816: the arrow of the other back links.
    expect(back.querySelector('.anticon-arrow-left')).not.toBeNull();

    expect(await screen.findByText('Portal URL changed in Q4.', {}, TIMEOUT)).toBeInTheDocument();
    expect(screen.getByText('Steps miss the macOS keychain step.')).toBeInTheDocument();
    const save = screen.getByRole('button', { name: 'Save' });
    const submit = screen.getByRole('button', { name: 'Submit' });
    expect(screen.getByRole('button', { name: 'Abandon' })).toBeInTheDocument();

    // The Resolved date picker opens on the copied date.
    await user.click(screen.getByLabelText('Resolved date'));
    expect(await screen.findByTitle('2026-11-20')).toBeInTheDocument();
    await user.keyboard('{Escape}');

    // A title over 200 characters is refused on the form: nothing is sent.
    fireEvent.change(title, { target: { value: 'x'.repeat(201) } });
    await user.click(save);
    expect(await screen.findByText(TITLE_TOO_LONG)).toBeInTheDocument();
    expect(savedBodies).toEqual([]);

    // Save needs neither Root cause nor Resolution steps; a second click while the first Save runs sends nothing more.
    await user.clear(rootCause);
    await user.clear(title);
    await user.type(title, 'VPN certificate renewal v2');
    await user.click(save);
    await waitFor(() => expect(save).toBeDisabled());
    await user.click(save);
    releaseSave();

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    await waitFor(() => expect(submit).toBeEnabled());
    expect(savedBodies).toHaveLength(1);
    expect(savedBodies[0]).toMatchObject({
      title: 'VPN certificate renewal v2',
      rootCause: '',
      resolvedDate: '2026-11-20',
    });
    expect(getSubmittedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);

    // Submit checks the required sections, then saves and submits the Draft.
    await user.click(submit);
    expect(await screen.findByText(msg('MSG01', { field_name: 'Root cause' }))).toBeInTheDocument();
    expect(getSubmittedCount()).toBe(0);

    await user.type(rootCause, 'Updated certificate authority rotated root cert');
    // Optional sections may be empty.
    await user.clear(screen.getByLabelText('Workaround'));
    await user.click(submit);

    expect(await screen.findByText(msg('MSG66'))).toBeInTheDocument();
    expect(savedBodies).toHaveLength(2);
    expect(savedBodies[1]).toMatchObject({ workaround: '' });
    expect(getSubmittedCount()).toBe(1);
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}`));
    expect(await screen.findByText('Pending review', {}, TIMEOUT)).toBeInTheDocument();
  });

  it('AC-013.20 asks before leaving with unsaved text, in the app and when the tab closes, and leaves at once after Save', async () => {
    const user = userEvent.setup();
    const { router } = openEditor();
    const title = await screen.findByLabelText('Title', {}, TIMEOUT);
    const closeTab = () => {
      const event = new Event('beforeunload', { cancelable: true });
      window.dispatchEvent(event);
      return event.defaultPrevented;
    };
    expect(closeTab()).toBe(false);

    await user.type(title, ' (macOS)');
    expect(closeTab()).toBe(true);
    const editorPath = router.state.location.pathname;
    await user.click(screen.getByRole('link', { name: 'Back to Ticket Detail' }));
    let dialog = within(await screen.findByRole('dialog', { name: msg('MSG_NEW_LEAVE_1') }));
    await user.click(dialog.getByRole('button', { name: 'Cancel' }));
    expect(router.state.location.pathname).toBe(editorPath);
    expect(title).toHaveValue('VPN certificate renewal (macOS)');

    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(closeTab()).toBe(false);
    await user.type(title, '!');
    await user.click(screen.getByRole('link', { name: 'Back to Ticket Detail' }));
    dialog = within(await screen.findByRole('dialog', { name: msg('MSG_NEW_LEAVE_1') }));
    await user.click(dialog.getByRole('button', { name: 'Leave' }));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${OLD_ID}`));
  });

  it('AC-013.14 refuses a Solution over 10,000 characters, puts server field errors under their fields, shows other rejections and leaves a 401 to the session handler', async () => {
    const user = userEvent.setup();
    const { router, savedBodies, getSubmittedCount } = openEditor({ resolvedDate: null });
    const rootCause = await screen.findByLabelText('Root cause', {}, TIMEOUT);
    const save = screen.getByRole('button', { name: 'Save' });
    const submit = screen.getByRole('button', { name: 'Submit' });
    const idle = () => waitFor(() => expect(submit).toBeEnabled());

    // All five sections together may hold 10,000 characters: refused on the form, nothing is sent.
    fireEvent.change(rootCause, { target: { value: 'x'.repeat(10001) } });
    await user.click(submit);
    expect(await screen.findByText(SOLUTION_TOO_LONG)).toBeInTheDocument();
    expect(savedBodies).toEqual([]);
    await user.clear(rootCause);
    await user.type(rootCause, 'Cause');

    // Rejections of Save and Submit, one after the other.
    let puts = 0;
    const answers: (() => Response | undefined)[] = [
      () =>
        problem(400, 'MSG01', {
          fieldErrors: [
            { field: 'title', code: 'MSG02', params: { field_name: 'Title', max_length: 200 } },
            { field: 'title', code: 'MSG01', params: { field_name: 'Title' } },
            // The Solution error of the server belongs under Root cause.
            { field: 'solution', code: 'MSG01', params: { field_name: 'Root cause' } },
            { field: 'ghost', code: 'MSG06' },
          ],
        }),
      () => problem(409, 'MSG06'),
      () =>
        problem(400, 'MSG01', {
          fieldErrors: [
            { field: 'title', code: 'MSG02', params: { field_name: 'Title', max_length: 200 } },
          ],
        }),
      () => undefined,
      () => problem(401, 'MSG07'),
    ];
    server.use(
      http.put('*/api/v1/tickets/:ticketId/draft', () => {
        const answer = answers[puts];
        puts += 1;
        return answer?.();
      }),
    );

    await user.click(save);
    expect(await screen.findByText(TITLE_TOO_LONG)).toBeInTheDocument();
    expect(screen.getByText(msg('MSG01', { field_name: 'Title' }))).toBeInTheDocument();
    expect(screen.getByText(msg('MSG01', { field_name: 'Root cause' }))).toBeInTheDocument();
    // A field the form does not have is shown above the form instead.
    expect(screen.getByText(msg('MSG06'))).toBeInTheDocument();

    await idle();
    await user.click(save);
    await waitFor(() => expect(puts).toBe(2));
    await waitFor(() => expect(toastsWith(msg('MSG06'))).toBe(1));

    await idle();
    await user.click(submit);
    await waitFor(() => expect(puts).toBe(3));
    await idle();
    expect(getSubmittedCount()).toBe(0);

    // The Draft is saved, then Submit answers 409 MSG06: a toast, and the editor stays.
    server.use(http.post('*/api/v1/tickets/:ticketId/submit', () => problem(409, 'MSG06')));
    await user.click(submit);
    await waitFor(() => expect(toastsWith(msg('MSG06'))).toBe(2));
    expect(getSubmittedCount()).toBe(0);
    expect(savedBodies).toHaveLength(1);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);

    // A 401 is left to the session handler.
    await idle();
    await user.click(save);
    await waitFor(() => expect(puts).toBe(5));
  });

  it('AC-013.14 sends nothing when Abandon is cancelled, then abandons once after confirmation, keeps the dialog while it runs and returns to the old Ticket', async () => {
    const user = userEvent.setup();
    let releaseAbandon = () => {};
    const holdAbandon = new Promise<void>((resolve) => {
      releaseAbandon = resolve;
    });
    const { router, getAbandonedCount } = openEditor({}, { holdAbandon });

    await user.click(await screen.findByRole('button', { name: 'Abandon' }, TIMEOUT));
    const cancelled = await screen.findByRole('dialog');
    expect(within(cancelled).getByText(msg('MSG42'))).toBeInTheDocument();
    await user.click(within(cancelled).getByRole('button', { name: 'Cancel' }));
    expect(getAbandonedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);

    await user.click(screen.getByRole('button', { name: 'Abandon' }));
    const dialog = await screen.findByRole('dialog');
    const ok = within(dialog).getByRole('button', { name: 'Delete draft' });
    // Two confirmations at the same time send one request.
    act(() => {
      ok.click();
      ok.click();
    });
    // While the request is held, Cancel and Escape leave the dialog open (antd ignores them).
    await waitFor(() => expect(ok).toHaveClass('ant-btn-loading'));
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    fireEvent.keyDown(document.body, { key: 'Escape', code: 'Escape', keyCode: 27 });
    expect(dialog).not.toHaveClass('ant-zoom-leave');
    expect(getAbandonedCount()).toBe(0);
    releaseAbandon();

    await waitFor(() => expect(getAbandonedCount()).toBe(1));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${OLD_ID}`));
    expect(
      await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT),
    ).toBeInTheDocument();
  });

  it('AC-013.14 keeps a Draft written by someone else read only, shows the error when Abandon is rejected and opens the Ticket list after Abandon', async () => {
    const user = userEvent.setup();
    const { router, savedBodies, getSubmittedCount, getAbandonedCount } = openEditor(
      { replacesTicketId: null, resolvedDate: null },
      { role: 'PROJECT_MANAGER' },
    );

    const title = await screen.findByLabelText('Title', {}, TIMEOUT);
    for (const label of ['Title', 'Description', 'Symptoms', 'Root cause', 'Scope']) {
      expect(screen.getByLabelText(label)).toBeDisabled();
    }
    expect(screen.getByRole('button', { name: 'Save' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Submit' })).toBeDisabled();
    expect(screen.queryByText('Reports on previous version')).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to Ticket Detail' })).toHaveAttribute(
      'href',
      `/tickets/${DRAFT_ID}`,
    );
    // Even a submit of the form itself sends nothing.
    const form = title.closest('form');
    expect(form).not.toBeNull();
    if (!form) return;
    await act(async () => {
      fireEvent.submit(form);
      await new Promise((resolve) => setTimeout(resolve, 50));
    });
    expect(savedBodies).toEqual([]);
    expect(getSubmittedCount()).toBe(0);

    let rejected = false;
    server.use(
      http.delete('*/api/v1/tickets/:ticketId/draft', () => {
        if (rejected) return undefined;
        rejected = true;
        return problem(409, 'MSG06');
      }),
    );
    await user.click(screen.getByRole('button', { name: 'Abandon' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete draft' }),
    );
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(getAbandonedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);

    await user.click(screen.getByRole('button', { name: 'Abandon' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete draft' }),
    );
    await waitFor(() => expect(getAbandonedCount()).toBe(1));
    await waitFor(() => expect(router.state.location.pathname).not.toContain('/edit'));
  });

  it('AC-013.13 fills missing Draft values with empty text, and shows the old Ticket reports error, retry and empty state', async () => {
    const user = userEvent.setup();
    let oldFails = true;
    openEditor(
      {},
      {
        draftBody: (draft) => ({
          ...draft,
          version: undefined,
          resolvedDate: 'not-a-date',
          solution: {},
        }),
        oldAnswer: () => (oldFails ? problem(500, 'MSG06') : HttpResponse.json({})),
      },
    );

    expect(await screen.findByLabelText('Title', {}, TIMEOUT)).toHaveValue(
      'VPN certificate renewal',
    );
    for (const label of ['Symptoms', 'Root cause', 'Resolution steps', 'Workaround', 'Scope']) {
      expect(screen.getByLabelText(label)).toHaveValue('');
    }
    expect(screen.getByLabelText('Resolved date')).toHaveValue('');
    expect(screen.getByText('UPD-201 · Version 2')).toBeInTheDocument();

    const retry = await screen.findByRole('button', { name: 'Try again' }, TIMEOUT);
    oldFails = false;
    await user.click(retry);
    const card = screen.getByText('Reports on previous version').closest('.ant-card');
    expect(card).toBeInstanceOf(HTMLElement);
    if (!(card instanceof HTMLElement)) return;
    expect(await within(card).findByText(msg('MSG04'), {}, TIMEOUT)).toBeInTheDocument();
  });

  it('AC-013.14 shows MSG08 on 403, MSG04 on 404 or an invalid id, MSG06 with Try again on 500, and opens a Ticket that is no longer a Draft in Ticket Detail', async () => {
    const user = userEvent.setup();
    let answer: () => Response = () => problem(403, 'MSG08');
    server.use(http.get('*/api/v1/tickets/:ticketId', () => answer()));

    const forbidden = renderApp(`/tickets/${DRAFT_ID}/edit`, { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG08'), {}, TIMEOUT)).toBeInTheDocument();
    forbidden.unmount();

    answer = () => problem(404, 'MSG04');
    const missing = renderApp(`/tickets/${DRAFT_ID}/edit`, { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG04'), {}, TIMEOUT)).toBeInTheDocument();
    missing.unmount();

    const invalid = renderApp('/tickets/not-a-ticket/edit', { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG04'), {}, TIMEOUT)).toBeInTheDocument();
    invalid.unmount();

    answer = () => problem(500, 'MSG06');
    const { router } = renderApp(`/tickets/${DRAFT_ID}/edit`, { role: 'TICKET_RESOLVER' });
    const retry = await screen.findByRole('button', { name: 'Try again' }, TIMEOUT);
    answer = () => HttpResponse.json(makeDraftTicket({ status: 'PENDING_REVIEW' }));
    await user.click(retry);

    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}`));
    expect(await screen.findByText('Pending review', {}, TIMEOUT)).toBeInTheDocument();
  });
  it('AC-013.18 AC-013.19 opens a version in Changes requested with MSG64 above the sections and no Abandon, requires both sections on Save, keeps the content on 409 and shows Pending review after Submit', async () => {
    const user = userEvent.setup();
    const sentBack = {
      status: 'CHANGES_REQUESTED',
      lastReviewComment: 'Add the macOS keychain step',
      lastReviewerName: 'Lan Manager',
    } as const;
    const { router, savedBodies, getSubmittedCount } = openEditor(sentBack);

    const rootCause = await screen.findByLabelText('Root cause', {}, TIMEOUT);
    expect(
      screen.getByText(
        msg('MSG64', { manager_name: 'Lan Manager', comment: 'Add the macOS keychain step' }),
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Abandon' })).not.toBeInTheDocument();

    // Outside Draft both required sections stay: an empty Root cause is refused before anything is sent (AC-013.5).
    await user.clear(rootCause);
    await user.click(screen.getByRole('button', { name: 'Save' }));
    expect(await screen.findByText(msg('MSG01', { field_name: 'Root cause' }))).toBeInTheDocument();
    expect(savedBodies).toEqual([]);

    // The version expired meanwhile: MSG06, the editor stays open with what was typed.
    await user.type(rootCause, 'Keychain blocks the renewed certificate');
    server.use(
      http.post('*/api/v1/tickets/:ticketId/submit', () => problem(409, 'MSG06'), { once: true }),
    );
    const before = toastsWith(msg('MSG06'));
    await user.click(screen.getByRole('button', { name: 'Submit' }));
    await waitFor(() => expect(toastsWith(msg('MSG06'))).toBe(before + 1), TIMEOUT);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);
    expect(screen.getByLabelText('Root cause')).toHaveValue(
      'Keychain blocks the renewed certificate',
    );

    // Role queries are slow on the whole app; the button text finds it once Submit is no longer loading.
    await waitFor(
      () => expect(screen.getByText('Submit').closest('button')).toBeEnabled(),
      TIMEOUT,
    );
    await user.click(screen.getByText('Submit'));
    await waitFor(
      () => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}`),
      TIMEOUT,
    );
    expect(getSubmittedCount()).toBe(1);
    expect(savedBodies.at(-1)?.rootCause).toBe('Keychain blocks the renewed certificate');
  });

  it('AC-013.18 sends a Solution Form ticket in Changes requested to Ticket Detail instead of the editor', async () => {
    const { router } = openEditor({ status: 'CHANGES_REQUESTED', source: 'SOLUTION_FORM' });

    await waitFor(
      () => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}`),
      TIMEOUT,
    );
  });
});
