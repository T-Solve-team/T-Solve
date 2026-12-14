package vn.tsolve.tracker.service;

import java.util.Set;

/** The issues a Reporter reported, from the email stored by the suggestion job (AC-011.12; triage T7). */
public interface IssueReporters {

    /** Issue keys whose stored Reporter email equals {@code email}, ignoring case; empty for a blank email. */
    Set<String> issueKeysReportedBy(String email);
}
