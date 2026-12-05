---
status: accepted
---

# The Platform Console returns, on top of the provisioning service

Decided 05/12/2026 (grill session on the "màn hình và luồng" design). Reverses the team decision of 31/10/2026 that
Workspaces are created, suspended and reactivated only by the ops script (platform STORY-013). A Platform Console at
`admin.tsolve.io.vn` lets a company sign up, a Platform Operator approve the sign-up in one click, and an Operator see
each Workspace's load and suspend or reactivate it; Grafana shows the same metrics over time. The Console and the ops
script call the same `WorkspaceProvisioning` service, so creating a Workspace has one implementation.

We reversed the 31/10 decision because the defence board asked how the operator manages and watches tenants, and a
script cannot show that.
