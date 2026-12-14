---
module: ticket-review
feature: review-update-version
task: 25
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Test report: ticket-review — Task 25: review-update-version

Worktree `kan-547-eval`, branch `docs/KAN-547-ticket-review-evaluate`, `main` `f6fcd12c` (no code change after the feature PRs #455, #456, #457).

## Backend (from `backend/`)

| Command | Result |
|---------|--------|
| `D:/apache-maven-3.9.9/bin/mvn.cmd -q verify -Dtest='StrictBooleanDeserializerTest,NeedsUpdateSignalServiceImplTest,NeedsUpdateDefaultsTest' -Dit.test='ReviewUpdateVersionIT,ReviewWholeCompanyIT,NeedsUpdateSignalIT,NeedsUpdateApiIT,ReviewHistoryApiIT' -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` | exit 0; spotless:check (bound to `verify`) passed; failsafe summary: 65 completed, 0 errors, 0 failures, 0 skipped |

The same run covers Tasks 25 to 28; counts per class come from `target/*-reports/TEST-*.xml`.

| Class | Run | Fail | Error | Skip |
|-------|-----|------|-------|------|
| `vn.tsolve.review.ReviewUpdateVersionIT` | 5 | 0 | 0 | 0 |
| **Total (this task)** | **5** | **0** | **0** | **0** |

Not run: the full backend suite (3,000+ unit and 1,000+ integration tests). The shared classes changed by this task (`TicketDecisionServiceImpl`, `TicketRepository`) are exercised by `ReviewWholeCompanyIT`, `NeedsUpdateApiIT` and `ReviewHistoryApiIT` in the same run, which pass.

## Frontend (from `frontend/`, after `npm ci`)

| Command | Result |
|---------|--------|
| `npx vitest run src/features/review/components/VersionTag.test.tsx ...` (14 files for Tasks 25, 26, 29, 30) | 14 files, 168 tests passed, 0 failed |
| `npm run typecheck` | exit 0 |
| `npx eslint src/features/review src/app/layout src/app/router` | exit 0, no output |
| `npx prettier --check src/features/review src/app/layout src/app/router src/shared/routing` | pass |
| `npm run generate:api` then `git status` | no diff in `src/shared/api/generated` |

| File | Tests | Failed |
|------|-------|--------|
| `src/features/review/components/VersionTag.test.tsx` | 2 | 0 |

Not run: full `npm run test`, `npm run build`.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-016` → 7/7 acceptance criteria have a test.

## Coverage
No coverage tool was run (the spec sets no threshold). Test-to-criterion mapping:
- AC-016.1: an Update version enters the queue, records its entry time and notifies; works in detail, AI check, JOB-02, Expired, send-back, History and email; Jira feedback picks the highest version.
- AC-016.2: a mixed Reject batch moves the replaced Ticket to Needs update and stores both decisions.
- AC-016.6: "v2" label with and without the link.
- AC-016.7 (rollback): a replaced Ticket that cannot move gives 409 MSG06 and changes nothing.

## Failures
None.

## Notes
- Slowest class: `NeedsUpdateApiIT` (51.6 s, Task 28). `ReviewUpdateVersionIT` took 6.5 s.
- No flaky result seen; no re-run was needed.
