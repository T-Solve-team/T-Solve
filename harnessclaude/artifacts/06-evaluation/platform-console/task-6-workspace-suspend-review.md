---
module: platform-console
feature: workspace-suspend
task: 6
verdict: pass
attempt: 1
date: 2026-12-19
reviewer: harnessclaude-reviewer
---
# Review: Task 6 workspace-suspend (PR #625, 26ef31137)

## Summary
AC-008.1/2/3/5/6/7 are met in code and named in tests. Suspend/reactivate runs in a REQUIRES_NEW registry transaction (claim by version, provisioning call, audit row); emails are queued after commit; a queue failure returns a warning and keeps the action. C005 adds `version` (NOT NULL DEFAULT 0) plus a trigger that bumps it on status change. BUG-523 and BUG-524 each have a named regression test and PR #625 filled in.

## Criteria
- Functionality: pass. `WorkspaceActionServiceImpl.changeStatus`; 400 on Other-without-note (MSG01), DTO limits note to 500; 409 carries status/operator/time (`conflict`); 502 on provisioning failure rolls back the audit; audit holds reason, note, shareReason.
- Completeness: pass for the STORY-008 backend.
- Correctness: pass. Quick unit tests run (ConsoleProvisioningConfigTest, EmailOutboxDispatchHandlerTest, EmailOutboxServiceImplTest, OutboxOnlyConfigurationTest, WorkspaceLoadServiceImplTest, ConsoleWorkspaceControllerTest): exit 0. Docker ITs (WorkspaceActionIT, EmailOutboxIT, RegistryChangelogIT) not run locally; CI ran them on the PR.
- Integration: pass. Held mail for Suspended tenants via EmailOutboxDispatchHandler hold; `queuePlatform` unbound enqueue; Admin lookup via `WorkspaceAccountReader.activeAdminEmails` (tenantScope.runIn).

## Traceability
`sdd.ts trace platform-console STORY-008`: 6/6 criteria have a test (WorkspaceActionIT; dialog test for the frontend side). Stray id AC-013.13 in tests, not in this spec.

## Issues
None critical.
Informational:
- WorkspaceActionRepository.java:21 claim is `SET version = version`; the bump relies on the C005 trigger firing when provisioning changes status. Correct today; a provisioning no-op would return version+1 wrongly. Low risk.

## Test Report
See task-6-workspace-suspend-test-report.md.
