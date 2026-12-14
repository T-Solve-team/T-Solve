import React from 'react';
import { fireEvent, render, screen } from '@testing-library/react';
import { getAskLog } from '../api/tsolveClient';
import { message } from '../messages';
import { AskLogModal } from './AskLogModal';

jest.mock('../api/tsolveClient', () => ({ getAskLog: jest.fn() }));

const LOG = [
  {
    question: 'VPN fails',
    askedAt: '2026-12-14T02:00:00Z',
    outcome: 'ANSWERED',
    answerText: 'Reset the profile [1]',
    citations: [{ type: 'WIKI_DOCUMENT', number: 1, wikiDocumentId: 'd-1', title: 'VPN guide' }],
  },
  { question: 'Still failing', askedAt: '2026-12-14T02:05:00Z', outcome: 'NO_SOURCE', answerText: '', citations: [] },
];

beforeEach(() => jest.clearAllMocks());

describe('AskLogModal', () => {
  it('AC-015.16 lists each question with its time and its answer as the Ask T-Solve page showed it', async () => {
    getAskLog.mockResolvedValue(LOG);
    const onClose = jest.fn();
    render(<AskLogModal issueKey="SAM1-20" timeZone="Asia/Ho_Chi_Minh" onClose={onClose} />);

    expect(await screen.findByText('VPN fails')).toBeInTheDocument();
    expect(screen.getByText('Conversation log')).toBeInTheDocument();
    expect(screen.getByText('14/12 09:00')).toBeInTheDocument();
    expect(screen.getByText('[1] VPN guide · Wiki document')).toBeInTheDocument();
    expect(screen.getByText(message('MSG109'))).toBeInTheDocument();
    expect(getAskLog).toHaveBeenCalledWith('SAM1-20');
    fireEvent.click(screen.getByRole('button', { name: 'Close dialog' }));
    expect(onClose).toHaveBeenCalled();
  });

  it('AC-015.17 shows MSG06 when the log cannot be read', async () => {
    getAskLog.mockRejectedValue(new Error('down'));
    render(<AskLogModal issueKey="SAM1-20" onClose={jest.fn()} />);

    expect(await screen.findByText(message('MSG06'))).toBeInTheDocument();
  });
});
