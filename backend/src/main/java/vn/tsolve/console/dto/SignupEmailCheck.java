package vn.tsolve.console.dto;

public record SignupEmailCheck(boolean freeMail, boolean mxNotGoogle) {
    @Override
    public String toString() {
        return "SignupEmailCheck[redacted]";
    }
}
