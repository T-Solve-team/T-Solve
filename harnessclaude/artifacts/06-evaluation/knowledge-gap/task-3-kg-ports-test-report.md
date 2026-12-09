# Test Report: knowledge-gap — Task 3: kg-ports

**Date:** 2026-12-09
**Commands:** `mvn spotless:check` · `mvn -B verify -Dtest=GapPortsTest -Dit.test=GapPortsBootIT` (from `backend/`)

## Results
- Unit `GapPortsTest`: 12 run, 0 failed, 0 skipped (1.3 s)
- IT `GapPortsBootIT`: 3 run, 0 failed, 0 skipped (about 22 s; two Spring contexts)
- Spotless: pass (exit 0) · Compile: pass
- Full suite not run (additive change; the IT started the real context).

## Acceptance Criteria -> Tests
Covered: AC-003.1, AC-003.6, AC-004.4, AC-004.6, AC-005.1, AC-005.3 (6/26 of STORY-003/004/005; the rest are later tasks).

## Failures
None.

## Notes
- Single run, no flakiness observed.
- IT is slow (over 5 s) because it starts the full context twice.
