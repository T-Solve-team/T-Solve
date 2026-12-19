---
module: import-ticket-list
feature: csv-optional-sections
task: 33
verdict: pass
attempt: 2
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 33: CSV columns symptoms and scope optional

## Summary
Attempt 2, judged at HEAD `f3dbfba5`. **Verdict pass.**

**What attempt 1 found:** the code (`f19edd2d`) was right, but no test checked that Confirm stores an empty Symptoms, Workaround or Scope as null (AC-002.2). With that conversion removed, every test still passed, so the verdict was fail.

**Now:** Task 41 (`08f6c272`) adds a unit test and an integration test for it. The same change made again in a copy now fails both tests. The finding is resolved. The production code of this feature did not need a fix.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Header and row rules require only `ticket_id, title, root_cause, resolution_steps`. Confirm turns a blank section into null (`ImportConfirmServiceImpl.toTicket`). Fill solution requires only Root cause and Resolution steps. |
| Completeness | pass | The storage clause of AC-002.2 is tested (Task 41). |
| Correctness | pass | All tests run for this review pass. `mvn verify` has one failure outside this module (BUG-492). |
| Integration | pass | From attempt 1: every reader of a null section was checked and none fails on null. Not repeated. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-001 STORY-002 STORY-013` → exit 1, `0/30`. All 30 ids are "ambiguous", because `ticket-repository` uses the same ids and test folders. This is a limit of the tool setup, not 30 missing tests. The changed criteria:

| AC | Test | Status |
|---|---|---|
| AC-001.5 | `CsvTicketParserTest`; `ImportConfirmIT.storesMissingOrEmptyOptionalSectionsAsNull_AC_001_5_AC_002_2` | PASS |
| AC-002.2, MSG01 for the four required fields only | `CsvRowValidatorTest` | PASS |
| AC-002.2, empty section stored as null | `ImportConfirmServiceImplTest.storesEmptyOptionalSectionsAsNull_AC_002_2`; the `ImportConfirmIT` test above, for missing columns and for blank cells | PASS (was MISSING) |
| AC-013.2 | `ImportControllerTest`, `JiraPreviewControllerTest`, `ImportPreviewServiceImplTest` | PASS (from attempt 1) |
| AC-005.1 | `CsvImportServiceImplTest` | PASS |

## Issues
From attempt 1:

1. **[Medium, MISSING test] Null storage of an empty CSV section.** Resolved by `08f6c272`.
2. **[Low] The spec listed `symptoms` and `scope` of `fill-solution` as required.** Resolved: the Interface Contracts now mark them optional.
3. **[Low] The design had the old rule.** Resolved: D1, D4 and the table definition now name KAN-474.
4. **[Low] No positive test of Fill solution with Symptoms and Scope both blank.** Open, does not block. Scenario: the request starts to return `""` instead of null; the preview row then holds `""`, and no test fails. The Ticket stays right, because Confirm trims again. Fix: one `fillSolution` test with both blank.
5. **[Info] The preview keeps a blank cell as written.** Open, does not block. A cell of only spaces shows as "Symptoms:" with no text in the rows list.

No new issue.

## Assumptions made
- "Stored as null" in AC-002.2 means the Ticket saved by Confirm, not the preview row. If it also means the preview row, issue 5 becomes a defect.
- The template keeps the `symptoms` and `scope` columns, because AC-005.1 was not changed.
- The failing `HttpMetricsLabelIT` (BUG-492, platform) does not count against this task.

## Test Report
See `task-33-csv-optional-sections-test-report.md`. Coverage was not measured; the spec sets no threshold.
