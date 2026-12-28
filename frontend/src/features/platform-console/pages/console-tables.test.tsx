import { screen, within } from '@testing-library/react';
import { renderApp } from '@/test/render';
import phoneCss from '../components/PhoneStack.module.css?raw';
import phone from '../components/PhoneStack.module.css';

const CONSOLE = { host: 'admin.localhost' };
/** 1366 px less the 224 px sider, the content padding and a 15 px scrollbar. */
const DESKTOP = 1366 - 224 - 2 * 28 - 15;

async function open(path: string, label: string, firstText: string) {
  renderApp(path, CONSOLE);
  await screen.findAllByText(firstText, {}, { timeout: 5000 });
  return screen.getByRole('table', { name: label });
}

const workspaces = () => open('/workspaces', 'Workspaces', 'Initech');
const signups = () => open('/signups', 'Sign-ups', 'Hooli');
const audit = () => open('/audit', 'Operator Audit', '14/12/2026 16:30');

/** jsdom has no layout: check what the stacked CSS reads and the class that gives a value the full row. */
function expectStacked(table: HTMLElement, fullColumns: string[]) {
  const headers = within(table)
    .getAllByRole('columnheader')
    .map((header) => header.textContent);
  const cells = within(within(table).getAllByRole('row')[1] as HTMLElement).getAllByRole('cell');
  expect(cells[1]).toHaveAttribute('data-label', headers[1]);
  expect(
    headers.filter((_, index) => cells[index]?.classList.contains(phone.full as string)),
  ).toEqual(fullColumns);
}

const widths = (table: HTMLElement) =>
  Array.from(table.querySelectorAll('col'), (col) => parseFloat(col.style.width));
const sum = (values: number[]) => values.reduce((total, value) => total + value, 0);

describe('Console tables', () => {
  it('stacks each Workspace on a phone, with no frozen column (BUG-754)', async () => {
    expectStacked(await workspaces(), ['Last tracker sync', 'Actions']);
    expect(phoneCss).toMatch(/\.full\.full\s*{[^}]*grid-column: 1 \/ -1;[^}]*position: relative;/);
    expect(phoneCss).toMatch(/span\s*{[^}]*white-space: normal;/);
  });

  it('stacks each Operator Audit entry on a phone (BUG-755)', async () => {
    expectStacked(await audit(), ['Operator', 'Target', 'Reason or note']);
  });

  it('keeps the fixed Actions column off the column before it at 1366 px (BUG-756)', async () => {
    const table = await workspaces();
    const columns = widths(table);
    // The first six columns end exactly where the frozen Actions column starts.
    expect(sum(columns.slice(0, 6)) + (columns.at(-1) as number)).toBe(DESKTOP);
    expect(parseFloat(table.style.width)).toBe(sum(columns));
  });

  it('keeps Suspend and Audit on one line, without Resend invitation (BUG-757)', async () => {
    const table = await workspaces();
    const row = within(table).getByText('Initech').closest('tr') as HTMLElement;
    const line = within(row).getByRole('button', { name: 'Suspend' }).parentElement as HTMLElement;
    expect(within(line).getByRole('link', { name: 'Audit' })).toBeInTheDocument();
    expect(
      within(line).queryByRole('button', { name: 'Resend invitation' }),
    ).not.toBeInTheDocument();
    expect(within(row).getByRole('button', { name: 'Resend invitation' })).toBeInTheDocument();
  });

  it('stacks each Sign-up on a phone (BUG-758)', async () => {
    expectStacked(await signups(), ['Email', 'Status', 'Actions']);
  });

  it('shows the whole Operator Audit at 1366 px (BUG-759)', async () => {
    const table = await audit();
    expect(sum(widths(table))).toBeLessThanOrEqual(DESKTOP);
    expect(parseFloat(table.style.width)).toBe(sum(widths(table)));
  });
});
