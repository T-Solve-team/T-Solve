package vn.tsolve.tracker.dto;

import java.util.List;

/** One page of a Jira issue search; {@code nextPageToken} is null on the last page. */
public record TrackerIssueRecordPage(List<TrackerIssueRecord> issues, String nextPageToken) {}
