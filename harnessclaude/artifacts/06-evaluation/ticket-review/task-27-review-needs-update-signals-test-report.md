---
module: ticket-review
feature: review-needs-update-signals
task: 27
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
iteration: 1
---

# Test report: ticket-review — Task 27: review-needs-update-signals

Worktree `kan-547-eval`, branch `docs/KAN-547-ticket-review-evaluate`, `main` `f6fcd12c`. Backend only (no frontend file in this task).

## Backend (from `backend/`)

| Command | Result |
|---------|--------|
| `D:/apache-maven-3.9.9/bin/mvn.cmd -q verify -Dtest='StrictBooleanDeserializerTest,NeedsUpdateSignalServiceImplTest,NeedsUpdateDefaultsTest' -Dit.test='ReviewUpdateVersionIT,ReviewWholeCompanyIT,NeedsUpdateSignalIT,NeedsUpdateApiIT,ReviewHistoryApiIT' -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` | exit 0; spotless:check passed; failsafe summary 65 completed, 0 errors, 0 failures |

| Class | Run | Fail | Error | Skip |
|-------|-----|------|-------|------|
| `vn.tsolve.review.config.NeedsUpdateDefaultsTest` (surefire) | 18 | 0 | 0 | 0 |
| `vn.tsolve.review.service.impl.NeedsUpdateSignalServiceImplTest` (surefire) | 7 | 0 | 0 | 0 |
| `vn.tsolve.review.NeedsUpdateSignalIT` (failsafe) | 5 | 0 | 0 | 0 |
| **Total (this task)** | **30** | **0** | **0** | **0** |

Not run: the full backend suite.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace ticket-review STORY-017` → 8/8 acceptance criteria have a test.

## Coverage
No coverage tool was run (no threshold in the spec).
- AC-017.1, AC-017.3: low helpful rate moves a Published Ticket once; old ratings (before the last STILL_RIGHT) are ignored; decision has no user, reviewer "T-Solve" and the text "Low helpful rate: 2 of 6".
- AC-017.2: distinct Resolvers inside the window and after STILL_RIGHT; text "Marked wrong by 2 Resolvers in 30 days".
- AC-017.4: a Ticket that is not Published is left alone.
- AC-017.5: defaults 0.5, 5, 2, 30; blank means default; each invalid value fails with its variable name.
- AC-017.6, AC-017.8: empty port answers use the defaults; partial Project values override only their field.
- AC-017.7: the committed rating survives a failing check; the log has the Ticket UUID only.
- E7: concurrent ratings give one decision.

## Failures
None.

## Notes
`NeedsUpdateSignalIT` 6.8 s; no slow test above 5 s per method seen. No skipped or flaky test.
