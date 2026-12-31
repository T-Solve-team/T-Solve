import React from 'react';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { useProductContext } from '@forge/react';
import { events, invokeRemote, requestJira, showFlag } from '@forge/bridge';
import { openSolutionForm } from '../api/tsolveClient';
import { LABELS } from '../form/SolutionFormModal';
import { BackgroundApp, POLL_MS } from './BackgroundApp';

jest.mock('@forge/bridge', () => ({
  events: { on: jest.fn() },
  requestJira: jest.fn(),
  showFlag: jest.fn(),
  invokeRemote: jest.fn(),
}));
jest.mock('../api/tsolveClient', () => {
  const actual = jest.requireActual('../api/tsolveClient');
  return { ...actual, openSolutionForm: jest.fn() };
});

const FORM = {
  mayOpen: true,
  origin: 'ISSUE',
  sections: { symptoms: 'Drops', rootCause: 'Old', resolutionSteps: 'Update', workaround: '', scopeOfApplicability: 'All' },
  message: null,
};

let category;
let onChange;

let movedAt;
let movedBy;

function issue(key) {
  const fields = { status: { statusCategory: { key } }, summary: 'VPN', description: null };
  if (movedAt === undefined) {
    return { ok: true, json: async () => ({ fields }) };
  }
  const at = new Date(movedAt).toISOString();
  return {
    ok: true,
    json: async () => ({
      fields: { ...fields, statuscategorychangedate: at },
      changelog: { histories: [{ author: { accountId: movedBy }, created: at, items: [{ field: 'status' }] }] },
    }),
  };
}

beforeEach(() => {
  jest.clearAllMocks();
  category = 'indeterminate';
  movedAt = undefined;
  movedBy = 'me';
  requestJira.mockImplementation(async () => issue(category));
  events.on.mockImplementation((name, handler) => {
    onChange = handler;
    return Promise.resolve({ unsubscribe: jest.fn() });
  });
  useProductContext.mockReturnValue({ accountId: 'me', extension: { issue: { key: 'ITSUP-12' } } });
  openSolutionForm.mockResolvedValue(FORM);
});

async function start() {
  render(<BackgroundApp />);
  await waitFor(() => expect(requestJira).toHaveBeenCalledTimes(1));
}

describe('BackgroundApp', () => {
  it('AC-001.1 opens the form when the viewer moves the issue into Done', async () => {
    await start();
    category = 'done';

    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));

    expect(openSolutionForm).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN', description: '', automatic: true });
    expect(await screen.findByRole('dialog')).toBeInTheDocument();
  });

  it('AC-004.14 names the existing Solution in the flag', async () => {
    openSolutionForm.mockResolvedValue({ ...FORM, suggested: { id: 's-1', title: 'Reset VPN', ticketUrl: 'https://acme.test/tickets/s-1', similarity: 93, canUse: true } });
    invokeRemote.mockResolvedValue({ status: 204 });
    await start();
    category = 'done';
    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));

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
  });

  it('AC-001.1 ignores a change made by someone else', async () => {
    await start();
    category = 'done';

    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'other' }] }));

    expect(openSolutionForm).not.toHaveBeenCalled();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('AC-016.5 ignores the service account moving the issue to Done after Solved', async () => {
    await start();
    category = 'done';
    movedAt = Date.now();
    movedBy = 'tsolve-service';

    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: movedBy }] }));

    expect(requestJira).toHaveBeenCalledTimes(1);
    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('AC-016.5 does not attribute the Done move to a Reporter comment before the next poll', async () => {
    await start();
    category = 'done';
    movedAt = Date.now();
    movedBy = 'tsolve-service';

    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: movedBy }] }));
    await act(() => onChange({ changes: [{ changeType: 'commented', atlassianId: 'me' }] }));

    expect(requestJira).toHaveBeenLastCalledWith(expect.stringContaining('expand=changelog'));
    expect(openSolutionForm).not.toHaveBeenCalled();

    // A later move by the viewer must still offer the form.
    category = 'indeterminate';
    movedBy = 'me';
    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));
    category = 'done';
    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));
    expect(openSolutionForm).toHaveBeenCalledTimes(1);
  });

  it('AC-016.5 skips the form on reload when the newest status change is by T-Solve within RECENT_MS', async () => {
    category = 'done';
    movedAt = Date.now() - 1000;
    movedBy = 'tsolve-service';
    const data = await issue(category).json();
    data.changelog.histories.push({
      author: { accountId: 'me' },
      created: new Date(movedAt - 1000).toISOString(),
      items: [{ field: 'status' }],
    });
    requestJira.mockResolvedValueOnce({ ok: true, json: async () => data });

    await act(async () => {
      render(<BackgroundApp />);
    });

    expect(requestJira).toHaveBeenCalledWith(expect.stringContaining('expand=changelog'));
    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('AC-001.5 does not open for an issue that was already Done', async () => {
    category = 'done';
    await start();

    await act(() => onChange({ changes: [{ changeType: 'commented', atlassianId: 'me' }] }));

    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('AC-001.3 does not open when the server says the form may not open', async () => {
    openSolutionForm.mockResolvedValue({ mayOpen: false, origin: null, sections: null, message: null });
    await start();
    category = 'done';

    await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(showFlag).not.toHaveBeenCalled();
  });
  it('opens the form when Jira reloads the script right after the viewer moved the issue into Done (BUG-230)', async () => {
    category = 'done';
    movedAt = Date.now() - 3000;

    render(<BackgroundApp />);

    expect(await screen.findByRole('dialog')).toBeInTheDocument();
    expect(openSolutionForm).toHaveBeenCalledTimes(1);
  });

  describe('when Jira sends no event and does not reload the script (BUG-230)', () => {
    beforeEach(() => jest.useFakeTimers());
    afterEach(() => jest.useRealTimers());

    async function moveIntoDone(by) {
      await start();
      category = 'done';
      movedAt = Date.now();
      movedBy = by;
      await act(async () => {
        await jest.advanceTimersByTimeAsync(POLL_MS);
      });
    }

    it('notices the viewer moving the issue into Done on its own check', async () => {
      await moveIntoDone('me');

      expect(openSolutionForm).toHaveBeenCalledTimes(1);
      expect(screen.getByRole('dialog')).toBeInTheDocument();
    });

    it('AC-016.5 opens nothing when polling detects the service account’s Done move after Solved', async () => {
      await moveIntoDone('tsolve-service');

      expect(requestJira).toHaveBeenLastCalledWith(expect.stringContaining('expand=changelog'));
      expect(openSolutionForm).not.toHaveBeenCalled();
    });

    it('asks again when the viewer moves the issue out of Done and back in the same page load (BUG-236)', async () => {
      openSolutionForm.mockResolvedValue({ mayOpen: false, origin: null, sections: null, message: null });
      await moveIntoDone('me');
      expect(openSolutionForm).toHaveBeenCalledTimes(1);

      category = 'indeterminate';
      await act(async () => {
        await jest.advanceTimersByTimeAsync(POLL_MS);
      });
      category = 'done';
      movedAt = Date.now();
      openSolutionForm.mockResolvedValue(FORM);
      await act(async () => {
        await jest.advanceTimersByTimeAsync(POLL_MS);
      });

      expect(openSolutionForm).toHaveBeenCalledTimes(2);
      expect(screen.getByRole('dialog')).toBeInTheDocument();
    });

    it('asks only once when the event and the check both see the move', async () => {
      await moveIntoDone('me');
      await act(() => onChange({ changes: [{ changeType: 'updated', atlassianId: 'me' }] }));
      await act(async () => {
        await jest.advanceTimersByTimeAsync(POLL_MS);
      });

      expect(openSolutionForm).toHaveBeenCalledTimes(1);
    });
  });

  it('does not open on load for an issue moved into Done long ago (AC-001.5, BUG-230)', async () => {
    category = 'done';
    movedAt = Date.now() - 10 * 60 * 1000;
    await start();

    expect(openSolutionForm).not.toHaveBeenCalled();
  });

  it('does not open on load when someone else just moved the issue into Done (BUG-230)', async () => {
    category = 'done';
    movedAt = Date.now() - 3000;
    movedBy = 'other';
    await start();

    expect(openSolutionForm).not.toHaveBeenCalled();
  });
});
