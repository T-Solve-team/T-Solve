package vn.tsolve.search.feedback.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.lang.reflect.RecordComponent;
import java.math.BigInteger;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import vn.tsolve.search.feedback.repository.TicketFeedbackRepository;
import vn.tsolve.search.feedback.service.TicketFeedbackCounts;
import vn.tsolve.search.feedback.service.TicketFeedbackCounts.FeedbackCounts;

class TicketFeedbackCountsImplTest {
    @Test
    void rejectsNullTicketIdWithoutQuerying_AC_014_4() {
        var repository = mock(TicketFeedbackRepository.class);
        TicketFeedbackCounts counts = new TicketFeedbackCountsImpl(repository);

        assertThatIllegalArgumentException().isThrownBy(() -> counts.since(null, Instant.EPOCH));
        verifyNoInteractions(repository);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "2026-11-01T00:00:00Z")
    void returnsTheHelpfulAndNotHelpfulCountsSinceATimeOrOfAllFeedback_AC_014_3(Instant since) {
        var repository = mock(TicketFeedbackRepository.class);
        UUID ticketId = UUID.randomUUID();
        when(repository.countByTicketPublicIdSince(ticketId, since))
                .thenReturn(List.<Object[]>of(new Object[] {3L, BigInteger.valueOf(2)}));

        assertThat(new TicketFeedbackCountsImpl(repository).since(ticketId, since))
                .isEqualTo(new FeedbackCounts(3, 2));
    }

    @Test
    void exposesOnlyTicketIdTimeAndCounts_AC_014_5() {
        assertThat(TicketFeedbackCounts.class.getDeclaredMethods())
                .singleElement()
                .satisfies(method -> {
                    assertThat(method.getName()).isEqualTo("since");
                    assertThat(method.getParameterTypes()).containsExactly(UUID.class, Instant.class);
                    assertThat(method.getReturnType()).isEqualTo(FeedbackCounts.class);
                });
        assertThat(FeedbackCounts.class.getRecordComponents())
                .extracting(RecordComponent::getName)
                .containsExactly("helpful", "notHelpful");
    }
}
