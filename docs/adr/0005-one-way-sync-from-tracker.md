---
status: accepted
---

# Synchronisation is one-way: the tracker and knowledge sources are the only source

Decided 05/12/2026 (grill session on the "màn hình và luồng" design). Users, roles, Departments and pages synchronised
from Jira, GitHub, GitLab, Confluence or Notion are read-only in T-Solve; a change is made at the source and comes back
with the next synchronisation. T-Solve never writes them back. The Issue Assist actions on an Issue (the automatic
comment and closing the Issue) are not write-back: each Project turns them on with "Bật Assist".

## Considered Options

- **Optional two-way write-back ("Cho phép T-Solve ghi ngược"):** rejected. It needs the Forge scope
  `manage:jira-project`, a rule for edits made on both sides at once and an origin mark against sync loops, for a
  convenience Admins can get by editing in the tracker.
