---
module: knowledge-gap
feature: kg-detail-api
task: 8
verdict: pass
attempt: 1
date: 2026-12-10
reviewer: harnessclaude-reviewer
iteration: 1
---

# Review: knowledge-gap — Task 8: Knowledge gap detail

PR 493, branch feat/KAN-552-knowledge-gap-detail-api, range `2b2b0b29..HEAD` (9a910b8a).

## Summary
`GET /api/v1/knowledge-gaps/{gapId}` matches AC-003.5, AC-003.9 and AC-003.11. It reuses the list's scope predicate
(`SCOPE_PREDICATE`, extracted from `SCOPE_AND_FILTERS`), so visibility is identical to the list. An unknown id, an
out-of-scope id and a non-UUID id all throw the same `KnowledgeGapNotFoundException` (404 MSG04, empty params). The
response carries no asker or Reporter field. The DTOs match `KnowledgeGapDetail`, `KnowledgeGapExample` and
`KnowledgeGapLink` in `frontend/openapi/tsolve-api.yaml` field for field, with the same required and nullable flags.
Only low and informational findings. Tests were not re-run in full, as the card says (developer result: 76 unit,
KnowledgeGapDetailIT 6, KnowledgeGapListIT 12, ConventionGuardIT 9, all green).

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-003.5, .9, .11 implemented (Stage 1 table). |
| Completeness | pass | Edge 14 and Edge 17 have tests. Task 8 items present: examples, closer name, link, reopening time, previous link, controller. |
| Correctness | pass | Developer result green; read the IT and unit tests against the spec, they check the claimed behavior. |
| Integration | pass | Contract fields, nullability and operationId `getKnowledgeGap` match the YAML. Responses 401/403/404 declared. |

### Stage 1 — spec compliance
| # | Criterion | Status | Evidence |
|---|-----------|--------|----------|
| 1 | AC-003.5 fields of AC-003.1 plus createdAt | PASS | `KnowledgeGapDetailResponse`, `KnowledgeGapMapper.toDetailResponse`; `overdue` shared with the list via `isOverdue` |
| 2 | AC-003.5 5 newest examples | PASS | `findTop5ByTopicIdOrderByOccurredAtDescIdDesc` (newest first, id tie-break); IT `..._AC_003_5` |
| 3 | AC-003.5 Issue key only for ISSUE | PASS | `toExampleResponse`: `kind == ISSUE ? sourceRef : null`; unit test `..IssueKeyOnlyForIssueKind_AC_003_5` |
| 4 | AC-003.5 closed: closedAt, closer name, link | PASS | `toCloserName` (full name else email, via `displayName`), `toLink`; unit test closer email fallback |
| 5 | AC-003.5 reopened: reopenedAt, previous link | PASS | `previousLink` mapped from `previous_link_*`; IT reopened no-Department case |
| 6 | AC-003.9 unknown, out of scope, non-UUID alike | PASS | `parseGapId` (strict round trip, blank and "1-1-1-1-1" refused before any query) and `findVisibleById` empty give one exception; IT compares the bodies without `instance` for four cases incl. another tenant |
| 7 | AC-003.8 401 / 403 | PASS | class-level `@PreAuthorize` of the controller applies; IT Admin-only 403 MSG08, controller test |
| 8 | AC-003.11 no asker / Reporter | PASS | no such field in DTOs; unit reflection test on record components, IT walks list and detail JSON |

## Quality (Stage 2)
- Scope reuse: `findVisibleById` ANDs `t.id = :id` with the same `SCOPE_PREDICATE`; the Resolver sees only an assigned
  gap, the PM only managed Departments plus assigned, KM all. No widening. IT covers the Resolver and PM hidden cases.
- Transaction: class-level `@Transactional(readOnly = true)` on `KnowledgeGapQueryServiceImpl`; `detail` is read-only.
- N+1: topic row (1 query), examples (1), accounts for assignee and closer in one `findByIds`, Department name in one
  port call. Constant query count, no loop.
- Logging: DEBUG only, ids only, no text or names. No `System.out`.
- Conventions: constructor injection, MapStruct mapper, service interface plus impl, DTO records with
  `@Schema(requiredMode = REQUIRED, nullable = true)` where the contract says so, exception in the module's
  `exception` package extending the common `NotFoundException`. Test names end with the AC and Edge ids.
- Privacy: example `text` is returned unmasked on purpose (spec KG5); only the assignee and the closer are named.

## Traceability
`bun harnessclaude/hooks/sdd.ts trace knowledge-gap STORY-003`: 11/11 acceptance criteria have a test. AC-003.5 (unit,
controller, IT), AC-003.9 (unit, controller, IT), AC-003.11 (unit, IT). Edge 14 and Edge 17 are cited in test names.

## Issues
Attempt 1 = pass. None blocks.

1. LOW — `KnowledgeGapQueryServiceImpl.java` `resolveDepartment` / `resolveDepartmentNamesForIds`: an unknown
   Department gives name `""` (same behavior as the list, DEBUG log). Spec is silent; keep consistent, no change.
2. LOW — `KnowledgeGapDetailIT.java:404-441`: the "identical body" test strips `instance`, which must differ by path;
   correct, but it relies on `assertInstanceIfPresent`, which passes if the field is absent. Fine; no change.
3. INFO — `KnowledgeGapQueryServiceImpl.java:~395` list path still has its own `resolveAssignees` next to the new
   `resolveAccounts`; both use `findByIds`. A later cleanup could merge them. Not part of this task.
4. INFO — no test for the lowercase-versus-uppercase UUID form of `gapId` (`parseGapId` accepts both through
   `equalsIgnoreCase`). Harmless; add one case if wanted.

## Test Report
Developer result taken from the card, not re-run: 76 unit, KnowledgeGapDetailIT 6, KnowledgeGapListIT 12,
ConventionGuardIT 9, 0 failures. The reviewer ran `sdd.ts trace` (above) and read the changed tests against the spec.
The full `mvn verify` and a springdoc-versus-YAML comparison were not re-run; the DTOs were compared to the YAML by hand.

## Proposed status
`kg-detail-api` -> `passing`.
