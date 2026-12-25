---
module: platform
feature: staging-cd
task: KAN-263 (CD also applies the monitoring files; AC-010.13, AC-010.14)
verdict: pass
attempt: 2
date: 2026-12-24
reviewer: tsolve-code-reviewer
iteration: 1
---

# Review: platform — KAN-263: CD applies the monitoring files

Reviewed state: uncommitted worktree `T-Solve-wt-KAN-263-cd`, branch `feat/KAN-263-platform-cd-applies-monitoring`,
base `origin/main` 1e300caf.

## Summary

The fixes for attempt 1 findings 1, 2, 3 and 5 hold. No finding blocks. Two Low points remain, and the production
release question stays open for the user.

| Attempt 1 finding | Result |
|---|---|
| 1 `--wait` accepts a crash loop | Fixed by `monitoring_steady`. Run against real containers: a crash loop fails (`restarting 8`), a stable service passes |
| 2 empty `MONITORS` | Fixed: fails before `up`, with a test |
| 3 git stub ignored its arguments | Fixed: both commits and both paths asserted; "no change" asserts no overlay `up` |
| 5 README rollout check | Fixed: green run and `monitoring applied:` |
| 4 production release job | Not changed, open decision (below) |

Also checked:
- `monitoring_steady` runs inside an `if !` condition, so errexit and the ERR trap are off in it and every command that
  can fail has `|| return 1`. A failed `up` skips it.
- `docker inspect` prints name, state and restart count only: no environment, no secret.
- The added 20 s, on top of the 300 s wait limit, is small against the 30 minute limit of the CD job.
- Security pass by hand on the diff: no vulnerability found.

## Criteria

| Criterion | Result | Detail |
|-----------|--------|--------|
| Functionality | pass | AC-010.13 and AC-010.14 are met |
| Completeness | pass | Script, tests, README, tasks note and spec change are present |
| Correctness | pass | 16 of 16 checks; Low points below |
| Integration | pass with a note | A monitoring failure also stops the production release job (open decision) |

## Traceability

`bun harnessclaude/hooks/sdd.ts trace platform STORY-010` (the ACs of this change):

```
✓ AC-010.13  infra/tests/deploy-docker-config.test.sh
✓ AC-010.14  infra/tests/deploy-docker-config.test.sh
trace platform (STORY-010): 3/14 acceptance criteria have a test
```

The other ACs of STORY-010 without a test predate this change.

## Issues

Not blocking:

1. `infra/scripts/deploy.sh:222-223` — Low. `ps -a` also lists left-over one-off containers (checked with compose: an
   exited `run` container stays listed, also after `up --force-recreate`). Scenario: someone runs a monitoring service
   with `compose ... run` without `--rm`; the count then differs, every later monitoring deploy fails, and the log gives
   only the general warning. Fix: use `ps -q` without `-a` (a stopped service still fails the count), or log the
   containers found.
2. `infra/tests/deploy-docker-config.test.sh` (crash check) — Low. Only the changed restart count is exercised. Removing
   the `' running '` test, the container count check or the `sleep 20` keeps the tests green.

Open decision for the user:

3. `.github/workflows/cd-production.yml` `release` (`needs: [check, deploy]`): a monitoring failure on production makes
   `deploy` red, so the running version gets no tag and no GitHub Release, and a second run fails the same way while
   monitoring stays broken. This does not break AC-010.13 or AC-010.14. Decide, and say it in README "Production".

Smaller: a compose error at the monitoring `config` call is discarded, so only `FAILED at step 'monitoring'` shows;
README "Trust model" does not list the overlay (which mounts the Docker socket) among the files CD applies. A crash
loop whose run lasts longer than the 20 s window can still pass.

## Test Report

`bash infra/tests/deploy-docker-config.test.sh`: exit 0, 16 of 16 `ok`. No developer verify result was given; full
suites were not run (shell and documentation only). See `kan-263-cd-monitoring-test-report.md`.
