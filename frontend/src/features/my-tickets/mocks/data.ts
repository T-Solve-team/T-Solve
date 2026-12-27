import type { MyTicket, MyTicketFilters, MyTicketTransition } from '@/shared/api';

export const PROJECT_IDS = {
  itsup: '00000000-0000-4000-8000-000000000101',
  itnet: '00000000-0000-4000-8000-000000000102',
  hrhelp: '00000000-0000-4000-8000-000000000201',
} as const;

export function seedMyTicketFilters(): MyTicketFilters {
  return {
    projects: [
      {
        projectId: PROJECT_IDS.itsup,
        key: 'ITSUP',
        statuses: [
          { id: '1', name: 'Open' },
          { id: '3', name: 'In Progress' },
          { id: '9', name: 'Done' },
        ],
      },
      {
        projectId: PROJECT_IDS.itnet,
        key: 'ITNET',
        statuses: [
          { id: '101', name: 'Open' },
          { id: '103', name: 'In Progress' },
          { id: '109', name: 'Done' },
        ],
      },
      {
        projectId: PROJECT_IDS.hrhelp,
        key: 'HRHELP',
        statuses: [
          { id: '201', name: 'Open' },
          { id: '203', name: 'In Progress' },
          { id: '209', name: 'Done' },
        ],
      },
    ],
  };
}

export function seedMyTickets(): MyTicket[] {
  return [
    ...Array.from({ length: 28 }, (_, index) => ({
      key: `ITSUP-${1001 + index}`,
      url: `https://company.atlassian.net/browse/ITSUP-${1001 + index}`,
      summary:
        index === 0
          ? 'Restore access to the shared mailbox'
          : `Investigate support request ${1001 + index}`,
      projectId: PROJECT_IDS.itsup,
      projectName: 'IT Support',
      priority: index === 0 ? null : 'Medium',
      status:
        index >= 25
          ? { name: 'Done', category: 'done' }
          : index % 4 === 3
            ? { name: 'In Progress', category: 'indeterminate' }
            : { name: 'Open', category: 'new' },
      updatedAt: new Date(Date.parse('2026-12-27T10:00:00Z') - index * 60_000).toISOString(),
      hasOpenDraft: index === 25,
    })),
    ...Array.from({ length: 3 }, (_, index) => ({
      key: `ITNET-${2001 + index}`,
      url: `https://company.atlassian.net/browse/ITNET-${2001 + index}`,
      summary: `Investigate network request ${2001 + index}`,
      projectId: PROJECT_IDS.itnet,
      projectName: 'IT Network',
      priority: 'High',
      status:
        index === 1
          ? { name: 'In Progress', category: 'indeterminate' }
          : { name: 'Open', category: 'new' },
      updatedAt: '2026-12-26T09:00:00Z',
      hasOpenDraft: false,
    })),
    {
      key: 'HRHELP-3001',
      url: 'https://company.atlassian.net/browse/HRHELP-3001',
      summary: 'Restore access to the onboarding checklist',
      projectId: PROJECT_IDS.hrhelp,
      projectName: 'HR Help',
      priority: 'Low',
      status: { name: 'Open', category: 'new' },
      updatedAt: '2026-12-25T09:00:00Z',
      hasOpenDraft: false,
    },
  ];
}

export function seedMyTicketTransitions(): Record<string, MyTicketTransition[]> {
  return Object.fromEntries(
    seedMyTickets().map((issue): [string, MyTicketTransition[]] => [
      issue.key,
      issue.key === 'ITSUP-1002'
        ? []
        : [
            {
              id: 'start',
              status: { name: 'In Progress', category: 'indeterminate' },
              blocked: false,
            },
            {
              id: 'done',
              status: { name: 'Done', category: 'done' },
              blocked: issue.key === 'ITSUP-1003',
            },
          ],
    ]),
  );
}
