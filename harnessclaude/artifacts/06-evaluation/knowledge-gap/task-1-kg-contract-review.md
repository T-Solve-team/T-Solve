---
module: knowledge-gap
feature: kg-contract
task: 1
verdict: fail
attempt: 1
date: 2026-12-09
reviewer: tsolve-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 1: OpenAPI contract for the Knowledge gap endpoints

PR 478, `frontend/openapi/tsolve-api.yaml` (range `origin/main...HEAD`, 3 commits).

## Summary
The contract matches the spec and the plan in names, fields, nullability and status codes. One description in the
list endpoint states the wrong ordering (it contradicts AC-003.4) and would mislead the backend task that implements
it. Three smaller points are low or informational. Verdict CHANGES: fix the description, then merge.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | 7 paths, methods and operationIds as the spec's REST list; request and response fields as Interface Contracts. |
| Completeness | fail | All Task 1 names present; list ordering text wrong (Issue 1). |
| Correctness | pass | `generate:api` leaves no diff; `format:check`, `typecheck`, `lint` exit 0. `test` and `build` not re-run locally (YAML + generated types only); PR CI pending. |
| Integration | pass | Reuses `Page`/`Size` parameters, `PageMetadata`, the `Problem` response; same shape as `ReviewQueuePage`. |

### Checks against the spec and plan
- operationIds: `listKnowledgeGaps`, `getKnowledgeGap`, `listKnowledgeGapDepartments`, `searchKnowledgeGapAssignees`,
  `assignKnowledgeGap`, `renameKnowledgeGap`, `closeKnowledgeGap` all present, exact. Tag `knowledge-gap` added.
- Schemas: `KnowledgeGap`, `KnowledgeGapPage`, `KnowledgeGapDetail`, `KnowledgeGapExample`, `KnowledgeGapLink`,
  `KnowledgeGapDepartment`, `KnowledgeGapAssignee`, `AssignKnowledgeGapRequest`, `RenameKnowledgeGapRequest`,
  `CloseKnowledgeGapRequest` present; extras `KnowledgeGapStatus`, `KnowledgeGapPerson` are reasonable.
- Fields: KnowledgeGap, Detail (createdAt, examples, closedAt, closedBy, link, reopenedAt, previousLink), Example
  (text, kind, occurredAt, issueKey), requests (assigneeId + dueDate date; title max 120; linkType enum + linkId uuid)
  match. Nullable fields are `required` and nullable (generated TS: `KnowledgeGapDepartment | null`,
  `id: string | null`). Detail repeats the KnowledgeGap fields instead of `allOf` (drift risk only).
- Department `id` nullable: yes (`type: [string, 'null']`); the schema serves both the filter option and the topic's
  department, as the spec.
- List parameters: `status` enum OPEN|CLOSED|ALL default OPEN, `assignedToMe` boolean, `departmentId` string
  (uuid or `none`), `page`, `size` via the shared parameters (min 0; 1..100, default 20). `PagedModel` shape as other pages.
- Status codes: list 400/401/403; departments 401/403; assignees 401/403; get 401/403/404; assignment
  400/401/403/404/409; title 400/401/403/404 (no 409, AC-007 has none); close 400/401/403/404/409. They match
  AC-003.8/.9/.10, 004.5-.8, 005.3-.5, 007.2-.3. All use `#/components/responses/Problem`.
- Security: no per-operation `security` block, as every non-Forge path in the file.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-003 STORY-004 STORY-005 STORY-007 STORY-010` →
**0/40 acceptance criteria have a test**. Expected for this task: Task 1 lists no test files (a contract only); the
backend tasks 7 to 14 and the MSW task add the tests. Not a finding for this task, but the criteria stay uncovered
until those land.

## Issues
1. **Medium** — `frontend/openapi/tsolve-api.yaml:3813` (list `description`): "Ordered by last signal time, newest
   first." AC-003.4 and design.md say: signal count of the last 30 days, highest first, then last signal time newest
   first, then id. Fix: "Ordered by signal count of the last 30 days (highest first), then last signal time (newest
   first), then id." Then `npm run generate:api` (the text is copied into `knowledge-gap.ts`).
2. **Low** — `frontend/openapi/tsolve-api.yaml:3834` (`size` via shared `Size`, `maximum: 100`) vs the description
   "`size` above 100 is capped" (AC-003.4 reads 101 as 100; only an invalid value is a 400, AC-003.10). A validator or
   mock built from `maximum: 100` would reject 101. Fix: say in the description that `size` above 100 is read as 100,
   and make sure the MSW handler (Task 16 to 20) does not reject it.
3. **Low** — `frontend/openapi/tsolve-api.yaml:3828` (`departmentId`): free `string`, the UUID-or-`none` rule only in
   the description. Fix (optional): add a `pattern`, or leave it, since the backend answers 400 MSG06 (AC-003.10).
4. **Informational** — `RenameKnowledgeGapRequest.title` has no `minLength`: correct, AC-007.2 trims first and answers
   MSG01 server side. `KnowledgeGapAssignee.fullName` is nullable and `email` has `format: email`: the spec says only
   `{id, fullName, email}`; confirm with the identity data when the assignee search (Task 11) is built.

## Test Report
Ran in `frontend/` (the card gave no verify result; the code is the PR head, working tree clean):
- `npm run generate:api` exit 0, no diff in `src/shared/api/generated`.
- `npm run format:check` exit 0 · `npm run typecheck` exit 0 · `npm run lint` exit 0.
- `npm run test` and `npm run build` not run locally; PR CI (`frontend-checks`, `frontend-tests`) pending at review time.
- Assumption made: the generated client was only sanity-read (KnowledgeGap, KnowledgeGapDepartment, list params).
