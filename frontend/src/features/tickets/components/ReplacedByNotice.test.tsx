import { screen, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import type { TicketStatus } from '@/shared/api';
import { renderApp } from '@/test/render';

const V1_ID = '00000000-0037-4000-8000-000000000101';
const V2_ID = '00000000-0037-4000-8000-000000000102';
/** ITSUP: a Project the fixture Project Manager manages (src/mocks/session.ts). */
const MANAGED_PROJECT = '00000000-0000-4000-8000-000000000101';
const TIMEOUT = { timeout: 5000 };

function mockDetail(options: {
  status: TicketStatus;
  replacedByTicketId: string | null;
  withoutVersions?: boolean;
}) {
  server.use(
    http.get('*/api/v1/tickets/:ticketId', ({ params }) => {
      const id = String(params.ticketId);
      if (id === V2_ID) {
        return HttpResponse.json({
          ticketId: V2_ID,
          sourceTicketId: 'VER-101',
          title: 'Login restored',
          description: 'Description',
          project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
          department: { id: MANAGED_PROJECT, name: 'IT Support' },
          source: 'UPDATE',
          status: 'PUBLISHED',
          authorId: null,
          authorName: 'Lan Manager',
          resolvedDate: '2026-12-01',
          sourceLink: null,
          reviewDueDate: null,
          solution: {
            symptoms: 'Login failed',
            rootCause: 'Expired signing key',
            resolutionSteps: 'Rotate signing key',
            workaround: null,
            scope: null,
          },
          evidence: [],
          lastReviewComment: null,
          canDecide: false,
          version: 2,
          replacesTicketId: V1_ID,
          replacedByTicketId: null,
          versions: [
            {
              ticketId: V1_ID,
              version: 1,
              status: options.status,
              writer: 'Alice Writer',
              createdAt: '2026-11-01T08:00:00Z',
            },
            {
              ticketId: V2_ID,
              version: 2,
              status: 'PUBLISHED',
              writer: 'Lan Manager',
              createdAt: '2026-12-01T08:00:00Z',
            },
          ],
        });
      }
      return HttpResponse.json({
        ticketId: V1_ID,
        sourceTicketId: 'VER-101',
        title: 'Login restored',
        description: 'Description',
        project: { projectId: MANAGED_PROJECT, name: 'ITSUP' },
        department: { id: MANAGED_PROJECT, name: 'IT Support' },
        source: 'SOLUTION_FORM',
        status: options.status,
        authorId: null,
        authorName: 'Alice Writer',
        resolvedDate: '2026-11-01',
        sourceLink: null,
        reviewDueDate: null,
        solution: {
          symptoms: 'Login failed',
          rootCause: 'Token expired',
          resolutionSteps: 'Refresh token',
          workaround: null,
          scope: null,
        },
        evidence: [],
        lastReviewComment: null,
        canDecide: false,
        version: 1,
        replacesTicketId: null,
        replacedByTicketId: options.replacedByTicketId,
        versions: options.withoutVersions
          ? undefined
          : [
              {
                ticketId: V1_ID,
                version: 1,
                status: options.status,
                writer: 'Alice Writer',
                createdAt: '2026-11-01T08:00:00Z',
              },
              {
                ticketId: V2_ID,
                version: 2,
                status: 'PUBLISHED',
                writer: 'Lan Manager',
                createdAt: '2026-12-01T08:00:00Z',
              },
            ],
      });
    }),
  );
}

describe('ReplacedByNotice', () => {
  it('AC-013.16 shows "Replaced by version N" with a link and hides Re-publish', async () => {
    mockDetail({ status: 'UNPUBLISHED', replacedByTicketId: V2_ID });
    renderApp(`/tickets/${V1_ID}`, { role: 'PROJECT_MANAGER' });

    const link = await screen.findByRole('link', { name: 'Replaced by version 2' }, TIMEOUT);
    expect(link).toHaveAttribute('href', `/tickets/${V2_ID}`);
    const alert = link.closest('[role="alert"]');
    expect(alert).toBeInstanceOf(HTMLElement);
    if (alert instanceof HTMLElement) {
      expect(
        within(alert).getByRole('link', { name: 'Replaced by version 2' }),
      ).toBeInTheDocument();
    }
    expect(screen.queryByRole('button', { name: 'Re-publish' })).not.toBeInTheDocument();
  });

  it('AC-013.16 words the notice "a newer version" when the version list is not available', async () => {
    mockDetail({ status: 'UNPUBLISHED', replacedByTicketId: V2_ID, withoutVersions: true });
    renderApp(`/tickets/${V1_ID}`, { role: 'PROJECT_MANAGER' });

    const link = await screen.findByRole('link', { name: 'Replaced by a newer version' }, TIMEOUT);
    expect(link).toHaveAttribute('href', `/tickets/${V2_ID}`);
  });

  it('AC-013.16 shows no notice and keeps Re-publish when no newer version replaces the Ticket', async () => {
    mockDetail({ status: 'UNPUBLISHED', replacedByTicketId: null });
    renderApp(`/tickets/${V1_ID}`, { role: 'PROJECT_MANAGER' });

    expect(await screen.findByRole('button', { name: 'Re-publish' }, TIMEOUT)).toBeInTheDocument();
    expect(screen.queryByText(/Replaced by version/)).not.toBeInTheDocument();
  });
});
