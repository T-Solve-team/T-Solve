package vn.tsolve.chatbot.answer.dto;

public record CitedSolution(
        String symptoms,
        String rootCause,
        String resolutionSteps,
        String workaround,
        String scopeOfApplicability,
        String status) {
    /** Stored citations written before STORY-019 have no status and read back as PUBLISHED (AC-019.4). */
    public CitedSolution {
        if (status == null || status.isBlank()) {
            status = "PUBLISHED";
        }
    }
}
