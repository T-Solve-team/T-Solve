---
module: identity
feature: assignable-accounts-read
task: 61
verdict: pass
attempt: 1
date: 2026-12-14
reviewer: tsolve-code-reviewer
iteration: 2
---

# Review: identity — Task 61: assignable-accounts-read

## Summary
`AssignableAccounts` (search, isAssignable) over `AssignableAccountsRepository` satisfies AC-015.8. No Critical or High finding. Range: `origin/main..HEAD` (a113b75d), worktree kan-552-id61.

## Criteria
| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | Active only, roles PM/TR/KM through one `EXISTS` (an Account with several roles appears once), name or email contains q ignoring case, `\ % _` escaped with `ESCAPE '\'`, order by lower(trimmed name) NULLS LAST then email then id, `LIMIT`, `isAssignable` uses the same predicate |
| Completeness | pass | All parts of AC-015.8; read-only (AC-015.6 by analogy); no logger in the classes |
| Correctness | pass | AssignableAccountsIT 8/8 and AssignableAccountsImplTest 5/5 re-run by the reviewer, exit 0 |
| Integration | pass | `DirectoryAccount(id,email,fullName,active)` maps one-to-one onto `AssigneeOption(id, fullName, email)`; `search(q, limit)` and `isAssignable` -> `isEligible` match `KnowledgeGapAssignees` (in `vn.tsolve.knowledgegap.service`). The adapter (Task 22) is not in this diff |

## Stage 1 — spec compliance (AC-015.8)
| Part | Status | Evidence |
|------|--------|----------|
| Active only | PASS | `AssignableAccountsRepository.java:19`; IT `excludesDeactivatedEmployeeOnlyAndAdminOnlyAccounts` |
| Three roles only (Admin-only, role-less excluded) | PASS | `:22`; same IT, `answersEligibilityOnlyForActiveRoleHolders` |
| Contains q, ignoring case, name or email | PASS | `:31-32`; IT `searchesActiveRoleHoldersByNameOrEmailIgnoringCase` (null and "" match all) |
| Wildcards literal | PASS | `likePattern` `:76-84`; IT `matchesWildcardCharactersLiterally` (`%`, `_`, `a_b`, `\`) |
| Order by full name, limit | PASS | `:34-36`; IT `returnsAtMostLimitOrderedByFullName` (25 rows, tie and case, limit 20, limit <= 0 empty) |
| Bound Workspace only | PASS | `tenantScope.currentWorkspaceId()` before the read; IT `readsOnlyTheBoundWorkspace` (same email in two databases, unbound call throws) |
| Read-only, no ids/emails logged | PASS | `@Transactional(readOnly = true)`, no logger; IT snapshots app_user, user_role, audit_log_entry and captured output |
| SQL injection | PASS | Named parameters only; the SQL is constant text, `q` and `limit` are bound |

## Traceability
`bun harnessclaude/hooks/sdd.ts trace identity STORY-015` (in this worktree): 8/10. AC-015.1 to .8 have tests (AC-015.8: AssignableAccountsImplTest, AssignableAccountsIT). AC-015.9 and AC-015.10 are uncovered here; they belong to Tasks 62 and 63, not to this task.

## Issues
No Critical or High.

Informational:
- Low — `AssignableAccountsRepository.java:76-84` — the query is lower-cased in Java (`Locale.ROOT`) but the columns with the database's `lower()`; for a few non-ASCII letters the two can differ by DB locale. Fix: `lower(:q)` in SQL, or accept. Not a spec failure.
- Low — `AssignableAccountsImpl.java:26` — no upper bound on `limit`; a caller passing a huge value reads every eligible Account. Fix: the knowledge-gap adapter keeps its own cap.
- Low — `AssignableAccountsImplTest.java:96` `logsNoAccountIdOrEmail` cannot fail (no logger exists); the IT's captured-output check is the real guard. Keep or drop.
- Judgment — `AssignableAccountsIT` truncates `app_user CASCADE` in both tenant databases in `@BeforeEach/@AfterEach`. Safe with the shared `TwoTenantDatabases` containers: `pom.xml` has no parallel or fork setting for failsafe, so IT classes run one after another, and other ITs (ChatbotIssueIT, SecurityConfigCsrfOrderTest, JiraSyncRunIT) do the same. It would break only under parallel IT execution, which backend/AGENTS.md section 8 does not enable. The databases are left empty after the class.
- Note — the design.md edit (wording of two notes) is identical in the Task 62 branch; it merges cleanly.

## Test Report
Run by the reviewer: `mvn -B verify -Dit.test=AssignableAccountsIT -Dtest=AssignableAccountsImplTest` in `backend/`: AssignableAccountsImplTest 5/5, AssignableAccountsIT 8/8, exit 0. Details: `task-61-assignable-accounts-read-test-report.md`. Full `verify` not re-run: the main session reports it green with spotless applied, and the tree is clean at a113b75d.
