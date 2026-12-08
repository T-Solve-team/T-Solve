package vn.tsolve.review.service.impl;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vn.tsolve.review.service.SuggestionWrongMarks;

/** Stand-in (the only bean of this port; the real adapter replaces this class) until triage provides wrong-suggestion marks (AC-017.6, D-R5). */
@Component
public class StandInSuggestionWrongMarks implements SuggestionWrongMarks {

    @Override
    public Set<UUID> distinctResolvers(UUID ticketId, Instant since) {
        return Set.of();
    }
}
