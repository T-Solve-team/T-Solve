import { screen, waitFor, within } from '@testing-library/react';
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

function openEditor(overrides: Partial<ReviewTicketDetail> = {}, options: { role?: Role } = {}) {
  let oldTicket = makeOldTicket();
  let draft = makeDraftTicket(overrides);
  const savedBodies: TicketDraftRequest[] = [];
  let submittedCount = 0;
  let abandonedCount = 0;

  server.use(
    http.get('*/api/v1/tickets/:ticketId', ({ params }) => {
      if (params.ticketId === OLD_ID) return HttpResponse.json(oldTicket);
      if (params.ticketId === DRAFT_ID) return HttpResponse.json(draft);
      return problem(404, 'MSG04');
    }),
    http.put('*/api/v1/tickets/:ticketId/draft', async ({ request }) => {
      const body = (await request.json()) as TicketDraftRequest;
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
    http.delete('*/api/v1/tickets/:ticketId/draft', () => {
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
  it('AC-013.13 renders the copied Draft fields and the old Ticket reports beside them', async () => {
    openEditor();

    expect(await screen.findByLabelText('Title', {}, TIMEOUT)).toHaveValue(
      'VPN certificate renewal',
    );
    expect(screen.getByLabelText('Description')).toHaveValue(
      'Users lose VPN access after 90 days.',
    );
    expect(screen.getByLabelText('Symptoms')).toHaveValue('VPN disconnects with TLS error');
    expect(screen.getByLabelText('Root cause')).toHaveValue('Client certificate expired');
    expect(screen.getByLabelText('Resolution steps')).toHaveValue(
      'Renew the client certificate from the portal.',
    );
    expect(screen.getByLabelText('Workaround')).toHaveValue('Use webmail temporarily');
    expect(screen.getByLabelText('Scope')).toHaveValue('Remote laptops');

    expect(await screen.findByText('Portal URL changed in Q4.', {}, TIMEOUT)).toBeInTheDocument();
    expect(screen.getByText('Steps miss the macOS keychain step.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Save' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Submit' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Abandon' })).toBeInTheDocument();
  });

  it('AC-013.14 saves the Draft without requiring Root cause or Resolution steps', async () => {
    const user = userEvent.setup();
    const { router, savedBodies, getSubmittedCount } = openEditor();

    const rootCause = await screen.findByLabelText('Root cause', {}, TIMEOUT);
    await user.clear(rootCause);
    const title = screen.getByLabelText('Title');
    await user.clear(title);
    await user.type(title, 'VPN certificate renewal v2');

    await user.click(screen.getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(savedBodies).toHaveLength(1);
    expect(savedBodies[0]).toMatchObject({
      title: 'VPN certificate renewal v2',
      rootCause: '',
    });
    expect(getSubmittedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);
  });

  it('AC-013.14 checks required sections on Submit and shows the Ticket as Pending review after Submit', async () => {
    const user = userEvent.setup();
    const { router, savedBodies, getSubmittedCount } = openEditor();

    const rootCause = await screen.findByLabelText('Root cause', {}, TIMEOUT);
    await user.clear(rootCause);
    await user.click(screen.getByRole('button', { name: 'Submit' }));

    expect(await screen.findByText(msg('MSG01', { field_name: 'Root cause' }))).toBeInTheDocument();
    expect(getSubmittedCount()).toBe(0);

    await user.type(rootCause, 'Updated certificate authority rotated root cert');
    await user.click(screen.getByRole('button', { name: 'Submit' }));

    expect(await screen.findByText(msg('MSG66'))).toBeInTheDocument();
    expect(savedBodies).toHaveLength(1);
    expect(getSubmittedCount()).toBe(1);
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}`));
    expect(await screen.findByText('Pending review', {}, TIMEOUT)).toBeInTheDocument();
  });

  it('AC-013.14 shows MSG06 and stays on the editor when Submit answers 409 MSG06', async () => {
    const user = userEvent.setup();
    const { router, getSubmittedCount } = openEditor();
    server.use(http.post('*/api/v1/tickets/:ticketId/submit', () => problem(409, 'MSG06')));

    await screen.findByLabelText('Root cause', {}, TIMEOUT);
    await user.click(screen.getByRole('button', { name: 'Submit' }));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(getSubmittedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);
  });

  it('AC-013.14 sends nothing when Abandon confirmation is cancelled', async () => {
    const user = userEvent.setup();
    const { router, getAbandonedCount } = openEditor();

    await user.click(await screen.findByRole('button', { name: 'Abandon' }, TIMEOUT));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(msg('MSG42'))).toBeInTheDocument();

    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(getAbandonedCount()).toBe(0);
    expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`);
  });

  it('AC-013.14 abandons the Draft after confirmation and returns to the old Ticket', async () => {
    const user = userEvent.setup();
    const { router, getAbandonedCount } = openEditor();

    await user.click(await screen.findByRole('button', { name: 'Abandon' }, TIMEOUT));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(msg('MSG42'))).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'OK' }));

    await waitFor(() => expect(getAbandonedCount()).toBe(1));
    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${OLD_ID}`));
    expect(
      await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT),
    ).toBeInTheDocument();
  });

  it('AC-013.14 shows MSG08 inline on 403 and MSG04 inline on 404', async () => {
    server.use(http.get('*/api/v1/tickets/:ticketId', () => problem(403, 'MSG08')));
    const first = renderApp(`/tickets/${DRAFT_ID}/edit`, { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG08'), {}, TIMEOUT)).toBeInTheDocument();
    first.unmount();

    server.use(http.get('*/api/v1/tickets/:ticketId', () => problem(404, 'MSG04')));
    renderApp(`/tickets/${DRAFT_ID}/edit`, { role: 'TICKET_RESOLVER' });
    expect(await screen.findByText(msg('MSG04'), {}, TIMEOUT)).toBeInTheDocument();
  });
});
