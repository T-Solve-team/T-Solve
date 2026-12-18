---
module: ticket-review
feature: review-whole-company
task: 26
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Test report: ticket-review — Task 26: review-whole-company

Worktree `kan-547-eval`, branch `docs/KAN-547-ticket-review-evaluate`, `main` `f6fcd12c`.

## Backend (from `backend/`)

| Command | Result |
|---------|--------|
| `D:/apache-maven-3.9.9/bin/mvn.cmd -q verify -Dtest='StrictBooleanDeserializerTest,NeedsUpdateSignalServiceImplTest,NeedsUpdateDefaultsTest' -Dit.test='ReviewUpdateVersionIT,ReviewWholeCompanyIT,NeedsUpdateSignalIT,NeedsUpdateApiIT,ReviewHistoryApiIT' -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` | exit 0; spotless:check passed; failsafe summary 65 completed, 0 errors, 0 failures |

| Class | Run | Fail | Error | Skip |
|-------|-----|------|-------|------|
| `vn.tsolve.review.controller.StrictBooleanDeserializerTest` (surefire) | 7 | 0 | 0 | 0 |
| `vn.tsolve.review.ReviewWholeCompanyIT` (failsafe) | 9 | 0 | 0 | 0 |
| **Total (this task)** | **16** | **0** | **0** | **0** |

Not run: the full backend suite.

## Frontend (from `frontend/`)

| Command | Result |
|---------|--------|
| `npx vitest run` on 14 files (Tasks 25, 26, 29, 30) | 14 files, 168 tests passed |
| `npm run typecheck` / `npx eslint src/features/review …` / `npx prettier --check …` | exit 0 / no output / pass |
| `npm run generate:api`, then `git status` | no diff |

| File | Tests | Failed |
|------|-------|--------|
| `src/features/review/components/ApproveDialog.test.tsx` | 2 | 0 |

Not run: full `npm run test`, `npm run build`.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-016` → 7/7 acceptance criteria have a test.

## Coverage
No coverage tool was run (no threshold in the spec).
- AC-016.3: mixed DEPARTMENT, COMPANY and PROJECT batch; only DEPARTMENT changes.
- AC-016.4: false, null and absent leave the scope.
- AC-016.5: unchecked on every open; disabled with the explanation when every selected Ticket is PROJECT.
- AC-016.7 (400): `"true"`, `"false"`, `1`, `0` give 400 and change nothing; the deserializer unit test covers the token types.
- E5: a stale batch changes no status, scope or decision (the rollback after the widen is not covered, see the review, Medium 1).

## Failures
None.

## Notes
`ReviewWholeCompanyIT` ran in 5.5 s. No skipped or flaky test.
