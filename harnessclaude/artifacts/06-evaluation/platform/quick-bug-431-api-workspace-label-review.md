---
module: platform
feature: quick-bug-431-api-workspace-label
task: 0
verdict: pass
attempt: 1
date: 2026-12-07
reviewer: tsolve-code-reviewer (Opus, high)
---

# Review: platform — Quick change BUG-431 (KAN-562): label `api.` requests with the Workspace their service binds

Worktree `T-Solve-wt-KAN-562`, branch `fix/KAN-562-platform-api-workspace-label`, uncommitted on origin/main 68ad117a
(7 files: 2 main, 4 test, `docs/bug-log.md`). Judged from spec AC-016.1 and AC-016.7, the diff, the code it touches
and the tests. The developer's verify ran on this state: last source edit 23:17:24, the surefire/failsafe reports
23:18–23:26, `git status` unchanged since.

## Summary

Correct, small and in the right place. `ThreadLocalTenantContext.runIn` calls `TenantMetrics.labelCurrentRequest()`
on the outermost binding only (`ThreadLocalTenantContext.java:72-74`, after `TenantBinding.set`, inside the `try`, so
the `finally` still unbinds whatever happens). `labelCurrentRequest` (`TenantMetrics.java:57-71`) is a no-op without
`RequestContextHolder` attributes, keeps an attribute that is already set (the site-host Tenant Resolver's, or an earlier
binding's), writes only a real site name (never `_none`, never a UUID), and swallows the `IllegalStateException` of a
finished request. The catalog lookup is the existing `workspaceTag()` path, which already catches its own failures
(BUG-430). It stays package-private, so the AC-016.2 interface is unchanged.

Card questions:
- **Several Workspaces bound in turn (first binding wins).** I listed every `runIn` caller in `backend/src/main` (36
  call sites). Every request-thread caller binds a single Workspace taken from the caller (the Jira App `cloudId`) or
  from the host. Inside one request, the second and later bindings use the same id (`IssueUpdatedServiceImpl` :96, :107,
  :143, `JiraAppQuestionServiceImpl`, `WebSessionFilter` :154, :220, :223). No path binds two different Workspaces, and no
  admin./Console path calls `runIn` (an Operator binds nothing, `WebSessionFilter.java:134`). So nothing can be labelled
  with another tenant today. The rule rests on the assumption "one Workspace per request", which no code enforces (finding 4).
- **Async and non-request threads.** No `TaskDecorator`, context propagation or inheritable `RequestContextHolder` is
  configured in `backend/src/main` (grep), so pool, AI, SSE and writer threads see `null` attributes and write nothing.
  Tested in `bindsOutsideAWebRequest_BUG_431`. An ASYNC re-dispatch keeps the attribute already written on the request.
- **Unknown tenant id.** `runIn` throws `IllegalArgumentException` (`known.exists`) before it binds or labels anything,
  so the request stays `_none`. A known id with no site name keeps `_none` (`keepsNoneWithoutASiteName_BUG_431_AC_016_7`).
  The first case is correct by the order of the code, but no test covers it (finding 2).
- **Cost per `runIn`.** One ThreadLocal read when no request is active (every job and worker binding). On a request,
  one attribute read, and only for the first binding of an `api.` request a `workspaceTag()`, which is served from the
  per-id cache after the first catalog read. Negligible. The one exception is in finding 3.
- **Is the binding-path table complete?** The code fix is complete, because every binding goes through the one
  `runIn`. The hand-off table, as a document, has gaps (finding 1). It leaves out `PUT /issues/{key}/solution-draft`
  (`JiraAppSolutionServiceImpl.java:119` → `JiraIssueAccessImpl`, covered) and `IssueUpdatedServiceImpl.java:143`
  (same Workspace, covered). Rows 8 and 9 claim that the fix now labels `login.`/`admin.` requests. It does not:
  `WebSessionFilter` binds only on site hosts (`WebSessionFilter.java:177`), and the OIDC callback takes its Workspace
  from the site host (`OidcCallbackHandler.java:119`). Both were already labelled by the Tenant Resolver.
- **Job polls `GET /questions/{jobId}`, `GET /solution-rewrites/{jobId}` → `_none`.** This is correct under AC-016.1
  as written: no Workspace is bound, so `_none` is required. Writing the caller's Workspace without binding it would
  break the "`_none` when no Workspace is bound" clause. AC-016.3's purpose (the request rate of one Workspace) is served
  less well, because the polls are probably the most frequent Jira App call. Counting them needs a spec decision (open
  judgment call 1). It is not a code defect.
- **App-token proved by a unit test instead of an IT.** That is enough. `HttpMetricsLabelIT` proves the whole real chain
  end to end (RequestContextFilter → service `runIn` → observation filter → convention) through issue-created.
  `JiraAppTokenServiceImplTest` proves that app-token reaches that same `runIn` through `PlatformTenantScope`.
  `PlatformTenantScopeTest` covers the delegation. The only thing no test checks is the one-line bean
  `SignInConfig.java:102`, and it is the only `TenantScope` in `backend/src/main`. A side effect worth knowing: in every
  IT that uses `TwoTenantDatabases`, the `TenantScope` paths (rows 1, 2, 4, 5, 7) never reach this code, so no IT can
  catch a regression on those paths.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-016.1: a request whose Workspace a service binds now carries that Workspace's site name (`HttpMetricsLabelIT.labelsAJiraAppCallWithTheWorkspaceItBinds_BUG_431_AC_016_1`: `a`=1, `_none`=0). AC-016.7: the value is a site name or `_none`, never a UUID or email (`keepsNoneWithoutASiteName_BUG_431_AC_016_7`) |
| Completeness | pass | No criterion changes. Every request path that binds goes through `ThreadLocalTenantContext.runIn`. No EXTRA behaviour |
| Correctness | pass | 43/43 targeted unit tests pass (reviewer). Developer: 3654 unit tests + 6 ITs, 0 failures, spotless clean. No CRITICAL finding |
| Integration | pass | `TenantMetrics.workspaceTag()` (AC-016.2) unchanged. The new method is package-private. `TenantServerRequestObservationConvention` unchanged and still reads the same attribute |

## Traceability

`bun harnessclaude/hooks/sdd.ts trace platform STORY-016` (worktree):
```
✓ AC-016.1  TenantMetricsTest, TenantServerRequestObservationConventionTest, HttpMetricsLabelIT
✓ AC-016.2  TenantMetricsTest
✓ AC-016.3  HttpMetricsLabelIT
✓ AC-016.4  WorkspaceGaugeCollectorIT
✓ AC-016.5  infra/tests/registry-db.test.sh, WorkspaceGaugeCollectorIT
✓ AC-016.6  WorkspaceGaugeCollectorTest, WorkspaceGaugeCollectorIT
✓ AC-016.7  TenantServerRequestObservationConventionTest, MetricsLabelPolicyIT, WorkspaceGaugeCollectorIT
✓ AC-016.8  infra/tests/caddy-hosts.test.sh
✗ AC-016.9 … AC-016.15  no test under this module's paths
! ids in tests but not in the spec: AC-005.11
trace platform (STORY-016): 8/15 acceptance criteria have a test
```
This change touches only AC-016.1 and .7 (both ✓, both with a BUG-431 test). AC-016.9–.15 (Grafana, alerts) belong to
the other KAN-523 tasks and are not part of this quick change.

## Issues

No CRITICAL findings. Informational (does not block):

1. hand-off `KAN-562-debug-fix.md` table: rows 8 and 9 say that `login.`/`admin.` requests are now labelled. In fact
   `WebSessionFilter.java:177` and `OidcCallbackHandler.java:119` bind only on site hosts, which the Resolver already
   labels. The table also leaves out `PUT /issues/{key}/solution-draft` and `IssueUpdatedServiceImpl.java:143` (both
   covered). Fix: correct the note in the hand-off and the PR text. Do not claim the fix covers `login.`/`admin.`.
2. `TenantMetrics.java:67-70`: no test covers the `IllegalStateException` branch (request already finished), and no
   test shows that an unknown id leaves the request `_none` (`ThreadLocalTenantContext.java:67-69` throws first).
   Fix (optional): a unit test with `ServletRequestAttributes.requestCompleted()` before `runIn`, and one with an
   unknown id that asserts the attribute is still absent.
3. `TenantMetrics.java:91-94`: `computeIfAbsent` stores nothing for a Workspace with no site name. Each first binding
   of an unlabelled request for such a Workspace therefore reads the catalog again. Site names are mandatory, so this
   is near zero in practice. Fix: none needed now. If it matters later, cache a sentinel for "no site name".
4. `ThreadLocalTenantContext.java:72-74`: the rule "first binding wins" is safe only while a request binds one
   Workspace. That holds today (all 36 call sites checked), but nothing enforces it. A future admin./Console endpoint
   that loops `runIn` over Workspaces would label the Operator's request with the first Workspace. Fix: record the
   assumption in the `labelCurrentRequest` Javadoc, or skip labelling when the request carries an Operator principal.
5. `docs/bug-log.md` BUG-431: the "Fixed in" column is empty. Fix: fill in the PR number right after `gh pr create`
   (CLAUDE.local.md §6).

## Assumptions made

- AC-016.1 "WHILE a Workspace is bound to a web request" is read as "a Workspace was bound at some point while the
  request was served". The whole request gets the label even when the binding covers only part of it. The spec does
  not settle this, and it is the only reading under which the fix can work.

## Test Report

See `quick-bug-431-api-workspace-label-test-report.md`. Reviewer: `mvn -B -q -Dspotless.check.skip=true
-Dtest=TenantServerRequestObservationConventionTest,JiraAppTokenServiceImplTest,TenantMetricsTest,ThreadLocalTenantContextTest,PlatformTenantScopeTest,WebSessionFilterTenantContextTest test`
→ exit 0, 43 run, 0 failures. `mvn -B -q spotless:check` → exit 0. No PR yet, so `gh pr checks` has nothing to read.
The full CI suites run on the PR.
