import { render, screen } from '@testing-library/react';
import { StatusTag } from './StatusTag';
import { STATUS_TAGS, type StatusTagStatus } from './status-tags';

describe('StatusTag', () => {
  it('has exactly 30 statuses (the Figma kit, Draft and Needs update, the triage classes, Needs Solution, AI fill, In trash, Wiki indexing and the Confluence source), without the retired ones', () => {
    expect(Object.keys(STATUS_TAGS)).toHaveLength(30);
    expect(Object.values(STATUS_TAGS).map((s) => s.label)).not.toContain('Deferred');
  });

  it('AC-007.1 has the triage classes Simple and Complex next to the ticket statuses', () => {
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
  });

  it.each([
    ['SIMPLE', 'Simple'],
    ['COMPLEX', 'Complex'],
  ] as const)('AC-007.2 shows %s as "%s"', (status, label) => {
    render(<StatusTag status={status} />);
    expect(screen.getByText(label)).toBeInTheDocument();
  });

  it('AC-007.3 rejects a value it does not know at type level', () => {
    expectTypeOf<'SENSITIVE'>().not.toMatchTypeOf<StatusTagStatus>();
    expectTypeOf<'SIMPLE'>().toMatchTypeOf<StatusTagStatus>();
  });

  it.each(Object.entries(STATUS_TAGS))('shows %s as "%o"', (status, { label }) => {
    render(<StatusTag status={status as StatusTagStatus} />);
    expect(screen.getByText(label)).toBeInTheDocument();
  });
});
