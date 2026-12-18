package vn.tsolve.identity.dto;

public record JiraDirectoryCredential(String cloudId, String appToken) {
    @Override
    public String toString() {
        return "JiraDirectoryCredential";
    }
}
