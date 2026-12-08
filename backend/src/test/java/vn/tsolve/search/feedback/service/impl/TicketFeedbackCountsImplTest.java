package vn.tsolve.search.feedback.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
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
