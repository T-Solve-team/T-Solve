package vn.tsolve.console.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

public record SignupReview(
        UUID signupId,
        String companyName,
        String siteName,
        String googleDomain,
        String email,
        Instant createdAt,
        String status,
        int version,
        boolean mxNotGoogle,
        String actedBy,
        Instant actedAt,
        String rejectReason,
        @JsonInclude(JsonInclude.Include.ALWAYS) String needsAction,
        @JsonInclude(JsonInclude.Include.ALWAYS) String failureStep,
        @JsonInclude(JsonInclude.Include.ALWAYS) Integer currentStep) {}
