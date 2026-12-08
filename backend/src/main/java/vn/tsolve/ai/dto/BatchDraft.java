package vn.tsolve.ai.dto;

/** Sections and scan are present only for a drafted issue. */
public record BatchDraft(Status status, SolutionSections sections, ScanResult scan) {
    public enum Status {
        DRAFTED,
        FAILED,
        NOT_RUN
    }
}
