package vn.tsolve.knowledgegap.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.tsolve.knowledgegap.entity.GapSignalKind;

/**
 * Neutral signal payload mapped from Chatbot and triage gap events. Holds no asker or reporter identity (AC-001.9).
 */
public record GapSignalInput(
        GapSignalKind kind,
        String sourceRef,
        List<UUID> departmentIds,
        UUID projectId,
        String text,
        float[] vector,
        Instant occurredAt) {

    /** Returns the first Department id of the event, or {@code null} when none is present (AC-001.4). */
    public UUID firstDepartmentId() {
        if (departmentIds == null || departmentIds.isEmpty()) {
            return null;
        }
        return departmentIds.getFirst();
    }

    @Override
    public String toString() {
        return "GapSignalInput[kind=" + kind + ", sourceRef=" + sourceRef + "]";
    }
}
