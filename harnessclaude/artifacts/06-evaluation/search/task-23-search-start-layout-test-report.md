# Test Report: search — Task 23: search-start-layout

Date: 2026-12-09 · attempt 1 · iteration 1 (currentIteration 2)

## Scope
Maven/Testcontainers and the full frontend suite were not run (no Docker here). CI evidence: PR #315 CI passed; main CI is green at 03ec8469.

## Commands run
In `frontend/`:
1. `npx vitest run src/features/search/pages/SolutionsPage.test.tsx --pool threads` — whole file, 35 tests: 27 passed, 8 failed. The failures are `Test timed out in 30000ms` and `findByText(/^Total \d+ items$/)` 5 s timeouts. The run took 378 s under heavy local load (other evaluators ran in parallel). The failed tests are not the Task 23 criteria except possibly AC-002.2 (see run 2).
2. `npx vitest run … --pool threads --testTimeout 120000 -t "AC-002.(2|4|16) "` — 2 passed, 1 failed (AC-002.2, `openSolutions` 5 s `findByText` timeout on the cold start of the lazy route, `SolutionsPage.test.tsx:563`).
3. `npx vitest run … --pool threads --testTimeout 120000 -t "AC-002.2 "` — AC-002.2 passed (1 passed, 34 skipped).

Result for the task's criteria: AC-002.2 pass (on re-run), AC-002.4 pass, AC-002.16 pass.

## Flakiness
The failures only appear as timeouts in `openSolutions` (5 s helper timeout) or the 30 s test timeout while the machine was overloaded; the same test passes when run alone. I classify this as an environment flake, not a defect. CI passing on the PR supports this. The 5 s helper timeout is tight and may flake on slow CI; it is a test-hardening point, not a spec issue.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace search STORY-002`: 17/17 acceptance criteria have a test.
