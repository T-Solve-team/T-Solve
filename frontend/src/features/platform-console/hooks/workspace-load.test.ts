import {
  figure,
  HEALTH_OPTIONS,
  percent,
  perMinute,
  pickValues,
  reasonText,
  storage,
} from './workspace-load';

describe('Workspace load figures', () => {
  it('AC-007.1 formats shares, storage and missing figures', () => {
    expect(percent(0.082)).toBe('8.2 %');
    expect(storage(500)).toBe('500 B');
    expect(storage(1610612736)).toBe('1.5 GB');
    expect(figure(3)).toBe('3');
    expect(figure(null)).toBe('—');
  });

  it('AC-007.4 writes each flag reason with its value and limit', () => {
    expect(
      [
        { code: 'ERROR_RATE', value: 0.082, limit: 0.05 },
        { code: 'JOB_FAILED', value: 2, limit: 0 },
        { code: 'SYNC_FAILED', value: 0, limit: 0 },
        { code: 'SYNC_STALE', value: 30, limit: 24 },
        { code: 'REQUESTS_PER_MINUTE', value: 410, limit: 300 },
        { code: 'JOBS_WAITING', value: 150, limit: 100 },
      ].map((reason) => reasonText(reason as Parameters<typeof reasonText>[0])),
    ).toEqual([
      'Error rate 8.2 % (limit 5 %)',
      '2 job(s) failed in 24 hours',
      'Last tracker sync failed',
      'Last tracker sync 30 hours ago (limit 24 hours)',
      '410 requests per minute (limit 300)',
      '150 jobs waiting (limit 100)',
    ]);
  });

  it('AC-007.1 AC-007.4 rounds requests per minute to one decimal (BUG-652)', () => {
    expect([394.52631578947364, 410, 0.04].map(perMinute)).toEqual(['394.5', '410', '0']);
    expect(reasonText({ code: 'REQUESTS_PER_MINUTE', value: 394.52631578947364, limit: 300 })).toBe(
      '394.5 requests per minute (limit 300)',
    );
  });

  it('AC-007.4 says why figures are missing', () => {
    expect(
      ['LOAD_UNAVAILABLE', 'FIGURES_MISSING', 'JIRA_NOT_CONNECTED'].map((code) =>
        reasonText({ code, value: 0, limit: 0 } as Parameters<typeof reasonText>[0]),
      ),
    ).toEqual([
      'Load figures are unavailable',
      'Some figures of this company are missing',
      'This company has not connected Jira',
    ]);
  });

  it('AC-007.6 accepts the new health values and drops unknown ones', () => {
    expect(pickValues(['JIRA_NOT_CONNECTED', 'BROKEN', 'UNKNOWN'], HEALTH_OPTIONS)).toEqual([
      'UNKNOWN',
      'JIRA_NOT_CONNECTED',
    ]);
  });
});
