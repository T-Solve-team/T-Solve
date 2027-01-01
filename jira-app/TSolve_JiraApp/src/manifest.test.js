/**
 * @jest-environment node
 */
// STORY-013: the manifest hands Forge's system token to the T-Solve backend. Jest's roots are src/, so this
// test sits here and reads the manifest one folder up.
const fs = require('fs');
const path = require('path');
const yaml = require('js-yaml');

const manifest = yaml.load(fs.readFileSync(path.join(__dirname, '..', 'manifest.yml'), 'utf8'));
const ENDPOINT = 'tsolve-app-token-endpoint';

describe('manifest: app token for the backend', () => {
  it('AC-013.1 calls the app-token endpoint on install, on upgrade and every hour, with the system token', () => {
    const lifecycle = manifest.modules.trigger.find((t) => t.endpoint === ENDPOINT);
    expect(lifecycle.events).toEqual(['avi:forge:installed:app', 'avi:forge:upgraded:app']);
    const scheduled = manifest.modules.scheduledTrigger.filter((t) => t.endpoint === ENDPOINT);
    expect(scheduled).toHaveLength(1);
    expect(scheduled[0].interval).toBe('hour');
    const endpoint = manifest.modules.endpoint.find((e) => e.key === ENDPOINT);
    expect(endpoint.remote).toBe('tsolve-backend');
    expect(endpoint.route.path).toBe('/api/v1/jira-app/app-token');
    expect(endpoint.auth.appSystemToken.enabled).toBe(true);
  });

  it('AC-017.1 AC-017.2 tells the backend once, straight from Forge, before the app leaves a site', () => {
    const key = 'tsolve-uninstalling-endpoint';
    expect(manifest.modules.preUninstall).toEqual([{ key: 'tsolve-pre-uninstall-trigger', endpoint: key }]);
    expect(manifest.modules.endpoint.find((e) => e.key === key)).toEqual({
      key,
      remote: 'tsolve-backend',
      route: { path: '/api/v1/jira-app/uninstalling' },
    });
  });

  it('AC-013.2 AC-013.4 AC-017.3 asks for Jira work, users and their email, and no administration scope', () => {
    expect([...manifest.permissions.scopes].sort()).toEqual([
      'read:email-address:jira',
      'read:jira-user',
      'read:jira-work',
      'write:jira-work',
    ]);
    expect(manifest.permissions.scopes.some((scope) => scope.startsWith('manage:'))).toBe(false);
  });

  it('AC-008.1 AC-008.16 has no "T-Solve account" page: the Jira synchronisation links accounts', () => {
    expect(manifest.modules['jira:globalPage']).toBeUndefined();
    expect(manifest.modules['jira:personalSettingsPage']).toBeUndefined();
    expect(manifest.resources.map((r) => r.key)).not.toContain('account-settings');
    expect(fs.existsSync(path.join(__dirname, 'frontend', 'accountSettings'))).toBe(false);
  });

  it('declares the backend remote for storage and compute, so the issue-created function can invokeRemote (BUG-466)', () => {
    const remote = manifest.remotes.find((r) => r.key === 'tsolve-backend');
    expect([...remote.operations].sort()).toEqual(['compute', 'storage']);
    expect(remote.storage).toEqual({ inScopeEUD: true });
  });

  it('AC-013.1 sends the app token straight to the remote, with no Forge function in between', () => {
    const endpoint = manifest.modules.endpoint.find((e) => e.key === ENDPOINT);
    expect(endpoint.function).toBeUndefined();
    const tokenTriggers = [...manifest.modules.trigger, ...manifest.modules.scheduledTrigger].filter(
      (t) => t.key.startsWith('tsolve-app-token-'),
    );
    expect(tokenTriggers).toHaveLength(2);
    tokenTriggers.forEach((t) => {
      expect(t.endpoint).toBe(ENDPOINT);
      expect(t.function).toBeUndefined();
    });
  });

  it('AC-013.3 leaves a failed token call to the next run: no code of the app calls the endpoint', () => {
    const sources = fs
      .readdirSync(__dirname, { recursive: true })
      .filter((file) => /\.jsx?$/.test(file) && !/\.test\.jsx?$/.test(file));
    expect(sources.length).toBeGreaterThan(10);
    const callers = sources.filter((file) => fs.readFileSync(path.join(__dirname, file), 'utf8').includes('app-token'));
    expect(callers).toEqual([]);
  });

  it('sends a new issue through the issue-created function, which may call the backend (BUG-416)', () => {
    const trigger = manifest.modules.trigger.find((t) => t.key === 'tsolve-issue-created-trigger');
    expect(trigger).toEqual({
      key: 'tsolve-issue-created-trigger',
      function: 'issue-created',
      events: ['avi:jira:created:issue'],
      filter: { ignoreSelf: true },
    });
    expect(manifest.modules.function).toEqual([{ key: 'issue-created', handler: 'issueCreated.onIssueCreated' }]);
    expect(manifest.modules.endpoint.some((e) => e.route?.path === '/api/v1/jira-app/events/issue-created')).toBe(false);
    expect(manifest.permissions.external.fetch.backend).toEqual([{ remote: 'tsolve-backend' }]);
  });

  it('AC-005.6 sends every issue update straight to the issue-updated endpoint', () => {
    const trigger = manifest.modules.trigger.find((t) => t.key === 'tsolve-issue-updated-trigger');
    expect(trigger).toMatchObject({
      endpoint: 'tsolve-issue-updated-endpoint',
      events: ['avi:jira:updated:issue'],
      filter: { ignoreSelf: true },
    });
    const endpoint = manifest.modules.endpoint.find((e) => e.key === 'tsolve-issue-updated-endpoint');
    expect(endpoint).toEqual({
      key: 'tsolve-issue-updated-endpoint',
      remote: 'tsolve-backend',
      route: { path: '/api/v1/jira-app/events/issue-updated' },
    });
  });
});
