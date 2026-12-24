import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { server } from '@/mocks/server';
import { problem } from '@/shared/api/mocks';
import { msg } from '@/shared/messages';
import { renderApp } from '@/test/render';
import { ticketUuid } from '../mocks/data';
import { reviewStore } from '../mocks/state';

const detailPath = `/tickets/${ticketUuid(1)}`;
const aiReviewEndpoint = '*/api/v1/tickets/:ticketId/ai-review';

describe('AI check on Ticket Detail', () => {
  it('AC-015.1 AC-015.5 offers AI check to the managing Project Manager, shows a loading state, then the findings grouped by severity as plain text, then MSG_NEW_AI_REVIEW_2 when the AI finds no issue', async () => {
    const user = userEvent.setup();
    renderApp(detailPath);
    const button = await screen.findByRole('button', { name: 'AI check' }, { timeout: 5000 });
    expect(button).toBeEnabled();

    let finish: (() => void) | undefined;
    const pending = new Promise<void>((resolve) => {
      finish = resolve;
    });
    server.use(
      http.post(aiReviewEndpoint, async () => {
        await pending;
        return HttpResponse.json({
          findings: [
            {
              field: 'ROOT_CAUSE',
              severity: 'HIGH',
              issue: '<b>Not the cause</b>',
              suggestion: 'Explain the lease.',
            },
            { field: 'SCOPE', severity: 'HIGH', issue: 'Too wide', suggestion: 'Name the office.' },
            { field: 'GENERAL', severity: 'LOW', issue: 'Short', suggestion: 'Add detail.' },
          ],
        });
      }),
    );
    await user.click(button);
    try {
      await waitFor(() => expect(button).toBeDisabled());
      expect(button).toHaveAttribute('aria-busy', 'true');
      expect(screen.getByRole('button', { name: 'Approve' })).toBeEnabled();
    } finally {
      finish?.();
    }
    const high = await screen.findByRole('list', { name: 'High' });
    expect(button).toBeEnabled();
    const items = within(high).getAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(items[0]).toHaveTextContent('Root cause');
    expect(items[0]).toHaveTextContent('<b>Not the cause</b>');
    expect(items[0]).toHaveTextContent('Explain the lease.');
    expect(items[0]?.querySelector('b')).toBeNull();
    expect(items[1]).toHaveTextContent('Scope');
    expect(
      within(screen.getByRole('list', { name: 'Low' })).getByRole('listitem'),
    ).toHaveTextContent('General');
    expect(screen.queryByRole('list', { name: 'Medium' })).not.toBeInTheDocument();

    server.use(http.post(aiReviewEndpoint, () => HttpResponse.json({ findings: [] })));
    await user.click(button);
    expect(await screen.findByText(msg('MSG_NEW_AI_REVIEW_2'))).toBeInTheDocument();
    expect(screen.queryByRole('list', { name: 'High' })).not.toBeInTheDocument();
  });

  it('AC-015.6 shows MSG_NEW_AI_REVIEW_1 with retry and keeps the decision controls working', async () => {
    server.use(http.post(aiReviewEndpoint, () => problem(503, 'MSG_NEW_AI_REVIEW_1')));
    const user = userEvent.setup();
    renderApp(detailPath);
    await user.click(await screen.findByRole('button', { name: 'AI check' }, { timeout: 5000 }));
    expect(await screen.findByText(msg('MSG_NEW_AI_REVIEW_1'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Reject' })).toBeEnabled();
    expect(screen.getByRole('button', { name: 'Request Changes' })).toBeEnabled();

    server.resetHandlers();
    await user.click(screen.getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('list', { name: 'High' })).toBeInTheDocument();
    expect(screen.queryByText(msg('MSG_NEW_AI_REVIEW_1'))).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Approve' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Approve ticket' }),
    );
    expect(await screen.findByText(msg('MSG14', { count: 1 }))).toBeInTheDocument();
    expect(reviewStore.history).toHaveLength(1);
  });
});
