# Test Report: import-ticket-list — Task 38: ai-fill-bar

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

Test classes of this task, from the same run: `AiFillBar.test.tsx`, all pass in the full run.

## Coverage
| Metric | Value | Target (from spec) |
|--------|-------|--------------------|
| Line / branch | not measured | The spec sets no threshold. |

## Acceptance Criteria → Tests
`sdd.ts trace import-ticket-list STORY-019`: every criterion has a test. This task's criteria:

| AC | Test and what it asserts | Status |
|---|---|---|
| AC-019.1 | `AiFillBar.test.tsx:63,69,75,213`: enabled for Jira and for a file without Solutions, disabled with no row left, hidden for a file with Solutions | PASS |
| AC-019.2 | `AiFillBar.test.tsx:81,168`: text, bar, Stop, one read of Summary and rows per 5 seconds, open popup kept | PASS |
| AC-019.3 | `AiFillBar.test.tsx:81,122`: one more read at the end, then none | PASS |
| AC-019.4 | `AiFillBar.test.tsx:133,146`: MSG06 shown and Summary read again, for start and stop | PASS |
| AC-019.8 | `AiFillBar.test.tsx:81,117`: shown next to Valid, hidden at 0 | PASS |
| AC-015.5 (existing, affected) | `AiFillBar.test.tsx:193` covers the page shown. The two-page case has no test and fails | **FAIL** |

## Failures
### `HttpMetricsLabelIT` — `labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1`
- Error: `expected: {"_none"=0.0, "a"=1.0} but was: {"_none"=1.0, "a"=0.0}` at `HttpMetricsLabelIT.java:132`.
- Established: the class passes alone at the same HEAD (5/5, exit 0). `docs/bug-log.md` already has it as BUG-470 (open, platform). The branch changes no file in `platform`, `common`, `tracker` or `worker`, and the test uses no ticket-import code.
- Not caused by these features: it fails on a copy of `origin/main` (`cc84f99e`), which has none of them, with the same assertion. There I ran `CrossModuleIsolationIT`, `WorkspaceGaugeCollectorIT` and `HttpMetricsLabelIT` with `-Dspring.test.context.cache.maxSize=1` (30 tests, 1 failure, exit 1, `label-main-evict.log`).
- Cause: `TenantMetrics.installed` is static, and `TenantMetricsInstaller` clears it when any Spring test context closes. The context cache closes an old context after the new one has installed its value, so the label becomes `_none`. I forced this with a cache of 1. That a full run closes a context at the same moment (default limit 32) is inferred, not observed. I did not run the full suite on `main`.
- Suggested fix, for the platform owner in BUG-470: let `TenantMetricsInstaller` clear only the value it installed itself.

### Reviewer's test (not in the repository) — Fill solution with the selected row on another page
- Result: 2 tests, 1 passed, 1 failed, exit 1 (`probe.log`; source `Probe.test.tsx` in the same folder).
- Page 1 shown: MSG36 appears, 0 requests. Page 2 shown: 1 request without MSG36, the AI draft of row 1 is replaced.
- Cause and fix: issue 1 of the review.

## Notes
- The suite is green because `AiFillBar.test.tsx:193` selects a row on the page shown.
- `trace` also lists ids in tests but not in this spec (AC-007.4, AC-010.7, AC-010.8, AC-013.16). They belong to other modules' tests.
- Logs: `/tmp/claude-1000/s/163608254688/scratchpad/mvn-verify.log`, `spotless.log`, `label-alone-head.log`, `label-main-evict.log`, `fe-format-check.log`, `fe-lint.log`, `fe-typecheck.log`, `fe-test.log`, `fe-build.log`, `fe-generate.log`, `probe.log` (same folder).
