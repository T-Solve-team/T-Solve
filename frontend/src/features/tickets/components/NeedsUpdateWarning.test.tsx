import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { TicketReport, TicketStatus } from '@/shared/api';
import { formatDateTime } from '@/shared/lib';
import { renderApp } from '@/test/render';

const ticketId = '00000000-0000-4000-8000-000000000545';
const PROJECT_ID = '00000000-0000-4000-8000-000000000101';
const TIMEOUT = { timeout: 5000 };

function showTicket(status: TicketStatus, reports: TicketReport[] = []) {
  server.use(
    http.get('*/api/v1/tickets/:ticketId', () =>
      HttpResponse.json({
        ticketId,
        sourceTicketId: 'UPD-545',
        title: 'Login restored',
        description: 'Description',
        project: { projectId: PROJECT_ID, name: 'ITSUP' },
        department: { id: PROJECT_ID, name: 'IT Support' },
        source: 'SOLUTION_FORM',
        status,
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
        reports,
      }),
    ),
  );
  renderApp(`/tickets/${ticketId}`, { role: 'TICKET_RESOLVER' });
}

describe('NeedsUpdateWarning', () => {
  it('AC-012.6 shows the warning and every report when the Ticket is in Needs update', async () => {
    const reportedAt = '2026-12-08T03:30:00Z';
    showTicket('NEEDS_UPDATE', [
      {
        reporter: 'Minh Resolver',
        reportedAt,
        reason: 'Steps no longer match v2.4 <script>alert(1)</script>',
      },
      {
        reporter: 'Lan Manager',
        reportedAt: '2026-12-07T10:00:00Z',
        reason: 'Workaround removed in latest release',
      },
    ]);

    const warning = await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT);
    const alert = warning.closest('[role="alert"]');
    expect(alert).toBeInstanceOf(HTMLElement);
    if (!(alert instanceof HTMLElement)) return;

    expect(within(alert).getByText(/Minh Resolver/)).toBeInTheDocument();
    expect(within(alert).getByText(new RegExp(formatDateTime(reportedAt)))).toBeInTheDocument();
    expect(
      within(alert).getByText('Steps no longer match v2.4 <script>alert(1)</script>'),
    ).toBeInTheDocument();
    expect(within(alert).getByText(/Lan Manager/)).toBeInTheDocument();
    expect(within(alert).getByText('Workaround removed in latest release')).toBeInTheDocument();
  });

  it('AC-012.6 shows the warning even when a Needs update Ticket has no user reports', async () => {
    showTicket('NEEDS_UPDATE', []);

    expect(
      await screen.findByText('This Solution may be outdated or wrong', {}, TIMEOUT),
    ).toBeInTheDocument();
  });

  it.each<TicketStatus>(['PUBLISHED', 'UNPUBLISHED', 'PENDING_REVIEW', 'REJECTED'])(
    'AC-012.6 hides the warning when status is %s',
    async (status) => {
      showTicket(status, [
        {
          reporter: 'Minh Resolver',
          reportedAt: '2026-12-08T03:30:00Z',
          reason: 'Old report',
        },
      ]);

      await screen.findByText('Refresh token', {}, TIMEOUT);
      expect(screen.queryByText('This Solution may be outdated or wrong')).not.toBeInTheDocument();
    },
  );
});
