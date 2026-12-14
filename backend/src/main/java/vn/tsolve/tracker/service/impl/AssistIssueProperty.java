package vn.tsolve.tracker.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import org.springframework.stereotype.Component;
import vn.tsolve.tracker.client.TicketTrackerClient;
import vn.tsolve.tracker.dto.JiraAccount;

/**
 * Reads and merges the {@code tsolve.assist} Jira issue property while preserving unrelated keys such as
 * {@code commented} written by STORY-016 (TR2, AC-018.7).
 */
@Component
class AssistIssueProperty {

    static final String PROPERTY_KEY = "tsolve.assist";
    static final String FIELD_REMINDED = "reminded";
    static final String FIELD_COMMENTED = "commented";

    private final TicketTrackerClient jira;

    AssistIssueProperty(TicketTrackerClient jira) {
        this.jira = jira;
    }

    State read(JiraAccount account, String issueKey) {
        Optional<JsonNode> existing = jira.issueProperty(account, issueKey, PROPERTY_KEY);
        boolean commented = existing.isPresent()
                && existing.get().isObject()
                && existing.get().hasNonNull(FIELD_COMMENTED);
        if (existing.isPresent() && existing.get().isObject() && existing.get().hasNonNull(FIELD_REMINDED)) {
            return new State(existing, true, parseInstant(existing.get().get(FIELD_REMINDED)), commented);
        }
        return new State(existing, false, Optional.empty(), commented);
    }

    /** Merges {@code commented} into the property, keeping every other key (TR2, AC-016.1). */
    void writeCommented(JiraAccount account, String issueKey, Optional<JsonNode> existing, Instant commentedAt) {
        if (commentedAt == null) {
            throw new IllegalArgumentException("Commented instant is required");
        }
        JsonNode current = existing == null ? null : existing.orElse(null);
        ObjectNode target = current != null && current.isObject()
                ? ((ObjectNode) current).deepCopy()
                : JsonNodeFactory.instance.objectNode();
        target.put(FIELD_COMMENTED, commentedAt.toString());
        jira.setIssueProperty(account, issueKey, PROPERTY_KEY, target);
    }

    void writeReminded(JiraAccount account, String issueKey, Optional<JsonNode> existing, Instant remindedAt) {
        ObjectNode merged = mergeReminded(existing == null ? null : existing.orElse(null), remindedAt);
        jira.setIssueProperty(account, issueKey, PROPERTY_KEY, merged);
    }

    static ObjectNode mergeReminded(JsonNode existing, Instant remindedAt) {
        if (remindedAt == null) {
            throw new IllegalArgumentException("Reminded instant is required");
        }
        ObjectNode target = existing != null && existing.isObject()
                ? ((ObjectNode) existing).deepCopy()
                : JsonNodeFactory.instance.objectNode();
        target.put(FIELD_REMINDED, remindedAt.toString());
        return target;
    }

    private static Optional<Instant> parseInstant(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return Optional.empty();
        }
        String text = node.asText().trim();
        if (text.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    record State(Optional<JsonNode> raw, boolean reminded, Optional<Instant> remindedAt, boolean commented) {}
}
