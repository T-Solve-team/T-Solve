# Task 42: Finish respects the issue's security level

**Module:** jira-app
**Assignee:** Claude (for Đặng Nhật Minh)
**Status:** evaluating
**Code commit:** default@63cb7d91
**Iteration:** 3

---

## Session 2026-12-16

### Working on: finish-security-level

- `JiraAppSolutionServiceImpl.submit` asks `IssueSecurityLevels` after the member check and before the ticket call: no level → DEPARTMENT; a level or no answer → PROJECT. The same for a resubmission (AC-004.16, AC-004.17, AC-012.8).
- AC-004.18: the service stays without `@Transactional`; a test fails if someone adds it. `ThreadLocalTenantContextTest` already shows that binding the Workspace opens no transaction.
- No change in the contract or the Forge app.
- BUG-495 is Fixed for new submissions. Tickets stored before are ticket-repository Task 43.

### Verification

- Before the change, the 6 cases of the new scope test failed: Jira was never asked.
- `mvn -B -Dapi.version=1.44 clean verify` with `FILE_STORAGE_ENDPOINT=`: 5,094 unit and 1,595 integration tests, 0 failures, `spotless:check` passed, BUILD SUCCESS.
- `sdd.ts trace jira-app STORY-004 STORY-012`: 15 of 20 criteria have a test, all of this task's among them. The command exits 1 for AC-004.11 to AC-004.15, which are not built yet.
- Not checked: a real issue with a security level on the Jira dev site.

### Next up

ticket-repository Task 43 (`solution-scope-correction`).
