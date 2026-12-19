# Task 43: Correct the scope of the stored tickets once

**Module:** ticket-repository
**Assignee:** Claude (for Đặng Nhật Minh)
**Status:** evaluating
**Code commit:** default@9b550dee
**Iteration:** 1

---

## Session 2026-12-16

### Working on: solution-scope-correction

- `SolutionScopeCorrection` asks `IssueSecurityLevels` for each unrestricted issue and restricts every version of its ticket when there is a level (AC-011.8). Unreadable issues keep their scope and are listed (AC-011.9). Each `UPDATE` is its own transaction and no Jira call runs inside one.
- `SolutionScopeCorrectionRegistration` queues one job per active Workspace at the start of the worker when `TICKET_SCOPE_CORRECTION_ENABLED=true`; blank means off (V4).
- `SolutionScopeCorrectionHandler` logs the counts and the unreadable keys (V5).
- The selection looks at the whole chain: an issue is read again while any version of its ticket is not PROJECT (AC-011.10).

### Deviations from the plan

- One unit test class, `SolutionScopeCorrectionJobTest`, covers the registration and the handler.

### Verification

- Before the code: 3 of 9 unit cases and 4 of 5 integration cases failed against empty classes.
- `mvn -B -Dapi.version=1.44 clean verify` with `FILE_STORAGE_ENDPOINT=`: 5103 unit and 1600 integration tests, 0 failures, `spotless:check` passed, BUILD SUCCESS.
- `sdd.ts trace ticket-repository STORY-011`: 10/10 criteria have a test.
- Not checked: a run against a real Jira site.

### After the deployment

1. Set `TICKET_SCOPE_CORRECTION_ENABLED=true` for one start of the worker, on staging first: a PROJECT scope cannot be widened again.
2. Pass the unreadable issue keys in the worker log to the Project Managers.
3. Empty the variable.

### Next up

All tasks of this change are done; the three features wait for their evaluation.
