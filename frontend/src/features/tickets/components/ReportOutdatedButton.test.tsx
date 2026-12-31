import { act, cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { TicketReport, TicketStatus } from '@/shared/api';
import { problem } from '@/shared/api/mocks';
import type { Role } from '@/shared/auth';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const ticketId = '00000000-0000-4000-8000-000000000546';
const PROJECT_ID = '00000000-0000-4000-8000-000000000101';
const TIMEOUT = { timeout: 5000 };

function showTicket(
  status: TicketStatus,
  options: {
    role?: Role;
    nextStatus?: TicketStatus;
    reports?: TicketReport[];
    /** The report request waits for this promise, so a test can act while it is pending. */
    hold?: Promise<void>;
  } = {},
) {
  let currentStatus = status;
  let currentReports: TicketReport[] = options.reports ?? [];
  const sent: { url: string; body: unknown }[] = [];

  server.use(
    http.get('*/api/v1/tickets/:ticketId', () =>
      HttpResponse.json({
        ticketId,
        sourceTicketId: 'RPT-546',
        title: 'Login restored',
        description: 'Description',
        project: { projectId: PROJECT_ID, name: 'ITSUP' },
        department: { id: PROJECT_ID, name: 'IT Support' },
        source: 'SOLUTION_FORM',
        status: currentStatus,
        authorId: null,
        authorName: 'Ticket writer',
        resolvedDate: '2026-12-01',
        sourceLink: null,
        reviewDueDate: null,
        solution: {
          symptoms: 'Login failed',
          rootCause: 'Token',
          resolutionSteps: 'Refresh token',
        },
        evidence: [],
        lastReviewComment: null,
        canDecide: false,
        reports: currentReports,
      }),
    ),
    http.post('*/api/v1/tickets/:ticketId/reports', async ({ request }) => {
      const body = (await request.json()) as { reason: string };
      sent.push({ url: new URL(request.url).pathname, body });
      await options.hold;
      currentStatus = options.nextStatus ?? 'NEEDS_UPDATE';
      currentReports = [
        {
          reporter: 'Minh Resolver',
          reportedAt: '2026-12-08T04:00:00Z',
          reason: body.reason,
        },
      ];
      return new HttpResponse(null, { status: 201 });
    }),
  );

  renderApp(`/tickets/${ticketId}`, { role: options.role ?? 'TICKET_RESOLVER' });
  return sent;
}

describe('ReportOutdatedButton', () => {
  it('AC-012.7 sends nothing when cancelled, then validates the reason, sends the report and shows the Ticket in Needs update', async () => {
    const user = userEvent.setup();
    let releaseReport = () => {};
    const hold = new Promise<void>((resolve) => {
      releaseReport = resolve;
    });
    const sent = showTicket('PUBLISHED', { hold });

    await user.click(
      await screen.findByRole('button', { name: 'Report outdated or wrong' }, TIMEOUT),
    );
    const cancelled = await screen.findByRole('dialog', { name: 'Report Outdated or Wrong' });
    await user.type(within(cancelled).getByRole('textbox', { name: 'Reason' }), 'Draft reason');
    await user.click(within(cancelled).getByRole('button', { name: 'Cancel' }));
    expect(sent).toEqual([]);
    expect(screen.getByRole('button', { name: 'Report outdated or wrong' })).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Report outdated or wrong' }));
    const dialog = await screen.findByRole('dialog');
    // antd keeps the closing dialog (and its text) in the DOM under jsdom (no motion end).
    await user.clear(within(dialog).getByRole('textbox', { name: 'Reason' }));

    await user.click(within(dialog).getByRole('button', { name: 'Send' }));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Reason' })),
    ).toBeInTheDocument();
    expect(sent).toEqual([]);

    await user.type(within(dialog).getByRole('textbox', { name: 'Reason' }), 'API changed in v3');
    // Two clicks at the same time send one report.
    const sendNow = within(dialog).getByRole('button', { name: 'Send' });
    act(() => {
      sendNow.click();
      sendNow.click();
    });

    // While the report is pending, Cancel and Escape leave the dialog open (antd ignores them).
    await waitFor(() => expect(sent).toHaveLength(1));
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    fireEvent.keyDown(document.body, { key: 'Escape', code: 'Escape', keyCode: 27 });
    expect(dialog).not.toHaveClass('ant-zoom-leave');
    releaseReport();
    expect(within(dialog).getByRole('textbox', { name: 'Reason' })).toHaveValue(
      'API changed in v3',
    );

    expect(
      await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT),
    ).toBeInTheDocument();
    expect(screen.getByText('API changed in v3')).toBeInTheDocument();
    expect(sent).toEqual([
      { url: `/api/v1/tickets/${ticketId}/reports`, body: { reason: 'API changed in v3' } },
    ]);
    await waitFor(() =>
      expect(
        screen.queryByRole('button', { name: 'Report outdated or wrong' }),
      ).not.toBeInTheDocument(),
    );
  });

  it('AC-012.7 keeps the dialog open on a field error or 401, and shows the error message and reloads Ticket Detail when rejected', async () => {
    const user = userEvent.setup();
    showTicket('PUBLISHED');
    await screen.findByRole('button', { name: 'Report outdated or wrong' }, TIMEOUT);

    let status: TicketStatus = 'PUBLISHED';
    const answers = [
      () =>
        problem(400, 'MSG01', {
          fieldErrors: [{ field: 'reason', code: 'MSG01', params: { field_name: 'Reason' } }],
        }),
      () => problem(401, 'MSG07'),
      () => {
        status = 'NEEDS_UPDATE';
        return problem(409, 'MSG06');
      },
    ];
    let calls = 0;
    server.use(
      http.post('*/api/v1/tickets/:ticketId/reports', () => {
        const answer = answers[calls];
        calls += 1;
        return answer?.();
      }),
      http.get('*/api/v1/tickets/:ticketId', () =>
        HttpResponse.json({
          ticketId,
          sourceTicketId: 'RPT-546',
          title: 'Login restored',
          description: 'Description',
          project: { projectId: PROJECT_ID, name: 'ITSUP' },
          department: { id: PROJECT_ID, name: 'IT Support' },
          source: 'SOLUTION_FORM',
          status,
          authorId: null,
          authorName: 'Ticket writer',
          resolvedDate: null,
          sourceLink: null,
          reviewDueDate: null,
          solution: {
            symptoms: 'Login failed',
            rootCause: 'Token',
            resolutionSteps: 'Refresh token',
          },
          evidence: [],
          lastReviewComment: null,
          canDecide: false,
          reports: [],
        }),
      ),
    );

    await user.click(screen.getByRole('button', { name: 'Report outdated or wrong' }));
    const dialog = await screen.findByRole('dialog');
    await user.type(within(dialog).getByRole('textbox', { name: 'Reason' }), 'Already stale');
    const send = within(dialog).getByRole('button', { name: 'Send' });

    await user.click(send);
    await waitFor(() => expect(calls).toBe(1));
    expect(
      await within(dialog).findByText(msg('MSG01', { field_name: 'Reason' })),
    ).toBeInTheDocument();
    await waitFor(() => expect(send).toBeEnabled());

    // A 401 is left to the session handler: the dialog adds no message toast, the dialog stays.
    const toasts = () => document.querySelectorAll('.ant-message-notice').length;
    const toastsBefore = toasts();
    await user.click(send);
    await waitFor(() => expect(calls).toBe(2));
    await waitFor(() => expect(send).toBeEnabled());
    expect(toasts()).toBe(toastsBefore);

    await user.click(send);
    await waitFor(() => expect(calls).toBe(3));
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();
    expect(
      await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Report outdated or wrong' }),
    ).not.toBeInTheDocument();
  });

  it('AC-012.7 hides the button for every status except Published', async () => {
    const hidden: TicketStatus[] = [
      'NEEDS_UPDATE',
      'UNPUBLISHED',
      'PENDING_REVIEW',
      'REJECTED',
      'DRAFT',
      'CHANGES_REQUESTED',
      'EXPIRED',
    ];
    for (const status of hidden) {
      showTicket(status);
      await screen.findByText('Refresh token', {}, TIMEOUT);
      expect(
        screen.queryByRole('button', { name: 'Report outdated or wrong' }),
      ).not.toBeInTheDocument();
      cleanup();
    }
  });
});
