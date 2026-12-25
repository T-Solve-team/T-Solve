# Task 21 Jira App tenant resolver (KAN-269)

**Module** platform · **Feature** jira-tenant-resolver · **Iteration** 1
**Assignee** Trần Trung Hiếu · **Status** in-progress

## Session 2026-12-22 15:31 ICT

The Registry returns suspended rows by cloud ID. The Jira App and tracker lookups both keep only the ID.
For AC-006.4 and AC-006.5, added MockMvc coverage in `JiraAppWorkspaceGuardTest` before wiring
`JiraAppWorkspaceGuard` after FIT authentication in `JiraAppSecurityConfig`. `TenantFilterConfig` supplies
the catalog lookup. `TenantFilterConfigTest` covers a missing catalog. Logged BUG-546 in `docs/bug-log.md`.

The requested scope preserves handler-owned binding and unlinked responses. Installed and upgraded events
use app-token. No lifecycle endpoint was added.

`bun harnessclaude/hooks/sdd.ts trace platform STORY-006` found tests for AC-006.4 and AC-006.5
(2 of 9 criteria). The remaining criteria are outside this change. Tests, builds and commits were excluded
by request. Runtime verification is pending.
