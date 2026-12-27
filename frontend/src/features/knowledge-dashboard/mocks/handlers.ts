import dayjs from 'dayjs';
import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import type { DashboardOptions, KnowledgeDashboard, Rate } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { getDevUser } from '@/shared/auth';
import { todayIn } from '@/shared/lib';
import { dashboardRange, presetRange } from '../hooks/useDashboardFilters';

const IT = '00000000-0000-4000-8000-0000000000d1';
const HR = '00000000-0000-4000-8000-0000000000d2';
const ITSUP = '00000000-0000-4000-8000-000000000101';
/** The backend accepts only the canonical 8-4-4-4-12 form, in either case. */
const UUID_FORM = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const OPTIONS: DashboardOptions = {
  departments: [
    { departmentId: IT, name: 'IT' },
    { departmentId: HR, name: 'HR' },
  ],
  projects: [
    { projectId: ITSUP, departmentId: IT, name: 'ITSUP' },
    { projectId: '00000000-0000-4000-8000-000000000102', departmentId: IT, name: 'ITNET' },
    { projectId: '00000000-0000-4000-8000-000000000201', departmentId: HR, name: 'HRHELP' },
  ],
};

function rate(numerator: number, denominator: number): Rate {
  return { numerator, denominator, value: denominator ? numerator / denominator : null };
}

export const handlers: HttpHandler[] = [
  http.get('*/api/v1/dashboard', async ({ request }) => {
    await delay(MOCK_DELAY_MS);
    const user = getDevUser();
    if (!user) return problem(401, 'MSG07');
    const isAdmin = user === 'admin' || user === 'admin-tr';
    if (!isAdmin && user !== 'pm' && user !== 'pm-km') return problem(403, 'MSG08');
    const search = new URL(request.url).searchParams;
    const period =
      search.has('from') || search.has('to')
        ? { from: search.get('from'), to: search.get('to') }
        : presetRange('30d');
    if (!dashboardRange(period.from, period.to) || !period.from || !period.to)
      return problem(400, 'MSG39');
    const rawIds = [search.get('departmentId'), search.get('projectId')];
    if (rawIds.some((id) => id !== null && !UUID_FORM.test(id))) return problem(400, 'MSG06');
    const ownDepartment = user === 'pm-km' ? HR : IT;
    const departmentId = search.get('departmentId') || (isAdmin ? undefined : ownDepartment);
    const projectId = search.get('projectId');
    // A Project Manager gets 403 for any id outside their Department, unknown ones included.
    if (!isAdmin && departmentId !== ownDepartment) return problem(403, 'MSG08');
    if (departmentId && !OPTIONS.departments.some((item) => item.departmentId === departmentId))
      return problem(404, 'MSG04');
    const options = {
      departments: OPTIONS.departments.filter(
        (item) => isAdmin || item.departmentId === ownDepartment,
      ),
      projects: OPTIONS.projects.filter((item) => isAdmin || item.departmentId === ownDepartment),
    };
    const project = OPTIONS.projects.find((item) => item.projectId === projectId);
    if (!isAdmin && projectId && project?.departmentId !== ownDepartment)
      return problem(403, 'MSG08');
    if (projectId && !project) return problem(404, 'MSG04');
    if (project && departmentId && project.departmentId !== departmentId)
      return problem(400, 'MSG06');
    const projects = options.projects.filter(
      (item) =>
        (!departmentId || item.departmentId === departmentId) &&
        (!projectId || item.projectId === projectId),
    );
    const days = dayjs(period.to).diff(dayjs(period.from), 'day') + 1;
    const perDay = Array.from({ length: days }, (_, index) => ({
      date: dayjs(period.from).add(index, 'day').format('YYYY-MM-DD'),
      approved: projects.length * (index % 3),
      rejected: projects.length * (index % 2),
      changesRequested: projects.length,
    }));
    const totals = perDay.reduce(
      (sum, day) => ({
        approved: sum.approved + day.approved,
        rejected: sum.rejected + day.rejected,
        changesRequested: sum.changesRequested + day.changesRequested,
      }),
      { approved: 0, rejected: 0, changesRequested: 0 },
    );
    const decisions = totals.approved + totals.rejected + totals.changesRequested;
    const perDepartment = options.departments
      .filter(
        (item) =>
          (!departmentId || item.departmentId === departmentId) &&
          (!project || item.departmentId === project.departmentId),
      )
      .map((item) => {
        const count = projects.filter((entry) => entry.departmentId === item.departmentId).length;
        return {
          ...item,
          publishedTickets: count * 24,
          allTickets: count * 40,
          publishedShare: count ? 0.6 : null,
        };
      });
    const count = projects.length;
    // Exercise the three nightly states through the existing scope filters.
    const hasRun = departmentId !== HR;
    const lastRunFailed = departmentId === IT;
    const today = todayIn();
    const ranTonight = dayjs().isAfter(dayjs(`${today}T02:10:00+07:00`));
    const runDay = dayjs(today).subtract(Number(!ranTonight) + Number(lastRunFailed), 'day');
    const lastSuccessAt = hasRun ? `${runDay.format('YYYY-MM-DD')}T02:10:00+07:00` : null;
    const countedThrough = hasRun ? runDay.subtract(3, 'day').format('YYYY-MM-DD') : null;
    const countedTo = countedThrough && countedThrough < period.to ? countedThrough : period.to;
    const countedDays = hasRun ? Math.max(0, dayjs(countedTo).diff(period.from, 'day') + 1) : 0;
    // AC-006.13: the Chatbot figure is the whole company's, whatever Department is chosen.
    const conversationDays = countedDays * 2;

    const hasBaseline = hasRun && projects.some(({ projectId }) => projectId === ITSUP);
    const baselineHours = 9.1;
    const currentHoursWithBaseline = 7.4;
    const totalMttrHours = hasBaseline ? currentHoursWithBaseline + (count - 1) * 8.4 : count * 8.4;
    const mttrHours = hasRun && count > 0 ? Number((totalMttrHours / count).toFixed(1)) : null;
    const projectsWithoutBaseline = projects
      .filter(({ projectId }) => !hasRun || projectId !== ITSUP)
      .map(({ projectId, name }) => ({ projectId, name }));
    const thresholdChanged = dayjs(today).subtract(5, 'day').format('YYYY-MM-DD');
    const showThresholdChange = thresholdChanged >= period.from && thresholdChanged <= period.to;
    return HttpResponse.json<KnowledgeDashboard>({
      period: { from: period.from, to: period.to },
      options,
      outcomes: {
        ...totals,
        approvalRate: decisions ? totals.approved / decisions : null,
        pendingReview: count * 6,
        expired: count * 2,
        needsUpdate: count,
        perDay,
        perProject: projects.map((item) => ({
          ...item,
          approved: totals.approved / count,
          rejected: totals.rejected / count,
          changesRequested: totals.changesRequested / count,
        })),
      },
      coverage: {
        publishedTickets: count * 24,
        allTickets: count * 40,
        publishedShare: count ? 0.6 : null,
        perDepartment,
      },
      feedback: {
        helpful: count * 9,
        notHelpful: count * 3,
        helpfulRate: count ? 0.75 : null,
        topRated: count
          ? [
              {
                ticketId: '00000000-0000-4000-8000-000000000501',
                title: 'Restore access to the shared drive',
                helpful: 7,
                notHelpful: 0,
                helpfulRate: 1,
              },
            ]
          : [],
        lowestRated: count
          ? [
              {
                ticketId: '00000000-0000-4000-8000-000000000502',
                title: 'Reset an expired VPN certificate',
                helpful: 2,
                notHelpful: 3,
                helpfulRate: 0.4,
              },
            ]
          : [],
      },
      knowledgeGaps: { openTopics: departmentId ? 3 : 6 },
      issueAssist: {
        withAutomaticComment: count * 20,
        solvedAutomatically: rate(count * 8, count * 20),
        closedNoResponse: rate(count * 3, count * 20),
        handedToPerson: rate(count * 7, count * 20),
        waiting: rate(count * 2, count * 20),
        accuracy: rate(count * 8, count * 15),
        coverage: rate(count * 20, count * 30),
        resolverUse: hasRun ? rate(count * 4, count * 6) : null,
        thresholds: projects.map(({ projectId, name }) => ({
          projectId,
          name,
          threshold: projectId === ITSUP ? 0.78 : 0.8,
          changes:
            projectId === ITSUP && showThresholdChange
              ? [{ at: `${thresholdChanged}T12:00:00+07:00`, from: 0.8, to: 0.78 }]
              : [],
        })),
        mttrHours,
        resolvedIssues: hasRun ? count * 16 : 0,
        baselineStatus: hasBaseline ? 'AVAILABLE' : 'NOT_ENOUGH_DATA',
        baselineMttrHours: hasBaseline ? baselineHours : null,
        baselineIssues: hasBaseline ? 21 : 0,
        mttrReduction: hasBaseline
          ? (baselineHours - currentHoursWithBaseline) / baselineHours
          : null,
        hoursSaved: hasBaseline ? Number((8 * baselineHours).toFixed(1)) : null,
        projectsWithoutBaseline,
      },
      chatbot: { deflection: rate(conversationDays * 13, conversationDays * 25), countedThrough },
      freshness: { lastSuccessAt, lastRunFailed },
    });
  }),
];

/** Responses are rebuilt per request; there is no mutable mock data to restore. */
export function resetMockData(): void {}
