import {
  getSuggestionResult,
  getSuggestionResults,
  GetSuggestionResultsAnswer,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';

const ITSUP_ID = '00000000-0000-4000-8000-000000000101';
const HRHELP_ID = '00000000-0000-4000-8000-000000000201';

describe('suggestion history mock contract', () => {
  beforeEach(() => setDevUser('pm'));

  it('AC-001.3 filters Project and answer together (BUG-120)', async () => {
    const filtered = await getSuggestionResults({
      projectId: ITSUP_ID,
      answer: GetSuggestionResultsAnswer.YES,
    });
    expect(filtered.content.length).toBeGreaterThan(0);
    expect(
      filtered.content.every(
        (entry) => entry.project.projectId === ITSUP_ID && entry.reporterAnswer === 'YES',
      ),
    ).toBe(true);
    const noAnswer = await getSuggestionResults({ answer: GetSuggestionResultsAnswer.NONE });
    expect(noAnswer.content.every((entry) => entry.reporterAnswer === null)).toBe(true);

    // A calendar day is a Vietnam day, down to its last millisecond.
    const firstDay = await getSuggestionResults({ from: '2026-11-01', to: '2026-11-01' });
    const secondDay = await getSuggestionResults({ from: '2026-11-02', to: '2026-11-02' });
    expect(firstDay.content.some((entry) => entry.issueKey === 'ITNET-2001')).toBe(true);
    expect(firstDay.content.some((entry) => entry.issueKey === 'ITNET-2002')).toBe(false);
    expect(secondDay.content.some((entry) => entry.issueKey === 'ITNET-2002')).toBe(true);
  });

  it('AC-001.10 denies an unsigned or non-Project Manager caller', async () => {
    setDevUser('employee');
    await expect(getSuggestionResults()).rejects.toMatchObject({ status: 403, code: 'MSG08' });
    setDevUser(null);
    await expect(getSuggestionResults()).rejects.toMatchObject({ status: 401, code: 'MSG07' });
  });

  it('AC-001.11 rejects unmanaged Projects and ignores a forged Workspace selector', async () => {
    await expect(getSuggestionResults({ projectId: HRHELP_ID })).rejects.toMatchObject({
      status: 403,
      code: 'MSG08',
    });
    const response = await fetch('/api/v1/suggestion-results?workspaceId=foreign');
    expect(response.status).toBe(200);
    const body = await response.text();
    expect(body).not.toContain('ITSUP-9999');
    expect(body).not.toContain('Foreign private data');
  });

  it('AC-002.7 hides inaccessible detail existence, also from a non-Project Manager', async () => {
    const notFound = { status: 404, code: 'MSG04' };
    await expect(getSuggestionResult('HRHELP-3001')).rejects.toMatchObject(notFound);
    await expect(getSuggestionResult('ITSUP-9999')).rejects.toMatchObject(notFound);
    setDevUser('employee');
    await expect(getSuggestionResult('ITSUP-1001')).rejects.toMatchObject(notFound);
  });
});
