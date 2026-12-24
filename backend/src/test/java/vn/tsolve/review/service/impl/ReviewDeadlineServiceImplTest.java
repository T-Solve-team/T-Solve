package vn.tsolve.review.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.env.MockEnvironment;
import vn.tsolve.review.config.ReviewDeadlineNoticeDays;
import vn.tsolve.review.dto.DeadlineNearTicket;
import vn.tsolve.review.repository.ReviewExpiryRepository;
import vn.tsolve.support.FixedWorkingHours;

class ReviewDeadlineServiceImplTest {
    private final ReviewExpiryRepository repository = mock(ReviewExpiryRepository.class);

    @ParameterizedTest
    @CsvSource({"1, 2026-12-11, 2026-12-14", "2, 2026-12-09, 2026-12-11"})
    void AC_020_4_queriesTicketsDueWithinConfiguredWorkingDays(
            String days, LocalDate today, LocalDate expectedThrough) {
        var found = List.of(
                new DeadlineNearTicket(UUID.randomUUID(), "SRC-1", "T", UUID.randomUUID(), "HELP", expectedThrough));
        when(repository.deadlineNear(today, expectedThrough)).thenReturn(found);
        var service = new ReviewDeadlineServiceImpl(
                repository,
                new ReviewDeadlineNoticeDays(
                        new MockEnvironment().withProperty("tsolve.review.deadline-notice-days", days)),
                FixedWorkingHours.DEFAULT);

        assertThat(service.deadlineNear(today)).isEqualTo(found);
        verify(repository).deadlineNear(today, expectedThrough);
    }
}
