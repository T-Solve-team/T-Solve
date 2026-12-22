# Task 36 · Workspace creation from the Platform Console (KAN-595)

**Module** platform  
**Assignee** Anh Tran Hai  
**Status** in-progress  
**Iteration** 2

## Session 2026-12-22

The `console` profile shares the provisioning beans of `ops` and loads the real Keycloak adapter. The Workspace web
process has no creation bean. `create` reports a technical failure as `WorkspaceCreationFailedException.step()` (D1);
the port check covers `console` (D2).

### Verification

Locally: compile, `spotless:check` and the seven targeted unit test classes pass. No Docker, so the integration tests
(`ConsoleWorkspaceCreateIT`, `WorkspaceProvisioningIT`, `WorkspaceProvisioningRulesIT`, `OpsRunnerIT`) run in CI only.

### Open

- Staging has no `console` service and no Caddy route to one (Hiếu).
- AC-008.4 (the web process migrates as the owner) conflicts with keeping owner credentials out of it (Hiếu).
- A `console` process repeats the scheduled jobs of the web process.
- BUG-539: the Console's Workspace actions are refused by the session filter.
- Task 13 must prove AC-013.20 on the real approve endpoint.
