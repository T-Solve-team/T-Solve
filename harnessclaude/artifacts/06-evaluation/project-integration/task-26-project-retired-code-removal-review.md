---
module: project-integration
feature: project-retired-code-removal
task: 26
verdict: pass
attempt: 1
date: 2026-12-17
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: project-integration — Task 26: Remove the retired code (commit 58cb9b2f)

## Summary
The commit deletes what Task 26 lists and nothing live. The base is origin/main.
- Backend: the create/reconnect, connection test, PM Department list, `listJiraProjects`, member add/remove, candidates and Jira role code is gone.
- Backend kept: `ProjectService` (`findActivePublicIdByJiraProjectKey`, `findDepartmentPublicId`), `ProjectLinkRepository.readProject`, `ProjectMemberController` (`getProject`, `listProjectMembers`), `ProjectController` (`listMyProjects`, settings GET/PUT), and the site/activation classes.
- Frontend: only the retired components, hooks, MSW handlers and generated client are gone.
- No retired project-integration AC id is named in a test. See finding 1 for one comment.
- OpenAPI and the generated client agree: `generate:api` leaves no diff.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Remaining operations in `tsolve-api.yaml` match the controllers: `listSiteProjects`, `activateProject`, `deactivateProject`, `listMyProjects`, `getProject`, `listProjectMembers`, `getProjectSettings`, `updateProjectSettings`. AC-001.1 to AC-001.7 still have tests. |
| Completeness | pass | Every item on the Task 26 list is removed. No whole-word grep hit remains in `backend/src` or `frontend/src` for `AddProjectModal`, `AddMemberModal`, `JiraRolePeople`, `DepartmentProjects`, `ProjectsTable`, the removed hooks, `listJiraProjects`, or the removed DTOs. `jiraTabTexts.ts` went with its only users. |
| Correctness | pass | Backend: surefire 1257 passed, failsafe 59 passed (project, tracker and chatbot unit tests plus project ITs). Frontend: typecheck and lint clean, `generate:api` stable. Vitest on jira-integration, audit-log and shared: 28 files passed, 2 timed out in a `beforeAll` while Maven ran; both pass on a rerun (see Test Report). |
| Integration | pass | Callers in other modules compile. The tracker's `findActivePublicIdByJiraProjectKey` and the chatbot's `findDepartmentPublicId` are intact. The tracker no longer has `projectRoles` or `roleActors` (grep: none), so the leftover named on the card is already gone. |

## Judgment calls
- `ProjectDoneStatusesMigrationIT` kept and renamed `_changeset036`: right choice. It guards Liquibase changeset 036 (still applied to every Workspace database), and its display names no longer cite AC-005.19 or AC-005.20. Deleting it would drop the only test of that changeset's conversion, rollback and reapply.
- `PROJECT_MEMBER_CHANGE` label kept (`frontend/src/features/audit-log/hooks/audit-filters.ts:16`, `AuditAction.java:15`): right choice. The DB check constraint (changesets 034 to 072) and old audit rows still hold the value, so the Audit Log filter and rows must label it. Deleting `AuditActionLabel.test.tsx` is acceptable because it named retired AC-002.16. The label now has no dedicated test (finding 2).
- MSG catalog: `catalog.test.ts` and the catalog files are not in the diff, so entries the spec still names were kept. The 244 catalog tests pass alone.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace project-integration STORY-001`: 7/7 acceptance criteria have a test.
AC-001.1 to AC-001.4: `ProjectMemberServiceImplTest`, `ProjectMemberControllerTest`, `ProjectMembersIT` and others. AC-001.5 to AC-001.7: `ProjectDetailPage.test.tsx`.

## Issues (none blocking)
1. `backend/src/test/java/vn/tsolve/project/ProjectApiITConfiguration.java:28`: the Javadoc cites retired `AC-005.18`. Fix: drop the id and keep "D61 / backend AGENTS.md section 4".
2. `frontend/src/features/audit-log/hooks/audit-filters.ts:16`: the "Project member change" label has lost its test. Fix: add an audit-log test with a non-AC name (for example "labels legacy PROJECT_MEMBER_CHANGE rows"), or accept the gap.

## Test Report
- Backend, `mvn -o verify` with `-Dtest='vn.tsolve.project.**.*Test,vn.tsolve.tracker.**.*Test,vn.tsolve.chatbot.**.*Test' -Dit.test='vn.tsolve.project.**.*IT'`: 1257 unit tests and 59 ITs, 0 failures, BUILD SUCCESS.
- Frontend:
  - `npm run typecheck` and `npm run lint` pass.
  - `npm run generate:api` leaves a clean `git status`.
  - `vitest run src/features/jira-integration src/features/audit-log src/shared`: 28 files passed, 308 tests passed. `catalog.test.ts` and `wordDiff.test.ts` timed out in `src/test/setup.ts:139` (`beforeAll`, 10 s) while Maven ran. Both pass on a rerun (244 tests) once Maven finished. This is machine load, not the change.
- Not re-run: the full backend verify, frontend format:check and build (the developer's evidence covers them).
