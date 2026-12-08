package vn.tsolve.ai.dto;

public record SensitiveFinding(
        SensitiveKind kind, Source source, SolutionSection section, String maskedExcerpt, String label) {

    public enum Source {
        PATTERN,
        AI
    }
}
