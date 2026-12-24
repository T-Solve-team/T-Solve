import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { invokeRemote, router } from '@forge/bridge';
import { message } from '../messages';
import { IssueAssistPart } from './IssueAssistPart';

jest.mock('@forge/bridge', () => ({ invokeRemote: jest.fn(), router: { navigate: jest.fn(), open: jest.fn() } }));

function show(mayDecide) {
  const part = { unavailable: false, detailUrl: null, reply: null, askedFirst: false, hasAskLog: false };
  render(<IssueAssistPart issueKey="SAM1-11" part={{ ...part, duplicate: { issueKey: 'SAM1-7', mayDecide } }} />);
}

const link = () => screen.queryByRole('button', { name: 'Link as duplicate' });
const dismiss = () => screen.queryByRole('button', { name: 'Not a duplicate' });

beforeEach(() => jest.resetAllMocks());

describe('PossibleDuplicate', () => {
  it('AC-015.20 AC-015.21 shows the other issue to every member and the decisions to a Resolver only', () => {
    show(false);

    expect(screen.getByText('Possible duplicate of')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'SAM1-7' }));
    expect(router.open).toHaveBeenCalledWith('/browse/SAM1-7');
    expect(link()).not.toBeInTheDocument();
    expect(dismiss()).not.toBeInTheDocument();
  });

  it.each([
    ['AC-015.22', 'Link as duplicate', 'CONFIRM', 'Linked as a duplicate of SAM1-7.'],
    ['AC-015.23', 'Not a duplicate', 'DISMISS', 'Marked as not a duplicate.'],
  ])('%s "%s" sends the decision once and replaces the warning', async (_id, label, decision, text) => {
    let respond;
    invokeRemote.mockReturnValueOnce(new Promise((resolve) => (respond = resolve)));
    show(true);

    fireEvent.click(screen.getByRole('button', { name: label }));
    expect(invokeRemote).toHaveBeenCalledWith({
      path: '/api/v1/jira-app/issues/SAM1-11/duplicate',
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: { decision },
    });
    expect(link()).toBeDisabled();
    expect(dismiss()).toBeDisabled();

    respond({ status: 204, body: null });
    expect(await screen.findByText(text)).toBeInTheDocument();
    expect(link()).not.toBeInTheDocument();
    expect(screen.queryByText('Possible duplicate of')).not.toBeInTheDocument();
  });

  it.each([
    [403, 'MSG08'],
    [409, 'MSG06'],
    [502, 'MSG06'],
  ])('AC-015.24 keeps the warning and the buttons when the server answers %s', async (status, code) => {
    invokeRemote.mockResolvedValueOnce({ status, body: { code } });
    show(true);

    fireEvent.click(link());

    expect(await screen.findByText(message(code))).toBeInTheDocument();
    expect(screen.getByText('Possible duplicate of')).toBeInTheDocument();
    expect(link()).toBeEnabled();
    expect(dismiss()).toBeEnabled();
  });
});
