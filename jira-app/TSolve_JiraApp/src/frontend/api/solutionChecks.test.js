import { invokeRemote } from '@forge/bridge';
import { checkSolution, useExistingSolution as recordExistingSolution } from './tsolveClient';

jest.mock('@forge/bridge', () => ({ invokeRemote: jest.fn() }));

const CONTENT = { summary: 'VPN drops', sections: { symptoms: 'Drops' } };
const NOTHING = { merge: null, findings: [], aiChecked: true };
const options = { sleep: async () => {} };

describe('the checks on Finish (BUG-629)', () => {
  beforeEach(() => invokeRemote.mockReset());

  it('AC-004.19 starts a job for the issue and polls it until it is done', async () => {
    const merge = { id: 's-1', title: 'Reset VPN', ticketUrl: null, similarity: 93, canUse: true };
    invokeRemote
      .mockResolvedValueOnce({ status: 202, body: { jobId: 'job-1' } })
      .mockResolvedValueOnce({ status: 200, body: { status: 'PENDING' } })
      .mockResolvedValueOnce({ status: 200, body: { status: 'DONE', merge, findings: [], aiChecked: false } });

    await expect(checkSolution('ITSUP-12', CONTENT, options)).resolves.toEqual({ merge, findings: [], aiChecked: false });

    expect(invokeRemote.mock.calls[0][0]).toMatchObject({
      path: '/api/v1/jira-app/issues/ITSUP-12/solution-checks',
      method: 'POST',
      body: CONTENT,
    });
    expect(invokeRemote.mock.calls[2][0]).toEqual({ path: '/api/v1/jira-app/solution-checks/job-1', method: 'GET' });
  });

  it.each([
    ['the start is refused', [{ status: 503, body: { code: 'MSG06' } }]],
    ['the job fails', [{ status: 202, body: { jobId: 'job-1' } }, { status: 200, body: { status: 'FAILED' } }]],
    ['the job is lost', [{ status: 202, body: { jobId: 'job-1' } }, { status: 404, body: { code: 'MSG06' } }]],
  ])('AC-004.20 answers as if nothing was found when %s', async (_, responses) => {
    responses.forEach((response) => invokeRemote.mockResolvedValueOnce(response));

    await expect(checkSolution('ITSUP-12', CONTENT, options)).resolves.toEqual(NOTHING);
  });

  it('AC-004.20 gives up 75 seconds after the click', async () => {
    let time = 0;
    invokeRemote.mockResolvedValue({ status: 200, body: { status: 'PENDING' } });
    invokeRemote.mockResolvedValueOnce({ status: 202, body: { jobId: 'job-1' } });
    const sleep = async () => {
      time += 10000;
    };

    await expect(checkSolution('ITSUP-12', CONTENT, { sleep, now: () => time })).resolves.toEqual(NOTHING);
    expect(time).toBe(80000);
  });

  it('stops without an answer when the form is closed', async () => {
    const controller = new AbortController();
    controller.abort();

    await expect(checkSolution('ITSUP-12', CONTENT, { signal: controller.signal })).rejects.toMatchObject({ name: 'AbortError' });
    expect(invokeRemote).not.toHaveBeenCalled();
  });

  it('AC-004.14 records an existing Solution and gives a refusal back (AC-004.15)', async () => {
    invokeRemote.mockResolvedValueOnce({ status: 204 });
    await recordExistingSolution('ITSUP-12', 's-1');
    expect(invokeRemote).toHaveBeenCalledWith(
      expect.objectContaining({ path: '/api/v1/jira-app/issues/ITSUP-12/solution-use', method: 'POST', body: { solutionId: 's-1' } }),
    );

    invokeRemote.mockResolvedValueOnce({ status: 403, body: { code: 'MSG08' } });
    await expect(recordExistingSolution('ITSUP-12', 's-1')).rejects.toMatchObject({ code: 'MSG08' });
  });
});
