package vn.tsolve.triage.dto;

/**
 * A wrong mark of a suggestion (T6). Both fields are checked by the service, in the order of the design, so a bad
 * reason and a missing text answer the same codes as the contract (MSG01, MSG02).
 */
public record WrongMarkRequest(String reason, String text) {}
