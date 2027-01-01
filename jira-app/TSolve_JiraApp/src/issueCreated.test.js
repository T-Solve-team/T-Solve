/**
 * @jest-environment node
 */
// KAN-478 (BUG-416): the issue-created function reads the description from Jira and forwards it to the backend.
import api, { invokeRemote } from '@forge/api';
import { BACKEND_PATH, REMOTE_KEY, onIssueCreated } from './issueCreated';

jest.mock('@forge/api', () => {
  const requestJira = jest.fn();
  return {
    __esModule: true,
    default: { asApp: () => ({ requestJira }) },
    // `route` is a tagged template in Forge; here it only joins the parts, encoding the values like Forge does.
    route: (strings, ...values) =>
      strings.reduce((url, part, i) => url + part + (i < values.length ? encodeURIComponent(values[i]) : ''), ''),
    invokeRemote: jest.fn(),
    __requestJira: requestJira,
  };
});

jest.mock('@forge/events', () => ({
  // The real InvocationError returns `{ _retry, retryOptions }`; the test only needs the same shape.
  InvocationError: function InvocationError(retryOptions) {
    return { _retry: true, retryOptions };
  },
  InvocationErrorCode: { FUNCTION_RETRY_REQUEST: 'FUNCTION_RETRY_REQUEST' },
}));

const { __requestJira: requestJira } = jest.requireMock('@forge/api');

const ADF = {
  type: 'doc',
  version: 1,
  content: [{ type: 'paragraph', content: [{ type: 'text', text: 'VPN drops every 5 minutes' }] }],
};

const event = (overrides = {}) => ({
  issue: { key: 'ITSUP-12', fields: { summary: 'VPN', project: { key: 'ITSUP' } } },
  ...overrides,
});

const jiraAnswers = (status, fields) =>
  requestJira.mockResolvedValue({ ok: status >= 200 && status < 300, status, json: async () => ({ fields }) });

const backendAnswers = (status) => invokeRemote.mockResolvedValue({ ok: status >= 200 && status < 300, status });

const sentBody = () => JSON.parse(invokeRemote.mock.calls[0][1].body);

beforeEach(() => {
  jest.clearAllMocks();
  jest.spyOn(console, 'warn').mockImplementation(() => {});
});

describe('onIssueCreated', () => {
  it('forwards the issue description, summary and labels read from Jira (BUG-416)', async () => {
    jiraAnswers(200, { summary: 'VPN keeps dropping', description: ADF, labels: ['vpn'], project: { key: 'ITSUP' } });
    backendAnswers(202);

    await expect(onIssueCreated(event())).resolves.toBeUndefined();

    expect(requestJira).toHaveBeenCalledWith(
      '/rest/api/3/issue/ITSUP-12?fields=summary%2Cdescription%2Clabels%2Cproject%2Cissuetype',
      expect.anything(),
    );
    expect(invokeRemote).toHaveBeenCalledWith(REMOTE_KEY, expect.objectContaining({ path: BACKEND_PATH, method: 'POST' }));
    expect(sentBody()).toEqual({
      issue: {
        key: 'ITSUP-12',
        fields: { project: { key: 'ITSUP' }, summary: 'VPN keeps dropping', description: ADF, labels: ['vpn'], issuetype: null },
      },
    });
  });

  it('sends a null description and no labels when the issue has none (BUG-416)', async () => {
    jiraAnswers(200, { summary: 'VPN', description: null, project: { key: 'ITSUP' } });
    backendAnswers(202);

    await onIssueCreated(event());

    expect(sentBody().issue.fields).toEqual({ project: { key: 'ITSUP' }, summary: 'VPN', description: null, labels: [], issuetype: null });
  });

  it('sends the id, subtask and hierarchy level of the issue type (AC-003.12)', async () => {
    jiraAnswers(200, {
      summary: 'Plan',
      project: { key: 'ITSUP' },
      issuetype: { id: '10000', name: 'Epic', subtask: false, hierarchyLevel: 1, iconUrl: 'https://x.test/i.svg' },
    });
    backendAnswers(202);

    await onIssueCreated(event());

    expect(sentBody().issue.fields.issuetype).toEqual({ id: '10000', subtask: false, hierarchyLevel: 1 });
  });

  it('never logs the issue text (BUG-416)', async () => {
    jiraAnswers(500, {});
    await onIssueCreated(event());
    jiraAnswers(200, { summary: 'VPN keeps dropping', description: ADF, project: { key: 'ITSUP' } });
    backendAnswers(400);
    await onIssueCreated(event());

    const logged = console.warn.mock.calls.flat().join(' ');
    expect(logged).toContain('ITSUP-12');
    expect(logged).not.toContain('VPN');
  });

  it('skips an event without an issue key or project key, without calling Jira (BUG-416)', async () => {
    await expect(onIssueCreated({ issue: { fields: {} } })).resolves.toBeUndefined();
    expect(requestJira).not.toHaveBeenCalled();
    expect(invokeRemote).not.toHaveBeenCalled();
  });

  it('skips an issue that was deleted before it could be read (BUG-416)', async () => {
    jiraAnswers(404, {});
    await expect(onIssueCreated(event())).resolves.toBeUndefined();
    expect(invokeRemote).not.toHaveBeenCalled();
  });

  it('asks Forge to retry when Jira cannot be read, waiting longer each time (BUG-416)', async () => {
    jiraAnswers(503, {});
    await expect(onIssueCreated(event())).resolves.toEqual({
      _retry: true,
      retryOptions: { retryAfter: 60, retryReason: 'FUNCTION_RETRY_REQUEST' },
    });
    const secondTry = await onIssueCreated(event({ retryContext: { retryCount: 2 } }));
    expect(secondTry.retryOptions.retryAfter).toBe(180);
    expect(invokeRemote).not.toHaveBeenCalled();
  });

  it('asks Forge to retry when the backend fails or cannot be reached (BUG-416)', async () => {
    jiraAnswers(200, { summary: 'VPN', project: { key: 'ITSUP' } });
    backendAnswers(503);
    await expect(onIssueCreated(event())).resolves.toMatchObject({ _retry: true });

    invokeRemote.mockRejectedValue(new Error('network'));
    await expect(onIssueCreated(event())).resolves.toMatchObject({ _retry: true });
  });

  it('does not retry an event the backend refused (BUG-416)', async () => {
    jiraAnswers(200, { summary: 'VPN', project: { key: 'ITSUP' } });
    backendAnswers(400);
    await expect(onIssueCreated(event())).resolves.toBeUndefined();
  });
});
