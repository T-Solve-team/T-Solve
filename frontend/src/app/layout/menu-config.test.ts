import { menuFor, MENUS, selectedMenuPath } from './menu-config';

const labels = (entries: readonly { label: string }[]) => entries.map((entry) => entry.label);

describe('MENUS', () => {
  it('AC-004.1 has the menu of each role in the order of the UI decisions (brief §3)', () => {
    expect(labels(MENUS.EMPLOYEE)).toEqual(['Knowledge Chatbot', 'Wiki', 'Issue Assist']);
    expect(labels(MENUS.TICKET_RESOLVER)).toEqual(['Solutions', 'Knowledge gaps', 'Issue Assist']);
    expect(labels(MENUS.PROJECT_MANAGER)).toEqual([
      'Review',
      'Solutions',
      'Knowledge gaps',
      'Import Tickets',
      'Import History',
      'Issue Assist',
      'Knowledge Dashboard',
      'Jira Integration',
    ]);
    expect(labels(MENUS.KNOWLEDGE_MANAGER)).toEqual([
      'Wiki',
      'Knowledge gaps',
      'Knowledge Chatbot',
    ]);
    expect(labels(MENUS.ADMIN)).toEqual([
      'User List',
      'Workspace Settings',
      'Jira Integration',
      'Knowledge Dashboard',
      'Audit Log',
    ]);
  });
});

describe('menuFor', () => {
  it('AC-004.2 lists Admin, Project Manager, Knowledge Manager, Ticket Resolver, Employee items, each once', () => {
    expect(labels(menuFor(['EMPLOYEE', 'PROJECT_MANAGER', 'KNOWLEDGE_MANAGER']))).toEqual([
      'Review',
      'Solutions',
      'Knowledge gaps',
      'Import Tickets',
      'Import History',
      'Issue Assist',
      'Knowledge Dashboard',
      'Jira Integration',
      'Wiki',
      'Knowledge Chatbot',
    ]);
    expect(labels(menuFor(['EMPLOYEE', 'ADMIN', 'TICKET_RESOLVER']))).toEqual([
      'User List',
      'Workspace Settings',
      'Jira Integration',
      'Knowledge Dashboard',
      'Audit Log',
      'Solutions',
      'Knowledge gaps',
      'Issue Assist',
      'Knowledge Chatbot',
      'Wiki',
    ]);
  });

  it('AC-004.5 shows no Triage History item for any role while it is hidden (KAN-491)', () => {
    const everyRole = [
      'ADMIN',
      'PROJECT_MANAGER',
      'KNOWLEDGE_MANAGER',
      'TICKET_RESOLVER',
      'EMPLOYEE',
    ] as const;
    expect(labels(menuFor(everyRole))).not.toContain('Triage History');
  });

  it('AC-004.1 shows Jira Integration to an Admin and a Project Manager, once for both (KAN-574)', () => {
    expect(labels(menuFor(['ADMIN', 'EMPLOYEE']))).toContain('Jira Integration');
    expect(labels(menuFor(['PROJECT_MANAGER']))).toContain('Jira Integration');
    expect(
      labels(menuFor(['ADMIN', 'PROJECT_MANAGER'])).filter((label) => label === 'Jira Integration'),
    ).toHaveLength(1);
  });

  it('AC-004.2 gives an Employee-only user the Employee menu', () => {
    expect(labels(menuFor(['EMPLOYEE']))).toEqual(['Knowledge Chatbot', 'Wiki', 'Issue Assist']);
  });

  it('AC-010.1 shows "Knowledge gaps" opening /knowledge-gaps for PM, TR and KM only', () => {
    for (const role of ['PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'] as const) {
      const entry = menuFor(['EMPLOYEE', role]).find((item) => item.label === 'Knowledge gaps');
      expect(entry?.path, role).toBe('/knowledge-gaps');
    }
    expect(labels(menuFor(['EMPLOYEE']))).not.toContain('Knowledge gaps');
    expect(labels(menuFor(['EMPLOYEE', 'ADMIN']))).not.toContain('Knowledge gaps');
    const combined = menuFor([
      'EMPLOYEE',
      'PROJECT_MANAGER',
      'TICKET_RESOLVER',
      'KNOWLEDGE_MANAGER',
    ]).filter((item) => item.label === 'Knowledge gaps');
    expect(combined).toHaveLength(1);
  });
});

describe('selectedMenuPath', () => {
  const pm = MENUS.PROJECT_MANAGER;

  it('AC-004.3 highlights the list for a detail screen', () => {
    expect(selectedMenuPath(pm, '/jira-integration/projects/42')).toBe('/jira-integration');
  });

  it('AC-004.3 prefers the longest matching path', () => {
    expect(selectedMenuPath(pm, '/import/history')).toBe('/import/history');
    expect(selectedMenuPath(pm, '/import/preview')).toBe('/import');
  });

  it('AC-004.4 highlights nothing for screens outside the menu', () => {
    expect(selectedMenuPath(pm, '/profile')).toBeNull();
  });

  it('AC-019.2 highlights Review for /review and the legacy review paths', () => {
    expect(selectedMenuPath(pm, '/review')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-queue')).toBe('/review');
    expect(selectedMenuPath(pm, '/expired-tickets')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-history')).toBe('/review');
    expect(selectedMenuPath(MENUS.TICKET_RESOLVER, '/review-queue')).toBeNull();
  });

  it('AC-010.1 highlights Knowledge gaps on a Knowledge gap detail path', () => {
    expect(selectedMenuPath(pm, '/knowledge-gaps/00000000-0000-4000-8000-0000000e0001')).toBe(
      '/knowledge-gaps',
    );
  });
});
