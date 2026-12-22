package vn.tsolve.console.dto;

public record SignupVerified(String verificationToken, String existingWorkspaceSite) {
    @Override
    public String toString() {
        return "SignupVerified[redacted]";
    }
}
