import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { DashboardOutcomes } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { OutcomesSection } from './OutcomesSection';

const OUTCOMES: DashboardOutcomes = {
  approved: 6,
  rejected: 2,
  changesRequested: 4,
  approvalRate: 0.5,
  pendingReview: 3,
  expired: 1,
  needsUpdate: 0,
  perDay: [
    { date: '2026-11-01', approved: 4, rejected: 2, changesRequested: 1 },
    { date: '2026-11-02', approved: 2, rejected: 0, changesRequested: 3 },
  ],
  perProject: [
    {
      projectId: '00000000-0000-4000-8000-000000000101',
      name: 'ITSUP',
      approved: 6,
      rejected: 2,
      changesRequested: 4,
    },
  ],
};

describe('OutcomesSection', () => {
  it('AC-005.6 AC-005.8 draws the days as columns of one chart with the values in a table, shows totals, the approval rate and bars per Project, and MSG04 without an outcome', async () => {
    const view = renderWithProviders(<OutcomesSection outcomes={OUTCOMES} />);
    // A StatCard (a card inside the section card): BarList legends repeat some labels.
    expect(
      screen.getByText('Changes requested', { selector: '.ant-card .ant-card .ant-typography' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Approval rate' })).toHaveAttribute(
      'aria-valuenow',
      '50',
    );
    const chart = screen.getByRole('img', { name: /^Outcomes per day/ });
    expect(chart).toHaveAccessibleName(
      'Outcomes per day, 01/11/2026 to 02/11/2026: Approved 6, Rejected 2, Changes requested 4. Most in one day: 7',
    );
    const first = screen.getByTitle('01/11/2026: Approved 4, Rejected 2, Changes requested 1');
    expect(
      Array.from(first.querySelectorAll('span')).map((part) =>
        Math.round(parseFloat(part.style.height)),
      ),
    ).toEqual([57, 29, 14]);
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    await userEvent.click(screen.getByRole('button', { name: 'Show data' }));
    expect(
      within(screen.getByRole('table', { name: 'Outcomes per day' }))
        .getAllByRole('row')
        .map((row) =>
          within(row)
            .queryAllByRole('cell')
            .map((cell) => cell.textContent),
        ),
    ).toEqual([[], ['01/11/2026', '4', '2', '1'], ['02/11/2026', '2', '0', '3']]);
    expect(screen.getByRole('list', { name: 'Outcomes per Project' })).toHaveTextContent(
      'ITSUPApproved 6 · Rejected 2 · Changes requested 4',
    );

    view.rerender(
      <OutcomesSection
        outcomes={{
          ...OUTCOMES,
          approved: 0,
          rejected: 0,
          changesRequested: 0,
          approvalRate: null,
          pendingReview: 0,
          expired: 0,
          perProject: [],
        }}
      />,
    );
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('scrolls the "Show data" table inside its card instead of cutting the dates (BUG-704)', async () => {
    renderWithProviders(<OutcomesSection outcomes={OUTCOMES} />);
    await userEvent.click(screen.getByRole('button', { name: 'Show data' }));
    const table = screen.getByRole('table', { name: 'Outcomes per day' });
    expect(table).toHaveStyle({ width: '440px' });
    expect(table.parentElement).toHaveStyle({ overflowX: 'auto' });
  });
});
