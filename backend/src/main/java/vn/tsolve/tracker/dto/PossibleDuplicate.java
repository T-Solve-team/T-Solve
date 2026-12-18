package vn.tsolve.tracker.dto;

/** An open Issue that may be the same problem (AC-011.4, STORY-020): its key and the similarity, 0 to 1. */
public record PossibleDuplicate(String issueKey, double similarity) {}
