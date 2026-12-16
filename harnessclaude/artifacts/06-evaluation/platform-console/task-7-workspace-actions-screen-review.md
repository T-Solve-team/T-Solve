---
module: platform-console
feature: workspace-actions-screen
task: 7
verdict: pass
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
---

# Review: platform-console — Task 7: Resend the first-Admin invitation, and the action dialogs

## Summary
Code: squash commit `3a1067cb` (#580, KAN-555). Reviewed: the frontend part (`WorkspaceActionDialog`,
`ResendInvitationButton`, their wiring in `WorkspaceTable`/`WorkspacesPage`, MSW handlers, MSG129–MSG132/MSG140
in the catalog, OpenAPI `suspend`/`reactivate`/`invitation`). The backend half of the task
(`POST /workspaces/<id>/invitation`, `InvitationResendIT`) and the suspend service (Task 6) do not exist yet. Their
criteria were judged against the contract only, and the backend-only AC-008.3 is out of scope here. Every screen
criterion is met and tested: the MSG129/MSG131 dialog with the five preset reasons, the note required for Other (≤ 500),
"Share the reason" ticked by default, the version sent back, the MSG130/MSG132 toasts, the 409 with who and when
plus a table reload, MSG06 on 502, "Done, but the company could not be emailed." when `emailQueued` is false, and
"Resend invitation" only while `adminSignedIn` is false, with "Invitation sent to <email>." or MSG140. Verdict **pass**.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `WorkspaceActionDialog.tsx:25-31` (reasons), `:110-140` (fields and rules), `:67-87` (submit, MSG130/132, 409, field errors, MSG06), `:33-37` (409 text); `WorkspacesPage.tsx:69-76,100-103` (AC-008.7); `WorkspaceTable.tsx:148` + `ResendInvitationButton.tsx` (AC-009.1–009.3) |
| Completeness | pass | All screen criteria of STORY-008/009 tested; AC-008.3 (Admin emails) is backend-only (Task 6) |
| Correctness | pass | typecheck, lint, 58/58 tests pass; no CRITICAL finding |
| Integration | pass | Matches `WorkspaceActionRequest` (`reasonCode`, `note`, `shareReason`, `version`), `WorkspaceActionResult.emailQueued`, the 409 params `status/operator/at`, `InvitationResent.email`; the overview and table caches are invalidated after an action |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-008.1 | PASS | `WorkspaceActionDialog.test.tsx:30` (body `{reasonCode:'LOAD', shareReason:true, version:3}`) |
| 2 | AC-008.2 | PASS | `WorkspaceActionDialog.test.tsx:48` |
| 3 | AC-008.3 | out of scope | backend email (Task 6) |
| 4 | AC-008.5 | PASS | `WorkspaceActionDialog.test.tsx:75` (reason, note for Other, server field error) |
| 5 | AC-008.6 | PASS | `WorkspaceActionDialog.test.tsx:104` (409 both ways, reload), `:136` (MSG06 on 502) |
| 6 | AC-008.7 | PASS | `WorkspaceActionDialog.test.tsx:48` |
| 7 | AC-009.1 | PASS | `ResendInvitationButton.test.tsx:16` (one button, only Initech) |
| 8 | AC-009.2 | PASS (screen) | `ResendInvitationButton.test.tsx:16`; audit entry is backend |
| 9 | AC-009.3 | PASS (screen) | `ResendInvitationButton.test.tsx:26` |

## Traceability

```
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-008 STORY-009
  ✓ AC-008.1  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.2  components/WorkspaceActionDialog.test.tsx
  ✗ AC-008.3  no test under this module's paths
  ✓ AC-008.5  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.6  components/WorkspaceActionDialog.test.tsx
  ✓ AC-008.7  components/WorkspaceActionDialog.test.tsx
  ✓ AC-009.1  components/ResendInvitationButton.test.tsx
  ✓ AC-009.2  components/ResendInvitationButton.test.tsx
  ✓ AC-009.3  components/ResendInvitationButton.test.tsx
trace platform-console (STORY-008, STORY-009): 8/9 acceptance criteria have a test   (exit 1)
```


AC-008.3 is a backend criterion (feature `workspace-suspend`, Task 6). It is out of scope for this screen.

## Issues
None blocking.

Informational (does not block):
- `components/WorkspaceActionDialog.tsx:34-36` — the 409 text maps any `params.status` other than `SUSPENDED` to
  "reactivated" and prints `undefined` if the backend leaves out `operator`/`at`. The contract requires them, so
  this is fine today. Fix (optional): fall back to MSG06 when the params are missing.
- `components/ResendInvitationButton.tsx:36-37` — "Invitation sent to …" stays under the button until the row
  remounts. Harmless.
- Task 7's backend part (invitation endpoint, `INVITATION_RESENT` audit, `InvitationResendIT`) is still to be built. The
  feature passes here as a screen only, and the main session should keep the backend work tracked (Task 6/7 backend).

## Assumptions made
- Evaluated only the frontend half of Task 7, as the dispatcher scoped it. The backend half is not built and is not
  counted as a failure of this feature. **Judgment call for the user:** whether `workspace-actions-screen` may be
  `passing` while its backend half (`InvitationResendIT`) does not exist.

## Test Report
`task-7-workspace-actions-screen-test-report.md`: typecheck pass, lint pass, 58/58 tests pass. Feature coverage
97.21 % statements / 94.33 % branches. `WorkspaceActionDialog.tsx` and `ResendInvitationButton.tsx` are fully
covered. Trace STORY-008/009: 8/9, and the one ✗ (AC-008.3) is backend-only.
