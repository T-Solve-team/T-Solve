import React from 'react';
import { act, fireEvent, render, screen } from '@testing-library/react';
import { invokeRemote } from '@forge/bridge';
import { ASK_TIMEOUT_MS } from '../api/tsolveClient';
import { message } from '../messages';
import { ReporterQuestion } from './ReporterQuestion';

jest.mock('@forge/bridge', () => ({ invokeRemote: jest.fn() }));

const QUESTION = { code: 'MSG81', answers: ['SOLVED', 'NOT_SOLVED'] };

describe('ReporterQuestion', () => {
  beforeEach(() => {
    invokeRemote.mockReset();
    render(<ReporterQuestion issueKey="ITSUP-12" question={QUESTION} />);
  });

  it.each([
    ['Solved', 'SOLVED', 'MSG82', 'success', 'Great! Your answer has been recorded.'],
    ['Not solved', 'NOT_SOLVED', 'MSG83', 'information', 'Thanks. The project team will handle this issue.'],
  ])('AC-016.2 posts %s once, disables both buttons and replaces the question', async (label, answer, code, appearance, text) => {
    let respond;
    invokeRemote.mockReturnValueOnce(new Promise((resolve) => (respond = resolve)));

    fireEvent.click(screen.getByRole('button', { name: label }));

    expect(invokeRemote).toHaveBeenCalledWith({
      path: '/api/v1/jira-app/issues/ITSUP-12/suggestion-answer',
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: { answer },
    });
    expect(screen.getByRole('button', { name: 'Solved' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Not solved' })).toBeDisabled();
    fireEvent.click(screen.getByRole('button', { name: 'Not solved' }));
    expect(invokeRemote).toHaveBeenCalledTimes(1);

    respond({ status: 200, body: { code } });

    expect((await screen.findByText(text)).closest('section')).toHaveAttribute('data-appearance', appearance);
    expect(screen.queryByText(message('MSG81'))).not.toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it.each([
    [403, { code: 'MSG08' }, 'MSG08'],
    [409, { code: 'MSG06' }, 'MSG06'],
    [503, undefined, 'MSG06'],
    [200, {}, 'MSG06'],
  ])('AC-016.3 replaces the buttons with a warning for HTTP %s without an answer', async (status, body, code) => {
    invokeRemote.mockResolvedValueOnce({ status, body });
    fireEvent.click(screen.getByRole('button', { name: 'Solved' }));

    expect((await screen.findByText(message(code))).closest('section')).toHaveAttribute('data-appearance', 'warning');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-016.3 shows MSG06 when Forge cannot reach T-Solve', async () => {
    invokeRemote.mockRejectedValueOnce(new Error('offline'));
    fireEvent.click(screen.getByRole('button', { name: 'Not solved' }));

    expect((await screen.findByText(message('MSG06'))).closest('section')).toHaveAttribute('data-appearance', 'warning');
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('AC-016.3 shows MSG06 without retrying when Forge never responds', async () => {
    jest.useFakeTimers();
    try {
      invokeRemote.mockReturnValueOnce(new Promise(() => {}));
      fireEvent.click(screen.getByRole('button', { name: 'Solved' }));
      await act(async () => {
        await jest.advanceTimersByTimeAsync(ASK_TIMEOUT_MS);
      });

      expect(screen.getByText(message('MSG06')).closest('section')).toHaveAttribute('data-appearance', 'warning');
      expect(invokeRemote).toHaveBeenCalledTimes(1);
    } finally {
      jest.useRealTimers();
    }
  });
});
