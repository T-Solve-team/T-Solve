---
module: platform-console
feature: operator-audit-screen
task: 8
verdict: fail
attempt: 1
date: 2026-12-16
reviewer: harnessclaude-reviewer
---

# Review: platform-console — Task 8: Operator Audit screen

## Summary
Code: squash commit `3a1067cb` (#580, KAN-555): `pages/AuditPage.tsx`, `components/OperatorAuditToolbar.tsx`,
`hooks/audit-filters.ts`, `hooks/useOperatorAudit.ts`, MSW handler. The list endpoint `GET /api/v1/console/audit`
exists in the backend (`OperatorAuditController`, `AuditEntryResponse` with a UUID id, which matches the
contract). The page lists entries newest first, 20 per page (`PAGE_SIZE`, spec change 15/12), shows target, reason,
"(not shared)" and result. It filters by action (Console actions and ops-script commands, AC-010.11), exact
Operator, Workspace or Sign-up (from the URL) and a Vietnam-day range, and shows MSG39 for a reversed, half or
future range without listing anything (AC-010.7). Verdict **fail**: AC-010.4 says "opening it from a Workspace row
SHALL prefilter that Workspace", and no Workspace row opens the audit. The test that cites this clause types the
URL itself.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | fail | No entry from a Workspace row (issue 1); everything else of AC-010.4/010.7/010.11 works |
| Completeness | fail | AC-010.4 "opening it from a Workspace row" not implemented; AC-010.3 is backend-only |
| Correctness | pass | typecheck, lint, 58/58 tests pass; no CRITICAL finding |
| Integration | pass | `listOperatorAudit` params `action/actor/workspaceId/signupId/from/to/page/size`; `from` first included, `to` first excluded (`audit-filters.ts:56-68`) as the contract says; `workspaceId` and `signupId` never sent together (`AuditPage.tsx:49-50`) |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-010.4 newest first, 20 per page | PASS | `AuditPage.tsx:53-54`; `AuditPage.test.tsx:27` |
| 2 | AC-010.4 filters action, Operator, Workspace/Sign-up, time | PASS | `AuditPage.test.tsx:46,63,73,79` |
| 3 | AC-010.4 opened from a Workspace row prefilters it | MISSING | no link in `WorkspaceTable.tsx:132-151`; `AuditPage.test.tsx:63` renders `/audit?workspaceId=…` directly |
| 4 | AC-010.7 (screen side) | PASS | `audit-filters.ts:56-68`, `OperatorAuditToolbar.tsx:82-89`; `AuditPage.test.tsx:79` |
| 5 | AC-010.11 (screen side) | PASS | ops commands in the action filter, unknown action shown as stored; `audit-filters.test.ts` |
| 6 | AC-010.3 | out of scope | backend |

## Traceability

```
$ bun harnessclaude/hooks/sdd.ts trace platform-console STORY-010
  ✓ AC-010.1  backend/.../service/impl/OperatorAuditServiceImplTest.java
  ✓ AC-010.2  backend/.../repository/OperatorAuditEntryRepositoryTest.java, backend/.../OperatorAuditIT.java
  ✗ AC-010.3  no test under this module's paths
  ✓ AC-010.4  pages/AuditPage.test.tsx, hooks/audit-filters.test.ts, backend (service, repository, controller, IT)
  ✓ AC-010.7  pages/AuditPage.test.tsx, hooks/audit-filters.test.ts, backend/.../OperatorAuditServiceImplTest.java
  ✓ AC-010.8  backend/.../CatalogOperatorAuditTrailTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.9  backend/.../CatalogOperatorAuditTrailTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.10  backend/.../ConsoleCatalogConfigTest.java, backend/.../OperatorAuditIT.java
  ✓ AC-010.11  hooks/audit-filters.test.ts, backend/.../OperatorAuditIT.java
trace platform-console (STORY-010): 8/9 acceptance criteria have a test   (exit 1)
```


AC-010.3 is backend-only and out of scope for this screen. The ✓ of AC-010.4 rests on a test that does not prove
the row entry (issue 1).

## Issues
1. **[Major — blocks] AC-010.4: no way to open the Operator Audit from a Workspace row.**
   `frontend/src/features/platform-console/components/WorkspaceTable.tsx:132-151` (Actions column) offers only
   Suspend / Reactivate and Resend invitation. A search of `features/platform-console` finds no link to
   `/audit?workspaceId=`. Expected: each Workspace row has an action such as "Audit" that opens `/audit?workspaceId=<id>`.
   Actual: the prefilter works only when someone types the URL. The test
   `pages/AuditPage.test.tsx:63-71` ("opened from a Workspace row …") starts at that URL, so it does not check the
   clause it names.
   Fix: add a `Link` to `` `/audit?workspaceId=${row.workspaceId}` `` in the row's actions. Then change the AC-010.4 test
   to start at `/workspaces`, click the row's link, and expect the filtered list and "One Workspace".

Informational (does not block):
- `components/OperatorAuditToolbar.tsx:17-18,43` vs `pages/AuditPage.tsx:47` — an action in the URL that is not in
  `ACTION_LABELS` (an ops command added later) is still sent as a filter, but the select shows "All actions". Fix:
  show the raw value as an extra option, or drop unknown values in the page as the toolbar does.
- The Operator filter needs the exact actor (`OperatorAuditToolbar.tsx:56`). The contract says the same, but the
  Operator must know the full email. A select of known actors would be kinder to use (spec silent).
- `openapi/tsolve-api.yaml` (`/api/v1/console/audit`) still says "50 per page" and `size` default 50. The page sends 20,
  which is allowed. The description could follow the 15/12 change.

## Assumptions made
- "Opening it from a Workspace row" means a control in the Workspaces table, not a typed URL. The fix lands in
  `WorkspaceTable.tsx`, which is Task 5's file, but the clause belongs to Task 8 (tasks.md: "prefilter from a
  Workspace row"), so the failure is recorded here.

## Test Report
`task-8-operator-audit-screen-test-report.md`: typecheck pass, lint pass, 58/58 tests pass. `AuditPage.tsx`,
`OperatorAuditToolbar.tsx` and `audit-filters.ts` are fully covered. Trace STORY-010: 8/9 (AC-010.3 backend-only).
The backend tests in the trace were not run (no mvn).
