import { render, screen } from '@testing-library/react';
import { StatusTag } from './StatusTag';
import { STATUS_TAGS, type StatusTagStatus } from './status-tags';

describe('StatusTag', () => {
  it('AC-007.1 AC-007.2 AC-007.3 defines 30 statuses without retired ones, renders every status label including SIMPLE and COMPLEX, and rejects unknown values at type level', () => {
    const entries = Object.entries(STATUS_TAGS);
    expect(entries).toHaveLength(30);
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

    render(
      <>
        {entries.map(([status]) => (
          <StatusTag key={status} status={status as StatusTagStatus} />
        ))}
      </>,
    );
    for (const [status, { label }] of entries) {
      expect(screen.getByText(label), status).toBeInTheDocument();
    }
  });
});
