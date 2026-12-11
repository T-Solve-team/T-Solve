import type { ReviewTicketDetail } from '@/shared/api';

/**
 * Projects and Departments of the fixture users, with the same UUIDs as src/mocks/session.ts: feature code may not
 * import src/mocks, so keep these in step with it (design "Data Model"). The Solutions list rows live in
 * features/search/mocks/search-data.ts (KAN-503); the detail ids below match its rows.
 */
const IT = { departmentId: '00000000-0000-4000-8000-0000000000d1', name: 'IT' };
const PROJECTS = {
  ITSUP: { project: { projectId: '00000000-0000-4000-8000-000000000101', name: 'ITSUP' } },
  ITNET: { project: { projectId: '00000000-0000-4000-8000-000000000102', name: 'ITNET' } },
} as const;

/** Fixture writer and PM ids matching src/mocks/session.ts. */
const PM_USER_ID = '00000000-0000-4000-8000-000000000003';
const TR_USER_ID = '00000000-0000-4000-8000-000000000004';

const CHAIN_V1_ID = '7a1c0000-0000-4000-8000-000000000101';
const CHAIN_V2_ID = '5ea70000-0000-4000-8000-000000000001'; // ITSUP-1024
const DRAFT_OLD_ID = '7a1c0000-0000-4000-8000-000000000129';
const DRAFT_V2_ID = '7a1c0000-0000-4000-8000-000000000029'; // ITNET-0245
const NEEDS_UPDATE_ID = '7a1c0000-0000-4000-8000-000000000030'; // ITNET-0246

/**
 * Detail fixtures for STORY-013 (a Draft of an update, a Needs update Ticket ready to update, and a
 * chain of two versions where v2 replaced v1). Returned fresh so MSW mutations can reset between tests.
 */
export function createInitialMockTicketDetails(): ReviewTicketDetail[] {
  return [
    {
      ticketId: CHAIN_V1_ID,
      sourceTicketId: 'ITSUP-1024',
      title: 'VPN disconnects every 10 minutes on home Wi-Fi',
      description: 'Users on home Wi-Fi lose VPN connectivity every 10 minutes.',
      project: PROJECTS.ITSUP.project,
      department: { id: IT.departmentId, name: IT.name },
      resolvedDate: '2026-09-15',
      sourceLink: null,
      source: 'SOLUTION_FORM',
      status: 'UNPUBLISHED',
      solutionScope: 'DEPARTMENT',
      authorId: TR_USER_ID,
      authorName: 'Phạm Quốc Bảo',
      reviewDueDate: null,
      solution: {
        symptoms: 'VPN client drops after 10 minutes of idle traffic.',
        rootCause: 'Wi-Fi power saving suspends the network adapter.',
        resolutionSteps: 'Turn off Wi-Fi power saving in Device Manager.',
        workaround: 'Reconnect the VPN client manually.',
        scope: 'Windows laptops',
      },
      evidence: [],
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      reports: [
        {
          reporter: 'Đỗ Minh Quân',
          reportedAt: '2026-10-01T08:00:00Z',
          reason: 'Certificate renewal is also required after the September gateway upgrade.',
        },
      ],
      version: 1,
      replacesTicketId: null,
      replacedByTicketId: CHAIN_V2_ID,
    },
    {
      ticketId: CHAIN_V2_ID,
      sourceTicketId: 'ITSUP-1024',
      title: 'VPN disconnects every 10 minutes on home Wi-Fi',
      description: 'Users on home Wi-Fi lose VPN connectivity every 10 minutes.',
      project: PROJECTS.ITSUP.project,
      department: { id: IT.departmentId, name: IT.name },
      resolvedDate: '2026-10-02',
      sourceLink: null,
      source: 'UPDATE',
      status: 'PUBLISHED',
      solutionScope: 'DEPARTMENT',
      authorId: PM_USER_ID,
      authorName: 'Đỗ Minh Quân',
      reviewDueDate: null,
      solution: {
        symptoms: 'VPN client drops after 10 minutes of idle traffic.',
        rootCause: 'Client certificate expired and Wi-Fi power saving suspends the adapter.',
        resolutionSteps: 'Renew the VPN client certificate and turn off Wi-Fi power saving.',
        workaround: 'Reconnect the VPN client manually.',
        scope: 'Windows laptops',
      },
      evidence: [],
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      reports: [],
      version: 2,
      replacesTicketId: CHAIN_V1_ID,
      replacedByTicketId: null,
    },
    {
      ticketId: DRAFT_OLD_ID,
      sourceTicketId: 'ITNET-0245',
      title: 'Router IPsec tunnel drops after ISP failover',
      description: 'Secondary ISP failover leaves the IPsec tunnel stuck in down state.',
      project: PROJECTS.ITNET.project,
      department: { id: IT.departmentId, name: IT.name },
      resolvedDate: '2026-09-01',
      sourceLink: null,
      source: 'SOLUTION_FORM',
      status: 'UNPUBLISHED',
      solutionScope: 'DEPARTMENT',
      authorId: TR_USER_ID,
      authorName: 'Phạm Quốc Bảo',
      reviewDueDate: null,
      solution: {
        symptoms: 'Branch traffic cannot reach HQ after ISP failover.',
        rootCause: 'Stale IKEv2 SA remains bound to the primary interface.',
        resolutionSteps: 'Restart the secondary IPsec tunnel.',
        workaround: 'Switch traffic back to the primary ISP manually.',
        scope: 'Branch routers',
      },
      evidence: [],
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      reports: [
        {
          reporter: 'Đỗ Minh Quân',
          reportedAt: '2026-09-07T09:00:00Z',
          reason: 'BGP route failover must also be verified after restarting the tunnel.',
        },
      ],
      version: 1,
      replacesTicketId: null,
      replacedByTicketId: null,
    },
    {
      ticketId: DRAFT_V2_ID,
      sourceTicketId: 'ITNET-0245',
      title: 'Router IPsec tunnel drops after ISP failover',
      description: 'Secondary ISP failover leaves the IPsec tunnel stuck in down state.',
      project: PROJECTS.ITNET.project,
      department: { id: IT.departmentId, name: IT.name },
      resolvedDate: '2026-09-08',
      sourceLink: null,
      source: 'UPDATE',
      status: 'DRAFT',
      solutionScope: 'DEPARTMENT',
      authorId: PM_USER_ID,
      authorName: 'Đỗ Minh Quân',
      reviewDueDate: null,
      solution: {
        symptoms: 'Branch traffic cannot reach HQ after ISP failover.',
        rootCause: 'Stale IKEv2 SA remains bound to the primary interface.',
        resolutionSteps: 'Restart the secondary IPsec tunnel and verify BGP route failover.',
        workaround: 'Switch traffic back to the primary ISP manually.',
        scope: 'Branch routers',
      },
      evidence: [],
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      reports: [],
      version: 2,
      replacesTicketId: DRAFT_OLD_ID,
      replacedByTicketId: null,
    },
    {
      ticketId: NEEDS_UPDATE_ID,
      sourceTicketId: 'ITNET-0246',
      title: 'Smartcard login prompts twice on shared workstations',
      description: 'Users are prompted twice for their PIN on shared workstations.',
      project: PROJECTS.ITNET.project,
      department: { id: IT.departmentId, name: IT.name },
      resolvedDate: '2026-09-07',
      sourceLink: null,
      source: 'SOLUTION_FORM',
      status: 'NEEDS_UPDATE',
      solutionScope: 'DEPARTMENT',
      authorId: TR_USER_ID,
      authorName: 'Phạm Quốc Bảo',
      reviewDueDate: null,
      solution: {
        symptoms: 'Windows login screen asks for the smartcard PIN twice.',
        rootCause: 'PKCS11 middleware cache becomes stale after Windows updates.',
        resolutionSteps:
          'Refresh the PKCS11 middleware configuration after the Windows security patch.',
        workaround: null,
        scope: 'Shared Windows workstations',
      },
      evidence: [],
      lastReviewComment: null,
      useCount: 0,
      canDecide: false,
      reports: [
        {
          reporter: 'Đỗ Minh Quân',
          reportedAt: '2026-09-08T10:15:00Z',
          reason: 'New middleware 4.2 uses a different config path.',
        },
      ],
      version: 1,
      replacesTicketId: null,
      replacedByTicketId: null,
    },
  ];
}
