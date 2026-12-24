import { screen, within } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import type { DashboardFeedback } from '@/shared/api';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderWithProviders } from '@/test/render';
import { FeedbackSection } from './FeedbackSection';

const TOP = '00000000-0000-4000-8000-000000000501';
const FEEDBACK: DashboardFeedback = {
  helpful: 9,
  notHelpful: 3,
  helpfulRate: 0.75,
  topRated: [
    {
      ticketId: TOP,
      title: 'Restore access to the shared drive',
      helpful: 7,
      notHelpful: 0,
      helpfulRate: 1,
    },
  ],
  lowestRated: [
    {
      ticketId: '00000000-0000-4000-8000-000000000502',
      title: 'Reset an expired VPN certificate',
      helpful: 2,
      notHelpful: 3,
      helpfulRate: 0.4,
    },
  ],
};

function section(feedback: DashboardFeedback, canOpenTickets: boolean) {
  return (
    <MemoryRouter>
      <FeedbackSection feedback={feedback} canOpenTickets={canOpenTickets} />
    </MemoryRouter>
  );
}

describe('FeedbackSection', () => {
  it('AC-005.6 AC-005.9 shows totals, the helpful rate and the top and bottom 5 tables, linked for a Project Manager', () => {
    renderWithProviders(section(FEEDBACK, true));
    // A StatCard (a card inside the section card): BarList legends repeat some labels.
    expect(
      screen.getByText('Not helpful', { selector: '.ant-card .ant-card .ant-typography' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Helpful rate' })).toHaveAttribute(
      'aria-valuenow',
      '75',
    );
    const bottom = screen.getByRole('table', { name: 'Bottom 5 tickets' });
    expect(within(bottom).getByText('Reset an expired VPN certificate')).toBeInTheDocument();
    expect(within(bottom).getByText('40%')).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Restore access to the shared drive' }),
    ).toHaveAttribute('href', paths.ticketDetail(TOP));
    expect(
      screen.getByRole('link', { name: 'Reset an expired VPN certificate' }),
    ).toBeInTheDocument();
  });

  it('AC-005.8 AC-005.9 shows plain ticket titles to an Admin who is not a Project Manager, and MSG04 without feedback', () => {
    const view = renderWithProviders(section(FEEDBACK, false));
    expect(screen.getByText('Restore access to the shared drive')).toBeInTheDocument();
    expect(screen.queryByRole('link')).not.toBeInTheDocument();

    view.rerender(
      section(
        { helpful: 0, notHelpful: 0, helpfulRate: null, topRated: [], lowestRated: [] },
        true,
      ),
    );
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
  });
});
