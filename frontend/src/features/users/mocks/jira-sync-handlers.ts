import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { JiraSyncRun } from '@/shared/api';
import { MOCK_DELAY_MS } from '@/shared/api/mocks';
import { accountAccessError } from './state';

const url = '*/api/v1/identity/jira-sync';
const beforeFirstRun: JiraSyncRun = {
  status: null,
  startedAt: null,
  finishedAt: null,
  created: 0,
  updated: 0,
  deactivated: 0,
  reactivated: 0,
  skipped: [],
  warnings: [],
};
const succeeded: JiraSyncRun = {
  status: 'SUCCEEDED',
  startedAt: '2026-12-01T03:00:00Z',
  finishedAt: '2026-12-01T03:05:00Z',
  created: 1,
  updated: 2,
  deactivated: 0,
  reactivated: 0,
  skipped: [
    { jiraDisplayName: 'Jira Bot', reason: 'NOT_A_PERSON' },
    { jiraDisplayName: 'Ada Lovelace', reason: 'IDENTITY_CONFLICT' },
  ],
  warnings: ['LAST_ADMIN_REMOVED_FROM_JIRA'],
};
const failed: JiraSyncRun = { ...beforeFirstRun, status: 'FAILED', startedAt: succeeded.startedAt };

let run = beforeFirstRun;
// An accepted run is queued (the previous result is served), then RUNNING, then it ends. The runs
// alternate between SUCCEEDED and FAILED so every state can be seen in the mock app.
let phase: 'idle' | 'queued' | 'running' = 'idle';
let finished = 0;

export function resetJiraSync(): void {
  run = beforeFirstRun;
  phase = 'idle';
  finished = 0;
}

function nextRun(): JiraSyncRun {
  if (phase === 'queued') {
    phase = 'running';
    return run;
  }
  if (phase === 'running') {
    phase = 'idle';
    finished += 1;
    run = finished % 2 === 1 ? succeeded : failed;
    return { ...run, status: 'RUNNING', finishedAt: null };
  }
  return run;
}

export const jiraSyncHandlers: HttpHandler[] = [
  http.get(url, async () => {
    await delay(MOCK_DELAY_MS);
    return accountAccessError() ?? HttpResponse.json(nextRun());
  }),
  http.post(url, async () => {
    await delay(MOCK_DELAY_MS);
    const denied = accountAccessError();
    if (denied) return denied;
    if (phase === 'idle') phase = 'queued';
    return new HttpResponse(null, { status: 202 });
  }),
];
