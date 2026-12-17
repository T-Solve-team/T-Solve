# platform-console Task 3: Overview counts (KAN-551)

Story: STORY-006. Branch: `feat/KAN-551-platform-console-monitoring-api`.

## Done
- `GET /api/v1/console/overview` (Operator only, added to identity's Console list); contract unchanged.
- Active and Suspended from `WorkspaceCatalog.countByStatus()`; pending Sign-ups from the new read-only
  `WorkspaceSignupRepository.countByStatus` (the sign-up tasks extend it).
- `failing` comes from `WorkspaceLoadService.list` with health `FAILING`; it is null, and still written in the JSON,
  when the load is unavailable or `list` throws.

## Gaps and limits
- The overview runs the whole load read: nine Prometheus queries in sequence (up to about 45 s if it is slow) and the
  cached users count of every Workspace.

## Security review (inline, 17/12)
No Critical or High finding. Operator-only (`@PreAuthorize` and Console list, GET only); no request input; the status
is a bound SQL parameter; the response is four counts; the log holds the exception type only; no new dependency.
Low: the slow-Prometheus limit above.

## Verification
17/12, uncommitted tree; full suites: CI on the PR.
- QA unit classes: `Tests run: 6, Failures: 0, Errors: 0`
- `mvn spotless:check test`: stopped by Claude Code (system low on memory) before it finished; its log had 198 test
  classes reported and no failure. Not restarted.
- `mvn spotless:check verify` for `console/**` and `identity/session` unit tests plus `ConsoleOverviewIT` and
  `WorkspaceAccountReaderIT`: unit `Tests run: 153, Failures: 0, Errors: 0`, IT `Tests run: 2, Failures: 0,
  Errors: 0`, BUILD SUCCESS (191 s)
- `sdd.ts trace platform-console STORY-006 STORY-007`: 12/12 acceptance criteria have a test

## Proposed commits (not made)
1. `test(platform-console): pin the overview counts (KAN-551)` (the 4 test files)
2. `feat(platform-console): add the overview counts (KAN-551)` (the rest), body `STORY-006`

## Hand-off (KAN-551 PR a bookkeeping)
- done: Tasks 3 + 4 (console overview counts, workspace load API); 5 s total limit on Prometheus reads
- open: Tasks 6 + 7 (suspend, reactivate, resend; real `version` / `adminSignedIn`; PromQL staging check)
- next: PR b
- branch: feat/KAN-551-platform-console-monitoring-api
- PR #602 ready to merge once CI is green
