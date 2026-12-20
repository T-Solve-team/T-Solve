---
module: platform-console
feature: workspace-actions-screen
task: 7
verdict: fail
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
---
# Review: Task 7 workspace-actions-screen (PR #625, 26ef31137)

## Summary
Fail: the backend half of Task 7 is missing. PR #625 adds no `POST /api/v1/console/workspaces/{id}/invitation` endpoint, no `INVITATION_RESENT` audit, no 409 `MSG140` guard and no `InvitationResendIT` (named in the task). The dialogs (WorkspaceActionDialog, ResendInvitationButton and their tests) exist from earlier PR #580 and reach the endpoint only through MSW mocks and the generated client, so a real backend answers 404.

## Criteria
- Functionality: fail. AC-009.1 depends on `adminSignedIn`, which `WorkspaceLoadServiceImpl.java:107` still hard-codes with the comment "resend invitation (Task 7) provides it". AC-009.2 and AC-009.3 have no backend.
- Completeness: fail. Dialog side of AC-008.1/2/5/6/7 is covered by WorkspaceActionDialog.test.tsx.
- Correctness: dialog request fields (reasonCode, note, shareReason, version) match WorkspaceActionRequest.
- Integration: fail for the invitation endpoint (frontend and mocks only).

## Traceability
STORY-008 6/6 (see Task 6). STORY-009: no backend IT.

## Issues
CRITICAL:
- backend/src/main/java/vn/tsolve/console/controller/ConsoleWorkspaceController.java:94 (Actions) and WorkspaceActionServiceImpl — no invitation endpoint, service method or audit; WorkspaceLoadServiceImpl.java:107 `adminSignedIn` is a shortcut. Fix: add `POST .../invitation` (409 MSG140 once an Admin signed in, queue through the platform port, audit INVITATION_RESENT), compute adminSignedIn, add InvitationResendIT.

## Test Report
See task-6-workspace-suspend-test-report.md (same PR).
