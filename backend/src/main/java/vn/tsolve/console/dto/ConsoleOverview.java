package vn.tsolve.console.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** The Console home counts (STORY-006); {@code failing} is null when the load could not be read (AC-006.2). */
public record ConsoleOverview(
        long active,
        long suspended,
        @JsonInclude(JsonInclude.Include.ALWAYS) Long failing,
        long pendingSignups,
        long signupsNeedAction,
        @JsonInclude(JsonInclude.Include.ALWAYS) String platformStatusUrl,
        @JsonInclude(JsonInclude.Include.ALWAYS) String alertsUrl,
        int progressPollSeconds) {}
