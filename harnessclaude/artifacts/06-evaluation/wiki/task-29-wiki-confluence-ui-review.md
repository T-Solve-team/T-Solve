---
module: wiki
feature: wiki-confluence-ui
task: 29
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: wiki — Task 29: Confluence on the Wiki screens

## Summary
Commit range default `5b53f32b..0a921c75`. Checked against AC-009.19 and AC-009.20.
- On 11.1 (list and preview) and on 11.2, a Confluence document shows the "Confluence" tag. While `notAtSource`, it also shows the warning tag "No longer at the source".
- "Open in Confluence" opens `sourceUrl` with `target="_blank" rel="noopener noreferrer"`. The text shows in place of the file. There is no Download button.
- On 11.5, the new "Confluence" tab shows `ConfluenceLinkPanel`. The link form appears only on an empty Space (folders, top-level documents and trash all empty). It has a space key field, an email field, a masked `Input.Password` token field (`autoComplete="new-password"`), the Atlassian "Manage API tokens" link (new tab, noopener) and the note.
- A linked Space shows its key, email, linked at/by and the last sync result and error code. It offers Sync now, "Replace API token" (email and masked token) and Unlink, which first asks for confirmation with `MSG_NEW_WIKI_1` and `space_name`.
- A rejection shows its message: field errors on the form, and MSG50 with `tracker_name` "Confluence".
- On a linked Space, Upload documents, New folder, the folder-tree actions and the trash actions are hidden.
- The token is never echoed: the MSW mock does not store it, and the linked view shows only the email.
- Ran 5 vitest files (ConfluenceLinkPanel, WikiHomePage, WikiDocumentPage, catalog, StatusTag): 329/329 passed.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-009.19 and AC-009.20 are met in code and tests. |
| Completeness | pass | Every element listed in AC-009.20 is present, including the provisional `MSG_NEW_WIKI_1` in the catalog. |
| Correctness | pass | The targeted vitest files pass. The main session runs the full frontend suite. |
| Integration | pass | Uses the generated client for the four Task 26 endpoints and the `confluence` field of the settings. After Unlink, the settings, documents, folders and trash queries are refreshed. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009` gives 21/22.
- ✓ AC-009.19: WikiDocumentPage.test.tsx, WikiHomePage.test.tsx
- ✓ AC-009.20: WikiHomePage.test.tsx, ConfluenceLinkPanel.test.tsx
- ✗ AC-009.21: no test names this AC. It is not owned by this task (the task says KAN-499 met it). A test exists, `frontend/src/features/audit-log/hooks/audit-filters.test.ts:10`, but it is named `AC-002.16`, so trace cannot see it. Rename it, or add the AC-009.21 id, before the module closes.

## Issues
No blocking issues. Informational only:
1. MINOR: `frontend/src/features/wiki/pages/WikiHomePage.tsx:36`. `canChange = isManager && !settings.data?.confluence` is true while the settings load or fail. A Knowledge Manager therefore briefly sees Upload and New folder on a linked Space, and keeps seeing them if the settings request fails. The server still refuses with 409 MSG06. Fix: require `settings.isSuccess` as well.
2. INFO: `frontend/src/features/wiki/components/ConfluenceLinkPanel.tsx:69`. While the folder, document and trash queries load, or if any fails, the panel shows "Not linked." with no loading or error state. Fix: render `LoadingState` / `ErrorState`.
3. INFO: `frontend/src/features/audit-log/hooks/audit-filters.test.ts:10` (see Traceability). This test covers AC-009.21 but is named `AC-002.16`, so the module trace shows a gap at 21/22.

## Assumptions made
- The Confluence tab on 11.5 counts as "show in 11.5 the link". The spec does not say where on the screen it goes.
- Linked Spaces hide the trash actions (restore, permanent delete), which follows AC-009.12/AC-009.20. Permission actions stay visible, because AC-009.12 allows them.
- AC-009.21 is not counted against this task, because the task's AC list is only AC-009.19 and AC-009.20. Ask the user whether the AC-009.21 trace gap should block completing the module.

## Test Report
See task-29-wiki-confluence-ui-test-report.md (main session full run).
