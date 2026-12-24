# Test Report: import-ticket-list — Task 33: csv-optional-sections

## Attempt 2

**Date:** 2026-12-15 · **Code:** HEAD `f3dbfba5`, with the tests of Task 41 (`08f6c272`)

Attempt 1 failed only because no test checked that an empty section is stored as null.

`mvn verify` with the listed classes (spotless:check included): exit 0, 302/302 unit tests and 28/28 integration tests, BUILD SUCCESS (`rv43-mvn.log`).

| Class | Result |
|---|---|
| `ImportConfirmServiceImplTest` · `ImportConfirmIT` | 40/40 · 16/16 |
| `CsvTicketParserTest` · `CsvRowValidatorTest` | 20/20 · 19/19 |
| `ImportPreviewServiceImplTest` · `CsvImportServiceImplTest` | 29/29 · 16/16 |

The change that attempt 1 made without any test noticing (Confirm keeps a blank section as `""`) was made again in a copy. Now `storesEmptyOptionalSectionsAsNull_AC_002_2` and `storesMissingOrEmptyOptionalSectionsAsNull_AC_001_5_AC_002_2` both fail.

Read from logs: the full `mvn verify` on `9cf30c7b` exits **1**, with 4940/4940 unit tests and 1548/1549 integration tests passing. The failure is `HttpMetricsLabelIT` (BUG-492). `git diff 9cf30c7b HEAD -- backend` is empty.

## Attempt 1 (kept as written)

**Date:** 2026-12-15, at `64a6e6f9`. `git diff 5c24a6d5 64a6e6f9 -- backend` is empty, so the full backend log of `5c24a6d5` applies.

## Run for this review
The backend ran in a copy of `64a6e6f9` outside the repository (`git archive`), offline, with `-Dspotless.check.skip=true`.

| Command | Exit | Result |
|---|---|---|
| `mvn test -Dtest='vn.tsolve.ticket.**.*Test'` | 0 | 643 run, 0 failures, 0 errors, 0 skipped |
| — `CsvTicketParserTest` · `CsvRowValidatorTest` · `ImportConfirmServiceImplTest` | — | 20 · 19 · 39, all pass |
| — `ImportPreviewServiceImplTest` · `CsvImportServiceImplTest` · `ImportControllerTest` · `JiraPreviewControllerTest` | — | 29 · 16 · 27 · 9, all pass |
| `mvn verify -Dit.test=ImportConfirmIT`, with three probes added in the copy | 0 | 17 run (14 existing, 3 probes), 0 failures |
| `npx vitest run` on `ImportTicketsPage`, `ImportPreviewPage`, `ManualEntryForm` tests | 0 | 3/3 files, 99/99 tests |
| `sdd.ts trace import-ticket-list STORY-001 STORY-002 STORY-013` | 1 | 0/30, every id "ambiguous" with `ticket-repository` (see the review) |
| `mvn spotless:check` in the copy | 1 | Not a finding: the plugin needs a git repository, and the copy has none. The log below is used instead. |

## Read from logs, not repeated
| Log | Exit | Result |
|---|---|---|
| `mvn-verify.log` (`5c24a6d5`) | **1** | Unit 4928/4928. Integration 1545 run, **1 failure**: `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1`, BUG-492, platform |
| `spotless.log` | 0 | pass |
| `fix-format-check.log` · `fix-lint.log` · `fix-typecheck.log` · `fix-build.log` · `fix-generate-api.log` | 0 each, as given by the dispatcher | no error in the logs |
| `fix-test.log` | 0 | 156/156 files, 2378/2378 tests |

## Probes (in the copy only)
| Probe, through upload or fill, Confirm and PostgreSQL | Result |
|---|---|
| File with only the four required columns | Imported; `symptoms`, `workaround`, `scope` null |
| File with blank cells (spaces, empty, U+3000) | Row Valid; all three null in `ticket`. The preview row keeps the cells as written. |
| Fill solution with `" "`, `""` and null for the optional sections | Accepted; null in the preview row and in `ticket` |

## Do the tests notice a break?
Each change was made in the copy and then undone.

| Change | Tests run | Noticed? |
|---|---|---|
| Confirm strips Symptoms, Workaround and Scope but keeps blank as `""` | 643 unit, 177 integration (all of `vn.tsolve.ticket`) | **No**, exit 0 |
| Confirm stores `""` for a null Symptoms or Scope | 643 unit | Yes, 4 failures, all `AC_018_15` tests of Task 37 |
| `FillSolutionRequest` gives `""` for blank Symptoms and Scope (together with the next two) | 643 unit, 37 integration | **No**, exit 0 |
| Confirm stores Scope untrimmed | same run | **No** |
| Changeset 057 no longer drops NOT NULL | 173 integration tests of `vn.tsolve.ticket`, with the untrimmed Scope | Yes, 39 failures and errors; the log has the not-null violation on `symptoms`. Only tests of other features notice; the import tests pass. |

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured | The spec sets no threshold. |

## Acceptance Criteria → Tests
| AC | Test | Status |
|---|---|---|
| AC-001.5 | `CsvTicketParserTest.java:122,130,138` | PASS |
| AC-002.2, MSG01 for the four required fields only | `CsvRowValidatorTest.java:105,116,121` | PASS |
| AC-002.2, empty section stored as null | none | **MISSING** |
| AC-013.2 | `ImportControllerTest.java:344`, `JiraPreviewControllerTest.java:71`, `ImportPreviewServiceImplTest.java:341,354` | PASS |

## Notes
Logs, all in `/tmp/claude-1000/s/163608254688/scratchpad/`: `t33-unit.log`, `t33-probe.log`, `t33-mutation.log`, `t33-mutation2.log`, `t33-mutation3.log`, `t33-mutation4.log`, `t33-fe.log`.
