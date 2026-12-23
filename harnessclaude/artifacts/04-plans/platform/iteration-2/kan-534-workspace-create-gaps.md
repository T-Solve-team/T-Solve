# KAN-534 · What platform-console Task 13 still needs

**Task 36 covers Console wiring and step reporting.** Hiếu decided D1 and D2 on 2026-12-21.
Platform already implements the four-argument create and conflict rules.
Java paths below start at `backend/src/main/java/vn/tsolve/platform/`, tests at `backend/src/test/java/vn/tsolve/`,
and migrations at `backend/src/main/resources/db/changelog/catalog/`.

| Criterion | Already present | Gap or hand-off |
| --- | --- | --- |
| AC-004.2 · approve | `service/WorkspaceProvisioning.java:9-11` and `service/impl/WorkspaceProvisioningService.java:82-138,161-167` validate, create and migrate the database, write tenant identity, register Active, call sign-in, record the Admin, queue the invitation after commit and return the summary. `infra/ops/workspace.sh:27-29` forwards to `seed/OpsRunner.java:94-101`. | **Blocked in Console.** `config/ConsoleProvisioningConfig.java:22-36` injects a lazy database provisioner. Only `config/OpsProvisioningConfig.java:26-37` supplies it. A valid call needs it at line 91, before step 1. The web test supplies a mock and checks bean presence only (`console/config/ConsoleProvisioningConfigTest.java:49-61,107-114`). |
| AC-004.5 · failure | `service/impl/WorkspaceProvisioningService.java:139-158,232-256` attempts undo, including sign-in removal from step 5, and preserves suppressed failures (AC-013.6, AC-013.16, AC-013.23). Queue failure keeps the Workspace (lines 161-167, AC-013.17, AC-013.18). | **D1.** After undo, `create` throws `WorkspaceCreationFailedException` for technical failures. Its `int step()` gives the failed step (1–6) or 0 for the checks before step 1 (lines 83-91). The Console and `OpsRunner` read `step()`. Remove the `IllegalStateException` message parser (`seed/OpsRunner.java:34,121-134`). Task 13 owns the 502, hold and audit. |
| AC-004.6 · taken value | `service/impl/WorkspaceRules.java:29-46,49-82,96-106` and `exception/WorkspaceRuleException.java:9-35` give a `BusinessRuleException` with `siteName` (null code), `googleDomain` (MSG138) or `email` (MSG155). | **Covered.** AC-013.3, AC-013.5, AC-013.13 and AC-013.25 distinguish fields. Site format and reserved-name errors also use `siteName`. Task 13 handles the validated Sign-up and prefilled rejection. |
| AC-004.7 · timeout | `service/WorkspaceCatalog.java:10-13`, `service/impl/WorkspaceCatalogImpl.java:45-46`, `registry/RegistryRepository.java:22-23,42-49` and `dto/WorkspaceSummary.java:6-12` give a case-insensitive site lookup with id and Google domain (platform AC-004.17, AC-001.34). | **Covered.** Compare the normalized domain on that same row. Task 13 approves with its id on a match, otherwise restores pending with step `timeout`. No new query required. The Active row is visible at step 4, before steps 5–6 finish (AC-013.24). |
| Platform AC-013.20 · HTTP access | `platform/ProvisioningSourceScanTest.java:39-59` checks callers in source. | Task 36 adds `onlyConsoleCanCreateOverHttp_AC_013_20`. Verify that only an allow-listed Operator on `admin.` can reach creation over HTTP (`platform/spec.md:397`). |
| Identity AC-001.61 · Workspace web process | `config/ConsoleProvisioningConfig.java:22-29` uses `!dev & !ops & !worker`. The web test expects a creation service (`console/config/ConsoleProvisioningConfigTest.java:49-61`). | **D2.** Move Console creation to the separate `console` profile. Verify that the Workspace web process has no creation beans or Keycloak provisioning secrets (`identity/spec.md:242`); it keeps the database owner credentials (platform AC-008.4). |

**Console prerequisites (D2).** Platform Task 36 owns the `console` profile and the
Console port check. `config/ProvisioningPortsCheck.java:13-17` guards `ops` only. D2 supersedes the hand-off in
`platform/config/ProvisioningPortsCheckTest.java:24-25` (Q4). Check `FirstAdminCreator` and `InvitationJobQueue`
at Console startup (AC-013.15). Under `vn/tsolve/identity/`, `signin/port/ProvisioningWiring.java:38-41` requires
`ops` and three values. `signin/port/NoopWorkspaceSignInProvisioner.java:12-20` returns empty, which creation
accepts at lines 122-128. Enable the real adapter in `console` with the same three values (AC-013.22).

**Races are covered.** `C001-registry-tenant-workspace.sql:19`, `C002-registry-workspace-email.sql:5-7` and
`C003-registry-company-name.sql:5-14` enforce unique site, email and domain and store company and Admin data
(AC-001.35). Creation lowercases the keys and inserts both rows in one transaction. A step 4 loser gets the same
field refusal and undo before Keycloak (`service/impl/WorkspaceProvisioningService.java:85-88,107-124,146-158`,
`platform/WorkspaceProvisioningRulesIT.java:137-169`). AC-013.19 covers email and AC-013.25 covers Google domain.

`progress.json` marks `provisioning-core`, `provisioning-rules`, `catalog-company-name`, `catalog-lookups`,
`invitation-job-queue` and `ops-script` passing. Console `signup-review-api` is pending.
