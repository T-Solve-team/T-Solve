# KAN-260 · Demo Workspace provisioning

On 2026-12-22 the seed profile reused the ops provisioning beans and Compose service.
The stack's env file must set `TSOLVE_ENVIRONMENT` to `dev` or `staging`.
Confirm the Northwind Admin mailbox before running against an email-enabled stack.

## Verification

- `mvn -q spotless:apply` and `mvn -q spotless:check` passed in `backend/`.
- `mvn -q test -Dtest='SeedRunnerTest,ProvisioningPortsCheckTest,ProvisioningSourceScanTest,ProvisioningProfileTest'` passed all 40 tests.
- `bun harnessclaude/hooks/sdd.ts trace platform STORY-012` found all five Task 12 criteria. It exited 1 because AC-012.2 and AC-012.7 through AC-012.9 remain deferred.
- `bash -n infra/seed/run-seed.sh` could not start Git Bash in the Windows sandbox. Docker integration tests and the two-run walkthrough remain unverified.
