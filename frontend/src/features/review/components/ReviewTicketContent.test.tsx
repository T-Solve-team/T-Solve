import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import type { ReviewTicketDetail } from '@/shared/api';
import { msg } from '@/shared/messages';
import { seedReviewTickets, ticketUuid } from '../mocks/data';
import { ReviewTicketContent } from './ReviewTicketContent';

function ticket(changes: Partial<ReviewTicketDetail>): ReviewTicketDetail {
  const seed = seedReviewTickets()[0];
  if (!seed) throw new Error('Missing fixture');
  return { ...seed, status: 'PENDING_REVIEW', ...changes };
}

const evidence = (urls: string[], sizes: number[] = []) =>
  urls.map((url, i) => ({
    id: ticketUuid(800 + i),
    filename: `<script>file${i}</script>`,
    sizeBytes: sizes[i] ?? 128,
    url,
  }));

describe('ReviewTicketContent', () => {
  it('AC-006.1 AC-006.5 AC-006.4 AC-016.6 shows the Ticket, Solution and Evidence as text, with only safe references and readable sizes (BUG-091, BUG-096)', () => {
    const { rerender } = render(
      <MemoryRouter>
        <ReviewTicketContent
          ticket={ticket({
            source: 'UPDATE',
            version: 3,
            replacesTicketId: ticketUuid(101),
            versions: [
              {
                ticketId: ticketUuid(101),
                version: 1,
                status: 'NEEDS_UPDATE',
                writer: null,
                createdAt: '2026-11-12T00:00:00Z',
              },
              {
                ticketId: ticketUuid(102),
                version: 2,
                status: 'REJECTED',
                writer: null,
                createdAt: '2026-11-14T00:00:00Z',
              },
            ],
            sourceLink: 'https://jira.example.com/browse/ITSUP-1031',
            department: null,
            resolvedDate: null,
            solutionScope: 'COMPANY',
            reviewDueDate: null,
            solution: {
              symptoms: null,
              rootCause: 'Cause',
              resolutionSteps: 'Steps',
              workaround: null,
              scope: null,
            },
            evidence: evidence(
              [
                '/api/evidence/a',
                'https://example.com/a',
                'javascript:alert(1)',
                '//evil.test/a',
                'data:text/html,test',
                ' https://example.com/padded',
                'http://[',
              ],
              [1048576, 2048, 500],
            ),
          })}
        />
      </MemoryRouter>,
    );
    expect(screen.getByText('v3')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Replaces v1' })).toBeInTheDocument();
    expect(screen.getByText('Version 3')).toBeInTheDocument();
    expect(screen.getByText('Whole company')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'https://jira.example.com/browse/ITSUP-1031' }),
    ).toHaveAttribute('href', 'https://jira.example.com/browse/ITSUP-1031');
    expect(screen.getByRole('link', { name: '<script>file0</script>' })).toHaveAttribute(
      'href',
      '/api/evidence/a',
    );
    expect(screen.getByRole('link', { name: '<script>file1</script>' })).toHaveAttribute(
      'rel',
      'noopener noreferrer',
    );
    for (const i of [2, 3, 4, 5, 6]) {
      expect(screen.getByText(`<script>file${i}</script>`)).toBeInTheDocument();
      expect(
        screen.queryByRole('link', { name: `<script>file${i}</script>` }),
      ).not.toBeInTheDocument();
    }
    expect(screen.getByText('(1 MB)')).toBeInTheDocument();
    expect(screen.getByText('(2 KB)')).toBeInTheDocument();
    expect(screen.getByText('(500 B)')).toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <ReviewTicketContent
          ticket={ticket({
            source: 'CSV',
            status: 'PUBLISHED',
            version: undefined,
            sourceLink: 'ftp://files.example.com/a',
            solutionScope: 'PROJECT',
            lastReviewComment: 'Please clarify.',
            evidence: [],
          })}
          renderSolutionScope={(scope) => <span>custom {scope}</span>}
        />
      </MemoryRouter>,
    );
    expect(screen.queryByText('v3')).not.toBeInTheDocument();
    expect(screen.queryByText(/^Version /)).not.toBeInTheDocument();
    expect(screen.getByText('ftp://files.example.com/a').closest('a')).toBeNull();
    expect(screen.getByText('custom PROJECT')).toBeInTheDocument();
    expect(screen.getByText('Please clarify.')).toBeInTheDocument();
    expect(screen.getByRole('note')).toHaveTextContent(msg('MSG18'));
    expect(screen.getByText('No Evidence files.')).toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <ReviewTicketContent
          ticket={ticket({ sourceLink: 'not a url', solutionScope: undefined })}
        />
      </MemoryRouter>,
    );
    expect(screen.getByText('not a url').closest('a')).toBeNull();
    expect(screen.queryByText('Visible to')).not.toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <ReviewTicketContent ticket={ticket({ sourceLink: null, authorName: null })} />
      </MemoryRouter>,
    );
    expect(screen.queryByText('not a url')).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /jira|files/ })).not.toBeInTheDocument();
  });
});
