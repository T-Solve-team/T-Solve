package vn.tsolve.console.dto;

public record SignupAttemptState(boolean verified, String verificationToken, String existingWorkspaceSite) {
    @Override
    public String toString() {
        return "SignupAttemptState[redacted]";
    }
}
