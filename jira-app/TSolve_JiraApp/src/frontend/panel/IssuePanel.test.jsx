import React from 'react';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { useProductContext } from '@forge/react';
import { events, invokeRemote, requestJira, showFlag } from '@forge/bridge';
import {
  getAskLog,
  getIssuePanel,
  getReviewFeedback,
  openSolutionForm,
} from '../api/tsolveClient';
import { LABELS } from '../form/SolutionFormModal';
import { message } from '../messages';
import { PANEL_LABELS, IssuePanel } from './IssuePanel';

jest.mock('@forge/bridge', () => ({
  events: { on: jest.fn(() => Promise.resolve({ unsubscribe: jest.fn() })) },
  requestJira: jest.fn(),
  router: { navigate: jest.fn(() => Promise.resolve()) },
  showFlag: jest.fn(),
  invokeRemote: jest.fn(),
}));

jest.mock('../api/tsolveClient', () => {
  const actual = jest.requireActual('../api/tsolveClient');
  return {
    ...actual,
    getIssuePanel: jest.fn(),
    getReviewFeedback: jest.fn(),
    openSolutionForm: jest.fn(),
    getAskLog: jest.fn(),
  };
});

const PANEL = { linked: true, ticketStatus: null, hasDraft: false, mayOpenForm: true };
const QUESTION = { code: 'MSG81', answers: ['SOLVED', 'NOT_SOLVED'] };
const SECTIONS = { symptoms: 'Drops', rootCause: 'Old', resolutionSteps: 'Update', workaround: '', scopeOfApplicability: 'All' };

function issueIn(category) {
  requestJira.mockResolvedValue({
    ok: true,
    json: async () => ({ fields: { status: { statusCategory: { key: category } }, summary: 'VPN', description: null } }),
  });
}

beforeEach(() => {
  jest.clearAllMocks();
  useProductContext.mockReturnValue({ accountId: 'me', extension: { issue: { key: 'ITSUP-12' } } });
  issueIn('done');
});

async function show(panel) {
  getIssuePanel.mockResolvedValue(panel);
  render(<IssuePanel />);
  await waitFor(() => expect(screen.queryByRole('progressbar')).not.toBeInTheDocument());
}

describe('IssuePanel', () => {
  it.each([
    [true, message('MSG65')],
    [false, PANEL_LABELS.notMatched],
  ])('AC-016.1 AC-008.1 puts the Reporter question first when linked is %s', async (linked, below) => {
    await show({ ...PANEL, linked, suggestionQuestion: QUESTION, ticketStatus: 'PENDING_REVIEW', mayOpenForm: false });

    const title = screen.getByRole('heading', { name: 'Did this suggestion solve your problem?' });
    expect(title.closest('section')).toHaveAttribute('data-appearance', 'information');
    expect(title.compareDocumentPosition(screen.getByText(below))).toBe(Node.DOCUMENT_POSITION_FOLLOWING);
    expect(screen.getAllByRole('button')).toHaveLength(2);
    expect(screen.getByRole('button', { name: 'Solved' })).toHaveAttribute('data-appearance', 'primary');
    expect(screen.getByRole('button', { name: 'Not solved' })).not.toHaveAttribute('data-appearance');
    expect(screen.queryByRole('link')).not.toBeInTheDocument();
  });

  it('AC-016.3 keeps the rest of the panel in place when the answer is refused', async () => {
    await show({ ...PANEL, suggestionQuestion: QUESTION });
    const writeSolution = screen.getByRole('button', { name: PANEL_LABELS.writeSolution });
    invokeRemote.mockResolvedValueOnce({ status: 409, body: { code: 'MSG06' } });

    fireEvent.click(screen.getByRole('button', { name: 'Solved' }));

    expect(await screen.findByText(message('MSG06'))).toBeInTheDocument();
    expect(writeSolution).toBeInTheDocument();
    expect(writeSolution).toBeEnabled();
    expect(getIssuePanel).toHaveBeenCalledTimes(1);
  });

  it('AC-016.4 clears the answer when a panel refresh no longer includes the question', async () => {
    await show({ ...PANEL, suggestionQuestion: QUESTION });
    invokeRemote.mockResolvedValueOnce({ status: 200, body: { code: 'MSG82' } });
    fireEvent.click(screen.getByRole('button', { name: 'Solved' }));
    expect(await screen.findByText(message('MSG82'))).toBeInTheDocument();

    getIssuePanel.mockResolvedValue(PANEL);
    await act(async () => events.on.mock.calls[0][1]());

    expect(screen.queryByText(message('MSG81'))).not.toBeInTheDocument();
    expect(screen.queryByText(message('MSG82'))).not.toBeInTheDocument();
    expect(screen.queryByText(message('MSG83'))).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: PANEL_LABELS.writeSolution })).toBeInTheDocument();
  });

  it('AC-008.1 AC-016.4 shows only the unmatched account text without a Reporter question', async () => {
    await show({ linked: false, ticketStatus: null, hasDraft: false, mayOpenForm: false });

    expect(
      screen.getByText('Your Jira account is not matched to a T-Solve account. Ask your T-Solve Admin if you need access.'),
    ).toBeInTheDocument();
    expect(screen.queryByText(message('MSG62'))).not.toBeInTheDocument();
    expect(screen.queryAllByRole('button')).toHaveLength(0);
    expect(screen.queryAllByRole('link')).toHaveLength(0);
  });

  it.each([
    ['done', true, 'No Solution for this issue yet.'],
    ['indeterminate', true, 'No Solution for this issue yet. A Solution can be written when the issue is Done.'],
  ])('AC-008.17 says there is no Solution when nothing else shows (%s)', async (category, linked, text) => {
    issueIn(category);
    await show({ ...PANEL, linked, mayOpenForm: false });
    expect(await screen.findByText(text)).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it.each([
    ['CHANGES_REQUESTED', 'Changes requested.'],
    ['REJECTED', 'Solution rejected.'],
  ])('AC-008.17 names the status %s when there is no feedback for the viewer', async (ticketStatus, text) => {
    getReviewFeedback.mockRejectedValue(new Error('no feedback'));
    await show({ ...PANEL, ticketStatus, mayOpenForm: false });
    expect(await screen.findByText(text)).toBeInTheDocument();
    expect(screen.queryByText(/^No Solution for this issue yet/)).not.toBeInTheDocument();
  });

  it('AC-008.17 names Changes requested beside the button when the feedback cannot be read', async () => {
    getReviewFeedback.mockRejectedValue(new Error('down'));
    await show({ ...PANEL, ticketStatus: 'CHANGES_REQUESTED', mayResubmit: true, mayOpenForm: false });
    expect(await screen.findByText('Changes requested.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: PANEL_LABELS.editAndResubmit })).toBeInTheDocument();
  });

  it('AC-004.14 names the existing Solution in the flag and reads the panel again', async () => {
    openSolutionForm.mockResolvedValue({ mayOpen: true, origin: 'DRAFT', sections: SECTIONS, message: null, suggested: { id: 's-1', title: 'Reset VPN', ticketUrl: 'https://acme.test/tickets/s-1', similarity: 93, canUse: true } });
    invokeRemote.mockResolvedValue({ status: 204 });
    await show(PANEL);

    fireEvent.click(screen.getByRole('button', { name: PANEL_LABELS.writeSolution }));
    fireEvent.click(await screen.findByRole('button', { name: LABELS.solvedWithExisting }));
    fireEvent.click(screen.getByRole('button', { name: LABELS.solvedWithThis }));

    await waitFor(() =>
      expect(showFlag).toHaveBeenCalledWith(
        expect.objectContaining({ title: 'Recorded as solved with Reset VPN.', type: 'success' }),
      ),
    );
    expect(invokeRemote).toHaveBeenCalledWith(
      expect.objectContaining({ path: expect.stringContaining('/issues/ITSUP-12/solution-use'), body: { solutionId: 's-1' } }),
    );
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(getIssuePanel).toHaveBeenCalledTimes(2);
  });

  it('AC-008.17 shows no empty text beside Write Solution', async () => {
    await show(PANEL);
    expect(screen.getByRole('button', { name: PANEL_LABELS.writeSolution })).toBeInTheDocument();
    expect(screen.queryByText(/^No Solution for this issue yet/)).not.toBeInTheDocument();
  });

  it.each([
    ['MSG150', 'MSG150'],
    ['MSG08', 'MSG06'],
  ])('AC-008.18 a refusal with %s shows %s', async (code, shown) => {
    getIssuePanel.mockRejectedValue(Object.assign(new Error(code), { code }));
    render(<IssuePanel />);
    expect(await screen.findByText(message(shown))).toBeInTheDocument();
  });

  it('AC-008.2 shows MSG65 while the ticket is in Pending review', async () => {
    await show({ ...PANEL, ticketStatus: 'PENDING_REVIEW', mayOpenForm: false });

    expect(screen.getByText(message('MSG65'))).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: PANEL_LABELS.writeSolution })).not.toBeInTheDocument();
  });

  it('AC-008.7 shows the change request with the manager and comment (MSG64)', async () => {
    getReviewFeedback.mockResolvedValue({ code: 'MSG64', params: { manager_name: 'Le Minh', comment: 'Add steps' } });

    await show({ ...PANEL, ticketStatus: 'CHANGES_REQUESTED', mayOpenForm: false });

    expect(await screen.findByText(/Changes requested by Le Minh: "Add steps"/)).toBeInTheDocument();
  });

  it('AC-008.3 shows MSG77 and reopens the form with the Draft', async () => {
    openSolutionForm.mockResolvedValue({ mayOpen: true, origin: 'DRAFT', sections: SECTIONS, message: null });
    await show({ ...PANEL, hasDraft: true });

    expect(screen.getByText(message('MSG77'))).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: PANEL_LABELS.continueDraft }));

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    expect(screen.getByLabelText(/^Symptoms/)).toHaveValue('Drops');
  });

  it('AC-008.11 hides MSG77 and Continue draft while the issue is not Done', async () => {
    issueIn('indeterminate');
    await show({ ...PANEL, hasDraft: true });

    expect(screen.queryByText(message('MSG77'))).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-008.11 shows the kept Draft again once the issue is Done again', async () => {
    issueIn('indeterminate');
    await show({ ...PANEL, hasDraft: true });
    issueIn('done');

    await act(async () => events.on.mock.calls[0][1]({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));

    expect(screen.getByText(message('MSG77'))).toBeInTheDocument();
    expect(screen.getByRole('button', { name: PANEL_LABELS.continueDraft })).toBeInTheDocument();
  });

  it('AC-008.11 re-checks the status on Continue draft and opens nothing once the issue left Done', async () => {
    await show({ ...PANEL, hasDraft: true });
    issueIn('indeterminate');

    fireEvent.click(screen.getByRole('button', { name: PANEL_LABELS.continueDraft }));

    await waitFor(() => expect(screen.queryByText(message('MSG77'))).not.toBeInTheDocument());
    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('AC-012.1 AC-012.2 offers Edit and resubmit with MSG64 and opens the resubmission form', async () => {
    getReviewFeedback.mockResolvedValue({ code: 'MSG64', params: { manager_name: 'Le Minh', comment: 'Add steps' } });
    openSolutionForm.mockResolvedValue({ mayOpen: true, origin: 'TICKET', sections: SECTIONS, message: null });
    await show({ ...PANEL, ticketStatus: 'CHANGES_REQUESTED', mayOpenForm: false, mayResubmit: true });

    fireEvent.click(await screen.findByRole('button', { name: PANEL_LABELS.editAndResubmit }));

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    expect(openSolutionForm).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN', description: '', resubmit: true });
    expect(screen.getByLabelText(/^Symptoms/)).toHaveValue('Drops');
    expect(screen.getAllByText(/Changes requested by Le Minh: "Add steps"/)).toHaveLength(2);
  });

  it('AC-008.9 shows who rejected the ticket and why, with no button', async () => {
    getReviewFeedback.mockResolvedValue({
      code: 'REJECTED',
      params: { manager_name: 'Le Minh', reason: 'Wrong root cause' },
    });
    await show({ ...PANEL, ticketStatus: 'REJECTED', mayOpenForm: false, mayResubmit: false });

    expect(await screen.findByText('Rejected by Le Minh: "Wrong root cause".')).toBeInTheDocument();
    expect(getReviewFeedback).toHaveBeenCalledWith('ITSUP-12');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-008.10 shows that the Solution is published with its scope, with no button', async () => {
    await show({ ...PANEL, ticketStatus: 'PUBLISHED', mayOpenForm: false, mayResubmit: false, solutionScope: 'COMPANY' });

    expect(await screen.findByText('Solution approved and published. Scope: Whole company.')).toBeInTheDocument();
    expect(getReviewFeedback).not.toHaveBeenCalled();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-008.12 reads the feedback of a ticket in Needs update and shows its reason, with no button', async () => {
    getReviewFeedback.mockResolvedValue({ code: 'NEEDS_UPDATE', params: { reason: 'Marked wrong' } });
    await show({ ...PANEL, ticketStatus: 'NEEDS_UPDATE', mayOpenForm: false, mayResubmit: false });

    expect(await screen.findByText('This Solution may be outdated or wrong: "Marked wrong".')).toBeInTheDocument();
    expect(getReviewFeedback).toHaveBeenCalledWith('ITSUP-12');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-015.1 shows a member what the AI told the Reporter below the Solution status', async () => {
    const issueAssist = { unavailable: false, detailUrl: null, reply: null, askedFirst: true, hasAskLog: false };
    await show({ ...PANEL, issueAssist });

    expect(await screen.findByText('Asked T-Solve first')).toBeInTheDocument();
  });

  it('AC-015.15 opens and closes the conversation log from the Issue Assist part', async () => {
    getAskLog.mockResolvedValue([]);
    const issueAssist = { unavailable: false, detailUrl: null, reply: null, askedFirst: true, hasAskLog: true };
    await show({ ...PANEL, issueAssist });

    fireEvent.click(await screen.findByRole('button', { name: 'View conversation log' }));
    expect(await screen.findByText('Conversation log')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Close dialog' }));
    expect(screen.queryByText('Conversation log')).not.toBeInTheDocument();
  });

  it('AC-012.3 offers no Edit and resubmit when the viewer may not resubmit', async () => {
    getReviewFeedback.mockResolvedValue(null);
    await show({ ...PANEL, ticketStatus: 'CHANGES_REQUESTED', mayOpenForm: false, mayResubmit: false });

    expect(screen.queryByRole('button', { name: PANEL_LABELS.editAndResubmit })).not.toBeInTheDocument();
  });

  it('AC-001.4 offers the form button only while the issue is Done', async () => {
    await show(PANEL);
    expect(screen.getByRole('button', { name: PANEL_LABELS.writeSolution })).toBeInTheDocument();
  });

  it('AC-001.4 hides the form button while the issue is not Done', async () => {
    issueIn('indeterminate');
    await show(PANEL);

    expect(screen.queryByRole('button', { name: PANEL_LABELS.writeSolution })).not.toBeInTheDocument();
  });

  it('re-checks the status on Write Solution and hides the button once the issue left Done (BUG-231)', async () => {
    await show(PANEL);
    issueIn('indeterminate');

    fireEvent.click(screen.getByRole('button', { name: PANEL_LABELS.writeSolution }));

    await waitFor(() =>
      expect(screen.queryByRole('button', { name: PANEL_LABELS.writeSolution })).not.toBeInTheDocument(),
    );
    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('reloads when Jira says the issue changed (BUG-231)', async () => {
    await show(PANEL);
    issueIn('indeterminate');

    await act(async () => events.on.mock.calls[0][1]({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));

    expect(screen.queryByRole('button', { name: PANEL_LABELS.writeSolution })).not.toBeInTheDocument();
  });

  it('shows no Published-ticket search (spec change 2026-11-14)', async () => {
    await show(PANEL);

    expect(screen.queryByRole('textbox')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Search' })).not.toBeInTheDocument();
  });
});
