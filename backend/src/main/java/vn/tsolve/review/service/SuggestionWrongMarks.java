package vn.tsolve.review.service;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** Wrong-suggestion marks on a Ticket, provided by triage (STORY-017, D-R5). */
public interface SuggestionWrongMarks {

    /** Distinct Resolver account ids that marked a suggestion of {@code ticketId} wrong after {@code since}. */
    Set<UUID> distinctResolvers(UUID ticketId, Instant since);
}
