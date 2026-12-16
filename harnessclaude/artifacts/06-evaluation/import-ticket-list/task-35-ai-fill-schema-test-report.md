# Test Report: import-ticket-list — Task 35: ai-fill-schema

**Date:** 2026-12-14 (full runs), 2026-12-15 (spotless, rerun of the failing class). One shared run serves Tasks 34–40, at HEAD `5c24a6d5`.
**Commands:** backend, in `backend/`: `mvn -B verify` · `mvn -B spotless:check`. Frontend, in `frontend/`: `npm run format:check` · `lint` · `typecheck` · `test` · `build` · `generate:api`, then `git status`.

## Results
| Check | Exit | Result |
|---|---|---|
| `mvn verify`, unit tests | — | 4928 run, 0 failures, 0 errors, 0 skipped |
| `mvn verify`, integration tests | — | 1545 run, **1 failure**, 0 errors, 0 skipped |
| `mvn verify`, whole command | **1** | BUILD FAILURE from the failure below; 40:23 min |
| `mvn spotless:check` (run separately) | 0 | pass |
| `npm run format:check` · `lint` · `typecheck` | 0 · 0 · 0 | pass |
| `npm run test` | 0 | 156/156 files, 2375/2375 tests, 2203 s |
| `npm run build` | 0 | pass |
| `npm run generate:api` | 0 | no diff in `src/shared/api/generated` |

Test classes of this task, from the same run: `ImportPreviewRowTest` 18/18 (Row 13, Preview 5), `AiFillIT` 10/10.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured | The spec sets no threshold. |

## Acceptance Criteria → Tests
`sdd.ts trace import-ticket-list STORY-018`: every criterion has a test. This task's criteria:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-018.5 | `ImportPreviewRowTest:63,86,98,110`: trimmed sections, Valid only when complete, over-long and partial drafts stay Needs Solution, limit in characters | PASS |
| AC-018.6 | `ImportPreviewRowTest:123`: Failed mark, still Needs Solution, no Solution | PASS |
| AC-018.12 | `ImportPreviewRowTest:145,159`: draft mark, findings, `aiChecked` and the Failed mark are cleared | PASS |
| AC-018.13 | `ImportPreviewRowTest:169,179`: only an AI-drafted row becomes opened | PASS |
| AC-018.14 (storage) | `AiFillIT.storesTheAiFillStateAndTheRowMarks`, `existingRowsGetNoAiMarks`: values read back from PostgreSQL | PASS |
| AC-018.16 | `AiFillIT.deletingThePreviewDeletesItsAiFillStateAndFindings`: preview and rows are gone | PASS |

## Failures
### `HttpMetricsLabelIT` — `labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1`
- Error: `expected: {"_none"=0.0, "a"=1.0} but was: {"_none"=1.0, "a"=0.0}` at `HttpMetricsLabelIT.java:132`.
- Established: the class passes alone at the same HEAD (5/5, exit 0). `docs/bug-log.md` already has it as BUG-492 (open, platform). The branch changes no file in `platform`, `common`, `tracker` or `worker`, and the test uses no ticket-import code.
- Not caused by these features: it fails on a copy of `origin/main` (`cc84f99e`), which has none of them, with the same assertion. There I ran `CrossModuleIsolationIT`, `WorkspaceGaugeCollectorIT` and `HttpMetricsLabelIT` with `-Dspring.test.context.cache.maxSize=1` (30 tests, 1 failure, exit 1, `label-main-evict.log`).
- Cause: `TenantMetrics.installed` is static, and `TenantMetricsInstaller` clears it when any Spring test context closes. The context cache closes an old context after the new one has installed its value, so the label becomes `_none`. I forced this with a cache of 1. That a full run closes a context at the same moment (default limit 32) is inferred, not observed. I did not run the full suite on `main`.
- Suggested fix, for the platform owner in BUG-492: let `TenantMetricsInstaller` clear only the value it installed itself.

## Notes
- The changeset runs on PostgreSQL in every IT of the full run.
- `trace` also lists ids in tests but not in this spec (AC-007.4, AC-010.7, AC-010.8, AC-013.16). They belong to other modules' tests.
- Logs: `/tmp/claude-1000/s/163608254688/scratchpad/mvn-verify.log`, `spotless.log`, `label-alone-head.log`, `label-main-evict.log`, `fe-format-check.log`, `fe-lint.log`, `fe-typecheck.log`, `fe-test.log`, `fe-build.log`, `fe-generate.log`, `probe.log` (same folder).
