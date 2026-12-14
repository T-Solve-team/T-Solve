package vn.tsolve.tracker.dto;

/** The Reporter's optional one-line reason after Not solved (AC-017.3). Never logged (AC-021.7). */
public record IssueAnswerReason(String text) {

    @Override
    public String toString() {
        return "IssueAnswerReason[text hidden]";
    }
}
