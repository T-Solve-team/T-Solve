# platform-console Task 4: Workspace load API (KAN-551)

Story: STORY-007. Branch: `feat/KAN-551-platform-console-monitoring-api`.

## Done
- `GET /api/v1/console/workspaces` (Operator only, added to identity's Console list); contract unchanged.
- One Prometheus query per column (9), 5 s timeout; a failed query or an unset `CONSOLE_PROMETHEUS_URL` gives
  `loadAvailable=false` with the catalog columns.
- Identity port `WorkspaceAccountReader.countActiveAccounts`, cached 60 s per Workspace. No Admin emails yet.
- `infra/staging.env.example`: `# CONSOLE_PROMETHEUS_URL=` (commented, so `deploy.sh` does not require it).

## Gaps for later tasks
- Rows return `version: 0` and `adminSignedIn: true`; Tasks 6 and 7 give the real values.
- `WorkspaceLoadIT` of tasks.md is replaced by `WorkspaceAccountReaderIT` (test plan).
- Task 3's Failing count: `list(List.of(), List.of("FAILING"), null, null)`; `loadAvailable=false` means "—". It also
  counts users (cached).

## Not checked
- The PromQL has not run against a live Prometheus (staging check). Staging shows no load figures until the server
  `.env` sets `CONSOLE_PROMETHEUS_URL`.

## Security review (inline, 17/12)
No Critical or High finding. Operator-only (`@PreAuthorize` and Console list); no PromQL built from request or catalog
text; sort, status and health are allow-lists; logs hold the exception type and Workspace id only; no Prometheus text
in responses; no new dependency. Low: the nine queries run one after another, so a slow Prometheus that still answers
can hold a request for up to 45 s.

## Verification
17/12, uncommitted tree; full suites: CI on the PR.
- 4 unit test classes: `Tests run: 21, Failures: 0, Errors: 0` (54 s)
- `mvn spotless:check test`: `Tests run: 5170, Failures: 0, Errors: 0`, BUILD SUCCESS (317 s)
- `mvn verify -Dtest=NONE -Dit.test=WorkspaceAccountReaderIT,ConsoleAccessIT,OperatorAuditIT`:
  `Tests run: 6, Failures: 0, Errors: 0`, BUILD SUCCESS (70 s; there is no `ConsoleAccessIT` on this branch)
- `sdd.ts trace platform-console STORY-007`: 10/10 acceptance criteria have a test

## Proposed commits (not made)
1. `test(platform-console): pin the workspace load API (KAN-551)` (the 5 test files)
2. `feat(platform-console): add the workspace load API (KAN-551)` (the rest)
