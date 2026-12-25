import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { VersionTag } from './VersionTag';

const REPLACED_ID = '20000000-0000-4000-8000-000000000101';

describe('VersionTag', () => {
  it('AC-016.6 shows the version label and a link to the replaced Ticket only when there is one', () => {
    const { rerender } = render(
      <MemoryRouter>
        <VersionTag version={2} replacesTicketId={REPLACED_ID} replacesVersion={1} />
      </MemoryRouter>,
    );
    expect(screen.getByText('v2')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Replaces v1' })).toHaveAttribute(
      'href',
      `/tickets/${REPLACED_ID}`,
    );

    rerender(
      <MemoryRouter>
        <VersionTag version={1} replacesTicketId={REPLACED_ID} replacesVersion={null} />
      </MemoryRouter>,
    );
    expect(screen.getByRole('link', { name: 'Previous version' })).toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <VersionTag version={2} replacesTicketId={null} />
      </MemoryRouter>,
    );
    expect(screen.getByText('v2')).toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('AC-016.6 names the version that is really replaced after a rejected version (BUG-613)', () => {
    const { rerender } = render(
      <MemoryRouter>
        <VersionTag version={3} replacesTicketId={REPLACED_ID} replacesVersion={1} />
      </MemoryRouter>,
    );
    expect(screen.getByRole('link', { name: 'Replaces v1' })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Replaces v2' })).not.toBeInTheDocument();

    rerender(
      <MemoryRouter>
        <VersionTag version={3} replacesTicketId={REPLACED_ID} />
      </MemoryRouter>,
    );
    expect(screen.getByRole('link', { name: 'Previous version' })).toBeInTheDocument();
  });
});
