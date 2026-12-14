import { PANEL_TEXTS, publishedText, statusNotice } from './panelTexts';

describe('publishedText', () => {
  it.each([
    ['DEPARTMENT', 'Solution approved and published. Scope: Department.'],
    ['COMPANY', 'Solution approved and published. Scope: Whole company.'],
    ['PROJECT', 'Solution approved and published. Scope: This Project only.'],
    [null, 'Solution approved and published.'],
  ])('AC-008.10 words the Solution scope %s as on Ticket Detail', (scope, text) => {
    expect(publishedText(scope)).toBe(text);
  });
});

describe('statusNotice', () => {
  const manager = { manager_name: 'Phạm Tùng Dương' };
  it.each([
    ['AC-008.12', 'NEEDS_UPDATE', { code: 'NEEDS_UPDATE', params: { reason: 'Marked wrong' } },
      'This Solution may be outdated or wrong: "Marked wrong".'],
    ['AC-008.15', 'NEEDS_UPDATE', null, PANEL_TEXTS.needsUpdate],
    ['AC-008.15', 'NEEDS_UPDATE', { code: 'NEEDS_UPDATE' }, PANEL_TEXTS.needsUpdate],
    ['AC-008.13', 'UNPUBLISHED', { code: 'NEW_VERSION_OPEN', params: {} }, PANEL_TEXTS.newVersion],
    ['AC-008.13', 'UNPUBLISHED', { code: 'UNPUBLISHED', params: { ...manager, reason: 'Process changed' } },
      'Withdrawn by Phạm Tùng Dương. "Process changed"'],
    ['AC-008.13', 'UNPUBLISHED', { code: 'UNPUBLISHED', params: { ...manager, reason: null } },
      'Withdrawn by Phạm Tùng Dương.'],
    ['AC-008.15', 'UNPUBLISHED', { code: 'UNPUBLISHED' }, PANEL_TEXTS.withdrawn],
    ['AC-008.15', 'UNPUBLISHED', null, PANEL_TEXTS.withdrawn],
    ['AC-008.14', 'EXPIRED', null, 'Review overdue. A Project Manager can send it back to review.'],
    ['AC-008.2', 'PENDING_REVIEW', null, null],
  ])('%s gives the %s ticket its text', (ac, status, feedback, text) => {
    expect(statusNotice(status, feedback)).toBe(text);
  });
});
