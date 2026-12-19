package vn.tsolve.console.entity;

import java.time.Instant;
import java.util.UUID;

public record SignupEmailCode(
        UUID attemptId,
        String email,
        String codeHash,
        String linkTokenHash,
        String verificationTokenHash,
        int wrongTries,
        Instant createdAt,
        Instant expiresAt,
        String state,
        Instant verifiedUntil,
        boolean mxNotGoogle) {
    @Override
    public String toString() {
        return "SignupEmailCode[redacted]";
    }
}
