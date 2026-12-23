---
module: import-ticket-list
feature: csv-optional-sections-tests
task: 41
verdict: pass
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 41: Tests for empty optional CSV sections

## Summary
Commit `08f6c272` adds tests only, judged at HEAD `f3dbfba5`. They check what their names say, and they fail when Confirm stores an empty string instead of null. **Verdict pass.**

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Confirm turns a blank section into null (`ImportConfirmServiceImpl.toTicket`); no production code changed. |
| Completeness | pass | The storage clause of AC-002.2 now has a unit and an integration test. |
| Correctness | pass | Both classes pass. With the null conversion removed in a copy, both new tests fail. |
| Integration | pass | The integration test goes through upload, Confirm and PostgreSQL and reads the `ticket` columns. |

## Traceability
`sdd.ts trace import-ticket-list STORY-001 STORY-002 STORY-013` exits 1 with `0/30`. Every id is "ambiguous", because `ticket-repository` uses the same ids and test folders. This is a limit of the tool setup. It lists the new tests for both criteria, and they were read:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-002.2, stored as null | `ImportConfirmServiceImplTest.storesEmptyOptionalSectionsAsNull_AC_002_2`: `""`, spaces and a tab become null, the required sections stay | PASS |
| AC-002.2, AC-001.5 | `ImportConfirmIT.storesMissingOrEmptyOptionalSectionsAsNull_AC_001_5_AC_002_2`: a file with only the four required columns, and a file with blank cells; the three columns are null in the database | PASS |

## Issues
None.

## Assumptions made
- "Stored as null" means the Ticket that Confirm saves, as in the Task 33 review. The preview row keeps the cells as written.
- "Ambiguous" in the trace output does not count as a missing test.
- The failing `HttpMetricsLabelIT` (BUG-492, platform) does not count against this task.

## Test Report
See `task-41-csv-optional-sections-tests-test-report.md`. Coverage was not measured.
