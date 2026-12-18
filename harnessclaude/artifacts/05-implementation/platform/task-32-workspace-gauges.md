# Platform Task 31 and 32 — tenant metrics tag and Workspace gauges (KAN-523)

Module: platform · Features: tenant-metrics-tag (Task 31), workspace-gauges (Task 32) · Stories: AC-016.1–.8

- done: Tasks 31 and 32 — both features passing (review verdict pass, attempt 1); review findings 1–5 fixed in 0765899e.
- open: JobCountReader has no wiring test and opens a connection per reading; the collector is skipped with no storage endpoint; the Registry reads have no socket timeout, so a silent Registry can freeze the gauges until restart; design.md edge rows 120–126 and 148–151 not added.
- next: Task 25 (KAN-273, Prometheus/Grafana).
- branch: feat/KAN-523-platform-tenant-metrics
- PR: #424 ready to merge.
