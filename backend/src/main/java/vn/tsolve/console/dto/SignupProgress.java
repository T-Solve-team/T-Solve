package vn.tsolve.console.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** The creation attempts of a Sign-up, newest first, and its site once approved (AC-013.5, AC-013.6). */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record SignupProgress(List<SignupAttempt> attempts, String siteUrl, int logRetentionDays) {}
