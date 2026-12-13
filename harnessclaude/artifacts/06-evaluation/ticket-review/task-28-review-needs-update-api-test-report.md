---
module: ticket-review
feature: review-needs-update-api
task: 28
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Test report: ticket-review — Task 28: review-needs-update-api

Worktree `kan-547-eval`, branch `docs/KAN-547-ticket-review-evaluate`, `main` `f6fcd12c`. Backend only (the tab is Task 29).

## Backend (from `backend/`)

| Command | Result |
|---------|--------|
| `D:/apache-maven-3.9.9/bin/mvn.cmd -q verify -Dtest='StrictBooleanDeserializerTest,NeedsUpdateSignalServiceImplTest,NeedsUpdateDefaultsTest' -Dit.test='ReviewUpdateVersionIT,ReviewWholeCompanyIT,NeedsUpdateSignalIT,NeedsUpdateApiIT,ReviewHistoryApiIT' -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` | exit 0; spotless:check passed; failsafe summary 65 completed, 0 errors, 0 failures |

| Class | Run | Fail | Error | Skip |
|-------|-----|------|-------|------|
| `vn.tsolve.review.NeedsUpdateApiIT` (failsafe) | 25 | 0 | 0 | 0 |
| `vn.tsolve.review.ReviewHistoryApiIT` (failsafe) | 21 | 0 | 0 | 0 |
| **Total (this task)** | **46** | **0** | **0** | **0** |

`ReviewHistoryApiIT` also holds 20 tests of STORY-010, 011 and 013 that run with it; only `returnsNeedsUpdateAndStillRightIncludingSystemActorAndImportedTicket_AC_018_6_E20` belongs to this task.

Not run: the full backend suite; `npm run generate:api` was run for Task 25 and left no diff (the OpenAPI is unchanged by this evaluation).

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-018` → 10/10 acceptance criteria have a test (AC-018.1 to AC-018.7 here, AC-018.8 to AC-018.10 in Task 29).

## Coverage
No coverage tool was run (no threshold in the spec).
- AC-018.1: signals, assignee name, open-version status, Department filter, empty page, 8 sort and paging cases, 6 invalid-parameter cases.
- AC-018.2: eligible assignees, assignment replaces the earlier assignee, detail shows it. **The audit assertion uses `ASSIGN_UPDATE`; the spec says `UPDATE_ASSIGNED`.**
- AC-018.3: every refused assignee, the 404, 403, 409, 400 order, assign racing Still right, Project-scope and Company-scope Tickets (BUG-436).
- AC-018.4, AC-018.5: Still right is atomic, stores one decision per Ticket, refuses the whole batch for a non-Needs-update Ticket or an open new version, reason limits.
- AC-018.6: NEEDS_UPDATE and STILL_RIGHT in History, actor "T-Solve", filter values.
- AC-018.7: anonymous 401, non-Project-Manager 403, other Workspace or unmanaged Project refused, no Ticket exposed.

## Failures
No test fails. One criterion is not met although its test passes: AC-018.2 (audit action name). See the review, Issue 1, and BUG-461.

## Notes
`NeedsUpdateApiIT` took 51.6 s for 25 tests (about 2 s each; it seeds a tenant per class). `ReviewHistoryApiIT` took 7.4 s. No skipped or flaky test; no re-run was needed.
