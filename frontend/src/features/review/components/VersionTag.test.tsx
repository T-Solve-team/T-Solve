import { render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { VersionTag } from './VersionTag';

const REPLACED_ID = '20000000-0000-4000-8000-000000000101';

describe('VersionTag', () => {
  it('AC-016.6 shows the version label and a link to the replaced Ticket', () => {
    render(
      <MemoryRouter>
        <VersionTag version={2} replacesTicketId={REPLACED_ID} />
      </MemoryRouter>,
    );

    expect(screen.getByText('v2')).toBeInTheDocument();
    const link = screen.getByRole('link', { name: 'Replaces v1' });
    expect(link).toHaveAttribute('href', `/tickets/${REPLACED_ID}`);
  });

  it('AC-016.6 shows the version label without a link when replacesTicketId is null', () => {
    render(
      <MemoryRouter>
        <VersionTag version={2} replacesTicketId={null} />
      </MemoryRouter>,
    );

    expect(screen.getByText('v2')).toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });
});
