import { HttpResponse, http } from 'msw';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import {
  assignKnowledgeGap,
  closeKnowledgeGap,
  getKnowledgeGap,
  isApiError,
  listKnowledgeGapDepartments,
  listKnowledgeGaps,
  renameKnowledgeGap,
  searchKnowledgeGapAssignees,
  type ApiError,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import {
  ASSIGNEE_IDS,
  DEPARTMENT_IDS,
  GAP_IDS,
  INELIGIBLE_ASSIGNEE_ID,
  LINK_IDS,
  seedKnowledgeGaps,
} from './data';
import { knowledgeGapStore, setKnowledgeGaps } from './state';

const FUTURE_DUE_DATE = '2099-12-31';
const PAST_DUE_DATE = '2020-01-15';
const HR_SOLUTION_ID = '5ea70000-0000-4000-8000-000000000009';
const IT_SOLUTION_ID = LINK_IDS.itSolution;
const UNKNOWN_GAP_ID = '00000000-0000-4000-8000-0000000e9999';

async function expectApiError(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise;
  } catch (error) {
    expect(isApiError(error)).toBe(true);
    if (isApiError(error)) return error;
  }
  throw new Error('Expected request to fail with ApiError');
}

/** A raw request, for bodies and queries the typed client never sends. A string body is sent as it is. */
async function send(method: 'GET' | 'PUT' | 'POST', path: string, body?: unknown) {
  const response = await fetch(`/api/v1/knowledge-gaps${path}`, {
    method,
    headers: { 'Content-Type': 'application/json' },
    body: body === undefined || typeof body === 'string' ? body : JSON.stringify(body),
  });
  const parsed: unknown = await response.json().catch(() => undefined);
  return { status: response.status, body: parsed };
}

function seededGap(id: string) {
  const gap = knowledgeGapStore.gaps.find((item) => item.id === id);
  if (!gap) throw new Error(`Missing seeded Knowledge gap ${id}`);
  return gap;
}

describe('knowledge-gap MSW handlers', () => {
  it('AC-010.10 serves seeded topics of two Departments, No Department, closed, reopened and overdue in server order', async () => {
    setDevUser('km');
    const all = await listKnowledgeGaps({ status: 'ALL' });

    const departmentNames = new Set(
      all.content
        .map((gap) => gap.department?.name)
        .filter((name): name is string => Boolean(name)),
    );
    expect(departmentNames).toEqual(new Set(['IT', 'HR']));
    expect(all.content.some((gap) => gap.department === null)).toBe(true);
    expect(all.content.some((gap) => gap.status === 'CLOSED')).toBe(true);
    expect(all.content.some((gap) => gap.reopened)).toBe(true);
    expect(all.content.some((gap) => gap.overdue)).toBe(true);

    const expectedOrder = [...all.content].sort(
      (a, b) =>
        b.signalCountLast30Days - a.signalCountLast30Days ||
        b.lastSignalAt.localeCompare(a.lastSignalAt) ||
        a.id.localeCompare(b.id),
    );
    expect(all.content.map((gap) => gap.id)).toEqual(expectedOrder.map((gap) => gap.id));

    const openOnly = await listKnowledgeGaps();
    expect(openOnly.content.every((gap) => gap.status === 'OPEN')).toBe(true);

    // Equal signals fall back to the newest last signal, then to the id.
    const base = seedKnowledgeGaps()[0];
    if (!base) throw new Error('Missing seeded Knowledge gap');
    const withSignal = (id: string, lastSignalAt: string) => ({
      ...base,
      id,
      signalCountLast30Days: 5,
      lastSignalAt,
    });
    setKnowledgeGaps([
      withSignal('00000000-0000-4000-8000-000000000a01', '2026-12-01T00:00:00Z'),
      withSignal('00000000-0000-4000-8000-000000000a03', '2026-12-02T00:00:00Z'),
      withSignal('00000000-0000-4000-8000-000000000a02', '2026-12-02T00:00:00Z'),
    ]);
    const tied = await listKnowledgeGaps();
    expect(tied.content.map((gap) => gap.id)).toEqual([
      '00000000-0000-4000-8000-000000000a02',
      '00000000-0000-4000-8000-000000000a03',
      '00000000-0000-4000-8000-000000000a01',
    ]);
  });

  it('AC-010.10 applies scope, filters, size cap and rejects invalid query parameters with 400 MSG06', async () => {
    setDevUser('pm');
    const pmList = await listKnowledgeGaps({ status: 'ALL' });
    const pmIds = pmList.content.map((gap) => gap.id);
    expect(pmIds).toContain(GAP_IDS.itOverdue);
    expect(pmIds).toContain(GAP_IDS.hrReopened);
    expect(pmIds).not.toContain(GAP_IDS.hrUnassigned);
    expect(pmIds).not.toContain(GAP_IDS.noDepartment);

    setDevUser('tr');
    const trList = await listKnowledgeGaps({ status: 'ALL' });
    expect(trList.content.map((gap) => gap.id)).toEqual([GAP_IDS.itOverdue, GAP_IDS.itClosed]);

    setDevUser('km');
    const noDepartment = await listKnowledgeGaps({ status: 'ALL', departmentId: 'none' });
    expect(noDepartment.content.map((gap) => gap.id)).toEqual([GAP_IDS.noDepartment]);

    const assigned = await listKnowledgeGaps({ status: 'ALL', assignedToMe: true });
    expect(assigned.content.map((gap) => gap.id)).toEqual([GAP_IDS.noDepartment]);

    const hrOnly = await listKnowledgeGaps({
      status: 'OPEN',
      departmentId: DEPARTMENT_IDS.hr,
      size: 500,
    });
    expect(hrOnly.page.size).toBe(100);
    expect(hrOnly.content.every((gap) => gap.department?.id === DEPARTMENT_IDS.hr)).toBe(true);

    for (const query of [
      'status=open',
      'assignedToMe=yes',
      'departmentId=bad',
      'page=-1',
      'page=99999999999999999999',
      'size=0',
    ]) {
      const response = await send('GET', `?${query}`);
      expect(response.status, query).toBe(400);
      expect(response.body, query).toMatchObject({ code: 'MSG06' });
    }
  });

  it('AC-010.10 serves Departments per scope, detail with examples and links, 404 MSG04 for unknown, out-of-scope and non-UUID ids, and the assignee search', async () => {
    setDevUser('km');
    expect(await listKnowledgeGapDepartments()).toEqual([
      { id: DEPARTMENT_IDS.hr, name: 'HR' },
      { id: DEPARTMENT_IDS.it, name: 'IT' },
      { id: null, name: 'No Department' },
    ]);

    setDevUser('pm');
    expect(await listKnowledgeGapDepartments()).toEqual([
      { id: DEPARTMENT_IDS.hr, name: 'HR' },
      { id: DEPARTMENT_IDS.it, name: 'IT' },
    ]);

    setDevUser('tr');
    expect(await listKnowledgeGapDepartments()).toEqual([{ id: DEPARTMENT_IDS.it, name: 'IT' }]);

    setDevUser('pm');
    const detail = await getKnowledgeGap(GAP_IDS.itOverdue);
    expect(detail.examples.length).toBeGreaterThan(0);
    expect(detail.examples.some((example) => example.kind === 'ISSUE' && example.issueKey)).toBe(
      true,
    );

    const closed = await getKnowledgeGap(GAP_IDS.itClosed);
    expect(closed.status).toBe('CLOSED');
    expect(closed.overdue).toBe(false);
    expect(closed.link?.type).toBe('SOLUTION');
    expect(closed.closedBy).toBeTruthy();

    const reopened = await getKnowledgeGap(GAP_IDS.hrReopened);
    expect(reopened.reopened).toBe(true);
    expect(reopened.reopenedAt).toBeTruthy();
    expect(reopened.previousLink?.type).toBe('WIKI_PAGE');

    for (const gapId of [GAP_IDS.hrUnassigned, UNKNOWN_GAP_ID, 'not-a-uuid']) {
      const error = await expectApiError(getKnowledgeGap(gapId));
      expect(error.status).toBe(404);
      expect(error.code).toBe('MSG04');
    }

    // The search matches the name or the email, and lists everybody without a query.
    const byName = await searchKnowledgeGapAssignees({ q: 'bao' });
    expect(byName.map((assignee) => assignee.id)).toContain(ASSIGNEE_IDS.tr);
    const byEmail = await searchKnowledgeGapAssignees({ q: 'huong.le@' });
    expect(byEmail.map((assignee) => assignee.id)).toEqual([ASSIGNEE_IDS.km]);
    const everybody = await searchKnowledgeGapAssignees();
    expect(everybody).toHaveLength(6);
    expect(everybody.map((assignee) => assignee.fullName)).toEqual(
      [...everybody.map((assignee) => assignee.fullName)].sort((a, b) =>
        (a ?? '').localeCompare(b ?? ''),
      ),
    );
  });

  it('AC-010.10 handles assign and rename success and errors of STORY-004 and STORY-007', async () => {
    setDevUser('pm');
    const assigned = await assignKnowledgeGap(GAP_IDS.itUnassigned, {
      assigneeId: ASSIGNEE_IDS.tr,
      dueDate: FUTURE_DUE_DATE,
    });
    expect(assigned.assignee?.id).toBe(ASSIGNEE_IDS.tr);
    expect(assigned.dueDate).toBe(FUTURE_DUE_DATE);
    expect(assigned.overdue).toBe(false);

    const missingAssignee = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itUnassigned, { assigneeId: '', dueDate: FUTURE_DUE_DATE }),
    );
    expect(missingAssignee.status).toBe(400);
    expect(missingAssignee.code).toBe('MSG01');
    expect(missingAssignee.fieldErrors[0]?.field).toBe('assigneeId');

    const missingDueDate = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itUnassigned, { assigneeId: ASSIGNEE_IDS.tr, dueDate: '' }),
    );
    expect(missingDueDate.status).toBe(400);
    expect(missingDueDate.code).toBe('MSG01');
    expect(missingDueDate.fieldErrors[0]?.field).toBe('dueDate');

    const pastDueDate = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itUnassigned, {
        assigneeId: ASSIGNEE_IDS.tr,
        dueDate: PAST_DUE_DATE,
      }),
    );
    expect(pastDueDate.status).toBe(400);
    expect(pastDueDate.code).toBe('MSG_NEW_KG_1');

    const ineligible = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itUnassigned, {
        assigneeId: INELIGIBLE_ASSIGNEE_ID,
        dueDate: FUTURE_DUE_DATE,
      }),
    );
    expect(ineligible.status).toBe(400);
    expect(ineligible.code).toBe('MSG06');

    const closed = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itClosed, {
        assigneeId: ASSIGNEE_IDS.tr,
        dueDate: FUTURE_DUE_DATE,
      }),
    );
    expect(closed.status).toBe(409);
    expect(closed.code).toBe('MSG_NEW_KG_2');

    const assigneeOnly = await expectApiError(
      assignKnowledgeGap(GAP_IDS.hrReopened, {
        assigneeId: ASSIGNEE_IDS.tr,
        dueDate: FUTURE_DUE_DATE,
      }),
    );
    expect(assigneeOnly.status).toBe(403);
    expect(assigneeOnly.code).toBe('MSG08');

    // Malformed bodies: not JSON, not an object, wrong types, an impossible date, an unknown topic.
    const assignment = `/${GAP_IDS.itUnassigned}/assignment`;
    const rename = `/${GAP_IDS.itUnassigned}/title`;
    for (const [path, body, expected] of [
      [assignment, 'not json', { code: 'MSG06' }],
      [assignment, [], { code: 'MSG06' }],
      [assignment, { assigneeId: 5, dueDate: 7 }, { code: 'MSG01', field: 'assigneeId' }],
      [assignment, { assigneeId: 'x', dueDate: 7 }, { code: 'MSG01', field: 'dueDate' }],
      [assignment, { assigneeId: 'x', dueDate: 'tomorrow' }, { code: 'MSG06' }],
      [assignment, { assigneeId: 'x', dueDate: '0000-00-00' }, { code: 'MSG06' }],
      [
        `/${UNKNOWN_GAP_ID}/assignment`,
        { assigneeId: ASSIGNEE_IDS.tr, dueDate: FUTURE_DUE_DATE },
        { code: 'MSG04' },
      ],
      [rename, 'not json', { code: 'MSG06' }],
      [rename, { title: 5 }, { code: 'MSG01', field: 'title' }],
      [`/${UNKNOWN_GAP_ID}/title`, { title: 'Title' }, { code: 'MSG04' }],
    ] as const) {
      const response = await send('PUT', path, body);
      expect(response.body, `${path} ${JSON.stringify(body)}`).toMatchObject({
        code: expected.code,
      });
      if ('field' in expected) {
        expect(response.body).toMatchObject({ fieldErrors: [{ field: expected.field }] });
      }
    }

    // A Knowledge Manager manages every topic, also one without a Department.
    setDevUser('km');
    const kmAssigned = await assignKnowledgeGap(GAP_IDS.noDepartment, {
      assigneeId: ASSIGNEE_IDS.pm,
      dueDate: FUTURE_DUE_DATE,
    });
    expect(kmAssigned.assignee?.id).toBe(ASSIGNEE_IDS.pm);

    // A Project Manager manages only topics of their own Department: none for a topic without one.
    setDevUser('pm');
    const noDepartmentRename = await expectApiError(
      renameKnowledgeGap(GAP_IDS.noDepartment, { title: 'Parking badges' }),
    );
    expect(noDepartmentRename.status).toBe(403);
    expect(noDepartmentRename.code).toBe('MSG08');

    const renamed = await renameKnowledgeGap(GAP_IDS.itUnassigned, {
      title: '  SSO setup on Linux laptops  ',
    });
    expect(renamed.title).toBe('SSO setup on Linux laptops');

    const blank = await expectApiError(renameKnowledgeGap(GAP_IDS.itUnassigned, { title: '   ' }));
    expect(blank.status).toBe(400);
    expect(blank.code).toBe('MSG01');
    expect(blank.fieldErrors[0]?.field).toBe('title');

    const tooLong = await expectApiError(
      renameKnowledgeGap(GAP_IDS.itUnassigned, { title: 'a'.repeat(121) }),
    );
    expect(tooLong.status).toBe(400);
    expect(tooLong.code).toBe('MSG02');
    expect(tooLong.fieldErrors[0]?.params).toMatchObject({ max_length: 120 });

    const renameAssigneeOnly = await expectApiError(
      renameKnowledgeGap(GAP_IDS.hrReopened, { title: 'Updated title' }),
    );
    expect(renameAssigneeOnly.status).toBe(403);
    expect(renameAssigneeOnly.code).toBe('MSG08');

    setDevUser('tr');
    const resolverForbidden = await expectApiError(
      assignKnowledgeGap(GAP_IDS.itOverdue, {
        assigneeId: ASSIGNEE_IDS.tr,
        dueDate: FUTURE_DUE_DATE,
      }),
    );
    expect(resolverForbidden.status).toBe(403);
    expect(resolverForbidden.code).toBe('MSG08');
  });

  it('AC-010.10 handles close success and errors of STORY-005', async () => {
    setDevUser('tr');
    const closedByAssignee = await closeKnowledgeGap(GAP_IDS.itOverdue, {
      linkType: 'SOLUTION',
      linkId: IT_SOLUTION_ID,
    });
    expect(closedByAssignee.status).toBe('CLOSED');
    expect(closedByAssignee.overdue).toBe(false);
    expect(closedByAssignee.assignee?.id).toBe(ASSIGNEE_IDS.tr);
    expect(closedByAssignee.link?.id).toBe(IT_SOLUTION_ID);

    const alreadyClosed = await expectApiError(
      closeKnowledgeGap(GAP_IDS.itOverdue, { linkType: 'SOLUTION', linkId: IT_SOLUTION_ID }),
    );
    expect(alreadyClosed.status).toBe(409);
    expect(alreadyClosed.code).toBe('MSG_NEW_KG_2');

    // A Project Manager may only link what they may open: not a Solution of another Department.
    setDevUser('pm');
    const otherDepartment = await expectApiError(
      closeKnowledgeGap(GAP_IDS.hrReopened, { linkType: 'SOLUTION', linkId: HR_SOLUTION_ID }),
    );
    expect(otherDepartment.status).toBe(400);
    expect(otherDepartment.code).toBe('MSG_NEW_KG_3');

    setDevUser('km');
    const badLink = await expectApiError(
      closeKnowledgeGap(GAP_IDS.noDepartment, {
        linkType: 'WIKI_PAGE',
        linkId: LINK_IDS.unknown,
      }),
    );
    expect(badLink.status).toBe(400);
    expect(badLink.code).toBe('MSG_NEW_KG_3');

    const missingLinkId = await expectApiError(
      closeKnowledgeGap(GAP_IDS.noDepartment, { linkType: 'WIKI_PAGE', linkId: '' }),
    );
    expect(missingLinkId.status).toBe(400);
    expect(missingLinkId.code).toBe('MSG01');
    expect(missingLinkId.fieldErrors[0]?.field).toBe('linkId');

    const close = `/${GAP_IDS.noDepartment}/close`;
    for (const [path, body, expected] of [
      [close, { linkId: LINK_IDS.companyWiki }, { code: 'MSG01', field: 'linkType' }],
      [close, { linkType: 5, linkId: 'x' }, { code: 'MSG01', field: 'linkType' }],
      [close, { linkType: 'BOGUS', linkId: 'x' }, { code: 'MSG06' }],
      [close, { linkType: 'SOLUTION', linkId: 5 }, { code: 'MSG01', field: 'linkId' }],
      [close, 'not json', { code: 'MSG06' }],
      [
        `/${UNKNOWN_GAP_ID}/close`,
        { linkType: 'WIKI_PAGE', linkId: LINK_IDS.companyWiki },
        { code: 'MSG04' },
      ],
    ] as const) {
      const response = await send('POST', path, body);
      expect(response.body, `${path} ${JSON.stringify(body)}`).toMatchObject({
        code: expected.code,
      });
      if ('field' in expected) {
        expect(response.body).toMatchObject({ fieldErrors: [{ field: expected.field }] });
      }
    }

    // A Knowledge Manager may link a Solution of any Department.
    const closedByKm = await closeKnowledgeGap(GAP_IDS.noDepartment, {
      linkType: 'SOLUTION',
      linkId: HR_SOLUTION_ID,
    });
    expect(closedByKm.status).toBe('CLOSED');
    expect(closedByKm.link?.id).toBe(HR_SOLUTION_ID);

    const closedWithWiki = await closeKnowledgeGap(GAP_IDS.itUnassigned, {
      linkType: 'WIKI_PAGE',
      linkId: LINK_IDS.companyWiki,
    });
    expect(closedWithWiki.status).toBe('CLOSED');
    expect(closedWithWiki.link?.type).toBe('WIKI_PAGE');

    // A Ticket Resolver who only manages a Project may see the topic but not close it (403 MSG08).
    const projectManagerWithoutRole = {
      ...MOCK_USERS.tr,
      projects: [...MOCK_USERS.pm.projects],
    };
    server.use(http.get('*/api/v1/me', () => HttpResponse.json(projectManagerWithoutRole)));
    const forbidden = await expectApiError(
      closeKnowledgeGap(GAP_IDS.itUnassigned, {
        linkType: 'WIKI_PAGE',
        linkId: LINK_IDS.companyWiki,
      }),
    );
    expect(forbidden.status).toBe(403);
    expect(forbidden.code).toBe('MSG08');

    // Without a full name the closer is recorded by their email.
    const nameless = { ...MOCK_USERS.km, user: { ...MOCK_USERS.km.user, fullName: '' } };
    server.use(http.get('*/api/v1/me', () => HttpResponse.json(nameless)));
    seededGap(GAP_IDS.itUnassigned).status = 'OPEN';
    const closedByEmail = await closeKnowledgeGap(GAP_IDS.itUnassigned, {
      linkType: 'WIKI_PAGE',
      linkId: LINK_IDS.companyWiki,
    });
    expect(closedByEmail.closedBy).toBe(MOCK_USERS.km.user.email);
  });

  it('AC-010.10 AC-003.8 enforces session and role checks on every endpoint (STORY-003)', async () => {
    const endpoints = [
      ['GET', ''],
      ['GET', '/departments'],
      ['GET', '/assignees'],
      ['GET', `/${GAP_IDS.itOverdue}`],
      ['PUT', `/${GAP_IDS.itOverdue}/assignment`],
      ['PUT', `/${GAP_IDS.itOverdue}/title`],
      ['POST', `/${GAP_IDS.itOverdue}/close`],
    ] as const;
    for (const [user, status, code] of [
      [null, 401, 'MSG07'],
      ['employee', 403, 'MSG08'],
      ['admin', 403, 'MSG08'],
    ] as const) {
      setDevUser(user);
      for (const [method, path] of endpoints) {
        const response = await send(method, path, method === 'GET' ? undefined : {});
        expect(response.status, `${user} ${method} ${path}`).toBe(status);
        expect(response.body, `${user} ${method} ${path}`).toMatchObject({ code });
      }
    }

    // A session lookup that fails in an unexpected way is answered as a missing session.
    setDevUser('km');
    const realFetch = globalThis.fetch;
    const fetchSpy = vi.spyOn(globalThis, 'fetch').mockImplementation((input, init) => {
      const url = input instanceof Request ? input.url : String(input);
      return url.includes('/api/v1/me')
        ? Promise.reject(new DOMException('aborted', 'AbortError'))
        : realFetch(input, init);
    });
    onTestFinished(() => fetchSpy.mockRestore());
    const unexpected = await expectApiError(listKnowledgeGaps());
    expect(unexpected.status).toBe(401);
    expect(unexpected.code).toBe('MSG07');
  });
});
