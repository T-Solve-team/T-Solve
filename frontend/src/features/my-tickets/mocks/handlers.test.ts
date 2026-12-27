import { http, HttpResponse } from 'msw';
import { MOCK_USERS } from '@/mocks/session';
import { server } from '@/mocks/server';
import {
  changeMyTicketStatus,
  listMyTicketFilters,
  listMyTickets,
  listMyTicketTransitions,
} from '@/shared/api';
import { setDevUser } from '@/shared/auth';
import { myTicketsStore } from './state';

describe('My Tickets mock handlers', () => {
  it('AC-024.13 scopes issues to session Projects, keeps server order and excludes Done by default', async () => {
    setDevUser('tr');
    const list = await listMyTickets({ includeDone: false });
    expect(list.linked).toBe(true);
    expect(list.issues).toHaveLength(25);
    expect(
      list.issues.every((issue) => issue.projectId === MOCK_USERS.tr.projects[0]?.projectId),
    ).toBe(true);
    expect(list.issues.some((issue) => issue.status.category === 'done')).toBe(false);
    expect(list.issues.map((issue) => issue.updatedAt)).toEqual(
      list.issues
        .map((issue) => issue.updatedAt)
        .sort()
        .reverse(),
    );
    expect((await listMyTickets({ includeDone: true })).issues).toHaveLength(28);
    setDevUser('pm');
    const manager = await listMyTickets();
    expect(manager.issues).toHaveLength(28);
    expect(
      manager.issues.every((issue) =>
        MOCK_USERS.pm.projects.some((project) => project.projectId === issue.projectId),
      ),
    ).toBe(true);
  });

  it('AC-024.13 enforces session and role checks on all four endpoints', async () => {
    for (const [user, status, code] of [
      [null, 401, 'MSG07'],
      ['employee', 403, 'MSG08'],
      ['admin', 403, 'MSG08'],
      ['km', 403, 'MSG08'],
    ] as const) {
      setDevUser(user);
      await expect(listMyTickets()).rejects.toMatchObject({ status, code });
      await expect(listMyTicketFilters()).rejects.toMatchObject({ status, code });
      await expect(listMyTicketTransitions('ITSUP-1001')).rejects.toMatchObject({ status, code });
      await expect(
        changeMyTicketStatus('ITSUP-1001', { transitionId: 'start' }),
      ).rejects.toMatchObject({ status, code });
    }
    setDevUser('tr');
    await expect(listMyTicketTransitions('ITNET-2001')).rejects.toMatchObject({
      status: 403,
      code: 'MSG08',
    });
    await expect(
      changeMyTicketStatus('ITNET-2001', { transitionId: 'start' }),
    ).rejects.toMatchObject({ status: 403, code: 'MSG08' });
  });

  it('AC-024.3 returns unlinked and no issues, or an empty linked list without Projects', async () => {
    setDevUser('tr');
    myTicketsStore.linked = false;
    expect(await listMyTickets()).toEqual({ linked: false, nextPageToken: null, issues: [] });
    expect(await listMyTicketFilters()).toEqual({ projects: [] });
    myTicketsStore.linked = true;
    server.use(
      http.get('*/api/v1/me', () => HttpResponse.json({ ...MOCK_USERS.tr, projects: [] })),
    );
    expect(await listMyTickets()).toEqual({ linked: true, nextPageToken: null, issues: [] });
    expect(await listMyTicketFilters()).toEqual({ projects: [] });
  });

  it('AC-024.8 AC-024.9 AC-024.13 serves empty and blocked transitions, rejects conflicts and saves a selected status', async () => {
    setDevUser('tr');
    expect(await listMyTicketTransitions('ITSUP-1002')).toEqual([]);
    expect(await listMyTicketTransitions('ITSUP-1003')).toContainEqual({
      id: 'done',
      status: { name: 'Done', category: 'done' },
      blocked: true,
    });
    await expect(
      changeMyTicketStatus('ITSUP-1003', { transitionId: 'done' }),
    ).rejects.toMatchObject({
      status: 409,
      code: 'MSG_NEW_MT_3',
      params: { issue_key: 'ITSUP-1003' },
    });
    await expect(
      changeMyTicketStatus('ITSUP-1001', { transitionId: 'gone' }),
    ).rejects.toMatchObject({ status: 409, code: 'MSG_NEW_MT_5' });
    await expect(
      changeMyTicketStatus('ITSUP-9999', { transitionId: 'start' }),
    ).rejects.toMatchObject({ status: 409, code: 'MSG_NEW_MT_4' });
    const changed = await changeMyTicketStatus('ITSUP-1001', { transitionId: 'start' });
    expect(changed.status).toEqual({ name: 'In Progress', category: 'indeterminate' });
    expect(changed.hasOpenDraft).toBe(false);
    expect(
      (await listMyTickets()).issues.find((issue) => issue.key === 'ITSUP-1001')?.status,
    ).toEqual(changed.status);
  });

  it('stores open Drafts per issue and agrees between the list and changes AC-024.15 AC-024.16', async () => {
    setDevUser('tr');
    const list = await listMyTickets({ includeDone: true });
    expect(list.issues.find((issue) => issue.key === 'ITSUP-1026')).toMatchObject({
      status: { category: 'done' },
      hasOpenDraft: true,
    });
    expect(list.issues.find((issue) => issue.key === 'ITSUP-1027')).toMatchObject({
      status: { category: 'done' },
      hasOpenDraft: false,
    });
    expect(
      list.issues
        .filter((issue) => issue.status.category !== 'done')
        .every((issue) => !issue.hasOpenDraft),
    ).toBe(true);

    for (const [transitionId, status, hasOpenDraft] of [
      ['done', { name: 'Done', category: 'done' }, true],
      ['start', { name: 'In Progress', category: 'indeterminate' }, false],
    ] as const) {
      const changed = await changeMyTicketStatus('ITSUP-1001', { transitionId });
      expect(changed).toEqual({ status, hasOpenDraft });
      expect(
        (await listMyTickets({ includeDone: true })).issues.find(
          (issue) => issue.key === 'ITSUP-1001',
        ),
      ).toMatchObject(changed);
    }
  });
});
