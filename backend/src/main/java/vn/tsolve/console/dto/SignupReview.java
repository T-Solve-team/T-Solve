package vn.tsolve.console.dto;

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
        String rejectReason) {}
