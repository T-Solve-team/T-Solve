import { getKnowledgeDashboard } from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { presetRange } from '../hooks/useDashboardFilters';

describe('knowledge dashboard mock', () => {
  beforeEach(() => setDevUser('admin'));

  it('AC-005.10 returns realistic figures for every section and the requested period', async () => {
    const period = { from: '2026-01-01', to: '2026-01-07' };
    const data = await getKnowledgeDashboard(period);
    expect(data.period).toEqual(period);
    expect(data.outcomes.perDay).toHaveLength(7);
    expect(data.outcomes.perDay[0]?.date).toBe(period.from);
    expect(data.outcomes.perDay[6]?.date).toBe(period.to);
    expect(data.outcomes.approved).toBe(
      data.outcomes.perDay.reduce((sum, day) => sum + day.approved, 0),
    );
    expect(data.outcomes.perProject).toHaveLength(3);
    expect(data.coverage.publishedTickets).toBeGreaterThan(0);
    expect(data.coverage.perDepartment).toHaveLength(2);
    expect(data.feedback.topRated).toHaveLength(1);
    expect(data.feedback.lowestRated).toHaveLength(1);
    expect(data.knowledgeGaps.openTopics).toBe(6);
    expect(data.issueAssist.withAutomaticComment).toBeGreaterThan(
      data.issueAssist.solvedAutomatically.numerator,
    );
    expect(data.chatbot.deflection.value).toBeGreaterThan(0);
  });

  it('returns every dashboard group and mock scopes for missing baseline, failed run and no run (AC-008.10)', async () => {
    const workspace = await getKnowledgeDashboard();
    expect(workspace.issueAssist).toMatchObject({ baselineStatus: 'AVAILABLE' });
    expect(workspace.issueAssist.thresholds.some((project) => project.changes.length > 0)).toBe(
      true,
    );
    expect(workspace.issueAssist.hoursSaved).toBeGreaterThan(0);
    expect(workspace.issueAssist.resolverUse?.value).toBeGreaterThan(0);
    expect(workspace.chatbot.deflection.value).toBeGreaterThan(0);
    expect(workspace.chatbot.countedThrough).not.toBeNull();
    expect(workspace.knowledgeGaps.openTopics).toBeGreaterThan(0);
    expect(workspace.outcomes.needsUpdate).toBeGreaterThan(0);

    const noBaseline = await getKnowledgeDashboard({
      projectId: '00000000-0000-4000-8000-000000000102',
    });
    expect(noBaseline.issueAssist).toMatchObject({
      baselineStatus: 'NOT_ENOUGH_DATA',
      baselineMttrHours: null,
      mttrReduction: null,
      hoursSaved: null,
      projectsWithoutBaseline: [expect.objectContaining({ name: 'ITNET' })],
    });
    expect(noBaseline.issueAssist.mttrHours).toBeGreaterThan(0);

    const failed = await getKnowledgeDashboard({
      departmentId: '00000000-0000-4000-8000-0000000000d1',
    });
    expect(failed.freshness.lastSuccessAt).toEqual(expect.any(String));
    expect(failed.freshness.lastRunFailed).toBe(true);
    expect(failed.issueAssist.mttrHours).toBeGreaterThan(0);
    expect(failed.chatbot.deflection.value).toBeGreaterThan(0);

    const noRun = await getKnowledgeDashboard({
      departmentId: '00000000-0000-4000-8000-0000000000d2',
    });
    expect(noRun.freshness).toEqual({ lastSuccessAt: null, lastRunFailed: false });
    expect(noRun.issueAssist.mttrHours).toBeNull();
    expect(noRun.chatbot.deflection.value).toBeNull();
  });

  it('AC-005.10 defaults to 30 days, accepts 366 inclusive days and rejects invalid dates with 400 MSG39', async () => {
    expect((await getKnowledgeDashboard()).period).toEqual(presetRange('30d'));
    const data = await getKnowledgeDashboard({ from: '2024-01-01', to: '2024-12-31' });
    expect(data.outcomes.perDay).toHaveLength(366);

    for (const period of [
      { from: '2026-01-01' },
      { to: '2026-01-01' },
      { from: '', to: '' },
      { from: '2026-02-30', to: '2026-03-01' },
      { from: '2026-02-02', to: '2026-02-01' },
      { from: '2099-01-01', to: '2099-01-02' },
      { from: '2024-01-01', to: '2025-01-01' },
    ]) {
      await expect(getKnowledgeDashboard(period), JSON.stringify(period)).rejects.toMatchObject({
        status: 400,
        code: 'MSG39',
      });
    }
  });

  it('AC-005.7 rejects a bad or unknown id, a wrong scope and a user without access as the backend does', async () => {
    for (const filters of [
      { departmentId: 'bad' },
      { departmentId: '' },
      { projectId: '00000000000040008000000000000101' },
      { projectId: ' 00000000-0000-4000-8000-000000000101' },
      // ITSUP is not a Project of HR.
      {
        departmentId: '00000000-0000-4000-8000-0000000000d2',
        projectId: '00000000-0000-4000-8000-000000000101',
      },
    ]) {
      await expect(getKnowledgeDashboard(filters), JSON.stringify(filters)).rejects.toMatchObject({
        status: 400,
        code: 'MSG06',
      });
    }

    const unknown = '00000000-0000-4000-8000-000000000999';
    for (const filters of [{ departmentId: unknown }, { projectId: unknown }]) {
      setDevUser('admin');
      await expect(getKnowledgeDashboard(filters)).rejects.toMatchObject({
        status: 404,
        code: 'MSG04',
      });
      setDevUser('pm');
      await expect(getKnowledgeDashboard(filters)).rejects.toMatchObject({
        status: 403,
        code: 'MSG08',
      });
    }

    setDevUser('tr');
    await expect(getKnowledgeDashboard()).rejects.toMatchObject({ status: 403, code: 'MSG08' });
    setDevUser(null);
    await expect(getKnowledgeDashboard()).rejects.toMatchObject({ status: 401, code: 'MSG07' });
  });

  it('AC-005.4 AC-005.10 offers a Project Manager their Department, and filters figures while keeping all allowed options', async () => {
    setDevUser('pm-km');
    const own = await getKnowledgeDashboard();
    expect(own.options.departments.map((item) => item.name)).toEqual(['HR']);
    expect(own.options.projects.map((item) => item.name)).toEqual(['HRHELP']);
    expect(own.outcomes.perProject.map((item) => item.name)).toEqual(['HRHELP']);

    setDevUser('admin');
    const all = await getKnowledgeDashboard();
    const project = all.options.projects[0];
    if (!project) throw new Error('Expected a Project option');
    const department = await getKnowledgeDashboard({ departmentId: project.departmentId });
    const data = await getKnowledgeDashboard({
      departmentId: project.departmentId,
      projectId: project.projectId,
    });
    expect(data.options).toEqual(all.options);
    expect(data.outcomes.perProject.map((item) => item.projectId)).toEqual([project.projectId]);
    expect(data.knowledgeGaps).toEqual(department.knowledgeGaps);
    expect(data.chatbot).toEqual(department.chatbot);
  });
});
