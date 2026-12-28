import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';

const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const ITNET_ID = '00000000-0000-4000-8000-000000000102';
const SAVED = formatDateTime('2026-10-16T02:30:00Z');
const SAVED_GONE = formatDateTime('2026-10-17T02:30:00Z');
const OPEN = `Open Draft ITSUP · IT, saved ${SAVED}`;
const DELETE = `Delete Draft ITSUP · IT, saved ${SAVED}`;
const DELETE_GONE = `Delete Draft ITNET · IT, saved ${SAVED_GONE}`;

/** Import Tickets as the mock Project Manager; resolves once the seed Draft (ITSUP, 3 rows) is listed. */
async function openDrafts() {
  const user = userEvent.setup();
  const view = renderApp('/import?tab=drafts', { role: 'PROJECT_MANAGER' });
  const table = await screen.findByRole('table', { name: 'Drafts' });
  await within(table).findByText('ITSUP · IT');
  return { user, table, ...view };
}

describe('DraftsList', () => {
  beforeAll(async () => {
    await import('../pages/ImportTicketsPage');
  });

  it('AC-004.2 AC-004.3 AC-004.4 BUG-194 lists the Drafts with type, Project, rows and date saved, names each Open and Delete button after its Draft, keeps it on Cancel and opens it', async () => {
    const { user, table, router } = await openDrafts();

    const row = within(table).getByText('ITSUP · IT').closest('tr');
    if (!(row instanceof HTMLElement)) throw new Error('no Draft row');
    expect(within(row).getByText('Jira')).toBeInTheDocument();
    expect(within(row).getByText('3')).toBeInTheDocument();
    expect(within(row).getByText(SAVED)).toBeInTheDocument();
    expect(within(table).getByRole('button', { name: OPEN })).toBeInTheDocument();
    expect(within(table).getByRole('button', { name: DELETE })).toBeInTheDocument();

    // AC-004.4: Cancel keeps the Draft.
    await user.click(within(table).getByRole('button', { name: DELETE }));
    const dialog = await screen.findByRole('dialog');
    await user.click(within(dialog).getByRole('button', { name: 'Cancel' }));
    expect(within(table).getByText('ITSUP · IT')).toBeInTheDocument();
    await waitFor(() => expect(dialog).toHaveClass('ant-zoom-leave'));

    // AC-004.3: Open goes to the Import Preview of the Draft.
    await user.click(within(table).getByRole('button', { name: OPEN }));
    await waitFor(() => expect(router.state.location.pathname).toBe('/import/preview'));
    expect(router.state.location.search).toBe('?previewId=900');
  });

  it('stacks each Draft with its column names on a phone, so that nothing is cut off (BUG-723)', async () => {
    const { table } = await openDrafts();
    // jsdom has no layout: the label the stacked rows show; screenshots check the layout.
    expect(within(table).getByText('ITSUP · IT').closest('td')).toHaveAttribute(
      'data-label',
      'Project',
    );
  });

  it('AC-004.2 shows MSG04 when the user has no Draft', async () => {
    server.use(http.get('*/api/v1/imports/drafts', () => Response.json([])));
    renderApp('/import?tab=drafts', { role: 'PROJECT_MANAGER' });

    const table = await screen.findByRole('table', { name: 'Drafts' });
    expect(await within(table).findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-004.2 shows MSG06 when the Drafts cannot be loaded and lists them after Try again', async () => {
    const user = userEvent.setup();
    server.use(http.get('*/api/v1/imports/drafts', () => problem(500, 'MSG06')));
    renderApp('/import?tab=drafts', { role: 'PROJECT_MANAGER' });
    expect(await screen.findByText(msg('MSG06'))).toBeInTheDocument();

    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));

    const table = await screen.findByRole('table', { name: 'Drafts' });
    expect(await within(table).findByText('ITSUP · IT')).toBeInTheDocument();
  });

  it('AC-004.2 hides a Draft whose Project the user no longer manages (BUG-195)', async () => {
    const unmanaged = '00000000-0000-4000-8000-000000000999';
    server.use(
      http.get('*/api/v1/imports/drafts', () =>
        Response.json([
          {
            previewId: 900,
            source: 'JIRA_IMPORT',
            projectId: ITSUP_ID,
            rowCount: 3,
            savedAt: '2026-10-16T02:30:00Z',
          },
          {
            previewId: 901,
            source: 'JIRA_IMPORT',
            projectId: unmanaged,
            rowCount: 2,
            savedAt: '2026-10-17T02:30:00Z',
          },
        ]),
      ),
    );
    const { table } = await openDrafts();

    expect(within(table).queryByText(unmanaged)).not.toBeInTheDocument();
    expect(within(table).getAllByRole('button', { name: /^Open Draft/ })).toHaveLength(1);
  });

  it('AC-004.4 Delete asks MSG42 and removes the Draft once confirmed', async () => {
    const { user, table } = await openDrafts();

    await user.click(within(table).getByRole('button', { name: DELETE }));
    const dialog = await screen.findByRole('dialog');
    expect(dialog).toHaveTextContent(msg('MSG42'));
    await user.click(within(dialog).getByRole('button', { name: 'Delete' }));

    expect(await within(table).findByText(msg('MSG04'))).toBeInTheDocument();
  });

  it('AC-004.5 shows MSG04 when the Draft is already gone', async () => {
    server.use(http.delete('*/api/v1/imports/drafts/:previewId', () => problem(404, 'MSG04')));
    const { user, table } = await openDrafts();

    await user.click(within(table).getByRole('button', { name: DELETE }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );

    expect(await screen.findAllByText(msg('MSG04'))).not.toHaveLength(0);
  });

  it('AC-004.5 shows MSG04 when the mock backend no longer has the Draft', async () => {
    server.use(
      http.get('*/api/v1/imports/drafts', () =>
        Response.json([
          {
            previewId: 902,
            source: 'JIRA_IMPORT',
            projectId: ITNET_ID,
            rowCount: 1,
            savedAt: '2026-10-17T02:30:00Z',
          },
        ]),
      ),
    );
    const user = userEvent.setup();
    renderApp('/import?tab=drafts', { role: 'PROJECT_MANAGER' });
    const table = await screen.findByRole('table', { name: 'Drafts' });

    // Draft 902 is absent on the mock backend: Delete hits the real 404 MSG04 handler.
    await user.click(await within(table).findByRole('button', { name: DELETE_GONE }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Delete' }),
    );

    expect(await screen.findAllByText(msg('MSG04'))).not.toHaveLength(0);
  });
});
