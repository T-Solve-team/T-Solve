---
module: import-ticket-list
feature: csv-optional-sections
task: 33
verdict: fail
attempt: 1
date: 2026-12-15
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: import-ticket-list — Task 33: CSV columns symptoms and scope optional

## Summary
Commit `f19edd2d` (repo `default`, the CSV and Fill solution part), judged as the code stands at `64a6e6f9`, against the spec as committed there.

The code does what the spec says. The header needs only `ticket_id, title, root_cause, resolution_steps`; an empty Symptoms, Workaround or Scope is no row error and reaches the `ticket` table as null. Three probe tests against PostgreSQL confirmed this, for missing columns, for blank cells and for Fill solution.

The tests do not prove the storage part of AC-002.2. With Confirm changed to store an empty string instead of null, every unit and integration test of the `ticket` package still passes. A changed clause without a test is a missing criterion test, so the **verdict is fail**. The fix is a test; no production code has to change.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Header and row rules both read `CsvColumns.REQUIRED` (`CsvColumns.java:32`, `ImportType.java:8`). Confirm trims each section to null (`ImportConfirmServiceImpl.java:410-414`). `FillSolutionRequest.java:11-29` requires only Root cause and Resolution steps. Changeset 057 drops NOT NULL on `ticket.symptoms` and `ticket.scope`. |
| Completeness | **fail** | AC-002.2, "an empty `symptoms`, `workaround` or `scope` is stored as null", has no test that checks it (issue 1). |
| Correctness | pass | All tests run for this review pass. `mvn verify` has one failure outside this module (BUG-470). |
| Integration | pass | The readers of a null section were checked: search embedding, excerpt and ranking, similar solutions, triage prompt, AI review prompt, chatbot source, review screen, draft editor. None fails on null or writes "null". The OpenAPI contract and the generated client match the backend. |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace import-ticket-list STORY-001 STORY-002 STORY-013` → exit 1, `0/30 acceptance criteria have a test`. All 30 are reported "ambiguous", because the `ticket-repository` spec uses the same ids and shares the test folders. This is a limit of the tool setup, not 30 missing tests; trace does list a test file for each id. The changed criteria were checked by reading the tests:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-001.5 | `CsvTicketParserTest.java:122,130,138`: exact list of missing columns; a file without `symptoms` and `scope` columns is read, both null; a `;` file gets MSG29 | PASS |
| AC-002.2, MSG01 part | `CsvRowValidatorTest.java:105,116,121`: MSG01 for exactly the four required fields; blank Symptoms, Workaround and Scope give no error | PASS |
| AC-002.2, "stored as null" part | none | **MISSING** |
| AC-013.2 | `ImportControllerTest.java:344`, `JiraPreviewControllerTest.java:71`: MSG01 for exactly `rootCause` and `resolutionSteps` while Symptoms or Scope is blank. `ImportPreviewServiceImplTest.java:341,354`: the 10,000 limit | PASS |
| AC-005.1 | `CsvImportServiceImplTest.java:277`: the template header, unchanged | PASS |

## Issues
Blocks pass:

1. **[Medium, MISSING test] The null storage of an empty CSV section is not tested.** `backend/src/test/java/vn/tsolve/ticket/service/impl/ImportConfirmServiceImplTest.java:111,167`; `ImportConfirmIT.java:72,135`.
   - Every CSV row these tests confirm has Symptoms and Scope filled. Task 33 names `ImportConfirmServiceImplTest` as a test to change; `f19edd2d` did not change it.
   - Nearest test: `confirmAndFinishSaveAnAiDraftedRowAsAnyValidRow_AC_018_15` (`:581`, added later by KAN-502) confirms a row whose Scope is already null. It does not cover a blank cell, which the parser delivers as `""`.
   - Proof: in a copy, `toTicket` was changed to strip Symptoms, Workaround and Scope without turning blank into null. Result: 643 unit and 177 integration tests of `vn.tsolve.ticket` pass, exit 0.
   - Failure scenario: someone simplifies the trimming in `toTicket`. A file with the row `T-1,Login fails,,Bad token,Restart,,` then stores `''` in `ticket.symptoms` and `ticket.scope`. Code that tests for null then treats the empty section as filled; `ReviewTicketContent.tsx:122,130`, for example, shows an empty value instead of "—". No test fails.
   - Suggested fix: in `ImportConfirmServiceImplTest`, confirm a `WITH_SOLUTION` row with Symptoms `" "`, Workaround `""` and Scope `"　"`, and expect `new Ticket.Solution(null, "Bad token", "Restart", null, null)`; name it `…_AC_002_2`. In `ImportConfirmIT`, upload a file with only the four required columns, confirm it, and check that the columns are null in the database.

Does not block:

2. **[Low] The spec contradicts itself on Fill solution.** Spec, Interface Contracts, `POST …/fill-solution` (line 323) still lists `symptoms` and `scope` without `?`, which there marks an optional field; AC-013.2 and the OpenAPI file say they are optional. Scenario: a client written from that table sends or demands both. Fix: `symptoms?`, `scope?` (a spec change, with the user's approval).
3. **[Low] The design still has the old rule.** `harnessclaude/artifacts/04-plans/import-ticket-list/design.md:126,131` (D1 and D4 require Symptoms and Scope) and `:76` (`symptoms TEXT NOT NULL`). Scenario: a later task planned from the design brings the old required columns back. Fix: add a KAN-474 note.
4. **[Low] No positive test of Fill solution with the optional sections empty.** All `FillSolutionRequest` tests that succeed send Symptoms and Scope, and in the web app only the Manual entry tab, which shares the fields, is tested with them empty (`ManualEntryForm.test.tsx:440`). Changing the request to return `""` instead of null for both passed 643 unit and 37 selected integration tests. Scenario: the preview row then holds `""` instead of null; the Ticket is still right, because Confirm trims again. Fix: one `fillSolution` test with both blank, expecting null and Valid.
5. **[Info] The preview keeps a blank cell as written.** `ImportPreviewRow.java:107-111` stores the raw cell, so a cell of only spaces shows as "Symptoms:" with no text in the rows list (`ImportPreviewTable.tsx:36`). The Ticket gets null. Workaround already behaved this way before this feature.

## Assumptions made
- "Stored as null" in AC-002.2 means the Ticket saved by Confirm, not the preview row, which keeps the cells as the file has them. If it also means the preview row, issue 5 becomes a defect.
- A criterion whose changed clause no test checks counts as a criterion without a test, although other tests name the same id. This decides the verdict; see issue 1.
- The template keeps the `symptoms` and `scope` columns: AC-005.1 was not changed, and D4 lists them as optional. The web app has no text that says which columns are required, so there was none to correct.
- The failing `HttpMetricsLabelIT` (BUG-470, platform) does not count against this task.

## Test Report
See `task-33-csv-optional-sections-test-report.md`. Run for this review: 643/643 backend unit tests of the `ticket` package, `ImportConfirmIT` 17/17 with three probes, 99/99 frontend tests. Coverage was not measured; the spec sets no threshold.
