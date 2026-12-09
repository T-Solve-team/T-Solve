package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.review.config.ReviewDeadlineNoticeDays;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.repository.ReviewExpiryRepository;

class ReviewDeadlineServiceImplTest {
    private final ReviewExpiryRepository repository = mock(ReviewExpiryRepository.class);

    private ReviewDeadlineServiceImpl service(String days) {
        return new ReviewDeadlineServiceImpl(
                repository,
                new ReviewDeadlineNoticeDays(
                        new MockEnvironment().withProperty("tsolve.review.deadline-notice-days", days)));
    }

    @Test
    void AC_020_4_fridayWithOneDayCoversSaturdaySundayAndMonday() {
        var found = List.of(new DeadlineNearTicket(
                UUID.randomUUID(), "SRC-1", "T", UUID.randomUUID(), "HELP", LocalDate.of(2026, 12, 12)));
        when(repository.deadlineNear(LocalDate.of(2026, 12, 11), LocalDate.of(2026, 12, 14)))
                .thenReturn(found);

        assertThat(service("1").deadlineNear(LocalDate.of(2026, 12, 11))).isEqualTo(found);
    }

    @Test
    void AC_020_4_twoDaysFromWednesdayReachesFriday() {
        service("2").deadlineNear(LocalDate.of(2026, 12, 9));

        verify(repository).deadlineNear(LocalDate.of(2026, 12, 9), LocalDate.of(2026, 12, 11));
    }
}
