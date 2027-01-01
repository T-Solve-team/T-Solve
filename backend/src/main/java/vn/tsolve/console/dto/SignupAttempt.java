package vn.tsolve.console.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One approval of a Sign-up; {@code failedStep} is set only on a FAILED attempt. */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record SignupAttempt(
        UUID referenceId,
        String operator,
        Instant startedAt,
        Instant endedAt,
        String result,
        Integer failedStep,
        String reasonCode,
        String refusedField,
        String refusedCode,
        String refusedRule,
        boolean cleanupNeeded,
        List<SignupAttemptStep> steps,
        String logUrl,
        boolean logsExpired) {

    public SignupAttempt withLogs(String url, boolean expired, List<SignupAttemptStep> linkedSteps) {
        return new SignupAttempt(
                referenceId,
                operator,
                startedAt,
                endedAt,
                result,
                failedStep,
                reasonCode,
                refusedField,
                refusedCode,
                refusedRule,
                cleanupNeeded,
                linkedSteps,
                url,
                expired);
    }
}
