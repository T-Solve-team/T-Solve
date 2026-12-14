import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { router } from '@forge/bridge';
import { message } from '../messages';
import { IssueAssistPart } from './IssueAssistPart';

jest.mock('@forge/bridge', () => ({ router: { navigate: jest.fn(), open: jest.fn() } }));

const SOURCE = { id: 's-1', title: 'Reset VPN profile', ticketUrl: 'https://acme.tsolve.io.vn/tickets/s-1', needsUpdate: true };
const REPLY = { commentedAt: '2026-12-14T02:12:00Z', commentId: '10042', confidence: 88, source: SOURCE };
const PART = { unavailable: false, detailUrl: 'https://acme.tsolve.io.vn/issue-assist/SAM1-11', reply: REPLY, askedFirst: false, hasAskLog: false };

function show(part, props = {}) {
  render(<IssueAssistPart issueKey="SAM1-11" part={part} timeZone="Asia/Ho_Chi_Minh" {...props} />);
}

beforeEach(() => jest.clearAllMocks());

describe('IssueAssistPart', () => {
  it('AC-015.13 shows MSG06 in place of the part when reading it failed', () => {
    show({ ...PART, unavailable: true });

    expect(screen.getByText(message('MSG06'))).toBeInTheDocument();
    expect(screen.queryByText(/AI replied/)).not.toBeInTheDocument();
  });

  it('AC-015.1 AC-015.2 AC-015.3 shows when the AI replied, its source and the links', () => {
    show(PART);

    expect(screen.getByText('AI replied · 14/12 09:12')).toBeInTheDocument();
    expect(screen.getByText('May be outdated')).toBeInTheDocument();
    expect(screen.getByText('· 88%')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'View comment' }));
    expect(router.navigate).toHaveBeenCalledWith('/browse/SAM1-11?focusedCommentId=10042');
    fireEvent.click(screen.getByRole('button', { name: 'Reset VPN profile' }));
    expect(router.open).toHaveBeenCalledWith(SOURCE.ticketUrl);
    fireEvent.click(screen.getByRole('button', { name: 'Open in T-Solve' }));
    expect(router.open).toHaveBeenCalledWith(PART.detailUrl);
    expect(screen.queryByText('Asked T-Solve first')).not.toBeInTheDocument();
  });

  it('AC-015.2 AC-015.19 shows the source title as text without a site address or Needs update', () => {
    const plain = { ...SOURCE, title: '<b>Reset</b>', ticketUrl: null, needsUpdate: false };
    render(<IssueAssistPart issueKey="SAM1-11" part={{ ...PART, detailUrl: null, reply: { ...REPLY, source: plain } }} />);

    expect(screen.getByText('<b>Reset</b>')).toBeInTheDocument();
    expect(screen.getByText(/^AI replied · \d{2}\/\d{2} \d{2}:\d{2}$/)).toBeInTheDocument();
    expect(screen.queryByText('May be outdated')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Open in T-Solve' })).not.toBeInTheDocument();
  });

  it('AC-015.4 AC-015.15 shows a restricted source and opens the conversation log', () => {
    const onViewLog = jest.fn();
    show({ ...PART, reply: { ...REPLY, source: null }, askedFirst: true, hasAskLog: true }, { onViewLog });

    expect(screen.getByText('Restricted source · 88%')).toBeInTheDocument();
    expect(screen.getByText('Asked T-Solve first')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'View conversation log' }));
    expect(onViewLog).toHaveBeenCalled();
  });

  it.each([
    [false, jest.fn()],
    [true, undefined],
  ])('AC-015.15 shows Asked T-Solve first without the log link (log %s)', (hasAskLog, onViewLog) => {
    show({ ...PART, reply: null, askedFirst: true, hasAskLog }, { onViewLog });

    expect(screen.getByText('Asked T-Solve first')).toBeInTheDocument();
    expect(screen.queryByText(/AI replied/)).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'View conversation log' })).not.toBeInTheDocument();
  });
});
