import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { ReviewTicketDetail } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const OLD_ID = '00000000-0043-4000-8000-000000000101';
const VERSION_ID = '00000000-0043-4000-8000-000000000102';
const MANAGED_PROJECT = '00000000-0000-4000-8000-000000000101';
const TR_USER_ID = '00000000-0000-4000-8000-000000000004';
const OTHER_USER_ID = '00000000-0000-4000-8000-000000000099';
const TIMEOUT = { timeout: 5000 };
const BANNER = msg('MSG64', { manager_name: 'Lan Manager', comment: 'Add the keychain step' });

function makeVersion(overrides: Partial<ReviewTicketDetail> = {}): ReviewTicketDetail {
  return {
    ticketId: VERSION_ID,
    sourceTicketId: 'UPD-301',
    title: 'VPN certificate renewal',
    description: 'Users lose VPN access after 90 days.',
    project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
    department: { id: '00000000-0000-4000-8000-0000000000d1', name: 'IT' },
    resolvedDate: '2026-11-20',
    sourceLink: null,
    source: 'UPDATE',
    status: 'CHANGES_REQUESTED',
    solutionScope: 'DEPARTMENT',
    authorId: TR_USER_ID,
    authorName: 'Phạm Quốc Bảo',
    reviewDueDate: null,
    solution: {
      symptoms: null,
      rootCause: 'Client certificate expired',
      resolutionSteps: 'Renew the client certificate from the portal.',
      workaround: null,
      scope: null,
    },
    evidence: [],
    lastReviewComment: 'Add the keychain step',
    lastReviewerName: 'Lan Manager',
    useCount: 0,
    canDecide: false,
    reports: [],
    version: 2,
    replacesTicketId: OLD_ID,
    replacedByTicketId: null,
    versions: [],
    ...overrides,
  };
}

function openDetail(overrides: Partial<ReviewTicketDetail> = {}) {
  const version = makeVersion(overrides);
  server.use(http.get('*/api/v1/tickets/:ticketId', () => HttpResponse.json(version)));
  return renderApp(`/tickets/${VERSION_ID}`, { role: 'TICKET_RESOLVER' });
}

describe('ResubmitVersionButton', () => {
  it('AC-013.18 shows the writer of a version in Changes requested MSG64 with the Project Manager and comment, and opens the editor', async () => {
    const user = userEvent.setup();
    const { router } = openDetail();

    expect(await screen.findByText(BANNER, {}, TIMEOUT)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Edit and resubmit' }));

    await waitFor(() => expect(router.state.location.pathname).toBe(`/tickets/${VERSION_ID}/edit`));
  });

  it.each([
    ['another writer', { authorId: OTHER_USER_ID }],
    ['a Solution Form ticket', { source: 'SOLUTION_FORM' }],
    ['a Draft', { status: 'DRAFT', lastReviewComment: null, lastReviewerName: null }],
    ['a version in Pending review', { status: 'PENDING_REVIEW' }],
  ] as const)('AC-013.18 shows nothing for %s', async (_case, overrides) => {
    openDetail(overrides);

    expect(await screen.findByText('UPD-301', { exact: false }, TIMEOUT)).toBeInTheDocument();
    expect(screen.queryByText(BANNER)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Edit and resubmit' })).not.toBeInTheDocument();
  });
});
