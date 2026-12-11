import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { server } from '@/mocks/server';
import { getGetKnowledgeGapMockHandler } from '@/shared/api/generated/knowledge-gap/knowledge-gap.msw';
import { problem } from '@/shared/api/mocks';
import { formatDate, formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp } from '@/test/render';
import { GAP_IDS, LINK_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';

function seededGap(id: string) {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

describe('KnowledgeGapDetailPage', () => {
  beforeAll(async () => {
    await import('./KnowledgeGapDetailPage');
  });

  it('AC-010.4 shows open topic fields, overdue due date and examples with kind, time and Issue Assist link', async () => {
    const gap = seededGap(GAP_IDS.itOverdue);
    const [web, issue, jiraApp] = gap.examples;
    if (!web || !issue || !jiraApp) {
      throw new Error('Expected three seeded examples on the IT overdue Knowledge gap');
    }

    renderApp(paths.knowledgeGapDetail(GAP_IDS.itOverdue), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: gap.title }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'Back to Knowledge gaps' })).toHaveAttribute(
      'href',
      paths.knowledgeGaps,
    );

    const details = screen.getByRole('region', { name: 'Details' });
    expect(within(details).getByText('Open')).toBeInTheDocument();
    expect(within(details).queryByText('Reopened')).not.toBeInTheDocument();
    expect(within(details).getByText('IT')).toBeInTheDocument();
    expect(within(details).getByText(String(gap.signalCountLast30Days))).toBeInTheDocument();
    expect(within(details).getByText(String(gap.signalCount))).toBeInTheDocument();
    expect(within(details).getByText(formatDateTime(gap.lastSignalAt))).toBeInTheDocument();
    expect(within(details).getByText(formatDateTime(gap.createdAt))).toBeInTheDocument();
    expect(within(details).getByText('Phạm Quốc Bảo')).toBeInTheDocument();
    expect(within(details).getByText(formatDate(gap.dueDate))).toBeInTheDocument();
    expect(within(details).getByText('Overdue')).toBeInTheDocument();
    expect(within(details).queryByText('Closed by')).not.toBeInTheDocument();
    expect(within(details).queryByText('Previous link')).not.toBeInTheDocument();

    const examples = screen.getByRole('list', { name: 'Examples' });
    const items = within(examples).getAllByRole('listitem');
    expect(items).toHaveLength(3);

    const [first, second, third] = items;
    if (!first || !second || !third) {
      throw new Error('Expected three example list items');
    }

    expect(within(first).getByText('Chatbot (Web)')).toBeInTheDocument();
    expect(within(first).getByText(formatDateTime(web.occurredAt))).toBeInTheDocument();
    expect(within(first).getByText(web.text)).toBeInTheDocument();

    expect(within(second).getByText('Issue')).toBeInTheDocument();
    expect(within(second).getByRole('link', { name: 'ITSUP-142' })).toHaveAttribute(
      'href',
      paths.issueAssistDetail('ITSUP-142'),
    );
    expect(within(second).getByText(formatDateTime(issue.occurredAt))).toBeInTheDocument();
    expect(within(second).getByText(issue.text)).toBeInTheDocument();

    expect(within(third).getByText('Chatbot (Jira App)')).toBeInTheDocument();
    expect(within(third).getByText(formatDateTime(jiraApp.occurredAt))).toBeInTheDocument();
    expect(within(third).getByText(jiraApp.text)).toBeInTheDocument();
  });

  it('AC-010.4 shows No Department and does not mark a future due date as overdue', async () => {
    const gap = seededGap(GAP_IDS.noDepartment);

    renderApp(paths.knowledgeGapDetail(GAP_IDS.noDepartment), { role: 'KNOWLEDGE_MANAGER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: gap.title }, { timeout: 5000 }),
    ).toBeInTheDocument();

    const details = screen.getByRole('region', { name: 'Details' });
    expect(within(details).getByText('No Department')).toBeInTheDocument();
    expect(within(details).getByText('Lê Thu Hương')).toBeInTheDocument();
    expect(within(details).getByText(formatDate(gap.dueDate))).toBeInTheDocument();
    expect(within(details).queryByText('Overdue')).not.toBeInTheDocument();
  });

  it('AC-010.4 shows closed topic closing time, closer name and Solution link to /tickets/<id>', async () => {
    const gap = seededGap(GAP_IDS.itClosed);
    const linkTitle = 'VPN disconnects every 10 minutes on home Wi-Fi';

    renderApp(paths.knowledgeGapDetail(GAP_IDS.itClosed), { role: 'TICKET_RESOLVER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: gap.title }, { timeout: 5000 }),
    ).toBeInTheDocument();

    const details = screen.getByRole('region', { name: 'Details' });
    expect(within(details).getByText('Closed')).toBeInTheDocument();
    expect(within(details).queryByText('Overdue')).not.toBeInTheDocument();
    expect(within(details).getByText('Closed at')).toBeInTheDocument();
    expect(within(details).getByText(formatDateTime(gap.closedAt))).toBeInTheDocument();
    expect(within(details).getByText('Closed by')).toBeInTheDocument();
    expect(within(details).getAllByText('Phạm Quốc Bảo')).toHaveLength(2);
    expect(within(details).getByText('Solution')).toBeInTheDocument();
    expect(within(details).getByRole('link', { name: linkTitle })).toHaveAttribute(
      'href',
      paths.ticketDetail(LINK_IDS.companySolution),
    );
  });

  it('AC-010.4 shows reopened topic mark, last reopening time and previous Wiki page link', async () => {
    const gap = seededGap(GAP_IDS.hrReopened);

    renderApp(paths.knowledgeGapDetail(GAP_IDS.hrReopened), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: gap.title }, { timeout: 5000 }),
    ).toBeInTheDocument();

    const details = screen.getByRole('region', { name: 'Details' });
    expect(within(details).getByText('Open')).toBeInTheDocument();
    expect(within(details).getByText('Reopened')).toBeInTheDocument();
    expect(within(details).getByText('Last reopened')).toBeInTheDocument();
    expect(within(details).getAllByText(formatDateTime(gap.reopenedAt))).toHaveLength(2);
    expect(within(details).getByText('Previous link')).toBeInTheDocument();
    expect(within(details).getByText('Wiki page')).toBeInTheDocument();
    expect(within(details).getByRole('link', { name: 'Employee handbook' })).toHaveAttribute(
      'href',
      paths.wikiDocument(LINK_IDS.hrHandbookWiki),
    );
    expect(screen.getByRole('link', { name: 'HRHELP-208' })).toHaveAttribute(
      'href',
      paths.issueAssistDetail('HRHELP-208'),
    );
  });

  it('AC-010.4 encodes special characters in Issue Assist example links', async () => {
    const gap = seededGap(GAP_IDS.itUnassigned);

    renderApp(paths.knowledgeGapDetail(GAP_IDS.itUnassigned), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: gap.title }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'A/B 1' })).toHaveAttribute(
      'href',
      '/issue-assist/A%2FB%201',
    );
    expect(paths.issueAssistDetail('A/B 1')).toBe('/issue-assist/A%2FB%201');
  });

  it.each([
    ['an unknown UUID', '00000000-0000-4000-8000-0000000e9999'],
    ['a non-UUID id', 'not-a-uuid'],
    ['an out-of-scope topic id', GAP_IDS.hrUnassigned],
  ] as const)(
    'AC-003.9 AC-010.4 shows the same 404 MSG04 state without retry for %s',
    async (_label, gapId) => {
      renderApp(paths.knowledgeGapDetail(gapId), { role: 'PROJECT_MANAGER' });

      expect(await screen.findByText(msg('MSG04'), {}, { timeout: 5000 })).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Back to Knowledge gaps' })).toHaveAttribute(
        'href',
        paths.knowledgeGaps,
      );
    },
  );

  it('AC-010.8 shows loading, then MSG06 with Try again on failure and reloads on retry (Edge 35)', async () => {
    const gap = seededGap(GAP_IDS.itOverdue);
    let release = () => {};
    const pending = new Promise<void>((resolve) => {
      release = resolve;
    });
    let attempts = 0;

    server.use(
      http.get('*/api/v1/knowledge-gaps/:gapId', async () => {
        attempts += 1;
        if (attempts === 1) {
          await pending;
          return problem(500);
        }
        return undefined;
      }),
    );

    const user = userEvent.setup();
    renderApp(paths.knowledgeGapDetail(GAP_IDS.itOverdue), { role: 'PROJECT_MANAGER' });

    expect(await screen.findByText('Loading ...', {}, { timeout: 5000 })).toBeInTheDocument();
    release();

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText(msg('MSG06'))).toBeInTheDocument();

    await user.click(within(alert).getByRole('button', { name: 'Try again' }));
    expect(await screen.findByRole('heading', { level: 2, name: gap.title })).toBeInTheDocument();
  });

  it('AC-010.9 renders title, link title and example text as plain text, never as HTML', async () => {
    const gap = seededGap(GAP_IDS.itClosed);
    const unsafeTitle = '<script>alert("title")</script>';
    const unsafeExample = '<img src=x onerror=alert(1)>';
    const unsafeLinkTitle = '<b>Bold wiki</b>';

    server.use(
      getGetKnowledgeGapMockHandler({
        ...gap,
        title: unsafeTitle,
        link: {
          type: 'WIKI_PAGE',
          id: LINK_IDS.companyWiki,
          title: unsafeLinkTitle,
        },
        examples: [
          {
            text: unsafeExample,
            kind: 'CHATBOT_WEB',
            occurredAt: '2026-12-08T10:00:00Z',
            issueKey: null,
          },
        ],
      }),
    );

    renderApp(paths.knowledgeGapDetail(GAP_IDS.itClosed), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole('heading', { level: 2, name: unsafeTitle }, { timeout: 5000 }),
    ).toBeInTheDocument();
    expect(screen.getByText(unsafeExample)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: unsafeLinkTitle })).toHaveAttribute(
      'href',
      paths.wikiDocument(LINK_IDS.companyWiki),
    );
    expect(screen.queryByText('Bold wiki')).not.toBeInTheDocument();
    expect(document.querySelector('script, img[src="x"]')).toBeNull();
  });

  it('AC-010.5 shows Assign and Rename to PM and KM on open topics, hides Assign when closed, and hides both from Ticket Resolvers', async () => {
    const pmOpen = renderApp(paths.knowledgeGapDetail(GAP_IDS.itUnassigned), {
      role: 'PROJECT_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itUnassigned).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Assign' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rename' })).toBeInTheDocument();
    pmOpen.unmount();

    const kmOpen = renderApp(paths.knowledgeGapDetail(GAP_IDS.noDepartment), {
      role: 'KNOWLEDGE_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.noDepartment).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Assign' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rename' })).toBeInTheDocument();
    kmOpen.unmount();

    const pmClosed = renderApp(paths.knowledgeGapDetail(GAP_IDS.itClosed), {
      role: 'PROJECT_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itClosed).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Assign' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Rename' })).toBeInTheDocument();
    pmClosed.unmount();

    renderApp(paths.knowledgeGapDetail(GAP_IDS.itOverdue), { role: 'TICKET_RESOLVER' });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itOverdue).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Assign' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rename' })).not.toBeInTheDocument();
  });

  it('AC-010.5 assigns and renames a Knowledge gap from the detail page and refreshes the displayed values', async () => {
    const assignmentRequests: string[] = [];
    const recordAssignment = ({ request }: { request: Request }) => {
      if (request.method === 'PUT' && new URL(request.url).pathname.endsWith('/assignment')) {
        assignmentRequests.push(new URL(request.url).pathname);
      }
    };
    server.events.on('request:start', recordAssignment);
    onTestFinished(() => {
      server.events.removeListener('request:start', recordAssignment);
    });

    const user = userEvent.setup();
    renderApp(paths.knowledgeGapDetail(GAP_IDS.itUnassigned), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itUnassigned).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Assign' }));
    const assignDialog = await screen.findByRole('dialog', { name: 'Assign' });
    const assigneeSelect = within(assignDialog).getByRole('combobox', { name: 'Assignee' });
    await user.click(assigneeSelect);
    await user.type(assigneeSelect, 'bao');
    await user.click(await screen.findByText('Phạm Quốc Bảo (bao.pham@company.example)'));

    const dueDateInput = within(assignDialog).getByLabelText('Due date');
    await user.click(dueDateInput);
    await user.type(dueDateInput, '31/12/2099{Tab}');
    await user.click(within(assignDialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    const details = screen.getByRole('region', { name: 'Details' });
    expect(await within(details).findByText('Phạm Quốc Bảo')).toBeInTheDocument();
    expect(within(details).getByText(formatDate('2099-12-31'))).toBeInTheDocument();

    expect(assignmentRequests).toEqual([
      `/api/v1/knowledge-gaps/${GAP_IDS.itUnassigned}/assignment`,
    ]);

    // The dialog closes after the save (antd starts its leave animation); jsdom needs the
    // animation end event to finish closing the antd dialog.
    await waitFor(() => expect(assignDialog).toHaveClass('ant-zoom-leave-active'));
    fireEvent(assignDialog, new Event('webkitAnimationEnd'));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Assign' })).not.toBeInTheDocument(),
    );
    await user.click(screen.getByRole('button', { name: 'Rename' }));
    const renameDialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(renameDialog).getByLabelText('Title');
    await user.clear(titleInput);
    await user.paste('Linux workstation SSO setup');
    await user.click(within(renameDialog).getByRole('button', { name: 'Save' }));

    expect(
      await screen.findByRole('heading', { level: 2, name: 'Linux workstation SSO setup' }),
    ).toBeInTheDocument();
  });

  it('AC-010.7 shows MSG08 and keeps input when an assignee-only PM submits Rename from the detail page', async () => {
    const user = userEvent.setup();
    renderApp(paths.knowledgeGapDetail(GAP_IDS.hrReopened), { role: 'PROJECT_MANAGER' });

    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.hrReopened).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Rename' }));
    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const titleInput = within(dialog).getByLabelText('Title');
    await user.clear(titleInput);
    await user.paste('Remote onboarding checklist');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(titleInput).toHaveValue('Remote onboarding checklist');
  });

  it('AC-010.6 shows Close to PM, KM and the assignee on open topics, and hides it when closed or not assigned', async () => {
    const pmOpen = renderApp(paths.knowledgeGapDetail(GAP_IDS.itUnassigned), {
      role: 'PROJECT_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itUnassigned).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Close' })).toBeInTheDocument();
    pmOpen.unmount();

    const kmOpen = renderApp(paths.knowledgeGapDetail(GAP_IDS.noDepartment), {
      role: 'KNOWLEDGE_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.noDepartment).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Close' })).toBeInTheDocument();
    kmOpen.unmount();

    const trAssigneeOpen = renderApp(paths.knowledgeGapDetail(GAP_IDS.itOverdue), {
      role: 'TICKET_RESOLVER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itOverdue).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Close' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Assign' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Rename' })).not.toBeInTheDocument();
    trAssigneeOpen.unmount();

    const pmClosed = renderApp(paths.knowledgeGapDetail(GAP_IDS.itClosed), {
      role: 'PROJECT_MANAGER',
    });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itClosed).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument();
    pmClosed.unmount();

    server.use(getGetKnowledgeGapMockHandler(seededGap(GAP_IDS.itUnassigned)));
    renderApp(paths.knowledgeGapDetail(GAP_IDS.itUnassigned), { role: 'TICKET_RESOLVER' });
    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itUnassigned).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument();
  });

  it('AC-010.6 closes an open Knowledge gap from the detail page as the assignee and refreshes the detail', async () => {
    const closeRequests: string[] = [];
    const recordClose = ({ request }: { request: Request }) => {
      if (request.method === 'POST' && new URL(request.url).pathname.endsWith('/close')) {
        closeRequests.push(new URL(request.url).pathname);
      }
    };
    server.events.on('request:start', recordClose);
    onTestFinished(() => {
      server.events.removeListener('request:start', recordClose);
    });

    const user = userEvent.setup();
    renderApp(paths.knowledgeGapDetail(GAP_IDS.itOverdue), { role: 'TICKET_RESOLVER' });

    expect(
      await screen.findByRole(
        'heading',
        { level: 2, name: seededGap(GAP_IDS.itOverdue).title },
        { timeout: 5000 },
      ),
    ).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Close' }));
    const closeDialog = await screen.findByRole('dialog', { name: 'Close' });
    const solutionSelect = await within(closeDialog).findByRole('combobox', { name: 'Solution' });
    await user.click(solutionSelect);
    await user.type(solutionSelect, 'vpn');
    await user.click(
      await screen.findByText('VPN disconnects every 10 minutes on home Wi-Fi (ITSUP)'),
    );
    await user.click(within(closeDialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG05'))).toBeInTheDocument();
    expect(closeRequests).toEqual([`/api/v1/knowledge-gaps/${GAP_IDS.itOverdue}/close`]);

    await waitFor(() => expect(closeDialog).toHaveClass('ant-zoom-leave-active'));
    fireEvent(closeDialog, new Event('webkitAnimationEnd'));
    await waitFor(() =>
      expect(screen.queryByRole('dialog', { name: 'Close' })).not.toBeInTheDocument(),
    );

    const solutionTitle = 'VPN disconnects every 10 minutes on home Wi-Fi';
    const details = screen.getByRole('region', { name: 'Details' });
    expect(await within(details).findByText('Closed')).toBeInTheDocument();
    expect(within(details).queryByText('Overdue')).not.toBeInTheDocument();
    expect(within(details).getByText('Closed by')).toBeInTheDocument();
    expect(within(details).getByRole('link', { name: solutionTitle })).toHaveAttribute(
      'href',
      paths.ticketDetail(LINK_IDS.companySolution),
    );
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument();
  });
});
