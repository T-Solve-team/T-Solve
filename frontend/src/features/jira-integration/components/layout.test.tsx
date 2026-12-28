import { screen, within } from '@testing-library/react';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { ITSUP_ID } from '../mocks/data';

async function rowsOf(table: string, path: string, role: 'ADMIN' | 'PROJECT_MANAGER') {
  renderApp(path, { role });
  return screen.findByRole('table', { name: table }, { timeout: 5000 });
}

const rowOf = (table: HTMLElement, key: string) =>
  within(table).getByRole('cell', { name: key }).closest('tr') as HTMLElement;

describe('Jira Integration and Project Detail layout', () => {
  beforeAll(async () => {
    await import('../pages/JiraIntegrationPage');
    await import('../pages/ProjectDetailPage');
  });

  it('cuts off no cell of the site projects table (BUG-740)', async () => {
    const table = await rowsOf('Jira site projects', paths.jiraIntegration, 'ADMIN');
    for (const cell of within(table).getAllByRole('cell')) {
      expect(cell).not.toHaveClass('ant-table-cell-ellipsis');
    }
  });

  it('leaves the State column at least 300 px of the 1086 px at 1366 px (BUG-741)', async () => {
    const table = await rowsOf('Jira site projects', paths.jiraIntegration, 'ADMIN');
    const fixed = [...table.querySelectorAll('col')]
      .map((col) => parseInt(col.style.width || '0', 10))
      .reduce((sum, width) => sum + width, 0);
    expect(fixed).toBeLessThanOrEqual(786);
    expect(parseInt(table.style.width, 10)).toBeLessThanOrEqual(1086);
  });

  it('shows the states outside T-Solve, outside Jira and waiting as tags (BUG-742)', async () => {
    const table = await rowsOf('Jira site projects', paths.jiraIntegration, 'ADMIN');
    for (const [key, label] of [
      ['HR', 'Not in T-Solve'],
      ['LEGACY', 'Not in Jira'],
      ['WAIT', 'Waiting to complete'],
    ] as const) {
      expect(within(rowOf(table, key)).getByText(label)).toHaveClass('ant-tag');
    }
  });

  it('keeps the Members table wider than a phone, with every value whole (BUG-743)', async () => {
    const table = await rowsOf('Members', paths.projectDetail(ITSUP_ID), 'PROJECT_MANAGER');
    expect(parseInt(table.style.width, 10)).toBeGreaterThanOrEqual(830);
    for (const cell of within(table).getAllByRole('cell')) {
      expect(cell).not.toHaveClass('ant-table-cell-ellipsis');
    }
  });

  it('cuts off no header or value of the accuracy table (BUG-745)', async () => {
    renderApp(`${paths.projectDetail(ITSUP_ID)}?tab=settings`, { role: 'PROJECT_MANAGER' });
    const table = await screen.findByRole(
      'table',
      { name: 'Accuracy by threshold' },
      { timeout: 5000 },
    );
    for (const cell of [
      ...within(table).getAllByRole('columnheader'),
      ...within(table).getAllByRole('cell'),
    ]) {
      expect(cell).not.toHaveClass('ant-table-cell-ellipsis');
    }
  });

  it('stacks My Projects on a phone instead of scrolling the page sideways (BUG-744)', async () => {
    const table = await rowsOf('My Projects', paths.jiraIntegration, 'PROJECT_MANAGER');
    expect(table.querySelector('td[data-label="State"]')).not.toBeNull();
  });
});
