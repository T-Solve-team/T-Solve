import { act, cleanup, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ReviewTicketDetail, TicketStatus, TicketVersionSummary } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import type { Role } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const OLD_ID = '00000000-0038-4000-8000-000000000101';
const DRAFT_ID = '00000000-0038-4000-8000-000000000102';
/** ITSUP: managed by the fixture Project Manager (src/mocks/session.ts). */
const MANAGED_PROJECT = '00000000-0000-4000-8000-000000000101';
/** HRHELP: not managed by the fixture Project Manager. */
const OTHER_PROJECT = '00000000-0000-4000-8000-000000000201';
const TR_USER_ID = '00000000-0000-4000-8000-000000000004';
const OTHER_USER_ID = '00000000-0000-4000-8000-000000000099';
const TIMEOUT = { timeout: 5000 };

function makeTicket(overrides: Partial<ReviewTicketDetail> = {}): ReviewTicketDetail {
  return {
    ticketId: OLD_ID,
    sourceTicketId: 'UPD-101',
    title: 'VPN certificate renewal',
    description: 'Users lose VPN access after 90 days.',
    project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
    department: { id: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    resolvedDate: '2026-11-20',
    sourceLink: null,
    source: 'SOLUTION_FORM',
    status: 'NEEDS_UPDATE',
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
    ],
    version: 1,
    replacesTicketId: null,
    replacedByTicketId: null,
    versions: [
      {
        ticketId: OLD_ID,
        version: 1,
        status: 'NEEDS_UPDATE',
        writer: 'Phạm Quốc Bảo',
        createdAt: '2026-11-20T08:00:00Z',
      },
    ],
    ...overrides,
  };
}

/** The old Ticket (Needs update) and a newer version in `status`. */
function versionsWithNewer(status: TicketStatus): TicketVersionSummary[] {
  return [
    {
      ticketId: OLD_ID,
      version: 1,
      status: 'NEEDS_UPDATE',
      writer: 'Phạm Quốc Bảo',
      createdAt: '2026-11-20T08:00:00Z',
    },
    {
      ticketId: DRAFT_ID,
      version: 2,
      status,
      writer: 'Phạm Quốc Bảo',
      createdAt: '2026-12-08T08:00:00Z',
    },
  ];
}

function showTicket(
  overrides: Partial<ReviewTicketDetail> = {},
  options: { role?: Role; draftOverrides?: Partial<ReviewTicketDetail> } = {},
) {
  let oldTicket = makeTicket(overrides);
  const draftTicket = makeTicket({
    ticketId: DRAFT_ID,
    source: 'UPDATE',
    status: 'DRAFT',
    version: 2,
    replacesTicketId: OLD_ID,
    reports: [],
    versions: [
      {
        ticketId: OLD_ID,
        version: 1,
        status: 'UNPUBLISHED',
        writer: oldTicket.authorName,
        createdAt: '2026-11-20T08:00:00Z',
      },
      {
        ticketId: DRAFT_ID,
        version: 2,
        status: 'DRAFT',
        writer: oldTicket.authorName,
        createdAt: '2026-12-08T08:00:00Z',
      },
    ],
    ...options.draftOverrides,
  });
  const started: string[] = [];

  server.use(
    http.get('*/api/v1/tickets/:ticketId', ({ params }) => {
      if (params.ticketId === DRAFT_ID) return HttpResponse.json(draftTicket);
      return HttpResponse.json(oldTicket);
    }),
    http.post('*/api/v1/tickets/:ticketId/versions', ({ params }) => {
      started.push(String(params.ticketId));
      oldTicket = { ...oldTicket, status: 'UNPUBLISHED' };
      return HttpResponse.json({ ticketId: DRAFT_ID }, { status: 201 });
    }),
  );

  const view = renderApp(`/tickets/${OLD_ID}`, { role: options.role ?? 'TICKET_RESOLVER' });
  return { ...view, started };
}

describe('UpdateSolutionButton', () => {
  it('AC-013.13 starts Update Solution for the writer and opens the Draft editor with copied fields and old reports', async () => {
    const { router, started } = showTicket({ authorId: TR_USER_ID }, { role: 'TICKET_RESOLVER' });

    // Two clicks at the same time start one update.
    const button = await screen.findByRole('button', { name: 'Update Solution' }, TIMEOUT);
    act(() => {
      button.click();
      button.click();
    });

    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${DRAFT_ID}/edit`));
    expect(started).toEqual([OLD_ID]);
    expect(await screen.findByLabelText('Title', {}, TIMEOUT)).toHaveValue(
      'VPN certificate renewal',
    );
    expect(screen.getByLabelText('Root cause')).toHaveValue('Client certificate expired');
    expect(screen.getByLabelText('Resolution steps')).toHaveValue(
      'Renew the client certificate from the portal.',
    );
    expect(await screen.findByText('Portal URL changed in Q4.', {}, TIMEOUT)).toBeInTheDocument();
  });

  it('AC-013.13 shows Update Solution to the Account the update is assigned to (D47) when the newer version was Rejected', async () => {
    showTicket(
      {
        authorId: OTHER_USER_ID,
        updateAssigneeId: TR_USER_ID,
        versions: versionsWithNewer('REJECTED'),
      },
      { role: 'TICKET_RESOLVER' },
    );

    expect(
      await screen.findByRole('button', { name: 'Update Solution' }, TIMEOUT),
    ).toBeInTheDocument();
  });

  it('AC-013.13 hides Update Solution for every open new version status', async () => {
    const open: TicketStatus[] = ['DRAFT', 'PENDING_REVIEW', 'CHANGES_REQUESTED', 'EXPIRED'];
    for (const newer of open) {
      showTicket(
        { authorId: TR_USER_ID, versions: versionsWithNewer(newer) },
        { role: 'TICKET_RESOLVER' },
      );
      await screen.findByText('Client certificate expired', {}, TIMEOUT);
      expect(screen.queryByRole('button', { name: 'Update Solution' })).not.toBeInTheDocument();
      cleanup();
    }
  });

  it('AC-013.13 hides Update Solution for every status except Needs update', async () => {
    const hidden: TicketStatus[] = [
      'PUBLISHED',
      'UNPUBLISHED',
      'PENDING_REVIEW',
      'REJECTED',
      'DRAFT',
      'CHANGES_REQUESTED',
      'EXPIRED',
    ];
    for (const status of hidden) {
      showTicket({ status, authorId: TR_USER_ID }, { role: 'TICKET_RESOLVER' });
      await screen.findByText('Client certificate expired', {}, TIMEOUT);
      expect(screen.queryByRole('button', { name: 'Update Solution' })).not.toBeInTheDocument();
      cleanup();
    }
  });

  it.each<[string, Partial<ReviewTicketDetail>, Role]>([
    ['a Ticket Resolver who is not the writer', { authorId: OTHER_USER_ID }, 'TICKET_RESOLVER'],
    [
      'a Project Manager of another Project who is not the writer',
      { authorId: OTHER_USER_ID, project: { projectId: OTHER_PROJECT, name: 'HRHELP' } },
      'PROJECT_MANAGER',
    ],
  ])('AC-013.13 hides Update Solution from %s', async (_label, overrides, role) => {
    showTicket(overrides, { role });
    await screen.findByText('Client certificate expired', {}, TIMEOUT);
    expect(screen.queryByRole('button', { name: 'Update Solution' })).not.toBeInTheDocument();
  });

  it('AC-013.13 shows Update Solution to the Project Manager of the Ticket Project, stays quiet on 401, and shows the error and reloads Ticket Detail when rejected', async () => {
    const user = userEvent.setup();
    let status: TicketStatus = 'NEEDS_UPDATE';
    let calls = 0;
    server.use(
      http.get('*/api/v1/tickets/:ticketId', () =>
        HttpResponse.json(makeTicket({ authorId: OTHER_USER_ID, status })),
      ),
      http.post('*/api/v1/tickets/:ticketId/versions', () => {
        calls += 1;
        if (calls === 1) return problem(401, 'MSG07');
        status = 'UNPUBLISHED';
        return problem(409, 'MSG06');
      }),
    );

    renderApp(`/tickets/${OLD_ID}`, { role: 'PROJECT_MANAGER' });
    const button = await screen.findByRole('button', { name: 'Update Solution' }, TIMEOUT);
    const toasts = () => document.querySelectorAll('.ant-message-notice').length;
    const toastsBefore = toasts();
    await user.click(button);
    await waitFor(() => expect(calls).toBe(1));
    // A 401 is left to the session handler: the button adds no message toast.
    await waitFor(() => expect(button).toBeEnabled());
    expect(toasts()).toBe(toastsBefore);

    await user.click(button);
    await waitFor(() => expect(calls).toBe(2));

    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: 'Update Solution' })).not.toBeInTheDocument(),
    );
  });
});
