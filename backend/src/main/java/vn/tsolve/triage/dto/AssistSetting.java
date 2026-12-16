package vn.tsolve.triage.dto;

/** A null threshold means the Project uses the configured default. */
public record AssistSetting(boolean assistOn, Double threshold) {}
