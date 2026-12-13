---
module: tracker
feature: suggestion-uuid-keys
task: 17
verdict: pass
attempt: 1
date: 2026-12-13
reviewer: tsolve-code-reviewer
---

# Review: tracker — Task 17: UUID keys for suggestion_result (KAN-22)

## Summary
Independent review of code already on main (commits 8becea26 and 111487ef, branch feat/KAN-22-tracker-suggestion-job), judged against spec.md and the current code, not the developer's notes. The change is still in place and has not been superseded: changeset `019` exists, `SuggestionResult` is keyed by a UUID, `ProjectService.findActivePublicIdByJiraProjectKey` returns the Project's `public_id`, the job carries only `suggestionId`, and triage maps the same columns as UUID. No acceptance criterion changed in this task; AC-003.1, AC-011.1, AC-011.3 and AC-011.7 hold on the current code. All targeted tests pass. One out-of-scope spec/code gap (AC-011.8, Medium) is reported for the owner of the pending feature. Verdict: pass.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | `019-tracker-suggestion-uuid-keys.sql` adds `new_id`/`new_project_id`, fills the Project UUID from `project.public_id`, drops `job_ref`, `uq_suggestion_job_ref`, the old key and index, renames, then adds the primary key, `fk_suggestion_project` to `project (public_id)` and the index again, as design "Change 2026-11-07" describes. `SuggestionResult.java:30-35` maps `suggestion_id` with `GenerationType.UUID` and `project_id` as UUID. `IssueCreatedServiceImpl.java:82-107` saves the row first (`saveAndFlush`, own transaction) and enqueues `SuggestionJobRequest(saved.getId(), issueKey)`. `SuggestionJobServiceImpl.run(UUID)` loads by id, stops when the row is gone (AC-011.7), and calls `search.suggest(projectId, …)` with the UUID |
| Completeness | pass | Every file the design lists is migrated; no `job_ref` or `findByJobRef` is left in `src/main`; triage's `SuggestionResultRecord` uses UUID. AC-011.8 is not part of this task (finding 1) |
| Correctness | pass | 308/308 pass in surefire and in failsafe (see the test report); `SuggestionResultRepositoryIT` and `SuggestionResultRecordRepositoryIT` run the real changesets on PostgreSQL (Testcontainers) |
| Integration | pass | `SuggestionSearch.suggest(UUID …)`, `SuggestionJobService.run(UUID)` and `SuggestionJobRequest` match the design; no `Long` project key remains in the tracker or triage readers |

### Stage 1: acceptance criteria of this task
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-003.1 row stored with the Project UUID | PASS | IssueCreatedServiceImplTest `storesSuggestionResultForIssueOfActiveProject_AC_003_1`; SuggestionResultRepositoryIT `keysTheTableByUuidAndReferencesTheProjectsPublicId_AC_003_1` (uuid column types, FK to `project.public_id`, no `job_ref`) |
| 2 | AC-011.1 job carries only the row id, after commit | PASS | IssueCreatedServiceImplTest `storesTheIssueTextAndEnqueuesOnlyTheRowIdAfterTheRowIsSaved_AC_011_1`; WorkerSuggestionJobQueueTest |
| 3 | AC-011.3 search asked with the job's Project (UUID) and the stored text | PASS | SuggestionJobServiceImplTest `asksSearchWithTheProjectAndTheIssueTextStoredInTheRow_AC_011_3` |
| 4 | AC-011.7 row gone or already filled: search not asked | PASS | SuggestionJobServiceImplTest `changesNothingWhenTheResultNoLongerExists_AC_011_7`, `postsAMissingCommentWithoutAskingSearchAgain_AC_011_7_AC_012_3` |
| 5 | Edge 49 existing rows keep data; edge 50 old job finds no row | PARTIAL evidence | The SQL keeps data by construction; no test in the repo runs `002`→`019` over seeded rows (the plan says it was checked by hand on a scratch database). Edge 50 is the AC-011.7 test. See finding 2 |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace tracker STORY-003 STORY-011`: **16/16 acceptance criteria have a test** (AC-003.1, 003.4, 003.6, 003.8, 003.9, 011.1–011.11). Spurious ids found in tests but not in the spec: AC-001.72, AC-002.13, AC-002.16, AC-010.13, AC-022.5, AC-022.7 (outside this task).

## Issues
No Critical, no High.

1. **Medium (outside this task, spec ahead of code)** — `backend/src/main/java/vn/tsolve/tracker/service/impl/IssueCreatedServiceImpl.java:78` returns early for an issue with the label `tsolve-asked`: nothing stored, no job. The current spec (change of 2026-12-08: AC-011.8, AC-003.1, AC-020.2) requires the opposite: store the row, run the job, record the label and pass `askedBefore` true to `SuggestionSearch.suggest`, and only post no Automatic comment. `IssueCreatedServiceImplTest.java:270` (`storesNothingAndEnqueuesNoJobForAnIssueCreatedFromAskTsolve_AC_011_8`) asserts the older 2026-12-01 behavior, so `trace` shows AC-011.8 as covered while the code contradicts the spec. No task of the tracker plan (iterations 1 and 2) implements the 12-08 change; iteration-2 design OD8 only reads the label for AC-020.2. Fix: give it to the pending issue-assist feature (record the label, pass `askedBefore`, change the test). Not a defect of Task 17, so not logged in `docs/bug-log.md`: it is a known unplanned spec change, not a regression.
2. **Low** — `backend/src/test/java/vn/tsolve/tracker/repository/SuggestionResultRepositoryIT.java:208-222` checks the final column types and the foreign key but not edge case 49 (rows recorded before `019` keep their text and join their Project by `public_id`). There is also no session log for Task 17 in `05-implementation/tracker`, so the scratch-database check the plan mentions cannot be verified. Fix: a Liquibase test that applies `002`..`017`, inserts two rows, then `019`; or record the manual check in a session log.
3. **Low** — `sdd.ts trace` lists unrelated test files under AC-011.1 (AdfTextExtractorTest, JiraClientRolesTest, TrackerProjectRolesTest) because their comments name the id; the real tests are the ones in the table above. No code fix.

## Assumptions made
- "Superseded by later work" was checked: the later tracker iterations (Issue Assist, countdown) build on these UUID keys and did not change them.

## Test Report
Targeted run on main f6fcd12c: 308 run, 0 failures per plugin. Details are in `task-17-suggestion-uuid-keys-test-report.md`.
