import { ACTION_LABELS, dateRange, isAuditAction, vietnamToday } from './audit-filters';

describe('audit filters', () => {
  it('AC-002.14 AC-002.16 AC-003.17 labels folder changes, knowledge source changes and, last, Workspace restores, and accepts them as action filters', () => {
    const added = ['FOLDER_CHANGE', 'KNOWLEDGE_SOURCE_CHANGE', 'WORKSPACE_RESTORED'];
    expect(added.filter(isAuditAction)).toEqual(added);
    expect(ACTION_LABELS.FOLDER_CHANGE).toBe('Folder change');
    expect(ACTION_LABELS.KNOWLEDGE_SOURCE_CHANGE).toBe('Knowledge source change');
    expect(Object.entries(ACTION_LABELS).at(-1)).toEqual([
      'WORKSPACE_RESTORED',
      'Workspace restored',
    ]);
  });

  it('AC-002.17 labels a new version of a Solution and an assigned update, and accepts both as action filters (BUG-617)', () => {
    expect(isAuditAction('SOLUTION_VERSION_CHANGE')).toBe(true);
    expect(isAuditAction('UPDATE_ASSIGNED')).toBe(true);
    expect(ACTION_LABELS.SOLUTION_VERSION_CHANGE).toBe('Solution version change');
    expect(ACTION_LABELS.UPDATE_ASSIGNED).toBe('Update assigned');
  });

  it('AC-002.18 labels a submitted Solution and accepts it as an action filter (BUG-636)', () => {
    expect(isAuditAction('SOLUTION_SUBMITTED')).toBe(true);
    expect(ACTION_LABELS.SOLUTION_SUBMITTED).toBe('Solution submitted');
  });

  it('tracker AC-024.11 labels an issue status change and accepts it as an action filter', () => {
    expect(isAuditAction('ISSUE_STATUS_CHANGE')).toBe(true);
    expect(ACTION_LABELS.ISSUE_STATUS_CHANGE).toBe('Issue status change');
  });

  it('AC-001.14 AC-001.15 AC-001.16 leaves absent dates open, includes both whole Vietnam days and rejects an invalid pair by Vietnam today', () => {
    expect(dateRange(null, null)).toEqual({ valid: true });
    expect(dateRange('2026-10-01', '2026-10-01', '2026-10-31')).toEqual({
      valid: true,
      from: '2026-10-01',
      to: '2026-10-01',
      start: Date.parse('2026-09-30T17:00:00Z'),
      end: Date.parse('2026-10-01T17:00:00Z'),
    });
    const invalid: [string | null, string | null][] = [
      ['2026-02-30', '2026-03-01'],
      ['2026-10-02', '2026-10-01'],
      ['2026-10-01', null],
      [null, '2026-10-01'],
      ['2026-11-01', '2026-11-02'],
      ['nonsense', '2026-10-01'],
      ['2026-1-01', '2026-10-01'],
      ['', ''],
    ];
    expect(invalid.map(([from, to]) => [from, to, dateRange(from, to, '2026-10-31')])).toEqual(
      invalid.map(([from, to]) => [from, to, { valid: false }]),
    );
    expect(vietnamToday(new Date('2026-10-30T17:01:00Z'))).toBe('2026-10-31');
    expect(dateRange('2024-02-29', '2024-02-29', '2026-10-31').valid).toBe(true);
    expect(dateRange('2026-10-31', '2026-10-31', '2026-10-31').valid).toBe(true);
  });
});
