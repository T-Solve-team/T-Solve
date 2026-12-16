# Test Report: import-ticket-list — Task 41: csv-optional-sections-tests

**Attempt:** 1 · **Date:** 2026-12-15 · **Code:** HEAD `f3dbfba5`

## Run by the reviewer
`mvn verify` with the listed classes (spotless:check included): exit 0, 302/302 unit tests and 28/28 integration tests, BUILD SUCCESS (`rv43-mvn.log`).

| Class | Result |
|---|---|
| `ImportConfirmServiceImplTest` | 40/40 |
| `ImportConfirmIT` | 16/16 |
| `CsvTicketParserTest` · `CsvRowValidatorTest` · `CsvImportServiceImplTest` | 20/20 · 19/19 · 16/16 |
| `sdd.ts trace import-ticket-list STORY-001 STORY-002 STORY-013` | exit 1, 0/30, all "ambiguous" (see the review) |

## Do the tests notice a break?
In a copy outside the repository, `toTicket` stripped Symptoms, Workaround and Scope without turning blank into null. Both new tests failed, and no other test of the two classes did (`rv43-mut-unit.log`, `rv43-mut-it.log`). This is the change that no test noticed in attempt 1 of Task 33.

## Read from logs, not run again
`git diff 9cf30c7b HEAD -- backend` is empty, so the backend log applies to HEAD `f3dbfba5`. The commits after `1f8bd780` change no frontend file.

| Run | Exit | Result |
|---|---|---|
| Full backend `mvn verify` on `9cf30c7b` (`v42-mvn.log`, `v42-result.log`) | **1** | Unit 4940/4940. Integration 1549 run, **1 failure**: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` (BUG-492, open, platform) |

## Coverage
Not measured. The spec sets no threshold.

Logs are in `/tmp/claude-1000/s/163608254688/scratchpad/`.
