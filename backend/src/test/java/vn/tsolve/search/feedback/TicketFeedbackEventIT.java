package vn.tsolve.search.feedback;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import vn.tsolve.common.security.Role;
import vn.tsolve.common.security.TSolveUser;
import vn.tsolve.search.feedback.dto.TicketFeedbackRequest;
import vn.tsolve.search.feedback.event.TicketFeedbackChangedEvent;
import vn.tsolve.search.feedback.service.TicketFeedbackService;

class TicketFeedbackEventIT extends TicketFeedbackDatabaseSupport {
    @Autowired
    private PlatformTransactionManager transactions;

    @Autowired
    private TicketFeedbackService service;

    @Autowired
    private FeedbackListener listener;

    private TSolveUser user;
    private TicketIds ticket;

    @BeforeEach
    void seedFeedbackTarget() {
        listener.received.clear();
        user = new TSolveUser(userId(), "resolver@example.test", "Resolver", Set.of(Role.TICKET_RESOLVER));
        ticket = ticket("FEEDBACK-1");
    }

    @Test
    void deliversOneEventPerInsertOrReplacementOnlyAfterCommit_AC_014_1() {
        var transaction = new TransactionTemplate(transactions);
        var event = new TicketFeedbackChangedEvent(ticket.publicId());

        transaction.executeWithoutResult(status -> {
            service.give(user, ticket.publicId(), new TicketFeedbackRequest(true, null));
            assertThat(listener.received).isEmpty();
        });
        assertThat(listener.received).containsExactly(event);

        transaction.executeWithoutResult(status -> {
            service.give(user, ticket.publicId(), new TicketFeedbackRequest(false, null));
            assertThat(listener.received).containsExactly(event);
        });
        assertThat(listener.received).containsExactly(event, event);
    }

    @Test
    void rollbackDiscardsTheEventAndTheFeedback_AC_014_1() {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            service.give(user, ticket.publicId(), new TicketFeedbackRequest(true, null));
            status.setRollbackOnly();
        });

        assertThat(listener.received).isEmpty();
        assertThat(jdbc.queryForObject(
                        "SELECT count(*) FROM ticket_feedback WHERE ticket_id = ?", Long.class, ticket.internalId()))
                .isZero();
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class FeedbackListener {
        private final List<TicketFeedbackChangedEvent> received = new ArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void onFeedbackChanged(TicketFeedbackChangedEvent event) {
            received.add(event);
        }
    }
}
