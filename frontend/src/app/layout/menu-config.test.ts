import { menuFor, MENUS, selectedMenuPath } from './menu-config';

const labels = (entries: readonly { label: string }[]) => entries.map((entry) => entry.label);

describe('MENUS', () => {
  it('AC-004.1 AC-024.13 has the menu of each role in the order of the UI decisions (brief §3)', () => {
    expect(labels(MENUS.EMPLOYEE)).toEqual(['Knowledge Chatbot', 'Wiki', 'Issue Assist']);
    expect(labels(MENUS.TICKET_RESOLVER)).toEqual([
      'Solutions',
      'My Tickets',
      'Knowledge Gaps',
      'Issue Assist',
    ]);
    expect(labels(MENUS.PROJECT_MANAGER)).toEqual([
      'Review',
      'Solutions',
      'My Tickets',
      'Knowledge Gaps',
      'Import',
      'Issue Assist',
      'Knowledge Dashboard',
      'Jira Integration',
    ]);
    expect(labels(MENUS.KNOWLEDGE_MANAGER)).toEqual([
      'Wiki',
      'Knowledge Gaps',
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
  it('AC-004.1 AC-004.2 AC-004.5 AC-010.1 BUG-824 joins role menus in order without duplicates, hides Triage History and scopes Jira Integration and Knowledge Gaps', () => {
    expect(labels(menuFor(['EMPLOYEE', 'PROJECT_MANAGER', 'KNOWLEDGE_MANAGER']))).toEqual([
      'Review',
      'Solutions',
      'My Tickets',
      'Knowledge Gaps',
      'Import',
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
      'My Tickets',
      'Knowledge Gaps',
      'Issue Assist',
      'Knowledge Chatbot',
      'Wiki',
    ]);
    expect(labels(menuFor(['EMPLOYEE']))).toEqual(['Knowledge Chatbot', 'Wiki', 'Issue Assist']);

    const everyRole = [
      'ADMIN',
      'PROJECT_MANAGER',
      'KNOWLEDGE_MANAGER',
      'TICKET_RESOLVER',
      'EMPLOYEE',
    ] as const;
    expect(labels(menuFor(everyRole))).not.toContain('Triage History');

    expect(labels(menuFor(['ADMIN', 'EMPLOYEE']))).toContain('Jira Integration');
    expect(labels(menuFor(['PROJECT_MANAGER']))).toContain('Jira Integration');
    expect(
      labels(menuFor(['ADMIN', 'PROJECT_MANAGER'])).filter((label) => label === 'Jira Integration'),
    ).toHaveLength(1);

    for (const role of ['PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER'] as const) {
      const entry = menuFor(['EMPLOYEE', role]).find((item) => item.label === 'Knowledge Gaps');
      expect(entry?.path, role).toBe('/knowledge-gaps');
    }
    expect(labels(menuFor(['EMPLOYEE']))).not.toContain('Knowledge Gaps');
    expect(labels(menuFor(['EMPLOYEE', 'ADMIN']))).not.toContain('Knowledge Gaps');
    expect(
      menuFor(['EMPLOYEE', 'PROJECT_MANAGER', 'TICKET_RESOLVER', 'KNOWLEDGE_MANAGER']).filter(
        (item) => item.label === 'Knowledge Gaps',
      ),
    ).toHaveLength(1);
  });
});

describe('selectedMenuPath', () => {
  it('AC-004.3 AC-004.4 AC-010.1 AC-019.2 highlights the longest matching list, legacy review paths, knowledge gaps, and nothing outside the menu', () => {
    const pm = MENUS.PROJECT_MANAGER;
    expect(selectedMenuPath(pm, '/jira-integration/projects/42')).toBe('/jira-integration');
    expect(selectedMenuPath(pm, '/import/history')).toBe('/import');
    expect(selectedMenuPath(pm, '/import/preview')).toBe('/import');
    expect(selectedMenuPath(pm, '/profile')).toBeNull();
    expect(selectedMenuPath(pm, '/review')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-queue')).toBe('/review');
    expect(selectedMenuPath(pm, '/expired-tickets')).toBe('/review');
    expect(selectedMenuPath(pm, '/review-history')).toBe('/review');
    expect(selectedMenuPath(MENUS.TICKET_RESOLVER, '/review-queue')).toBeNull();
    expect(selectedMenuPath(pm, '/knowledge-gaps/00000000-0000-4000-8000-0000000e0001')).toBe(
      '/knowledge-gaps',
    );
  });
});
