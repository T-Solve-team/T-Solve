---
module: notification
feature: module (all 10 features)
task: KAN-557
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
---

# Test Report: notification — whole module (KAN-557)

**Date:** 2026-12-14
**Commands:**
- Backend (from `backend/`): `D:/apache-maven-3.9.9/bin/mvn.cmd -q verify -Dtest='vn.tsolve.notification.**' -Dit.test='vn.tsolve.notification.**' -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` (exit 0; Docker running; includes spotless:check and the compile of the whole backend)
- Frontend (from `frontend/`, after `npm ci`): `npm run typecheck` · `npm run lint` · `npx vitest run src/features/notifications src/app/router/route-table.test.tsx src/shared/api/event-stream.test.ts`
- Traceability: `bun harnessclaude/hooks/sdd.ts trace notification`

Worktree: `D:/T-Solve/.claude/worktrees/kan-557-eval`, at `origin/main` e3ade434.

## Results

| Suite | Total | Passed | Failed | Errors | Skipped |
|-------|-------|--------|--------|--------|---------|
| Backend unit (surefire, `TEST-*.xml`) | 35 | 35 | 0 | 0 | 0 |
| Backend integration (`*IT`, 7 classes) | 71 | 71 | 0 | 0 | 0 |
| **Backend total** | **106** | **106** | **0** | **0** | **0** |
| Frontend vitest (6 files) | 96 | 96 | 0 | 0 | 0 |

`target/surefire-reports` and `target/failsafe-reports` both list the same 15 classes (the `-Dtest` filter makes
surefire pick the ITs too); the counts above are per distinct class, not summed over both folders.

Per class (tests): NotificationEmailOutboxIT 7 · NotificationPersistenceIT 8 · NotificationReadApiIT 7 ·
NotificationReadMutationIT 8 · NotificationRetentionIT 3 · NotificationSenderPortsIT 29 · NotificationStreamIT 9 ·
NotificationRetentionConfigTest 4 · NotificationTextsTest 3 · NotificationEmailEnqueuerBugTest 6 ·
NotificationEmailEnqueuerTest 1 · NotificationEmailRendererTest 13 · NotificationOutboxOutageBatchBugTest 2 ·
NotificationServiceImplTest 4 · NotificationSignalServiceImplTest 2.

Frontend files: `NotificationBell.test.tsx`, `NotificationLinks.test.tsx`, `NotificationsPage.test.tsx`,
`useNotificationStream.test.tsx`, `route-table.test.tsx`, `event-stream.test.ts` (96 tests together).

- Typecheck: pass (exit 0) · Lint: pass (exit 0) · `spotless:check`: part of `mvn verify`, exit 0

Not run (outside the card): full backend suite, full frontend suite, `format:check`, `build`, `generate:api` diff,
coverage (no coverage threshold in the spec; none measured).

## Acceptance Criteria → Tests

`bun harnessclaude/hooks/sdd.ts trace notification` → `trace notification: 50/50 acceptance criteria have a test`.
Every id AC-001.1 … AC-007.6 is marked ✓ (the full listing is in `module-review.md`'s run; no ✗). The tool also
printed `ids in tests but not in the spec: AC-016.2, AC-016.4, AC-018.2, AC-020.4, AC-020.5` — ids of sender modules
named in tests; informational.

## Failures

None.

## Notes

- Log output of the run shows expected WARN lines (email outbox unavailable, "Notification processing failed") from the
  failure-path tests (AC-001.6, AC-005.6, BUG-226). They are not failures; the logs carry only type, target id and
  counts, as NFR 5 requires.
- Slow tests: not measured per test; the whole backend run took about 6 minutes including the Spring and Testcontainers start.
- Flaky tests: none seen; no re-run needed (single run, all green).
- Weak test found while reading: `NotificationLinks.test.tsx:139` (AC-004.4) passes but pins behaviour that AC-004.1 now
  contradicts (Finding 2 of `module-review.md`, BUG-468 proposed). `NotificationSenderPortsIT` for a blank issue key
  asserts only "no email queued" (BUG-459).
- Python is not installed; not needed.
