import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http } from 'msw';
import { MemoryRouter } from 'react-router';
import { server } from '@/mocks/server';
import { getGetKnowledgeGapMockHandler } from '@/shared/api/generated/knowledge-gap/knowledge-gap.msw';
import { problem } from '@/shared/api/mocks';
import type { Role } from '@/shared/auth';
import { formatDate, formatDateTime } from '@/shared/lib';
import { msg } from '@/shared/messages';
import { paths } from '@/shared/routing';
import { renderApp, renderWithProviders } from '@/test/render';
import { GAP_IDS, LINK_IDS } from '../mocks/data';
import { knowledgeGapStore } from '../mocks/state';
import { KnowledgeGapDetailPage } from './KnowledgeGapDetailPage';
import styles from './KnowledgeGapDetailPage.module.css';
import css from './KnowledgeGapDetailPage.module.css?raw';

function seededGap(id: string) {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

/** Opens the detail of a seeded topic and waits for its title. */
async function openDetail(gapId: string, role: Role) {
  const view = renderApp(paths.knowledgeGapDetail(gapId), { role });
  await screen.findByRole('heading', { level: 2, name: seededGap(gapId).title }, { timeout: 5000 });
  return view;
}

describe('KnowledgeGapDetailPage', () => {
  beforeAll(async () => {
    await import('./KnowledgeGapDetailPage');
  });

  it('AC-010.11 takes a Project Manager from the topic to a prefilled Manual entry, and after Publish back to the Close dialog', async () => {
    const user = userEvent.setup();
    const gap = seededGap(GAP_IDS.itOverdue);
    const { router } = await openDetail(GAP_IDS.itOverdue, 'PROJECT_MANAGER');
    await user.click(screen.getByRole('button', { name: 'Write Solution' }));

    expect(await screen.findByLabelText('Title', {}, { timeout: 5000 })).toHaveValue(gap.title);
    expect(router.state.location.search).toBe('?tab=manual');
    expect(screen.getByLabelText('Description')).toHaveValue(gap.examples[0]?.text);
    fireEvent.mouseDown(screen.getByRole('combobox', { name: 'Project' }));
    fireEvent.click(await screen.findByTitle('ITSUP · IT'));
    for (const label of ['Ticket ID', 'Root cause', 'Resolution steps']) {
      fireEvent.change(screen.getByLabelText(label), { target: { value: 'GAP-1' } });
    }
    expect(screen.queryByRole('button', { name: 'Close the Knowledge gap' })).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Publish' }));

    await user.click(await screen.findByRole('button', { name: 'Close the Knowledge gap' }));
    await waitFor(() =>
      expect(router.state.location.pathname).toBe(paths.knowledgeGapDetail(gap.id)),
    );
    expect(await screen.findByRole('dialog')).toHaveTextContent('Paste a link');
  });

  it('AC-010.12 offers Upload document to a Knowledge Manager and tells an assigned Ticket Resolver to write in Jira', async () => {
    const user = userEvent.setup();
    const view = await openDetail(GAP_IDS.itOverdue, 'KNOWLEDGE_MANAGER');
    expect(screen.queryByRole('button', { name: 'Write Solution' })).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Upload document' }));
    await waitFor(() => expect(view.router.state.location.pathname).toBe(paths.wikiUpload));
    view.unmount();

    const issueKey = seededGap(GAP_IDS.itOverdue).examples.find((e) => e.issueKey)?.issueKey;
    await openDetail(GAP_IDS.itOverdue, 'TICKET_RESOLVER');
    expect(screen.getByRole('alert')).toHaveTextContent('Write the Solution on a Jira issue');
    expect(screen.getByRole('link', { name: `Open ${issueKey}` })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Write Solution' })).toBeNull();
  });

  it('AC-010.4 shows the Solution as text to a Knowledge Manager, who cannot open Ticket Detail', async () => {
    seededGap(GAP_IDS.noDepartment).link = {
      type: 'SOLUTION',
      id: LINK_IDS.companySolution,
      title: 'VPN fix',
    };
    await openDetail(GAP_IDS.noDepartment, 'KNOWLEDGE_MANAGER');
    expect(screen.getByText('VPN fix')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'VPN fix' })).not.toBeInTheDocument();
  });

  it('AC-010.4 AC-010.9 BUG-824 shows the fields, examples and links of open, No Department, closed and reopened topics, and renders title, link title and example text as plain text, never as HTML', async () => {
    // An open overdue topic with examples of every kind and an Issue Assist link.
    const gap = seededGap(GAP_IDS.itOverdue);
    const [web, issue, jiraApp] = gap.examples;
    if (!web || !issue || !jiraApp) {
      throw new Error('Expected three seeded examples on the IT overdue Knowledge gap');
    }

    const overdueView = await openDetail(GAP_IDS.itOverdue, 'PROJECT_MANAGER');
    expect(screen.getByRole('link', { name: 'Back to Knowledge Gaps' })).toHaveAttribute(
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

    const items = within(screen.getByRole('list', { name: 'Examples' })).getAllByRole('listitem');
    expect(items).toHaveLength(3);
    const [first, second, third] = items;
    if (!first || !second || !third) throw new Error('Expected three example list items');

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
    overdueView.unmount();

    // A topic without a Department and a future due date.
    const noDepartment = seededGap(GAP_IDS.noDepartment);
    const noDepartmentView = await openDetail(GAP_IDS.noDepartment, 'KNOWLEDGE_MANAGER');
    const noDepartmentDetails = screen.getByRole('region', { name: 'Details' });
    expect(within(noDepartmentDetails).getByText('No Department')).toBeInTheDocument();
    expect(within(noDepartmentDetails).getByText('Lê Thu Hương')).toBeInTheDocument();
    expect(
      within(noDepartmentDetails).getByText(formatDate(noDepartment.dueDate)),
    ).toBeInTheDocument();
    expect(within(noDepartmentDetails).queryByText('Overdue')).not.toBeInTheDocument();
    noDepartmentView.unmount();

    // A closed topic with its closing time, closer and Solution link.
    const closed = seededGap(GAP_IDS.itClosed);
    const closedView = await openDetail(GAP_IDS.itClosed, 'TICKET_RESOLVER');
    const closedDetails = screen.getByRole('region', { name: 'Details' });
    expect(within(closedDetails).getByText('Closed')).toBeInTheDocument();
    expect(within(closedDetails).queryByText('Overdue')).not.toBeInTheDocument();
    expect(within(closedDetails).getByText('Closed at')).toBeInTheDocument();
    expect(within(closedDetails).getByText(formatDateTime(closed.closedAt))).toBeInTheDocument();
    expect(within(closedDetails).getByText('Closed by')).toBeInTheDocument();
    expect(within(closedDetails).getAllByText('Phạm Quốc Bảo')).toHaveLength(2);
    expect(within(closedDetails).getByText('Solution')).toBeInTheDocument();
    expect(
      within(closedDetails).getByRole('link', {
        name: 'VPN disconnects every 10 minutes on home Wi-Fi',
      }),
    ).toHaveAttribute('href', paths.ticketDetail(LINK_IDS.companySolution));
    closedView.unmount();

    // A reopened topic with its last reopening and previous Wiki page link.
    const reopened = seededGap(GAP_IDS.hrReopened);
    const reopenedView = await openDetail(GAP_IDS.hrReopened, 'PROJECT_MANAGER');
    const reopenedDetails = screen.getByRole('region', { name: 'Details' });
    expect(within(reopenedDetails).getByText('Open')).toBeInTheDocument();
    expect(within(reopenedDetails).getByText('Reopened')).toBeInTheDocument();
    expect(within(reopenedDetails).getByText('Last reopened')).toBeInTheDocument();
    expect(within(reopenedDetails).getAllByText(formatDateTime(reopened.reopenedAt))).toHaveLength(
      2,
    );
    expect(within(reopenedDetails).getByText('Previous link')).toBeInTheDocument();
    expect(within(reopenedDetails).getByText('Wiki page')).toBeInTheDocument();
    expect(
      within(reopenedDetails).getByRole('link', { name: 'Employee handbook' }),
    ).toHaveAttribute('href', paths.wikiDocument(LINK_IDS.hrHandbookWiki));
    expect(screen.getByRole('link', { name: 'HRHELP-208' })).toHaveAttribute(
      'href',
      paths.issueAssistDetail('HRHELP-208'),
    );
    reopenedView.unmount();

    // Special characters of an Issue key are encoded in its link.
    const unassignedView = await openDetail(GAP_IDS.itUnassigned, 'PROJECT_MANAGER');
    expect(screen.getByRole('link', { name: 'A/B 1' })).toHaveAttribute(
      'href',
      '/issue-assist/A%2FB%201',
    );
    expect(paths.issueAssistDetail('A/B 1')).toBe('/issue-assist/A%2FB%201');
    unassignedView.unmount();

    // Titles, link titles and example texts are text, never HTML.
    const unsafeTitle = '<script>alert("title")</script>';
    const unsafeExample = '<img src=x onerror=alert(1)>';
    const unsafeLinkTitle = '<b>Bold wiki</b>';
    server.use(
      getGetKnowledgeGapMockHandler({
        ...closed,
        title: unsafeTitle,
        link: { type: 'WIKI_PAGE', id: LINK_IDS.companyWiki, title: unsafeLinkTitle },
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

  it('AC-003.9 AC-010.4 shows the same 404 MSG04 state without retry for an unknown UUID, a non-UUID id, an out-of-scope topic and a missing id', async () => {
    for (const gapId of [
      '00000000-0000-4000-8000-0000000e9999',
      'not-a-uuid',
      GAP_IDS.hrUnassigned,
    ]) {
      const view = renderApp(paths.knowledgeGapDetail(gapId), { role: 'PROJECT_MANAGER' });
      expect(
        await screen.findByText(msg('MSG04'), {}, { timeout: 5000 }),
        gapId,
      ).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
      expect(screen.getByRole('link', { name: 'Back to Knowledge Gaps' })).toHaveAttribute(
        'href',
        paths.knowledgeGaps,
      );
      view.unmount();
    }

    // The component alone, without a gapId route parameter.
    renderWithProviders(
      <MemoryRouter>
        <KnowledgeGapDetailPage />
      </MemoryRouter>,
      { role: 'PROJECT_MANAGER' },
    );
    expect(screen.getByText(msg('MSG04'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Try again' })).not.toBeInTheDocument();
  });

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

  it('AC-010.5 puts the primary Assign last (BUG-815)', async () => {
    await openDetail(GAP_IDS.itUnassigned, 'PROJECT_MANAGER');
    const assign = screen.getByRole('button', { name: 'Assign' });
    expect(assign.parentElement?.lastElementChild).toBe(assign);
  });

  it('AC-010.5 AC-010.6 shows Assign, Rename and Close by role and state: PM and KM on open topics, the assignee only Close, nobody else anything', async () => {
    const cases = [
      // [topic, role, Assign, Rename, Close]
      [GAP_IDS.itUnassigned, 'PROJECT_MANAGER', true, true, true],
      [GAP_IDS.noDepartment, 'KNOWLEDGE_MANAGER', true, true, true],
      [GAP_IDS.itClosed, 'PROJECT_MANAGER', false, true, false],
      [GAP_IDS.itOverdue, 'TICKET_RESOLVER', false, false, true],
      [GAP_IDS.itUnassigned, 'TICKET_RESOLVER', false, false, false],
    ] as const;
    for (const [gapId, role, assign, rename, close] of cases) {
      if (role === 'TICKET_RESOLVER' && !close) {
        // The seeded API hides a topic from a Ticket Resolver who is not its assignee.
        server.use(getGetKnowledgeGapMockHandler(seededGap(gapId)));
      }
      const view = await openDetail(gapId, role);
      expect(screen.queryByRole('button', { name: 'Assign' }) !== null, `${gapId} Assign`).toBe(
        assign,
      );
      expect(screen.queryByRole('button', { name: 'Rename' }) !== null, `${gapId} Rename`).toBe(
        rename,
      );
      expect(screen.queryByRole('button', { name: 'Close' }) !== null, `${gapId} Close`).toBe(
        close,
      );
      view.unmount();
    }
  });

  it('AC-010.5 AC-010.7 assigns and renames a Knowledge gap from the detail page and refreshes the displayed values, and keeps the input when an assignee-only PM is refused', async () => {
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
    const view = await openDetail(GAP_IDS.itUnassigned, 'PROJECT_MANAGER');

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
    await waitFor(() => expect(renameDialog).toHaveClass('ant-zoom-leave-active'));
    view.unmount();

    // An assignee-only PM may not rename the topic of another Department (403 MSG08).
    await openDetail(GAP_IDS.hrReopened, 'PROJECT_MANAGER');
    await user.click(screen.getByRole('button', { name: 'Rename' }));
    const dialog = await screen.findByRole('dialog', { name: 'Rename' });
    const input = within(dialog).getByLabelText('Title');
    await user.clear(input);
    await user.paste('Remote onboarding checklist');
    await user.click(within(dialog).getByRole('button', { name: 'Save' }));

    expect(await screen.findByText(msg('MSG08'))).toBeInTheDocument();
    expect(input).toHaveValue('Remote onboarding checklist');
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
    await openDetail(GAP_IDS.itOverdue, 'TICKET_RESOLVER');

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

    const details = screen.getByRole('region', { name: 'Details' });
    expect(await within(details).findByText('Closed')).toBeInTheDocument();
    expect(within(details).queryByText('Overdue')).not.toBeInTheDocument();
    expect(within(details).getByText('Closed by')).toBeInTheDocument();
    expect(
      within(details).getByRole('link', { name: 'VPN disconnects every 10 minutes on home Wi-Fi' }),
    ).toHaveAttribute('href', paths.ticketDetail(LINK_IDS.companySolution));
    expect(screen.queryByRole('button', { name: 'Close' })).not.toBeInTheDocument();
  });

  it('writes the name of the gap in the heading font (BUG-697)', async () => {
    await openDetail(GAP_IDS.itOverdue, 'PROJECT_MANAGER');
    // jsdom applies no CSS Module: pin the class and the rule it carries.
    const name = seededGap(GAP_IDS.itOverdue).title;
    expect(screen.getByRole('heading', { level: 2, name })).toHaveClass(styles.title ?? 'missing');
    expect(css).toMatch(/\.title\.title \{[^}]*font-family: var\(--font-heading\)/);
  });

  it('puts the back link and the buttons in one bar, as Ticket Detail does (BUG-698)', async () => {
    await openDetail(GAP_IDS.itOverdue, 'PROJECT_MANAGER');
    const bar = screen
      .getByRole('link', { name: 'Back to Knowledge Gaps' })
      .closest<HTMLElement>(`.${styles.bar ?? 'missing'}`);
    if (!bar) throw new Error('Expected the back link in the bar');
    for (const name of ['Assign', 'Write Solution', 'Rename', 'Close']) {
      expect(within(bar).getByRole('button', { name })).toBeInTheDocument();
    }
  });
});
