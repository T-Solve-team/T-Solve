import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { DashboardIssueAssist, Rate } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { dashboardFormulas } from '../catalog';
import { DashboardFigures, type DashboardFiguresProps } from './DashboardFigures';
import styles from './DashboardFigures.module.css';
import figuresCss from './DashboardFigures.module.css?raw';

const lastSuccessAt = '2026-12-10T19:10:00Z';

function rate(numerator: number, denominator: number): Rate {
  return { numerator, denominator, value: denominator === 0 ? null : numerator / denominator };
}

const issueAssist: DashboardIssueAssist = {
  withAutomaticComment: 20,
  solvedAutomatically: rate(8, 20),
  closedNoResponse: rate(3, 20),
  handedToPerson: rate(7, 20),
  waiting: rate(2, 20),
  accuracy: rate(8, 15),
  coverage: rate(20, 30),
  resolverUse: rate(4, 6),
  thresholds: [
    {
      projectId: 'sup',
      name: 'SUP',
      threshold: 0.78,
      changes: [{ at: '2026-12-02T05:00:00Z', from: 0.8, to: 0.78 }],
    },
  ],
  mttrHours: 6.4,
  resolvedIssues: 16,
  baselineStatus: 'AVAILABLE',
  baselineMttrHours: 9.1,
  baselineIssues: 21,
  mttrReduction: (9.1 - 6.4) / 9.1,
  hoursSaved: 72.8,
  projectsWithoutBaseline: [],
};

const figures: DashboardFiguresProps = {
  issueAssist,
  chatbot: { deflection: rate(13, 25), countedThrough: '2026-12-08' },
  freshness: { lastSuccessAt, lastRunFailed: false },
  knowledgeGaps: { openTopics: 9 },
  outcomes: {
    approved: 0,
    rejected: 0,
    changesRequested: 0,
    approvalRate: null,
    pendingReview: 12,
    expired: 4,
    needsUpdate: 7,
    perDay: [],
    perProject: [],
  },
  projectScope: 'Department',
};

function renderFigures(overrides: Partial<DashboardFiguresProps> = {}) {
  return renderWithProviders(<DashboardFigures {...figures} {...overrides} />);
}

function getFigureCard(name: string) {
  const heading = screen.getByRole('heading', { name });
  const card = heading.closest<HTMLElement>('.ant-card');
  if (!card) throw new Error(`No card contains the "${name}" heading`);
  return card;
}

async function openFormulas() {
  const user = userEvent.setup();
  await user.click(screen.getByRole('button', { name: /How these are calculated$/ }));
}

describe('DashboardFigures', () => {
  it('shows MSG04 in each card without figures, then every figure with its time once (AC-005.8, AC-008.1, AC-008.3, AC-008.5)', () => {
    const view = renderWithProviders(<DashboardFigures />);
    expect(screen.getAllByText(msg('MSG04'))).toHaveLength(5);

    view.rerender(<DashboardFigures {...figures} />);
    expect(
      screen.getByRole('img', {
        name: 'Solved automatically 8, Closed for no response 3, Handed to a person 7, Waiting 2',
      }),
    ).toBeInTheDocument();
    expect(screen.getByText('20 Issues')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Suggestion accuracy' })).toHaveAttribute(
      'aria-valuenow',
      '53',
    );
    expect(screen.getByRole('progressbar', { name: 'Coverage' })).toHaveAttribute(
      'aria-valuenow',
      '67',
    );
    const thresholds = within(screen.getByRole('table', { name: 'Confidence threshold' }));
    expect(thresholds.getByText('SUP')).toBeVisible();
    expect(thresholds.getByText('0.78')).toBeVisible();
    expect(thresholds.getByText('02/12/2026 12:00 · 0.8 → 0.78')).toBeVisible();
    expect(screen.getByText('72.8 h')).toBeVisible();
    expect(screen.getByText('9.1 h')).toBeVisible();
    expect(screen.getByText('6.4 h')).toBeVisible();
    expect(screen.getByText('30% faster')).toBeVisible();
    expect(screen.getByRole('progressbar', { name: 'Chatbot deflection' })).toHaveAttribute(
      'aria-valuenow',
      '52',
    );

    const solutions = within(screen.getByRole('region', { name: 'Solutions' }));
    for (const [label, count] of [
      ['Pending review', '12'],
      ['Expired', '4'],
      ['Needs update', '7'],
    ] as const) {
      expect(solutions.getByText(label)).toBeVisible();
      expect(solutions.getByText(count)).toBeVisible();
    }
    const gaps = within(screen.getByRole('region', { name: 'Knowledge gaps' }));
    expect(gaps.getByText('Open topics')).toBeVisible();
    expect(gaps.getByText('9')).toBeVisible();

    const message = 'Figures from Jira and the Chatbot as of 11/12/2026 02:10.';
    expect(screen.getByRole('alert')).toHaveTextContent(message);
    expect(screen.getAllByText(message)).toHaveLength(1);
    expect(
      screen.getByText('Counted through 08/12/2026 · the last 3 days are not counted yet.'),
    ).toBeVisible();
  });

  it('AC-008.2 shows rate parts and Issue counts with one collapsible formula list for all of them', async () => {
    const user = userEvent.setup();
    const view = renderFigures();
    for (const [key, parts] of [
      ['solvedAutomatically', '8 ÷ 20'],
      ['closedNoResponse', '3 ÷ 20'],
      ['handedToPerson', '7 ÷ 20'],
      ['waiting', '2 ÷ 20'],
      ['accuracy', '8 ÷ 15'],
      ['coverage', '20 ÷ 30'],
      ['resolverUse', '4 ÷ 6'],
      ['deflection', '13 ÷ 25'],
    ] as const) {
      const rate = within(screen.getByRole('group', { name: dashboardFormulas[key].label }));
      expect(rate.getByText(parts)).toBeVisible();
    }

    const timeSaved = within(getFigureCard('Resolution time'));
    expect(timeSaved.getByText('Baseline MTTR · 21 Issues')).toBeVisible();
    expect(timeSaved.getByText('MTTR · 16 Issues')).toBeVisible();
    expect(timeSaved.getByText('Baseline MTTR · 21 Issues / MTTR · 16 Issues')).toBeVisible();
    expect(timeSaved.getByText('8 Issues solved automatically')).toBeVisible();

    const toggle = screen.getByRole('button', { name: 'How these are calculated' });
    expect(toggle).toHaveAttribute('aria-expanded', 'false');
    await user.click(toggle);
    expect(toggle).toHaveAttribute('aria-expanded', 'true');
    const terms = (list: HTMLElement[]) => list.map((item) => item.textContent);
    const texts = terms(screen.getAllByRole('definition', { hidden: true }));
    for (const { text } of Object.values(dashboardFormulas)) expect(texts).toContain(text);
    view.rerender(
      <DashboardFigures
        {...figures}
        issueAssist={{
          ...issueAssist,
          projectsWithoutBaseline: [{ projectId: 'ops', name: 'OPS' }],
        }}
      />,
    );
    expect(screen.getByText('OPS')).toBeVisible();
    expect(screen.queryByText('8 Issues solved automatically')).toBeNull();
    expect(screen.getByText('MTTR · 16 Issues')).toBeVisible();
  });

  it('keeps what it can show when the baseline is short, the latest run failed or none ran (AC-008.4, AC-008.6, AC-008.7)', () => {
    const view = renderFigures({
      issueAssist: {
        ...issueAssist,
        baselineStatus: 'NOT_ENOUGH_DATA',
        baselineMttrHours: null,
        baselineIssues: 0,
        mttrReduction: null,
        hoursSaved: null,
        projectsWithoutBaseline: [{ projectId: 'ops', name: 'OPS' }],
      },
    });
    expect(
      screen.getByText(
        'Not enough data: fewer than 10 resolved Issues in the 3 months before Issue Assist was turned on.',
      ),
    ).toBeVisible();
    expect(screen.getByText('OPS')).toBeVisible();
    expect(screen.getByText('6.4 h')).toBeVisible();
    for (const value of ['9.1 h', '30% faster', '72.8 h'])
      expect(screen.queryByText(value)).toBeNull();

    view.rerender(
      <DashboardFigures {...figures} freshness={{ lastSuccessAt, lastRunFailed: true }} />,
    );
    expect(screen.getByRole('alert')).toHaveTextContent(
      'The last update of these figures failed; the figures shown are from 11/12/2026 02:10.',
    );
    expect(screen.getByText('6.4 h')).toBeVisible();
    expect(screen.getByText('72.8 h')).toBeVisible();
    expect(screen.getByRole('progressbar', { name: 'Chatbot deflection' })).toBeVisible();

    view.rerender(
      <DashboardFigures {...figures} freshness={{ lastSuccessAt: null, lastRunFailed: false }} />,
    );
    const message = 'These figures are computed every night and are not available yet.';
    for (const name of ['Resolution time', 'Chatbot']) {
      expect(screen.getByRole('region', { name })).toHaveTextContent(message);
    }
    for (const value of ['9.1 h', '6.4 h', '30% faster', '72.8 h'])
      expect(screen.queryByText(value)).toBeNull();
    expect(screen.queryByRole('progressbar', { name: 'Chatbot deflection' })).toBeNull();
    expect(screen.getByRole('img', { name: /^Solved automatically/ })).toBeVisible();
  });

  it('shows MSG04 without formula parts for null rates, Resolver use and open topics (AC-008.8, AC-008.11)', async () => {
    renderFigures({
      issueAssist: {
        ...issueAssist,
        accuracy: rate(0, 0),
        coverage: rate(0, 0),
        waiting: rate(0, 0),
        resolverUse: null,
      },
      chatbot: { deflection: rate(0, 0), countedThrough: null },
      knowledgeGaps: { openTopics: null },
    });
    for (const name of [
      'Waiting',
      'Suggestion accuracy',
      'Coverage',
      'Resolver use of suggestions',
      'Chatbot deflection',
    ]) {
      expect(screen.getByRole('group', { name })).toHaveTextContent(msg('MSG04'));
    }
    expect(screen.getByRole('region', { name: 'Knowledge gaps' })).toHaveTextContent(msg('MSG04'));
    expect(screen.queryByText('0 ÷ 0')).toBeNull();
    expect(screen.queryByText('4 ÷ 6')).toBeNull();
    await openFormulas();
    expect(screen.queryByText(/Issues still waiting for the Reporter ÷/)).toBeNull();
    expect(screen.queryByText(/New Issues that were Simple ÷/)).toBeNull();
    expect(
      screen.queryByText(/Issues handed to a person that the Resolver solved with/),
    ).toBeNull();
  });

  it('shows the Resolver use formula and parts, and a negative MTTR reduction as an increase (AC-008.9, AC-008.11)', async () => {
    renderFigures({ issueAssist: { ...issueAssist, mttrHours: 11.4, mttrReduction: -0.25 } });
    expect(screen.getByRole('group', { name: 'Resolver use of suggestions' })).toHaveTextContent(
      '4 ÷ 6',
    );
    expect(screen.getByText('25% increase')).toBeVisible();
    await openFormulas();
    expect(screen.getByText('(baseline MTTR − MTTR) ÷ baseline MTTR')).toBeInTheDocument();
    expect(
      screen.getByText(
        'Issues handed to a person that the Resolver solved with the suggested Solution ÷ Issues handed to a person with a suggested Solution, resolved in the period',
      ),
    ).toBeInTheDocument();
  });

  it('shows MSG04 for absent time figures, without their counts, bars or formulas (AC-005.8)', async () => {
    const noTimes = { mttrHours: null, mttrReduction: null, hoursSaved: null, resolvedIssues: 0 };
    const noBaseline = {
      baselineStatus: 'NOT_ENOUGH_DATA',
      baselineMttrHours: null,
      baselineIssues: 0,
    } as const;
    const view = renderFigures({ issueAssist: { ...issueAssist, ...noTimes } });
    const card = () => getFigureCard('Resolution time');
    const barWidths = () =>
      Array.from(card().querySelectorAll<HTMLElement>('div[aria-hidden] > span')).map(
        (bar) => bar.style.width,
      );
    // Waiting time avoided, MTTR and MTTR reduction; the baseline keeps its value and the only bar.
    expect(within(card()).getAllByText(msg('MSG04'))).toHaveLength(3);
    // The sentence is plain text, not the large figure of a card inside the section card.
    for (const text of within(card()).getAllByText(msg('MSG04')))
      expect(text.closest('.ant-card')).toBe(card());
    expect(within(card()).getByText('MTTR')).toBeVisible();
    expect(within(card()).getByText('9.1 h')).toBeVisible();
    expect(barWidths()).toEqual(['100%']);

    view.rerender(
      <DashboardFigures {...figures} issueAssist={{ ...issueAssist, ...noTimes, ...noBaseline }} />,
    );
    await openFormulas();
    expect(await screen.findByText(dashboardFormulas.accuracy.text)).toBeInTheDocument();
    for (const key of ['hoursSaved', 'baselineMttr', 'mttr', 'mttrReduction'] as const) {
      expect(screen.queryByText(dashboardFormulas[key].text)).toBeNull();
    }
    expect(barWidths()).toEqual([]);

    // A mean of zero hours draws an empty bar, not a division by zero.
    view.rerender(
      <DashboardFigures
        {...figures}
        issueAssist={{ ...issueAssist, ...noTimes, ...noBaseline, mttrHours: 0 }}
      />,
    );
    expect(within(card()).getByText('0.0 h')).toBeVisible();
    expect(barWidths()).toEqual(['0%']);
  });

  it('scrolls the threshold table inside its card instead of breaking a date (BUG-702)', () => {
    renderFigures();
    const table = screen.getByRole('table', { name: 'Confidence threshold' });
    expect(table).toHaveStyle({ width: '440px' });
    expect(table.parentElement).toHaveStyle({ overflowX: 'auto' });
  });

  it('sets the large figures in the heading font, as StatCard does (BUG-703)', () => {
    renderFigures();
    for (const value of ['40%', '9.1 h', '6.4 h', '30% faster'])
      expect(screen.getByText(value)).toHaveClass(String(styles.mid));
    expect(screen.getByText('72.8 h').closest('.ant-card')).not.toBe(
      getFigureCard('Resolution time'),
    );
    expect(figuresCss).toMatch(
      /\.mid,\s*\.solutionCounts dd \{\s*font-family: var\(--font-heading\);/,
    );
  });

  // jsdom has no layout, so this reads the style sheet.
  it('puts the figures in one column on a phone (BUG-691)', () => {
    const phone = figuresCss.slice(figuresCss.indexOf('@media (max-width: 575px)'));
    expect(phone).toMatch(
      /\.primaryGrid,\s*\.secondaryGrid,\s*\.legend,\s*\.rates \{\s*grid-template-columns: minmax\(0, 1fr\);/,
    );
  });
});
