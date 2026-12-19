# platform-console Tasks 6 and 7: Workspace status actions (KAN-551)

Story: STORY-008, STORY-004. Branch: `feat/KAN-551-platform-console-actions`. PR: #625 (merged).

## Hand-off
- done: routed Workspace status actions (suspend and resume) with an audit row and an email to the active Admins after commit; Registry `version` column (C005). Merged `main`, kept KAN-586's email outbox platform send over the duplicate here; BUG-518/519 renumbered to BUG-523/524, each with a regression test.
- open: `workspace-suspend` (Task 6) is `passing`. `workspace-actions-screen` (Task 7) failed review: the invitation resend backend (endpoint, MSG140 guard, INVITATION_RESENT audit, `adminSignedIn`) is not in PR #625; see `06-evaluation/platform-console/task-7-workspace-actions-screen-review.md`.
- next: Task 7 backend (invitation resend) with a fresh orchestrator, then re-review.
- branch: `feat/KAN-551-platform-console-actions` (deleted after the merge).
- PR: #625, merged into `main` as `26ef31137`.
