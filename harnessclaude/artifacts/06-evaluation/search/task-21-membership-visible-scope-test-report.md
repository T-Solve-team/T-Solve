# Test report: search — Task 21 membership-visible-scope (attempt 1, 2026-12-09)

## Run here
No test run for this task: it is backend only, and Maven with Testcontainers needs Docker, which is not available.

## CI evidence
PR #278 CI passed (squash `78d5a4f6`). Main CI is green at `03ec8469`.

## Static check
`grep` finds `NoVisibleScope` only in `VisibleScopeSelectionTest` (the `ClassNotFoundException` assertion for AC-012.6).

## Traceability
`sdd.ts trace search STORY-012`: 7/7 acceptance criteria have a test.
