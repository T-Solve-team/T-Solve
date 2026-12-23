# Test Report: import-ticket-list — Task 38: ai-fill-bar

**Attempt:** 2 · **Date:** 2026-12-15 · **Code:** HEAD `11b33ac1` (fix `6b183ae0`; the commit after it changes only harness files)

## Results
### Run by the reviewer
| Check | Exit | Result |
|---|---|---|
| `npx vitest run src/features/ticket-import` | 0 | 9/9 files, 176/176 tests, 220 s |
| `npx prettier --check` and `npx eslint` on `src/features/ticket-import` | 0 · 0 | pass |
| `npm run typecheck` | 0 | pass |
| `sdd.ts trace import-ticket-list STORY-015 STORY-019` | 0 | 15/15 criteria have a test |
| New tests on the code before the fix (copy outside the repository) | 1, as expected | 14 tests: the 3 BUG-494 tests fail, 11 pass |
| Reviewer's probe tests (copy outside the repository) | 0 | 7/7 pass |

### Read from the logs, not run again
The full frontend run was made before the commit, on the same content: the four source files were last changed at 07:30, before the first check at 07:35, and the working tree is clean now.

| Check | Exit | Result |
|---|---|---|
| `npm run format:check` · `lint` · `typecheck` | 0 · 0 · 0 | pass |
| `npm run test` | 0 | 156/156 files, 2378/2378 tests, 1270 s |
| `npm run build` | 0 | pass |
| `npm run generate:api` | 0 | no diff in `src/shared/api/generated` |

### Backend, from attempt 1 (HEAD `5c24a6d5`)
Not run again: the fix changes no backend file. `mvn verify` exits 1: 4928/4928 unit tests and 1544/1545 integration tests pass. `mvn spotless:check` exits 0.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured | The spec sets no threshold. |

## Acceptance Criteria → Tests
| AC | Test | Status |
|---|---|---|
| AC-019.1 | `AiFillBar.test.tsx:67,73,79,279` | PASS |
| AC-019.2 | `AiFillBar.test.tsx:85,172` | PASS |
| AC-019.3 | `AiFillBar.test.tsx:85,126` | PASS |
| AC-019.4 | `AiFillBar.test.tsx:137,150` | PASS |
| AC-019.8 | `AiFillBar.test.tsx:85,121` | PASS |
| AC-015.5 | `AiFillBar.test.tsx:215,229,247,262`; `ImportPreviewPage.test.tsx:565,590,638,655` | PASS |

## Reviewer's probe tests (not in the repository)
| Probe | Result |
|---|---|
| A. 231 Valid rows, the selected one on the third page of the check | three requests with `status=VALID`, `size=100`; MSG36 with count 1; nothing saved |
| B. The second page of the check fails | MSG06, nothing saved, popup open, Apply enabled again |
| C. Double click on Apply, no Valid row | one check, one save |
| D. Jira preview, double click on OK in MSG36 | one save, the draft is replaced |
| E. Cancel while the check runs | the popup stays open, then the save goes on |
| F. Jira preview gone (404) at the check | back to Import Tickets, nothing saved |
| G. A second draft arrives while MSG36 is open | the question said 1, both rows are saved: issue 1 of the review (Low) |

## Failures
- Frontend: none.
- Backend, from attempt 1: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (BUG-492, open, platform). Attempt 1 reproduced it on `origin/main` without these features, with a context cache of 1. It does not count against this task.

## Notes
- Attempt 1 found one blocking failure: with the selected row on another page, one `fill-solution` request was sent without MSG36. The test at `AiFillBar.test.tsx:229` now covers it.
- `trace` also lists ids in tests but not in this spec (AC-007.4, AC-010.7, AC-010.8, AC-013.16), as in attempt 1.
- Logs in `/tmp/claude-1000/s/163608254688/scratchpad`: `fix-*.log` (full run), `review2-ticket-import.log`, `prefix-tests.log`, `probe2.log`, `probe2g.log`; probe source `Probe2.test.tsx`.
