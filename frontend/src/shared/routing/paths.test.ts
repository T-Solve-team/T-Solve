import { paths } from './paths';

describe('paths', () => {
  it('builds route patterns and concrete links for every parameterised path', () => {
    expect(paths.userDetail()).toBe('/users/:userId');
    expect(paths.userDetail(42)).toBe('/users/42');
    expect(paths.departmentDetail(7)).toBe('/workspace-settings?department=7');
    expect(paths.projectDetail()).toBe('/jira-integration/projects/:projectId');
    expect(paths.projectDetail('p1')).toBe('/jira-integration/projects/p1');
    expect(paths.ticketDetail()).toBe('/tickets/:ticketId');
    expect(paths.ticketDetail(42)).toBe('/tickets/42');
    expect(paths.reviewTab('queue')).toBe('/review?tab=queue');
    expect(paths.wikiDocument()).toBe('/wiki/documents/:documentId');
    expect(paths.wikiDocument('d1')).toBe('/wiki/documents/d1');
    expect(paths.spaceSettings()).toBe('/wiki/spaces/:spaceId/settings');
    expect(paths.spaceSettings('s1')).toBe('/wiki/spaces/s1/settings');
    expect(paths.knowledgeGapDetail()).toBe('/knowledge-gaps/:gapId');
    expect(paths.knowledgeGapDetail('g1')).toBe('/knowledge-gaps/g1');
    expect(paths.issueAnswer()).toBe('/answer/:token');
    expect(paths.issueAnswer('tok')).toBe('/answer/tok');
    expect(paths.issueAssistDetail()).toBe('/issue-assist/:issueKey');
    expect(paths.issueAssistDetail('ITSUP 1/2')).toBe('/issue-assist/ITSUP%201%2F2');
  });
});
