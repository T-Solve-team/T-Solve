import { screen } from '@testing-library/react';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { CoverageSection } from './CoverageSection';

describe('CoverageSection', () => {
  it('AC-005.6 AC-005.8 shows totals and Published shares, a dash without a share and MSG04 without a ticket', () => {
    const view = renderWithProviders(
      <CoverageSection
        coverage={{
          publishedTickets: 24,
          allTickets: 40,
          publishedShare: 0.6,
          perDepartment: [
            {
              departmentId: '00000000-0000-4000-8000-0000000000d1',
              name: 'IT',
              publishedTickets: 24,
              allTickets: 40,
              publishedShare: 0.6,
            },
            {
              departmentId: '00000000-0000-4000-8000-0000000000d2',
              name: 'HR',
              publishedTickets: 0,
              allTickets: 0,
              publishedShare: null,
            },
          ],
        }}
      />,
    );
    expect(screen.getByText('All tickets')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Published share' })).toHaveAttribute(
      'aria-valuenow',
      '60',
    );
    expect(screen.getByRole('progressbar', { name: 'IT: 24 of 40 Published' })).toBeInTheDocument();
    // A Department with no ticket has nothing to divide: a dash, not 0 %.
    expect(screen.getByText('HR: 0 of 0 Published')).toBeInTheDocument();
    expect(screen.getByText('—')).toBeInTheDocument();
    expect(
      screen.queryByRole('progressbar', { name: 'HR: 0 of 0 Published' }),
    ).not.toBeInTheDocument();

    view.rerender(
      <CoverageSection
        coverage={{ publishedTickets: 0, allTickets: 0, publishedShare: null, perDepartment: [] }}
      />,
    );
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
  });
});
