---
module: knowledge-gap
feature: kg-web-shell
task: 16
date: 2026-12-13
reviewer: harnessclaude-reviewer
---

# Test report: knowledge-gap — Task 16: Web — feature shell, route, menu, messages and mocks

Code: `origin/main` 69b25102 in worktree `D:/T-Solve/.claude/worktrees/kan-552-eval` (branch docs/KAN-552-knowledge-gap-evaluate). Docker running; run once on 2026-12-13.

## Tests of this task
- mocks/handlers.test.ts (8) — passed, 0 failures
- src/app/layout/menu-config.test.ts (AC-010.1 cases at :80 and :121) — passed, 0 failures
- src/app/router tests, src/shared/messages/catalog.test.ts — passed, 0 failures

## Module run
- Backend unit (surefire, `backend/`): `D:/apache-maven-3.9.9/bin/mvn.cmd test "-Dtest=vn/tsolve/knowledgegap/**/*Test,vn/tsolve/integration/KnowledgeGap*Test" -Dsurefire.failIfNoSpecifiedTests=false` → **217 tests, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS.
- Backend integration (failsafe, real PostgreSQL + pgvector, JobRunr, Testcontainers): `D:/apache-maven-3.9.9/bin/mvn.cmd verify "-Dtest=vn.tsolve.knowledgegap.**.*,KnowledgeGapSolutionLinksAdapterTest,KnowledgeGapNotifierTest" "-Dit.test=vn.tsolve.knowledgegap.**.*IT,ChatbotKnowledgeGapIT" -Dsurefire.failIfNoSpecifiedTests=false -DfailIfNoTests=false` → **69 ITs, 0 failures, 0 errors, 0 skipped**, BUILD SUCCESS (no Keycloak start-up flake, no rerun needed). Note: the `-Dtest` pattern of this run matched only top-level classes in surefire, so the unit tests were run separately with the command above.
- `mvn -q spotless:check` → exit 0.
- Frontend (`frontend/`, after `npm ci`): `npx vitest run src/features/knowledge-gap` → **6 files, 83 tests passed**; `npx vitest run src/app/layout/menu-config.test.ts src/shared/messages/catalog.test.ts src/app/router` → 10 files, 356 tests passed; `npm run typecheck` exit 0; `npm run lint` exit 0; `npm run format:check` exit 0; `npm run generate:api` leaves no diff in `src/shared/api/generated`.
- Working tree clean after the run (no file changed by the checks).

## Traceability
AC-010.1, AC-010.10 — each has at least one passing test.

## Coverage
Not measured in this run (the JaCoCo profile was not enabled); every criterion of the task is covered by a named test.
