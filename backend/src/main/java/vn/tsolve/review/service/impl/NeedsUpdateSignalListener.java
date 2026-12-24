package vn.tsolve.review.service.impl;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import vn.tsolve.review.event.SuggestionMarkedWrongEvent;
import vn.tsolve.review.service.NeedsUpdateSignalService;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;

/**
 * Checks automatic Needs update signals after the triggering rating or wrong-mark transaction commits (STORY-017,
 * D-R4, AC-017.7).
 */
@Component
public class NeedsUpdateSignalListener {

    private static final Logger log = LoggerFactory.getLogger(NeedsUpdateSignalListener.class);

    private final NeedsUpdateSignalService signalService;

    public NeedsUpdateSignalListener(NeedsUpdateSignalService signalService) {
        this.signalService = signalService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onRatingChanged(TicketFeedbackChangedEvent event) {
        if (event == null || event.ticketId() == null) {
            return;
        }
        checkSafely(event.ticketId());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onSuggestionMarkedWrong(SuggestionMarkedWrongEvent event) {
        if (event == null || event.ticketId() == null) {
            return;
        }
        checkSafely(event.ticketId());
    }

    private void checkSafely(UUID ticketId) {
        try {
            signalService.check(ticketId);
        } catch (RuntimeException failure) {
            // Log only the Ticket UUID and exception class; never the message, which may quote SQL values (AC-017.7).
            log.warn(
                    "Needs update check failed for ticket {} ({})",
                    ticketId,
                    failure.getClass().getSimpleName());
        }
    }
}
