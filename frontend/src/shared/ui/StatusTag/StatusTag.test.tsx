import { render } from '@testing-library/react';
import { StatusTag } from './StatusTag';
import { STATUS_TAGS, type StatusTagStatus } from './status-tags';

describe('StatusTag', () => {
  it('AC-007.1 AC-007.2 AC-007.3 defines 44 statuses without retired ones, renders every status label including SIMPLE and COMPLEX, and rejects unknown values at type level', () => {
    const entries = Object.entries(STATUS_TAGS);
    expect(entries).toHaveLength(44);
    expect(entries.map(([, s]) => s.label)).not.toContain('Deferred');
    expect(Object.keys(STATUS_TAGS)).toEqual(
      expect.arrayContaining([
        'DRAFT',
        'PENDING_REVIEW',
        'CHANGES_REQUESTED',
        'PUBLISHED',
        'REJECTED',
        'UNPUBLISHED',
        'EXPIRED',
        'NEEDS_UPDATE',
        'SIMPLE',
        'COMPLEX',
      ]),
    );

    expectTypeOf<'SENSITIVE'>().not.toMatchTypeOf<StatusTagStatus>();
    expectTypeOf<'SIMPLE'>().toMatchTypeOf<StatusTagStatus>();

    expect(STATUS_TAGS.SIMPLE.label).toBe('Simple');
    expect(STATUS_TAGS.COMPLEX.label).toBe('Complex');
    // One at a time, so a tag that shows the label of another status fails.
    for (const [status, { label }] of entries) {
      const { container, unmount } = render(<StatusTag status={status as StatusTagStatus} />);
      expect(container.textContent, status).toBe(label);
      unmount();
    }
  });

  it('colours the Issue Assist outcomes by their group (BUG-711)', () => {
    expect(STATUS_TAGS).toMatchObject({
      WAITING_FOR_REPORTER: { label: 'Waiting for reporter', color: 'blue' },
      SOLVED_AUTOMATICALLY: { label: 'Solved', color: 'green' },
      CLOSED_NO_RESPONSE: { label: 'Closed, no response', color: 'green' },
      HANDED_TO_PERSON: { label: 'Handed to a Resolver', color: 'blue' },
      NO_SUGGESTION: { label: 'No suggestion', color: 'grey' },
    });
  });

  it('KAN-671 marks with yellow what needs attention and keeps red for failed or refused', () => {
    const labelsOf = (color: string) =>
      Object.values(STATUS_TAGS)
        .filter((tag) => tag.color === color)
        .map((tag) => tag.label)
        .sort();

    expect(labelsOf('yellow')).toEqual([
      'Changes requested',
      'Complex',
      'Due today',
      'Needs Solution',
      'Needs update',
      'Not opened',
      'Overdue',
      'Reopened',
      'Update available',
      'Waiting to complete',
    ]);
    expect(labelsOf('red')).toEqual([
      'AI could not draft',
      'Error',
      'Failed',
      'Index failed',
      'Not connected',
      'Rejected',
    ]);
  });
});
