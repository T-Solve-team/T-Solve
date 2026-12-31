import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AppProviders } from '@/app/providers/AppProviders';
import { ApiError } from '@/shared/api';
import { msg } from '@/shared/messages';
import { renderWithProviders } from '@/test/render';
import { cells } from './cells';
import { DataTable, type DataTableColumn } from './DataTable';

type Row = { id: number; name: string; note: string };
const COLUMNS: DataTableColumn<Row>[] = [
  { key: 'name', title: 'Name', sortable: true, render: (_, r) => r.name },
  { key: 'note', title: 'Note', render: (_, r) => r.note },
];
const ROW: Row = { id: 1, name: 'First', note: 'Alpha' };

describe('DataTable', () => {
  it("shows rows, pagination totals including 'Total 1 item' (BUG-469), empty message and server sort", async () => {
    const user = userEvent.setup();
    const onSortChange = vi.fn();
    const { rerender, queryClient } = renderWithProviders(
      <DataTable<Row>
        label="Things"
        columns={COLUMNS}
        rows={[ROW]}
        rowKey={(r) => r.id}
        pagination={{ page: 1, total: 58, onChange: () => undefined }}
        sort={null}
        onSortChange={onSortChange}
      />,
    );
    expect(screen.getByRole('cell', { name: 'First' })).toBeInTheDocument();
    expect(screen.getByText('Total 58 items')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Previous page' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Next page' })).toBeEnabled();

    await user.click(screen.getByText('Name'));
    expect(onSortChange).toHaveBeenCalledWith({ field: 'name', order: 'asc' });

    rerender(
      <AppProviders queryClient={queryClient}>
        <DataTable<Row>
          label="Things"
          columns={COLUMNS}
          rows={[ROW]}
          rowKey={(r) => r.id}
          pagination={{ page: 1, total: 1, onChange: () => undefined }}
          sort={{ field: 'name', order: 'asc' }}
          onSortChange={onSortChange}
        />
      </AppProviders>,
    );
    expect(screen.getByText('Total 1 item')).toBeInTheDocument();
    await user.click(screen.getByText('Name'));
    expect(onSortChange).toHaveBeenCalledWith({ field: 'name', order: 'desc' });

    rerender(
      <AppProviders queryClient={queryClient}>
        <DataTable<Row>
          label="Things"
          columns={COLUMNS}
          rows={[ROW]}
          rowKey={(r) => r.id}
          sort={{ field: 'name', order: 'desc' }}
          onSortChange={onSortChange}
        />
      </AppProviders>,
    );
    await user.click(screen.getByText('Name'));
    expect(onSortChange).toHaveBeenCalledWith(null);

    rerender(
      <AppProviders queryClient={queryClient}>
        <DataTable<Row>
          label="Things"
          columns={COLUMNS}
          rows={[]}
          rowKey={(r) => r.id}
          emptyCode="MSG13"
        />
      </AppProviders>,
    );
    expect(screen.getByText(msg('MSG13'))).toBeInTheDocument();
  });

  it('says "Loading ...", not that nothing was found, while the first rows load (BUG-801)', () => {
    renderWithProviders(
      <DataTable<Row>
        label="Things"
        columns={COLUMNS}
        rows={undefined}
        rowKey={(r) => r.id}
        loading
      />,
    );
    expect(screen.getByText('Loading ...')).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG04'))).not.toBeInTheDocument();
  });

  it('keeps the empty message while a known-empty list is fetched again (BUG-801)', () => {
    renderWithProviders(
      <DataTable<Row> label="Things" columns={COLUMNS} rows={[]} rowKey={(r) => r.id} loading />,
    );
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByText('Loading ...')).not.toBeInTheDocument();
  });

  it('AC-006.12 names the table above the error in one alert with retry (BUG-823)', async () => {
    const user = userEvent.setup();
    const onRetry = vi.fn();
    renderWithProviders(
      <DataTable<Row>
        label="Things"
        columns={COLUMNS}
        rows={undefined}
        rowKey={(r) => r.id}
        error={new ApiError({ status: 403, code: 'MSG08' })}
        onRetry={onRetry}
      />,
    );
    const alert = within(screen.getByRole('alert'));
    const name = alert.getByText(msg('MSG_NEW_LOAD_1', { section_name: 'Things' }));
    const reason = alert.getByText(msg('MSG08'));
    expect(name.compareDocumentPosition(reason) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(screen.queryByRole('table')).not.toBeInTheDocument();
    await user.click(alert.getByRole('button', { name: 'Try again' }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it('names each cell for the stacked phone layout only when asked (BUG-701)', () => {
    const table = (stacked?: boolean) => (
      <DataTable<Row>
        label="Things"
        columns={COLUMNS}
        rows={[ROW]}
        rowKey={(r) => r.id}
        stacked={stacked}
      />
    );
    const { rerender, queryClient } = renderWithProviders(table(true));
    // The first column heads its row, so it has no label of its own.
    expect(screen.getByRole('cell', { name: 'First' })).not.toHaveAttribute('data-label');
    expect(screen.getByRole('cell', { name: 'Alpha' })).toHaveAttribute('data-label', 'Note');
    expect(screen.getByRole('columnheader', { name: /Name/ })).toHaveAttribute('data-sortable');
    expect(screen.getByRole('columnheader', { name: 'Note' })).not.toHaveAttribute('data-sortable');

    rerender(<AppProviders queryClient={queryClient}>{table()}</AppProviders>);
    expect(screen.getByRole('cell', { name: 'Alpha' })).not.toHaveAttribute('data-label');
  });

  it('shows "—" for an empty text cell (BUG-814)', () => {
    renderWithProviders(<>{cells.text(null)}</>);
    expect(screen.getByText('—')).toBeInTheDocument();
  });

  it('shows "—" for an empty date cell (BUG-814)', () => {
    renderWithProviders(<>{cells.dateTime(null)}</>);
    expect(screen.getByText('—')).toBeInTheDocument();
  });

  it('says what is empty and offers the next step', () => {
    renderWithProviders(
      <DataTable<Row>
        label="Things"
        columns={COLUMNS}
        rows={[]}
        rowKey={(r) => r.id}
        emptyText="Nothing matches 'zzz'."
        emptyAction={<button type="button">Clear filters</button>}
      />,
    );
    expect(screen.getByText("Nothing matches 'zzz'.")).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Clear filters' })).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG04'))).toBeNull();
  });
});
