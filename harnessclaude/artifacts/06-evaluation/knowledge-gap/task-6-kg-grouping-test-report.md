---
module: knowledge-gap
feature: kg-grouping
task: 6
date: 2026-12-13
reviewer: harnessclaude-reviewer
---

# Test report: knowledge-gap — Task 6: Group signals into topics on the worker

Code: `origin/main` 69b25102 in worktree `D:/T-Solve/.claude/worktrees/kan-552-eval` (branch docs/KAN-552-knowledge-gap-evaluate). Docker running; run once on 2026-12-13.

## Tests of this task
- GapTitleTest (4) — passed, 0 failures
- GapGroupingServiceImplTest (5) — passed, 0 failures
- GapGroupJobHandlerTest (3) — passed, 0 failures
- GapGroupingIT (10) — passed, 0 failures

## Module run
- Backend unit (surefire, `backend/`): `D:/apache-maven-3.9.9/bin/mvn.cmd test "-Dtest=vn/tsolve/knowledgegap/**/*Test,vn/tsolve/integration/KnowledgeGap*Test" -Dsurefire.failIfNoSpecifiedTests=false` → **217 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS.
- Backend integration (failsafe, real PostgreSQL + pgvector, JobRunr, Testcontainers): `D:/apache-maven-3.9.9/bin/mvn.cmd verify "-Dtest=vn.tsolve.knowledgegap.**.*,KnowledgeGapSolutionLinksAdapterTest,KnowledgeGapNotifierTest" "-Dit.test=vn.tsolve.knowledgegap.**.*IT,ChatbotKnowledgeGapIT" -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` → **69 ITs, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (no Keycloak start-up flake, no rerun needed). Note: the `-Dtest` pattern of this run matched only top-level classes in surefire, so the unit tests were run separately with the command above.
- `mvn -q spotless:check` → exit 0.
- Frontend (`frontend/`, after `npm ci`): `npx vitest run src/features/knowledge-gap` → **6 files, 83 tests passed**; `npx vitest run src/app/layout/menu-config.test.ts src/shared/messages/catalog.test.ts src/app/router` → 10 files, 356 tests passed; `npm run typecheck` exit 0; `npm run lint` exit 0; `npm run format:check` exit 0; `npm run generate:api` leaves no diff in `src/shared/api/generated`.
- Working tree clean after the run (no file changed by the checks).

## Traceability
AC-002.1, AC-002.2, AC-002.3, AC-002.4, AC-002.5, AC-002.6, AC-002.7, AC-002.9 — each has at least one passing test.

## Coverage
Not measured in this run (the JaCoCo profile was not enabled); every criterion of the task is covered by a named test.
