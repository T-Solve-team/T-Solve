import { cleanup, screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { MOCK_USERS } from '@/mocks/session';
import type { ReviewQueueItem, ReviewTicketDetail, TicketStatus } from '@/shared/api';
import { getGetReviewQueueMockHandler } from '@/shared/api/generated/review/review.msw';
import { renderApp } from '@/test/render';

const ticketId = '00000000-0000-4000-8000-000000000670';

/** 05/10/2026 01:00 in Vietnam, while the UTC day is still 04/10. */
const NOW = '2026-10-04T18:00:00Z';

/** Review due dates as the API sends them: the start of the day. */
const YESTERDAY = '2026-10-04T00:00:00+07:00';
const TODAY = '2026-10-05T00:00:00+07:00';
const TOMORROW = '2026-10-06T00:00:00+07:00';

function queueRow(sourceTicketId: string, reviewDueDate: string, index: number): ReviewQueueItem {
  return {
    ticketId: `00000000-0000-4000-8000-00000000067${index}`,
    sourceTicketId,
    title: `Ticket ${sourceTicketId}`,
    project: { projectId: ticketId, name: 'ITSUP' },
    source: 'SOLUTION_FORM',
    authorName: 'Ticket writer',
    enteredQueueAt: null,
    reviewDueDate,
  };
}

/** The Review Queue with one row per `[Ticket ID, review due date]`; resolves once the rows are shown. */
async function openQueue(...dueDates: [string, string][]) {
  const content = dueDates.map(([id, due], index) => queueRow(id, due, index));
  server.use(
    getGetReviewQueueMockHandler({
      content,
      page: { size: 20, number: 0, totalElements: content.length, totalPages: 1 },
    }),
  );
  renderApp('/review', { role: 'PROJECT_MANAGER' });
  await screen.findByRole('link', { name: content[0]?.sourceTicketId }, { timeout: 5000 });
}

/** The "Review due" cell of a Review Queue row. */
function dueCell(sourceTicketId: string): HTMLElement {
  const column = within(screen.getByRole('table'))
    .getAllByRole('columnheader')
    .findIndex((header) => header.textContent === 'Review due');
  const row = screen.getByRole('link', { name: sourceTicketId }).closest('tr');
  const cell = row && within(row).getAllByRole('cell')[column];
  if (!cell) throw new Error(`No Review due cell for ${sourceTicketId}`);
  return cell;
}

/** Ticket Detail of a ticket; resolves once the ticket is shown. */
async function openDetail(overrides: Partial<ReviewTicketDetail> = {}) {
  const ticket = {
    ticketId,
    sourceTicketId: 'DETAIL-670',
    title: 'Login restored',
    description: 'Ticket description',
    project: { projectId: ticketId, name: 'DETAIL' },
    department: { id: ticketId, name: 'Customer Support' },
    source: 'SOLUTION_FORM',
    status: 'PENDING_REVIEW',
    authorId: null,
    authorName: 'Ticket writer',
    resolvedDate: '2026-09-14',
    sourceLink: null,
    reviewDueDate: TODAY,
    solution: { symptoms: 'Login failed', rootCause: 'Token', resolutionSteps: 'Refresh token' },
    evidence: [],
    lastReviewComment: null,
    useCount: 0,
    canDecide: false,
    ...overrides,
  };
  server.use(http.get('*/api/v1/tickets/:ticketId', () => HttpResponse.json(ticket)));
  renderApp(`/tickets/${ticketId}`, { role: 'TICKET_RESOLVER' });
  await screen.findByText('Resolved date', {}, { timeout: 5000 });
}

/** The "Review due date" row of Ticket Detail. */
function dueRow(): HTMLElement {
  const row = screen.getByText('Review due date').closest('tr');
  if (!row) throw new Error('No "Review due date" row');
  return row;
}

describe('Review due date: the "Due today" tag and the date without a time', () => {
  // Load the lazy page module once, so no test's 5 s wait also covers the module load (BUG-004).
  beforeAll(async () => {
    await import('./ReviewPage');
  });

  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(NOW);
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllEnvs();
  });

  it('AC-001.9 the Review Queue tags only the ticket due today', async () => {
    await openQueue(['DUE-0410', YESTERDAY], ['DUE-0510', TODAY], ['DUE-0610', TOMORROW]);

    expect(within(dueCell('DUE-0510')).getByText('Due today')).toBeInTheDocument();
    expect(screen.getAllByText('Due today')).toHaveLength(1);
  });

  it('AC-001.10 the Review Queue shows the review due date without a time', async () => {
    await openQueue(['DUE-0410', YESTERDAY], ['DUE-0610', TOMORROW]);

    expect(dueCell('DUE-0410').textContent).toBe('04/10/2026');
    expect(dueCell('DUE-0610').textContent).toBe('06/10/2026');
  });

  it('AC-001.9 Ticket Detail tags a ticket due today beside "Review due date"', async () => {
    await openDetail();

    expect(within(dueRow()).getByText('Due today')).toBeInTheDocument();
  });

  it.each([
    ['yesterday', YESTERDAY, '04/10/2026'],
    ['tomorrow', TOMORROW, '06/10/2026'],
  ])(
    'AC-001.9 Ticket Detail shows no tag for a ticket due %s',
    async (_day, reviewDueDate, shown) => {
      await openDetail({ reviewDueDate });

      expect(within(dueRow()).getByText(shown)).toBeInTheDocument();
      expect(screen.queryByText('Due today')).not.toBeInTheDocument();
    },
  );

  it('AC-001.10 Ticket Detail shows the review due date without a time', async () => {
    await openDetail({ reviewDueDate: TOMORROW });

    expect(within(dueRow()).getByText('06/10/2026')).toBeInTheDocument();
    expect(dueRow()).not.toHaveTextContent(/\d{2}:\d{2}/);
  });

  it("edge 1 a browser behind the Workspace still tags the Workspace's today", async () => {
    vi.stubEnv('TZ', 'America/Los_Angeles');
    expect(new Date().getDate()).toBe(4); // the browser is still on 04/10
    await openQueue(['DUE-0410', YESTERDAY], ['DUE-0510', TODAY]);

    expect(within(dueCell('DUE-0510')).getByText('Due today')).toBeInTheDocument();
    expect(dueCell('DUE-0510')).toHaveTextContent('05/10/2026');
    expect(within(dueCell('DUE-0410')).queryByText('Due today')).not.toBeInTheDocument();
  });

  it('edge 2 today follows `session.timeZone`, the due day stays the printed date', async () => {
    // Still 04/10 in Pago Pago (UTC-11), already 05/10 in Vietnam.
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.pm, timeZone: 'Pacific/Pago_Pago' }),
      ),
    );
    await openQueue(['DUE-0410', YESTERDAY], ['DUE-0510', TODAY]);

    expect(within(dueCell('DUE-0510')).queryByText('Due today')).not.toBeInTheDocument();
    expect(within(dueCell('DUE-0410')).getByText('Due today')).toBeInTheDocument();
    expect(dueCell('DUE-0410')).toHaveTextContent('04/10/2026');
  });

  it('AC-001.9 Ticket Detail: today follows `session.timeZone`', async () => {
    // Still 04/10 in Pago Pago (UTC-11), already 05/10 in Vietnam.
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.tr, timeZone: 'Pacific/Pago_Pago' }),
      ),
    );
    await openDetail({ reviewDueDate: YESTERDAY });

    expect(within(dueRow()).getByText('04/10/2026')).toBeInTheDocument();
    expect(within(dueRow()).getByText('Due today')).toBeInTheDocument();
  });

  it('AC-001.9 the Review Queue behind UTC+7 does not tag the day before the printed date', async () => {
    // Asia/Kolkata (UTC+5:30): 23:30 on 04/10, then 11:30 on 05/10.
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.pm, timeZone: 'Asia/Kolkata' }),
      ),
    );
    await openQueue(['DUE-0510', TODAY]);
    expect(dueCell('DUE-0510')).toHaveTextContent('05/10/2026');
    expect(within(dueCell('DUE-0510')).queryByText('Due today')).not.toBeInTheDocument();
    cleanup();

    vi.setSystemTime('2026-10-05T06:00:00Z');
    await openQueue(['DUE-0510', TODAY]);
    expect(within(dueCell('DUE-0510')).getByText('Due today')).toBeInTheDocument();
  });

  it('AC-001.9 Ticket Detail behind UTC+7 shows no tag the day before the printed date', async () => {
    // Still 04/10 in Pago Pago (UTC-11), the printed date is 05/10.
    server.use(
      http.get('*/api/v1/me', () =>
        HttpResponse.json({ ...MOCK_USERS.tr, timeZone: 'Pacific/Pago_Pago' }),
      ),
    );
    await openDetail({ reviewDueDate: TODAY });

    expect(within(dueRow()).getByText('05/10/2026')).toBeInTheDocument();
    expect(screen.queryByText('Due today')).not.toBeInTheDocument();
  });

  it("edge 3 the tag turns at midnight in the Workspace's zone", async () => {
    const rows: [string, string][] = [
      ['DUE-0410', YESTERDAY],
      ['DUE-0510', TODAY],
    ];
    vi.setSystemTime('2026-10-04T16:59:00Z'); // 23:59 on 04/10 in Vietnam
    await openQueue(...rows);
    expect(within(dueCell('DUE-0410')).getByText('Due today')).toBeInTheDocument();
    expect(within(dueCell('DUE-0510')).queryByText('Due today')).not.toBeInTheDocument();
    cleanup();

    vi.setSystemTime('2026-10-04T17:00:00Z'); // 00:00 on 05/10 in Vietnam
    await openQueue(...rows);
    expect(within(dueCell('DUE-0510')).getByText('Due today')).toBeInTheDocument();
    expect(within(dueCell('DUE-0410')).queryByText('Due today')).not.toBeInTheDocument();
  });

  it('edge 4 no tag without a review due date', async () => {
    await openQueue(['DUE-NONE', ''], ['DUE-0510', TODAY]);
    expect(within(dueCell('DUE-0510')).getByText('Due today')).toBeInTheDocument();
    expect(within(dueCell('DUE-NONE')).queryByText('Due today')).not.toBeInTheDocument();
    cleanup();

    await openDetail({ reviewDueDate: null });
    expect(dueRow()).toHaveTextContent('—');
    expect(screen.queryByText('Due today')).not.toBeInTheDocument();
  });

  it('edge 5 Ticket Detail shows the tag in no status but Pending review', async () => {
    await openDetail();
    expect(within(dueRow()).getByText('Due today')).toBeInTheDocument();
    cleanup();

    const others: TicketStatus[] = [
      'DRAFT',
      'CHANGES_REQUESTED',
      'PUBLISHED',
      'NEEDS_UPDATE',
      'REJECTED',
      'UNPUBLISHED',
      'EXPIRED',
    ];
    for (const status of others) {
      await openDetail({ status });
      expect(screen.queryByText('Due today'), status).not.toBeInTheDocument();
      cleanup();
    }
  });
});
