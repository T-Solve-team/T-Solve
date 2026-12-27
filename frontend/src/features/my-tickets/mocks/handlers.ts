import { delay, http, HttpResponse, type HttpHandler } from 'msw';
import { getMe, isApiError, type CurrentUser } from '@/shared/api';
import { MOCK_DELAY_MS, problem } from '@/shared/api/mocks';
import { myTicketsStore, resetMyTicketsState } from './state';

export const resetMockData = resetMyTicketsState;

async function actor(): Promise<CurrentUser | ReturnType<typeof problem>> {
  await delay(MOCK_DELAY_MS);
  try {
    const user = await getMe();
    return user.roles.some((role) => role === 'TICKET_RESOLVER' || role === 'PROJECT_MANAGER')
      ? user
      : problem(403, 'MSG08');
  } catch (error) {
    return isApiError(error) ? problem(error.status, error.code) : problem(401, 'MSG07');
  }
}

function ownIssue(user: CurrentUser, issueKey: string) {
  const issue = myTicketsStore.issues.find((item) => item.key === issueKey);
  if (issue && !user.projects.some((project) => project.projectId === issue.projectId))
    return problem(403, 'MSG08');
  if (!issue || !myTicketsStore.linked)
    return problem(409, 'MSG_NEW_MT_4', { params: { issue_key: issueKey } });
  return issue;
}

export const handlers: HttpHandler[] = [
  http.get('*/api/v1/my-tickets', async ({ request }) => {
    const user = await actor();
    if (user instanceof HttpResponse) return user;
    const includeDone = new URL(request.url).searchParams.get('includeDone') === 'true';
    const projects = new Set(user.projects.map((project) => project.projectId));
    const issues = myTicketsStore.linked
      ? myTicketsStore.issues.filter(
          (issue) =>
            projects.has(issue.projectId) && (includeDone || issue.status.category !== 'done'),
        )
      : [];
    return HttpResponse.json({
      linked: myTicketsStore.linked,
      truncated: issues.length > 100,
      issues: issues.slice(0, 100),
    });
  }),
  http.get<{ issueKey: string }>(
    '*/api/v1/my-tickets/:issueKey/transitions',
    async ({ params }) => {
      const user = await actor();
      if (user instanceof HttpResponse) return user;
      const issue = ownIssue(user, params.issueKey);
      if (issue instanceof HttpResponse) return issue;
      return HttpResponse.json(myTicketsStore.transitions[issue.key] ?? []);
    },
  ),
  http.post<{ issueKey: string }>(
    '*/api/v1/my-tickets/:issueKey/transitions',
    async ({ request, params }) => {
      const user = await actor();
      if (user instanceof HttpResponse) return user;
      const issue = ownIssue(user, params.issueKey);
      if (issue instanceof HttpResponse) return issue;
      const body: unknown = await request.json().catch(() => null);
      if (
        !body ||
        typeof body !== 'object' ||
        !('transitionId' in body) ||
        typeof body.transitionId !== 'string' ||
        !body.transitionId.trim()
      )
        return problem(400, 'MSG01', { params: { field_name: 'transitionId' } });
      const transition = myTicketsStore.transitions[issue.key]?.find(
        (item) => item.id === body.transitionId,
      );
      if (!transition) return problem(409, 'MSG_NEW_MT_5', { params: { issue_key: issue.key } });
      if (transition.blocked)
        return problem(409, 'MSG_NEW_MT_3', { params: { issue_key: issue.key } });
      issue.status = { ...transition.status };
      issue.hasOpenDraft = issue.status.category === 'done';
      return HttpResponse.json({ status: issue.status, hasOpenDraft: issue.hasOpenDraft });
    },
  ),
];
