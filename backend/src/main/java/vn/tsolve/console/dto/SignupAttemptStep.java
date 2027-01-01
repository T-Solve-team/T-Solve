package vn.tsolve.console.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

/** One step of an attempt; {@code step} is the number of platform AC-013.32. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record SignupAttemptStep(int step, String result, Instant startedAt, Instant endedAt, String logUrl) {

    public SignupAttemptStep withLogUrl(String url) {
        return new SignupAttemptStep(step, result, startedAt, endedAt, url);
    }
}
