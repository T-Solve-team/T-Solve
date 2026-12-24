package vn.tsolve.console.dto;

import java.util.UUID;

public record SignupCodeSent(UUID attemptId, String maskedEmail) {
    @Override
    public String toString() {
        return "SignupCodeSent[redacted]";
    }
}
