import React from 'react';
import { act, fireEvent, render, screen, waitFor } from '@testing-library/react';
import { invokeRemote } from '@forge/bridge';
import * as UIKit from '@forge/react';
import { checkSolution, rewriteSolution, saveSolutionDraft, TsolveError, useExistingSolution } from '../api/tsolveClient';
import { message } from '../messages';
import { doneFlag, LABELS, SolutionFormModal } from './SolutionFormModal';
import { EMPTY_SECTIONS, validateSections } from './sections';

jest.mock('../api/tsolveClient', () => {
  const actual = jest.requireActual('../api/tsolveClient');
  return {
    ...actual,
    checkSolution: jest.fn(),
    rewriteSolution: jest.fn(),
    saveSolutionDraft: jest.fn(),
    submitSolution: jest.fn(),
    useExistingSolution: jest.fn(),
  };
});
jest.mock('@forge/bridge', () => ({ invokeRemote: jest.fn() }));

const FULL = {
  symptoms: 'Drops hourly',
  rootCause: 'Old client',
  resolutionSteps: 'Update to 5.2',
  workaround: '',
  scopeOfApplicability: 'Windows laptops',
};

let submit;
let onDone;

beforeEach(() => {
  jest.clearAllMocks();
  rewriteSolution.mockReset();
  checkSolution.mockReset().mockResolvedValue({ merge: null, findings: [], aiChecked: true });
  useExistingSolution.mockReset().mockResolvedValue(undefined);
  invokeRemote.mockReset();
  submit = jest.fn().mockResolvedValue({ ticketId: 'ITSUP-12', status: 'PENDING_REVIEW' });
  onDone = jest.fn();
});

afterEach(() => jest.useRealTimers());

function open(form = { mayOpen: true, origin: 'DRAFT', sections: FULL, message: null }) {
  render(<SolutionFormModal issueKey="ITSUP-12" summary="VPN drops" form={form} onDone={onDone} submit={submit} />);
}

const field = (label) => screen.getByLabelText(new RegExp(`^${label}`));
const click = (name) => fireEvent.click(screen.getByRole('button', { name }));

describe('SolutionFormModal', () => {
  it('AC-002.1 opens with the issue text in Symptoms, the other sections empty and no notice', () => {
    const symptoms = 'VPN drops\n\nAfter sleep';
    open({ mayOpen: true, origin: 'ISSUE', sections: { ...EMPTY_SECTIONS, symptoms }, message: null });

    expect(field('Symptoms')).toHaveValue(symptoms);
    expect(field('Root cause')).toHaveValue('');
    expect(field('Scope of applicability')).toHaveValue('');
    expect(screen.queryByText(message('MSG06'))).not.toBeInTheDocument();
  });

  it('AC-002.3 shows MSG01 for every empty required section and clears only the edited one (BUG-732)', () => {
    open({ sections: { ...EMPTY_SECTIONS, rootCause: '  ' } });

    click(LABELS.finish);

    expect(screen.getAllByRole('alert')).toHaveLength(2);
    expect(field('Root cause')).toBeInvalid();
    expect(field('Resolution steps')).toBeInvalid();
    expect(screen.getByText('The Root cause field is required.')).toBeInTheDocument();
    expect(screen.getByText('The Resolution steps field is required.')).toBeInTheDocument();
    expect(checkSolution).not.toHaveBeenCalled();
    expect(submit).not.toHaveBeenCalled();

    fireEvent.change(field('Root cause'), { target: { value: FULL.rootCause } });

    expect(field('Root cause')).toBeValid();
    expect(screen.getByRole('alert')).toHaveTextContent('The Resolution steps field is required.');
  });

  it('AC-002.3 sends a Solution with Symptoms and Scope of applicability empty (KAN-474)', async () => {
    open({
      mayOpen: true,
      origin: 'DRAFT',
      sections: { ...FULL, symptoms: '', scopeOfApplicability: ' ' },
      message: null,
    });

    click(LABELS.finish);

    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    await waitFor(() => expect(submit).toHaveBeenCalled());
  });

  it('AC-002.4 shows MSG02 over 10,000 characters and sends nothing', () => {
    open({ mayOpen: true, origin: 'DRAFT', sections: { ...FULL, symptoms: 'a'.repeat(10000) }, message: null });

    click(LABELS.finish);

    expect(screen.getByRole('alert')).toHaveTextContent('Solution must not exceed 10,000 characters.');
    expect(submit).not.toHaveBeenCalled();

    fireEvent.change(field('Symptoms'), { target: { value: FULL.symptoms } });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('AC-004.2 submits the Solution and closes the form', async () => {
    open();

    click(LABELS.finish);

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('submitted'));
    expect(submit).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN drops', sections: FULL });
  });

  it('AC-004.4 shows MSG69 and keeps the content when T-Solve stays unreachable', async () => {
    submit.mockRejectedValue(new TsolveError('MSG69'));
    open();

    click(LABELS.finish);

    expect(await screen.findByText(message('MSG69'))).toBeInTheDocument();
    expect(field('Symptoms')).toHaveValue('Drops hourly');
    expect(onDone).not.toHaveBeenCalled();
  });

  it('AC-002.5 shows a server MSG01 under its section', async () => {
    submit.mockRejectedValue(
      new TsolveError('MSG01', { status: 400, field: 'resolutionSteps', params: { field_name: 'Resolution steps' } }),
    );
    open();

    click(LABELS.finish);

    expect(await screen.findByRole('alert')).toHaveTextContent('The Resolution steps field is required.');
  });

  it('AC-005.1 saves the Draft when Close is clicked and closes the form', async () => {
    saveSolutionDraft.mockResolvedValue(undefined);
    open();

    click(LABELS.close);

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));
    expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', FULL);
    expect(submit).not.toHaveBeenCalled();
  });

  it('AC-005.1 saves the Draft when the dialog itself is closed', async () => {
    saveSolutionDraft.mockResolvedValue(undefined);
    open();

    click('Close dialog');

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));
    expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', FULL);
  });

  it('AC-005.1 keeps what was typed, not what the form opened with', async () => {
    saveSolutionDraft.mockResolvedValue(undefined);
    open();
    fireEvent.change(field('Workaround'), { target: { value: 'Use the web VPN' } });

    click(LABELS.close);

    await waitFor(() => expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', { ...FULL, workaround: 'Use the web VPN' }));
  });

  it('AC-005.4 shows MSG06 and keeps the form open with its content when saving fails', async () => {
    saveSolutionDraft.mockRejectedValue(new TsolveError('MSG06'));
    open();

    click(LABELS.close);

    expect(await screen.findByText(message('MSG06'))).toBeInTheDocument();
    expect(field('Root cause')).toHaveValue('Old client');
    expect(onDone).not.toHaveBeenCalled();
  });

  describe('the checks on Finish (BUG-629)', () => {
    const MERGE = { id: 's-1', title: 'Reset VPN', ticketUrl: 'https://acme.test/tickets/s-1', similarity: 93, canUse: true };
    const PASSWORD = { kind: 'PASSWORD', label: null, section: 'RESOLUTION_STEPS', maskedExcerpt: 'Ab***45' };
    const finds = (answer) => checkSolution.mockResolvedValue({ merge: null, findings: [], aiChecked: true, ...answer });

    it('AC-004.11 names a very close Solution and submits only on "Submit anyway"', async () => {
      finds({ merge: MERGE });
      open();
      click(LABELS.finish);

      expect(await screen.findByText('Very close to Reset VPN (93%).')).toBeInTheDocument();
      expect(screen.getByRole('link', { name: LABELS.openIt })).toHaveAttribute('href', MERGE.ticketUrl);
      expect(checkSolution).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN drops', sections: FULL }, expect.anything());
      expect(submit).not.toHaveBeenCalled();

      click(LABELS.submitAnyway);
      await waitFor(() => expect(onDone).toHaveBeenCalledWith('submitted'));
      expect(submit).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN drops', sections: FULL });
    });

    it('AC-004.12 lists each finding with its section and says when AI could not check', async () => {
      finds({ findings: [PASSWORD, { ...PASSWORD, kind: 'OTHER', label: 'badge number', section: 'SYMPTOMS' }], aiChecked: false });
      open();
      click(LABELS.finish);

      expect(await screen.findByText('Possible password in Resolution steps: Ab***45')).toBeInTheDocument();
      expect(screen.getByText('Possible badge number in Symptoms: Ab***45')).toBeInTheDocument();
      expect(screen.getByText(LABELS.aiNotChecked)).toBeInTheDocument();
      expect(submit).not.toHaveBeenCalled();

      click(LABELS.back);
      expect(field('Root cause')).toHaveValue('Old client');
      expect(submit).not.toHaveBeenCalled();
    });

    it('AC-004.14 records the close Solution instead of submitting', async () => {
      finds({ merge: MERGE });
      open();
      click(LABELS.finish);
      fireEvent.click(await screen.findByRole('button', { name: LABELS.solvedWithThis }));

      await waitFor(() => expect(onDone).toHaveBeenCalledWith('solved', 'Reset VPN'));
      expect(useExistingSolution).toHaveBeenCalledWith('ITSUP-12', 's-1');
      expect(submit).not.toHaveBeenCalled();
      expect(doneFlag('ITSUP-12', 'solved', 'Reset VPN').title).toBe('Recorded as solved with Reset VPN.');
    });

    it('AC-004.14 AC-004.21 offers the close Solution neither to a non-Resolver nor on a resubmission', async () => {
      finds({ merge: { ...MERGE, canUse: false } });
      open();
      click(LABELS.finish);
      await screen.findByText('Very close to Reset VPN (93%).');
      expect(screen.queryByRole('button', { name: LABELS.solvedWithThis })).not.toBeInTheDocument();
    });

    it('AC-004.14 records the suggested Solution only after a confirmation', async () => {
      open({ mayOpen: true, origin: 'ISSUE', sections: FULL, message: null, suggested: MERGE });
      click(LABELS.solvedWithExisting);
      expect(screen.getByText(LABELS.confirmExisting)).toBeInTheDocument();
      expect(useExistingSolution).not.toHaveBeenCalled();

      click(LABELS.solvedWithThis);
      await waitFor(() => expect(onDone).toHaveBeenCalledWith('solved', 'Reset VPN'));
    });

    it('AC-004.21 offers no existing Solution on a resubmission', async () => {
      finds({ merge: MERGE });
      render(
        <SolutionFormModal issueKey="ITSUP-12" summary="VPN" form={{ sections: FULL, suggested: MERGE }} resubmit onDone={onDone} submit={submit} />,
      );
      expect(screen.queryByRole('button', { name: LABELS.solvedWithExisting })).not.toBeInTheDocument();
      click(LABELS.finish);
      await screen.findByText('Very close to Reset VPN (93%).');
      expect(screen.queryByRole('button', { name: LABELS.solvedWithThis })).not.toBeInTheDocument();
    });

    it.each([
      ['MSG08', 'MSG08'],
      ['MSG06', 'MSG06'],
      ['MSG31', 'MSG06'],
    ])('AC-004.15 shows the refusal %s as %s and keeps the form open', async (code, shown) => {
      useExistingSolution.mockRejectedValue(new TsolveError(code));
      open({ mayOpen: true, origin: 'ISSUE', sections: FULL, message: null, suggested: MERGE });
      click(LABELS.solvedWithExisting);
      click(LABELS.solvedWithThis);

      expect(await screen.findByText(message(shown))).toBeInTheDocument();
      expect(field('Root cause')).toHaveValue('Old client');
      expect(onDone).not.toHaveBeenCalled();
    });

    it('AC-005.1 Close during the checks keeps the Draft and never submits', async () => {
      let answer;
      checkSolution.mockImplementation(() => new Promise((resolve) => (answer = resolve)));
      saveSolutionDraft.mockResolvedValue(undefined);
      open();
      click(LABELS.finish);
      click('Close dialog');
      await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));

      await act(async () => answer({ merge: null, findings: [], aiChecked: true }));
      expect(submit).not.toHaveBeenCalled();
    });
  });

  it('does not save a Draft when Close comes while Finish is still sending (BUG-237)', async () => {
    let finishSent;
    submit.mockImplementation(() => new Promise((resolve) => (finishSent = resolve)));
    saveSolutionDraft.mockResolvedValue(undefined);
    open();

    click(LABELS.finish);
    await waitFor(() => expect(submit).toHaveBeenCalled());
    click('Close dialog');
    finishSent({ ticketId: 'ITSUP-12', status: 'PENDING_REVIEW' });

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('submitted'));
    expect(saveSolutionDraft).not.toHaveBeenCalled();
    expect(onDone).toHaveBeenCalledTimes(1);
  });

  it('AC-005.5 offers no Save as draft button, asks nothing on Close and never submits on Close', async () => {
    saveSolutionDraft.mockResolvedValue(undefined);
    open();

    expect(screen.queryByRole('button', { name: 'Save as draft' })).not.toBeInTheDocument();
    click(LABELS.close);

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));
    expect(screen.queryByText(/An empty solution will be submitted/)).not.toBeInTheDocument();
    expect(submit).not.toHaveBeenCalled();
  });

  it('AC-012.2 shows the change request (MSG64) above the sections of a resubmission', () => {
    render(
      <SolutionFormModal
        issueKey="ITSUP-12"
        summary="VPN drops"
        form={{ mayOpen: true, origin: 'TICKET', sections: FULL, message: null }}
        resubmit
        feedback={{ code: 'MSG64', params: { manager_name: 'Le Minh', comment: 'Add steps' } }}
        onDone={onDone}
        submit={submit}
      />,
    );

    expect(screen.getByText(/Changes requested by Le Minh: "Add steps"/)).toBeInTheDocument();
    expect(field('Resolution steps')).toHaveValue('Update to 5.2');
  });

  it('AC-012.4 sends resubmit with Finish and closes the form', async () => {
    render(
      <SolutionFormModal issueKey="ITSUP-12" summary="VPN drops" form={{ mayOpen: true, origin: 'TICKET', sections: FULL }} resubmit onDone={onDone} submit={submit} />,
    );

    click(LABELS.finish);

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('submitted'));
    expect(submit).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN drops', sections: FULL, resubmit: true });
  });

  it('AC-012.5 shows MSG06 and keeps the content when the ticket can no longer be resubmitted', async () => {
    submit.mockRejectedValue(new TsolveError('MSG06', { status: 409 }));
    render(
      <SolutionFormModal issueKey="ITSUP-12" summary="VPN drops" form={{ mayOpen: true, origin: 'TICKET', sections: FULL }} resubmit onDone={onDone} submit={submit} />,
    );

    click(LABELS.finish);

    expect(await screen.findByText(message('MSG06'))).toBeInTheDocument();
    expect(field('Symptoms')).toHaveValue('Drops hourly');
    expect(onDone).not.toHaveBeenCalled();
  });

  it('AC-007.1 puts Current and Rewritten in two equal columns in every section (BUG-411)', async () => {
    rewriteSolution.mockResolvedValue({ ...FULL, symptoms: 'The VPN drops every hour, on every laptop of the office.' });
    open();

    click(LABELS.rewrite);
    await screen.findByText(LABELS.rewriteTitle);

    const columns = (label) => screen.getAllByText(label).map((text) => text.closest('[style]'));
    const current = columns(LABELS.current);
    const rewritten = columns(LABELS.rewritten);
    expect(current).toHaveLength(5);
    expect(rewritten).toHaveLength(5);
    [...current, ...rewritten].forEach((column) => expect(column).toHaveStyle({ width: '50%', overflowX: 'auto' }));
    current.forEach((column, section) => expect(column.nextElementSibling).toBe(rewritten[section]));
  });

  it('AC-007.1 AC-007.2 shows the rewrite next to the Solution and Accept replaces it (BUG-345)', async () => {
    rewriteSolution.mockResolvedValue({ ...FULL, symptoms: 'The VPN drops every hour.' });
    open();

    click(LABELS.rewrite);

    expect(await screen.findByText(LABELS.rewriteTitle)).toBeInTheDocument();
    expect(screen.getByText('Drops hourly')).toBeInTheDocument();
    expect(screen.getByText('The VPN drops every hour.')).toBeInTheDocument();
    click(LABELS.accept);
    expect(field('Symptoms')).toHaveValue('The VPN drops every hour.');
  });

  it('AC-007.3 keeps the Solution on Discard', async () => {
    rewriteSolution.mockResolvedValue({ ...FULL, symptoms: 'The VPN drops every hour.' });
    open();

    click(LABELS.rewrite);
    await screen.findByText(LABELS.rewriteTitle);
    click(LABELS.discard);

    expect(field('Symptoms')).toHaveValue('Drops hourly');
  });

  it('AC-007.4 shows MSG68 and leaves the Solution unchanged when the rewrite fails', async () => {
    rewriteSolution.mockRejectedValue(new TsolveError('MSG68', { status: 503 }));
    open();

    click(LABELS.rewrite);

    expect(await screen.findByText(message('MSG68'))).toBeInTheDocument();
    expect(field('Symptoms')).toHaveValue('Drops hourly');
  });

  it.each([false, true])('AC-007.8 AC-007.1 AC-012.7 disables Rewrite while pending and enables it after DONE (resubmit=%s)', async (resubmit) => {
    jest.useFakeTimers();
    rewriteSolution.mockImplementation(jest.requireActual('../api/tsolveClient').rewriteSolution);
    invokeRemote
      .mockResolvedValueOnce({ status: 202, body: { jobId: 'rewrite-1' } })
      .mockResolvedValueOnce({ status: 200, body: { status: 'PENDING' } })
      .mockResolvedValueOnce({ status: 200, body: { status: 'DONE', sections: { ...FULL, symptoms: 'Rewritten symptoms' } } });
    render(<SolutionFormModal issueKey="ITSUP-12" summary="VPN" form={{ sections: FULL }} resubmit={resubmit} onDone={onDone} submit={submit} />);

    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeEnabled();
    click(LABELS.rewrite);
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeDisabled();
    expect(screen.getByRole('button', { name: LABELS.close })).toBeEnabled();
    click(LABELS.rewrite);
    expect(rewriteSolution).toHaveBeenCalledTimes(1);
    expect(rewriteSolution).toHaveBeenCalledWith(FULL, { signal: expect.any(AbortSignal) });
    await act(async () => { await jest.advanceTimersByTimeAsync(1500); });
    expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
    expect(screen.getByRole('progressbar')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeDisabled();
    expect(invokeRemote).toHaveBeenCalledTimes(2);
    await act(async () => { await jest.advanceTimersByTimeAsync(1500); });

    expect(screen.getByText(LABELS.rewriteTitle)).toBeInTheDocument();
    expect(screen.getByText('Rewritten symptoms')).toBeInTheDocument();
    click(LABELS.discard);
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeEnabled();
    expect(jest.getTimerCount()).toBe(0);
  });

  it('AC-007.8 AC-007.4 enables Rewrite after FAILED, shows MSG68 and preserves every edited section', async () => {
    jest.useFakeTimers();
    rewriteSolution.mockImplementation(jest.requireActual('../api/tsolveClient').rewriteSolution);
    invokeRemote.mockResolvedValueOnce({ status: 202, body: { jobId: 'rewrite-1' } })
      .mockResolvedValue({ status: 200, body: { status: 'FAILED' } });
    open();
    fireEvent.change(field('Workaround'), { target: { value: 'Use web VPN' } });
    click(LABELS.rewrite);
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeDisabled();
    await act(async () => { await jest.advanceTimersByTimeAsync(1500); });

    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeEnabled();
    expect(screen.getByText(message('MSG68'))).toBeInTheDocument();
    expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
    ['Symptoms', 'Root cause', 'Resolution steps', 'Workaround', 'Scope of applicability'].forEach((label, index) => {
      expect(field(label)).toHaveValue(Object.values({ ...FULL, workaround: 'Use web VPN' })[index]);
    });
    expect(submit).not.toHaveBeenCalled();
  });

  it.each(['Close', 'Close dialog'])(
    'AC-005.1 AC-007.1 closing via %s during a rewrite aborts polling and saves the current Solution', async (control) => {
      jest.useFakeTimers();
      rewriteSolution.mockImplementation(jest.requireActual('../api/tsolveClient').rewriteSolution);
      invokeRemote.mockResolvedValueOnce({ status: 202, body: { jobId: 'rewrite-1' } })
        .mockResolvedValue({ status: 200, body: { status: 'PENDING' } });
      saveSolutionDraft.mockResolvedValue(undefined);
      open();
      click(LABELS.rewrite);
      await act(async () => { await jest.advanceTimersByTimeAsync(1500); });
      const { signal } = rewriteSolution.mock.calls[0][1];
      expect(screen.getByRole('button', { name: control })).toBeEnabled();
      await act(async () => { click(control); });
      await act(async () => { await jest.advanceTimersByTimeAsync(100000); });

      expect(signal.aborted).toBe(true);
      expect(invokeRemote).toHaveBeenCalledTimes(2);
      expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', FULL);
      expect(onDone).toHaveBeenCalledWith('closed');
      expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
      expect(screen.queryByText(message('MSG68'))).not.toBeInTheDocument();
      expect(jest.getTimerCount()).toBe(0);
    },
  );

  it('AC-007.8 AC-005.4 enables Rewrite after Close aborts the job and saving the Draft fails', async () => {
    jest.useFakeTimers();
    rewriteSolution.mockImplementation(jest.requireActual('../api/tsolveClient').rewriteSolution);
    invokeRemote.mockResolvedValueOnce({ status: 202, body: { jobId: 'rewrite-1' } })
      .mockResolvedValue({ status: 200, body: { status: 'PENDING' } });
    let rejectSave;
    saveSolutionDraft.mockImplementation(() => new Promise((resolve, reject) => { rejectSave = reject; }));
    open();
    click(LABELS.rewrite);
    await act(async () => { await jest.advanceTimersByTimeAsync(1500); });
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeDisabled();
    expect(screen.getByRole('button', { name: LABELS.close })).toBeEnabled();
    const { signal } = rewriteSolution.mock.calls[0][1];

    await act(async () => { click(LABELS.close); });
    expect(signal.aborted).toBe(true);
    expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', FULL);
    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeDisabled();
    await act(async () => { rejectSave(new TsolveError('MSG06')); });
    await act(async () => { await jest.advanceTimersByTimeAsync(100000); });

    expect(screen.getByRole('button', { name: LABELS.rewrite })).toBeEnabled();
    expect(screen.getByText(message('MSG06'))).toBeInTheDocument();
    expect(screen.queryByText(message('MSG68'))).not.toBeInTheDocument();
    expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
    expect(field('Symptoms')).toHaveValue(FULL.symptoms);
    expect(onDone).not.toHaveBeenCalled();
    expect(invokeRemote).toHaveBeenCalledTimes(2);
    expect(jest.getTimerCount()).toBe(0);
  });

  it.each(['success', 'failure'])('AC-007.1 ignores a late rewrite %s after close', async (outcome) => {
    let resolve;
    let reject;
    rewriteSolution.mockImplementation(() => new Promise((done, fail) => { resolve = done; reject = fail; }));
    saveSolutionDraft.mockResolvedValue(undefined);
    open();
    click(LABELS.rewrite);
    const { signal } = rewriteSolution.mock.calls[0][1] ?? {};
    await act(async () => { click('Close dialog'); });
    await act(async () => {
      if (outcome === 'success') resolve({ ...FULL, symptoms: 'Late rewrite' });
      else reject(new TsolveError('MSG68'));
    });

    expect(signal?.aborted).toBe(true);
    expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
    expect(screen.queryByText(message('MSG68'))).not.toBeInTheDocument();
    expect(field('Symptoms')).toHaveValue(FULL.symptoms);
    expect(onDone).toHaveBeenCalledTimes(1);
  });

  it('AC-007.1 unmount aborts a pending rewrite without displaying an error', async () => {
    jest.useFakeTimers();
    rewriteSolution.mockImplementation(jest.requireActual('../api/tsolveClient').rewriteSolution);
    invokeRemote.mockResolvedValueOnce({ status: 202, body: { jobId: 'rewrite-1' } })
      .mockResolvedValue({ status: 200, body: { status: 'PENDING' } });
    const { unmount } = render(<SolutionFormModal issueKey="ITSUP-12" form={{ sections: FULL }} onDone={onDone} />);
    click(LABELS.rewrite);
    await act(async () => { await jest.advanceTimersByTimeAsync(1500); });
    const { signal } = rewriteSolution.mock.calls[0][1];
    await act(async () => { unmount(); });
    await act(async () => { await jest.advanceTimersByTimeAsync(100000); });

    expect(signal.aborted).toBe(true);
    expect(invokeRemote).toHaveBeenCalledTimes(2);
    expect(onDone).not.toHaveBeenCalled();
    expect(jest.getTimerCount()).toBe(0);
  });

  it('AC-007.1 a new rewrite before the disabled state renders aborts the previous one and ignores its late result', async () => {
    let previous;
    let current;
    rewriteSolution.mockImplementationOnce(() => new Promise((resolve) => { previous = resolve; }))
      .mockImplementationOnce(() => new Promise((resolve) => { current = resolve; }));
    open();
    // Forge may deliver another click before the busy state reaches its UI.
    act(() => {
      click(LABELS.rewrite);
      click(LABELS.rewrite);
    });

    expect(rewriteSolution).toHaveBeenCalledTimes(2);
    expect(rewriteSolution.mock.calls[0][1].signal.aborted).toBe(true);
    expect(rewriteSolution.mock.calls[1][1].signal.aborted).toBe(false);
    await act(async () => { previous({ ...FULL, symptoms: 'Old rewrite' }); });
    expect(screen.queryByText(LABELS.rewriteTitle)).not.toBeInTheDocument();
    expect(screen.getByRole('progressbar')).toBeInTheDocument();
    await act(async () => { current({ ...FULL, symptoms: 'New rewrite' }); });
    expect(screen.getByText(LABELS.rewriteTitle)).toBeInTheDocument();
    expect(screen.getByText('New rewrite')).toBeInTheDocument();
    expect(screen.queryByText(message('MSG68'))).not.toBeInTheDocument();
  });
});

describe('doneFlag', () => {
  it('AC-004.2 AC-005.1 shows MSG66 after Finish and "Saved as draft" after Close', () => {
    expect(doneFlag('ITSUP-12', 'submitted')).toMatchObject({ title: message('MSG66'), type: 'success' });
    expect(doneFlag('ITSUP-12', 'closed')).toMatchObject({ title: 'Saved as draft', type: 'info' });
  });
});

describe('validateSections', () => {
  it('AC-002.3 reports all missing required sections before checking length (BUG-732)', () => {
    expect(validateSections({ ...EMPTY_SECTIONS, symptoms: 'x'.repeat(10001) })).toEqual([
      { field: 'rootCause', code: 'MSG01', params: { field_name: 'Root cause' } },
      { field: 'resolutionSteps', code: 'MSG01', params: { field_name: 'Resolution steps' } },
    ]);
  });

  it('AC-002.3 accepts an empty Workaround', () => {
    expect(validateSections(FULL)).toEqual([]);
  });

  it('AC-002.4 counts an emoji once', () => {
    const others = FULL.rootCause.length + FULL.resolutionSteps.length + FULL.scopeOfApplicability.length;
    const atLimit = { ...FULL, symptoms: '\u{1F600}'.repeat(10000 - others) };

    expect(validateSections(atLimit)).toEqual([]);
    expect(validateSections({ ...atLimit, workaround: 'x' })).toMatchObject([{ field: null, code: 'MSG02' }]);
  });
});

describe('SolutionFormModal with a Vietnamese input method', () => {
  it('BUG-332 keeps what the input method wrote when the form renders again', () => {
    open();
    // An input method rewrites a section before the app has seen the change.
    field('Symptoms').value = 'Mất kết nối mỗi giờ';
    fireEvent.change(field('Root cause'), { target: { value: '' } });

    click('Finish'); // Root cause is empty: MSG01 renders the form again

    expect(screen.getByRole('alert')).toHaveTextContent('The Root cause field is required.');
    expect(field('Symptoms')).toHaveValue('Mất kết nối mỗi giờ');
  });
});

describe('SolutionFormModal with the last edit still crossing the Forge bridge', () => {
  const buttons = [LABELS.close, 'Close dialog', LABELS.finish, LABELS.rewrite];
  const edited = { ...FULL, resolutionSteps: 'Update to 5.3 and reconnect' };
  const rewritten = { ...FULL, resolutionSteps: 'Install version 5.2 of the VPN client.' };

  beforeEach(() => {
    saveSolutionDraft.mockResolvedValue(undefined);
    rewriteSolution.mockResolvedValue(rewritten);
  });

  afterEach(() => {
    jest.restoreAllMocks();
  });

  async function expectLastEdit(button) {
    if (button === LABELS.rewrite) {
      await screen.findByText(LABELS.rewriteTitle);
      expect(rewriteSolution).toHaveBeenCalledWith(edited, { signal: expect.any(AbortSignal) });
    } else if (button === LABELS.finish) {
      await waitFor(() => expect(onDone).toHaveBeenCalledWith('submitted'));
      expect(submit).toHaveBeenCalledWith('ITSUP-12', { summary: 'VPN drops', sections: edited });
    } else {
      await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));
      expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', edited);
    }
  }

  it.each(buttons)(
    'BUG-626 BUG-633 %s uses the last edit when Jira still calls the handler of the render before it',
    async (button) => {
      const buttonSpy = jest.spyOn(UIKit, 'Button');
      const modalSpy = jest.spyOn(UIKit, 'Modal');
      open();
      const handler = button === 'Close dialog'
        ? modalSpy.mock.calls.at(-1)[0].onClose
        : buttonSpy.mock.calls.filter(([props]) => props.children === button).at(-1)[0].onClick;

      fireEvent.change(field('Resolution steps'), { target: { value: edited.resolutionSteps } });
      await act(async () => {
        await handler();
      });

      await expectLastEdit(button);
    },
  );

  it.each(buttons)('BUG-626 BUG-633 %s uses the value on blur if the change has not arrived', async (button) => {
    open();
    const steps = field('Resolution steps');
    steps.value = edited.resolutionSteps;
    act(() => {
      fireEvent.blur(steps);
      click(button);
    });

    await expectLastEdit(button);
  });

  it('BUG-626 BUG-633 keeps MSG01 when Root cause loses focus without an edit', () => {
    open({ sections: { ...FULL, rootCause: '' } });
    click(LABELS.finish);
    expect(screen.getByRole('alert')).toHaveTextContent('The Root cause field is required.');

    fireEvent.blur(field('Root cause'));

    expect(screen.getByRole('alert')).toHaveTextContent('The Root cause field is required.');
  });

  it('BUG-626 BUG-633 Close saves the accepted rewrite', async () => {
    open();
    click(LABELS.rewrite);
    await screen.findByText(LABELS.rewriteTitle);
    click(LABELS.accept);
    click(LABELS.close);

    await waitFor(() => expect(onDone).toHaveBeenCalledWith('closed'));
    expect(saveSolutionDraft).toHaveBeenCalledWith('ITSUP-12', rewritten);
  });
});
