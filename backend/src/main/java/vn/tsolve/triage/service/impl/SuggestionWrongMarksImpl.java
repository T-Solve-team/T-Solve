package vn.tsolve.triage.service.impl;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.tsolve.review.service.SuggestionWrongMarks;
import vn.tsolve.triage.repository.SuggestionWrongMarkRepository;

/**
 * The wrong marks ticket-review reads for its Needs update signal (AC-008.3, D-R5). {@code @Primary} because
 * ticket-review's stand-in is a plain bean that its own tests still use; this one is what gets injected.
 */
@Service
@Primary
public class SuggestionWrongMarksImpl implements SuggestionWrongMarks {

    private final SuggestionWrongMarkRepository marks;

    public SuggestionWrongMarksImpl(SuggestionWrongMarkRepository marks) {
        this.marks = marks;
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> distinctResolvers(UUID ticketId, Instant since) {
        return marks.distinctResolvers(ticketId, since);
    }
}
