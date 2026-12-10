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
import { ASSIGNEE_IDS, DEPARTMENT_IDS, GAP_IDS, INELIGIBLE_ASSIGNEE_ID, LINK_IDS } from './data';

const FUTURE_DUE_DATE = '2099-12-31';
const PAST_DUE_DATE = '2020-01-15';

async function expectApiError(promise: Promise<unknown>): Promise<ApiError> {
  try {
    await promise;
  } catch (error) {
    expect(isApiError(error)).toBe(true);
    if (isApiError(error)) return error;
  }
  throw new Error('Expected request to fail with ApiError');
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
      'size=0',
    ]) {
      const response = await fetch(`/api/v1/knowledge-gaps?${query}`);
      expect(response.status, query).toBe(400);
      const body: unknown = await response.json();
      expect(body, query).toMatchObject({ code: 'MSG06' });
    }
  });

  it('AC-010.10 serves Departments per scope with No Department only for Knowledge Manager', async () => {
    setDevUser('km');
    const kmDepartments = await listKnowledgeGapDepartments();
    expect(kmDepartments).toEqual([
      { id: DEPARTMENT_IDS.hr, name: 'HR' },
      { id: DEPARTMENT_IDS.it, name: 'IT' },
      { id: null, name: 'No Department' },
    ]);

    setDevUser('pm');
    const pmDepartments = await listKnowledgeGapDepartments();
    expect(pmDepartments).toEqual([
      { id: DEPARTMENT_IDS.hr, name: 'HR' },
      { id: DEPARTMENT_IDS.it, name: 'IT' },
    ]);

    setDevUser('tr');
    const trDepartments = await listKnowledgeGapDepartments();
    expect(trDepartments).toEqual([{ id: DEPARTMENT_IDS.it, name: 'IT' }]);
  });

  it('AC-010.10 serves detail with examples and links, and 404 MSG04 for unknown, out-of-scope and non-UUID', async () => {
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

    for (const gapId of [
      GAP_IDS.hrUnassigned,
      '00000000-0000-4000-8000-0000000e9999',
      'not-a-uuid',
    ]) {
      const error = await expectApiError(getKnowledgeGap(gapId));
      expect(error.status).toBe(404);
      expect(error.code).toBe('MSG04');
    }
  });

  it('AC-010.10 serves assignee search and handles assign success and errors of STORY-004', async () => {
    setDevUser('pm');
    const matches = await searchKnowledgeGapAssignees({ q: 'bao' });
    expect(matches.map((assignee) => assignee.id)).toContain(ASSIGNEE_IDS.tr);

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
      linkId: LINK_IDS.companySolution,
    });
    expect(closedByAssignee.status).toBe('CLOSED');
    expect(closedByAssignee.overdue).toBe(false);
    expect(closedByAssignee.assignee?.id).toBe(ASSIGNEE_IDS.tr);
    expect(closedByAssignee.link?.id).toBe(LINK_IDS.companySolution);

    const alreadyClosed = await expectApiError(
      closeKnowledgeGap(GAP_IDS.itOverdue, {
        linkType: 'SOLUTION',
        linkId: LINK_IDS.companySolution,
      }),
    );
    expect(alreadyClosed.status).toBe(409);
    expect(alreadyClosed.code).toBe('MSG_NEW_KG_2');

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

    const missingLinkType = await fetch(`/api/v1/knowledge-gaps/${GAP_IDS.noDepartment}/close`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ linkId: LINK_IDS.companyWiki }),
    });
    expect(missingLinkType.status).toBe(400);
    const missingLinkTypeBody: unknown = await missingLinkType.json();
    expect(missingLinkTypeBody).toMatchObject({
      code: 'MSG01',
      fieldErrors: [{ field: 'linkType', code: 'MSG01' }],
    });

    const closedWithWiki = await closeKnowledgeGap(GAP_IDS.noDepartment, {
      linkType: 'WIKI_PAGE',
      linkId: LINK_IDS.companyWiki,
    });
    expect(closedWithWiki.status).toBe('CLOSED');
    expect(closedWithWiki.link?.type).toBe('WIKI_PAGE');
  });

  it('AC-010.10 handles rename success and errors of STORY-007', async () => {
    setDevUser('pm');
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

    const assigneeOnly = await expectApiError(
      renameKnowledgeGap(GAP_IDS.hrReopened, { title: 'Updated title' }),
    );
    expect(assigneeOnly.status).toBe(403);
    expect(assigneeOnly.code).toBe('MSG08');
  });

  it('AC-010.10 enforces session and role checks on every endpoint (STORY-003 AC-003.8)', async () => {
    setDevUser(null);
    const signedOut = await expectApiError(listKnowledgeGaps());
    expect(signedOut.status).toBe(401);
    expect(signedOut.code).toBe('MSG07');

    setDevUser('employee');
    const employee = await expectApiError(listKnowledgeGaps());
    expect(employee.status).toBe(403);
    expect(employee.code).toBe('MSG08');

    setDevUser('admin');
    const admin = await expectApiError(listKnowledgeGapDepartments());
    expect(admin.status).toBe(403);
    expect(admin.code).toBe('MSG08');
  });
});
