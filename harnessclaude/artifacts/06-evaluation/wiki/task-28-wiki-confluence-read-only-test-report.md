---
module: wiki
feature: wiki-confluence-read-only
task: 28
attempt: 1
date: 2026-12-19
iteration: 1
---

# Test report: wiki — Task 28: wiki-confluence-read-only

One full run on `feat/KAN-509-wiki-confluence-source` at `adcf1a7e` (Tasks 24 to 29 committed, before the BUG-531 fix), by the main session.

| Suite | Result |
|-------|--------|
| Backend unit (`mvn verify`, surefire) | 5366 passed, 0 failed |
| Backend IT (`mvn verify`, failsafe) | 1635/1636 passed; only `HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1` failed, the known flaky BUG-514 (outside wiki) |
| `mvn spotless:check` | not reached: Maven stopped at the failsafe verify after BUG-514; clean in each task's own run and in the BUG-531 run |
| Frontend `format:check`, `lint`, `typecheck` | clean |
| Frontend `test` | 168 files, 2070/2070 passed |
| Frontend `build` | OK |
| `npm run generate:api` | no diff in `src/shared/api/generated` |

Traceability (`bun harnessclaude/hooks/sdd.ts trace wiki STORY-009`): 21/22. AC-009.21 is not owned by Tasks 24 to 29 (KAN-499); its test in `audit-filters.test.ts` (inside the trace paths) is named `AC-002.16`; naming it with AC-009.21 too closes the gap.
